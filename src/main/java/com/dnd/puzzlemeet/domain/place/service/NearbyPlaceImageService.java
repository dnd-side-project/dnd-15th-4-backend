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
import java.util.Collections;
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
  static final int MAX_CONSECUTIVE_FAILURES = 3;
  private static final String STATION_CACHE_PREFIX = "station:";
  private static final String LOG_TAG = "[장소 이미지]";

  private final NaverImageClient naverImageClient;
  private final NaverImageProperties properties;
  private final ExecutorService imageExecutor;
  private final long imageTimeoutNanos;
  private final PlaceImageCache placeImageCache;
  private final Object searchLock = new Object();
  private final ConcurrentMap<PlaceImageQuery, SearchTask> inFlightSearches =
      new ConcurrentHashMap<>();
  private final Set<PlaceImageQuery> knownStations = ConcurrentHashMap.newKeySet();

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
    List<List<String>> imagesByPlace =
        new ArrayList<>(Collections.nCopies(places.size(), List.of()));
    if (!properties.isEnabled() || places.isEmpty()) {
      return imagesByPlace;
    }

    long deadline = System.nanoTime() + imageTimeoutNanos;
    List<String> cacheKeys = new ArrayList<>(places.size());
    Map<PlaceImageQuery, List<Integer>> placeIndexesByQuery = new LinkedHashMap<>();
    for (int index = 0; index < places.size(); index++) {
      TmapNearbyPlaceSearchResult.Place place = places.get(index);
      PlaceImageQuery station =
          PlaceImageQuery.forStation(place.placeName(), place.addressName()).orElse(null);
      if (station != null) {
        knownStations.add(station);
      }
      String cacheKey = station != null ? stationCacheKey(station) : place.placeId();
      cacheKeys.add(cacheKey);

      Optional<List<String>> cached = findCached(cacheKey);
      if (cached.isPresent()) {
        imagesByPlace.set(index, cached.get());
        continue;
      }

      PlaceImageQuery query =
          station != null
              ? station
              : PlaceImageQuery.from(place.placeName(), place.addressName()).orElse(null);
      if (query != null) {
        placeIndexesByQuery.computeIfAbsent(query, ignored -> new ArrayList<>()).add(index);
      }
    }

    List<PendingSearch> pendingSearches = new ArrayList<>();
    for (Map.Entry<PlaceImageQuery, List<Integer>> entry : placeIndexesByQuery.entrySet()) {
      List<String> queryCacheKeys = entry.getValue().stream().map(cacheKeys::get).toList();
      SearchOutcome outcome = submitSearch(entry.getKey(), queryCacheKeys, deadline);
      List<Integer> waitingIndexes = new ArrayList<>();
      for (int index : entry.getValue()) {
        List<String> cached = outcome.cachedImages().get(cacheKeys.get(index));
        if (cached != null) {
          imagesByPlace.set(index, cached);
        } else {
          waitingIndexes.add(index);
        }
      }
      if (!waitingIndexes.isEmpty()) {
        pendingSearches.add(new PendingSearch(outcome.task(), waitingIndexes));
      }
    }

    awaitImages(pendingSearches, deadline, imagesByPlace);
    return imagesByPlace;
  }

  public void refreshStationImages() {
    if (!properties.isEnabled() || knownStations.isEmpty()) {
      return;
    }
    try {
      imageExecutor.execute(this::searchKnownStations);
    } catch (RejectedExecutionException rejected) {
      log.info("{} 역 이미지 일괄 갱신 생략, 사유=작업 큐 포화", LOG_TAG);
    }
  }

  private void searchKnownStations() {
    int refreshed = 0;
    int consecutiveFailures = 0;
    for (PlaceImageQuery station : knownStations) {
      ImageSearchResult result = searchSafely(station);
      if (result.providerFailed()) {
        consecutiveFailures++;
        if (consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) {
          break;
        }
        continue;
      }
      consecutiveFailures = 0;
      if (!result.imageUrls().isEmpty()) {
        storeImages(stationCacheKey(station), result.imageUrls());
        refreshed++;
      }
    }
    log.info("{} 역 이미지 일괄 갱신 종료, 대상={}, 갱신={}", LOG_TAG, knownStations.size(), refreshed);
  }

  private void awaitImages(
      List<PendingSearch> pendingSearches, long deadline, List<List<String>> imagesByPlace) {
    int consecutiveFailures = 0;
    for (PendingSearch pending : pendingSearches) {
      Future<ImageSearchResult> future = pending.task().future();
      long remaining = Math.max(0, deadline - System.nanoTime());
      try {
        ImageSearchResult result = future.get(remaining, TimeUnit.NANOSECONDS);
        if (result.providerFailed()) {
          consecutiveFailures++;
          if (consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) {
            stopWaiting(pendingSearches, deadline);
            log.info("{} 네이버 연속 실패로 이미지 대기 중단, 실패={}", LOG_TAG, consecutiveFailures);
            return;
          }
          continue;
        }
        consecutiveFailures = 0;
        for (int index : pending.placeIndexes()) {
          imagesByPlace.set(index, result.imageUrls());
        }
      } catch (TimeoutException | CancellationException ignored) {
      } catch (InterruptedException interrupted) {
        stopWaiting(pendingSearches, deadline);
        Thread.currentThread().interrupt();
        return;
      } catch (ExecutionException failed) {
        throw new IllegalStateException("place image task failed", failed.getCause());
      }
    }
  }

  private void stopWaiting(List<PendingSearch> pendingSearches, long deadline) {
    synchronized (searchLock) {
      pendingSearches.forEach(pending -> pending.task().removeDeadline(deadline));
    }
  }

  private SearchOutcome submitSearch(PlaceImageQuery query, List<String> cacheKeys, long deadline) {
    Map<String, List<String>> cachedImages = new HashMap<>();
    SearchTask task;
    boolean created = false;
    synchronized (searchLock) {
      List<String> missingKeys = new ArrayList<>();
      for (String cacheKey : cacheKeys) {
        findCached(cacheKey)
            .ifPresentOrElse(
                images -> cachedImages.put(cacheKey, images), () -> missingKeys.add(cacheKey));
      }
      if (missingKeys.isEmpty()) {
        return new SearchOutcome(null, cachedImages);
      }
      task = inFlightSearches.get(query);
      if (task == null) {
        task = new SearchTask(query);
        inFlightSearches.put(query, task);
        created = true;
      }
      task.addCacheKeys(missingKeys);
      task.addDeadline(deadline);
    }

    if (created) {
      SearchTask submitted = task;
      try {
        imageExecutor.execute(() -> executeSearch(submitted));
      } catch (RejectedExecutionException rejected) {
        synchronized (searchLock) {
          inFlightSearches.remove(query, submitted);
        }
        submitted.cancel();
      }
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

    ImageSearchResult result = ImageSearchResult.EMPTY;
    try {
      result = searchSafely(search.query);
    } finally {
      synchronized (searchLock) {
        if (!result.imageUrls().isEmpty()) {
          for (String cacheKey : search.cacheKeys) {
            storeImages(cacheKey, result.imageUrls());
          }
        }
        inFlightSearches.remove(search.query, search);
      }
      search.complete(result);
    }
  }

  private ImageSearchResult searchSafely(PlaceImageQuery query) {
    try {
      return searchImages(query);
    } catch (RuntimeException failure) {
      log.error("{} 이미지 탐색 중 예상하지 못한 오류, 예외={}", LOG_TAG, failure.getClass().getName());
      return ImageSearchResult.EMPTY;
    }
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
      return ImageSearchResult.PROVIDER_FAILURE;
    }
    List<String> selected = selectImages(query, candidates);
    log.info(
        "{} 이미지 탐색 완료, 후보={}, 선택={}, 소요시간ms={}",
        LOG_TAG,
        candidates.size(),
        selected.size(),
        elapsedMillis(startedAt));
    return new ImageSearchResult(selected, false);
  }

  private Optional<List<String>> findCached(String cacheKey) {
    return placeImageCache == null ? Optional.empty() : placeImageCache.find(cacheKey);
  }

  private void storeImages(String cacheKey, List<String> imageUrls) {
    if (placeImageCache != null) {
      placeImageCache.store(cacheKey, imageUrls);
    }
  }

  private static String stationCacheKey(PlaceImageQuery station) {
    return STATION_CACHE_PREFIX + station.searchKeyword();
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

  private record PendingSearch(SearchTask task, List<Integer> placeIndexes) {}

  private record ImageSearchResult(List<String> imageUrls, boolean providerFailed) {
    private static final ImageSearchResult EMPTY = new ImageSearchResult(List.of(), false);
    private static final ImageSearchResult PROVIDER_FAILURE =
        new ImageSearchResult(List.of(), true);

    private ImageSearchResult {
      imageUrls = List.copyOf(imageUrls);
    }
  }

  private static final class SearchTask {
    private final PlaceImageQuery query;
    private final Set<String> cacheKeys = new HashSet<>();
    private final List<Long> deadlines = new ArrayList<>();
    private final CompletableFuture<ImageSearchResult> future = new CompletableFuture<>();

    private SearchTask(PlaceImageQuery query) {
      this.query = query;
    }

    private void addCacheKeys(List<String> keys) {
      cacheKeys.addAll(keys);
    }

    private void addDeadline(long deadlineNanos) {
      deadlines.add(deadlineNanos);
    }

    private void removeDeadline(long deadlineNanos) {
      deadlines.remove(Long.valueOf(deadlineNanos));
    }

    private boolean hasWaitingDeadline(long now) {
      return deadlines.stream().anyMatch(deadline -> deadline > now);
    }

    private CompletableFuture<ImageSearchResult> future() {
      return future;
    }

    private void cancel() {
      future.cancel(false);
    }

    private void complete(ImageSearchResult result) {
      future.complete(result);
    }
  }
}
