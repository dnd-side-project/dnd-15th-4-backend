package com.dnd.puzzlemeet.domain.place.service;

import com.dnd.puzzlemeet.domain.place.client.NaverImageClient;
import com.dnd.puzzlemeet.domain.place.client.NaverImageSearchResponse.NaverImageItem;
import com.dnd.puzzlemeet.domain.place.client.PlaceImageQuery;
import com.dnd.puzzlemeet.domain.place.client.TmapNearbyPlaceSearchResult;
import com.dnd.puzzlemeet.global.config.NaverImageProperties;
import com.dnd.puzzlemeet.global.exception.ApiException;
import com.dnd.puzzlemeet.global.response.ErrorCode;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class NearbyPlaceImageService {

  static final int MAX_IMAGES = 2;
  static final long IMAGE_TIMEOUT_NANOS = 3_000_000_000L;
  private static final String LOG_TAG = "[장소 이미지]";

  private final NaverImageClient naverImageClient;
  private final NaverImageProperties properties;
  private final ExecutorService imageExecutor;
  private final long imageTimeoutNanos;
  private final PlaceImageCache placeImageCache;
  private final Object searchLock = new Object();
  private final ConcurrentMap<PlaceImageQuery, SearchTask> inFlightSearches =
      new ConcurrentHashMap<>();

  @Autowired
  public NearbyPlaceImageService(
      NaverImageClient naverImageClient,
      NaverImageProperties properties,
      @Qualifier("naverImageExecutor") ExecutorService imageExecutor,
      PlaceImageCache placeImageCache) {
    this(naverImageClient, properties, imageExecutor, IMAGE_TIMEOUT_NANOS, placeImageCache);
  }

  NearbyPlaceImageService(
      NaverImageClient naverImageClient,
      NaverImageProperties properties,
      ExecutorService imageExecutor,
      long imageTimeoutNanos) {
    this(naverImageClient, properties, imageExecutor, imageTimeoutNanos, null);
  }

  NearbyPlaceImageService(
      NaverImageClient naverImageClient,
      NaverImageProperties properties,
      ExecutorService imageExecutor,
      long imageTimeoutNanos,
      PlaceImageCache placeImageCache) {
    this.naverImageClient = naverImageClient;
    this.properties = properties;
    this.imageExecutor = imageExecutor;
    this.imageTimeoutNanos = imageTimeoutNanos;
    this.placeImageCache = placeImageCache;
  }

  public List<List<String>> imagesFor(List<TmapNearbyPlaceSearchResult.Place> places) {
    Objects.requireNonNull(places, "places");
    List<List<String>> imagesByPlace = new ArrayList<>(places.size());
    List<Future<ImageSearchResult>> futuresByPlace = new ArrayList<>(places.size());
    List<String> placeIds = new ArrayList<>(places.size());
    for (int index = 0; index < places.size(); index++) {
      imagesByPlace.add(List.of());
      futuresByPlace.add(null);
      placeIds.add(null);
    }
    if (!properties.isEnabled() || places.isEmpty()) {
      return imagesByPlace;
    }

    long deadline = System.nanoTime() + imageTimeoutNanos;
    Map<PlaceImageQuery, List<Integer>> placeIndexesByQuery = new LinkedHashMap<>();
    for (int index = 0; index < places.size(); index++) {
      TmapNearbyPlaceSearchResult.Place place = places.get(index);
      placeIds.set(index, place.placeId());
      Optional<List<String>> cached =
          placeImageCache == null ? Optional.empty() : placeImageCache.find(place.placeId());
      if (cached.isPresent()) {
        imagesByPlace.set(index, cached.get());
        continue;
      }

      PlaceImageQuery query =
          PlaceImageQuery.from(place.placeName(), place.addressName()).orElse(null);
      if (query == null || System.nanoTime() >= deadline) {
        continue;
      }
      placeIndexesByQuery.computeIfAbsent(query, ignored -> new ArrayList<>()).add(index);
    }

    for (Map.Entry<PlaceImageQuery, List<Integer>> entry : placeIndexesByQuery.entrySet()) {
      List<String> queryPlaceIds = new ArrayList<>(entry.getValue().size());
      for (int index : entry.getValue()) {
        queryPlaceIds.add(placeIds.get(index));
      }
      SearchOutcome outcome = submitSearch(entry.getKey(), queryPlaceIds, deadline);
      for (int index : entry.getValue()) {
        List<String> cached = outcome.cachedImages().get(placeIds.get(index));
        if (cached != null) {
          imagesByPlace.set(index, cached);
        } else {
          futuresByPlace.set(index, outcome.task().future());
        }
      }
    }

    for (int index = 0; index < places.size(); index++) {
      Future<ImageSearchResult> future = futuresByPlace.get(index);
      if (future == null) {
        continue;
      }
      long remaining = deadline - System.nanoTime();
      if (remaining <= 0 && !future.isDone()) {
        continue;
      }
      try {
        ImageSearchResult result =
            remaining <= 0 ? future.get() : future.get(remaining, TimeUnit.NANOSECONDS);
        if (!result.imageUrls().isEmpty()) {
          imagesByPlace.set(index, result.imageUrls());
        }
      } catch (TimeoutException | CancellationException ignored) {
      } catch (InterruptedException interrupted) {
        Thread.currentThread().interrupt();
      } catch (ExecutionException failed) {
        Throwable cause = failed.getCause();
        if (cause instanceof RuntimeException runtimeException) {
          throw runtimeException;
        }
        throw new IllegalStateException("place image task failed", cause);
      }
    }
    return imagesByPlace;
  }

  private SearchOutcome submitSearch(PlaceImageQuery query, List<String> placeIds, long deadline) {
    Map<String, List<String>> cachedImages = new HashMap<>();
    SearchTask task;
    synchronized (searchLock) {
      SearchTask inFlight = inFlightSearches.get(query);
      if (inFlight == null) {
        SearchTask created = new SearchTask(query);
        boolean needsSearch = false;
        for (String placeId : placeIds) {
          Optional<List<String>> cached =
              placeImageCache == null ? Optional.empty() : placeImageCache.find(placeId);
          if (cached.isPresent()) {
            cachedImages.put(placeId, cached.get());
          } else {
            created.addPlaceId(placeId);
            needsSearch = true;
          }
        }
        if (!needsSearch) {
          return new SearchOutcome(null, cachedImages);
        }
        created.addDeadline(deadline);
        inFlightSearches.put(query, created);
        task = created;
      } else {
        inFlight.addDeadline(deadline);
        for (String placeId : placeIds) {
          Optional<List<String>> cached =
              placeImageCache == null ? Optional.empty() : placeImageCache.find(placeId);
          if (cached.isPresent()) {
            cachedImages.put(placeId, cached.get());
          } else {
            inFlight.addPlaceId(placeId);
          }
        }
        return new SearchOutcome(inFlight, cachedImages);
      }
    }

    try {
      imageExecutor.execute(() -> executeSearch(task));
    } catch (RejectedExecutionException rejected) {
      synchronized (searchLock) {
        inFlightSearches.remove(query, task);
      }
      task.cancel();
    }
    return new SearchOutcome(task, cachedImages);
  }

  private void executeSearch(SearchTask search) {
    synchronized (searchLock) {
      if (!search.hasWaitingDeadline(System.nanoTime())) {
        inFlightSearches.remove(search.query, search);
        search.cancel();
        return;
      }
    }

    ImageSearchResult result;
    try {
      result = searchImages(search.query);
    } catch (RuntimeException failure) {
      synchronized (searchLock) {
        inFlightSearches.remove(search.query, search);
      }
      search.fail(failure);
      return;
    }

    if (result.cacheable()) {
      publishSuccess(search, result.imageUrls());
    } else {
      synchronized (searchLock) {
        inFlightSearches.remove(search.query, search);
      }
      search.complete(result);
    }
  }

  private void publishSuccess(SearchTask search, List<String> imageUrls) {
    synchronized (searchLock) {
      if (placeImageCache != null) {
        for (String placeId : search.placeIds()) {
          placeImageCache.store(placeId, imageUrls);
        }
      }
      inFlightSearches.remove(search.query, search);
    }
    search.complete(new ImageSearchResult(imageUrls, true));
  }

  private ImageSearchResult searchImages(PlaceImageQuery query) {
    long startedAt = System.nanoTime();
    List<NaverImageItem> candidates;
    try {
      candidates = naverImageClient.searchImages(query.searchKeyword());
    } catch (ApiException e) {
      if (e.getErrorCode() != ErrorCode.PLACE_IMAGE_SEARCH_UNAVAILABLE) {
        throw e;
      }
      log.info("{} 네이버 이미지 검색 불가, 소요시간ms={}", LOG_TAG, elapsedMillis(startedAt));
      return new ImageSearchResult(List.of(), false);
    }
    List<String> selected = selectImages(query, candidates);
    log.info(
        "{} 이미지 탐색 완료, 후보={}, 선택={}, 소요시간ms={}",
        LOG_TAG,
        candidates.size(),
        selected.size(),
        elapsedMillis(startedAt));
    return new ImageSearchResult(selected, true);
  }

  private static List<String> selectImages(PlaceImageQuery query, List<NaverImageItem> images) {
    List<String> selected = new ArrayList<>(MAX_IMAGES);
    Set<String> seenImageUrls = new HashSet<>();
    for (NaverImageItem image : images) {
      if (image == null) {
        continue;
      }
      if (!query.matchesTitle(image.title())) {
        continue;
      }
      if (!isHttpUrl(image.link())) {
        continue;
      }
      if (seenImageUrls.add(image.link())) {
        selected.add(image.link());
        if (selected.size() >= MAX_IMAGES) {
          break;
        }
      }
    }
    return selected;
  }

  private static boolean isHttpUrl(String value) {
    if (value == null || value.isBlank()) {
      return false;
    }
    try {
      URI uri = URI.create(value);
      String scheme = uri.getScheme();
      return ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
          && uri.isAbsolute()
          && uri.getHost() != null
          && !uri.getHost().isBlank();
    } catch (IllegalArgumentException ignored) {
      return false;
    }
  }

  private static long elapsedMillis(long startedAtNanos) {
    return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAtNanos);
  }

  private record SearchOutcome(SearchTask task, Map<String, List<String>> cachedImages) {}

  private record ImageSearchResult(List<String> imageUrls, boolean cacheable) {
    private ImageSearchResult {
      imageUrls = List.copyOf(imageUrls);
    }
  }

  private static final class SearchTask {
    private final PlaceImageQuery query;
    private final List<String> placeIds = new ArrayList<>();
    private final List<Long> deadlines = new ArrayList<>();
    private final CompletableFuture<ImageSearchResult> future = new CompletableFuture<>();

    private SearchTask(PlaceImageQuery query) {
      this.query = query;
    }

    private void addPlaceId(String placeId) {
      placeIds.add(placeId);
    }

    private void addDeadline(long deadlineNanos) {
      deadlines.add(deadlineNanos);
    }

    private boolean hasWaitingDeadline(long now) {
      for (long deadline : deadlines) {
        if (deadline > now) {
          return true;
        }
      }
      return false;
    }

    private List<String> placeIds() {
      return placeIds;
    }

    private CompletableFuture<ImageSearchResult> future() {
      return future;
    }

    private void cancel() {
      future.cancel(false);
    }

    private void fail(RuntimeException failure) {
      future.completeExceptionally(failure);
    }

    private void complete(ImageSearchResult result) {
      future.complete(result);
    }
  }
}
