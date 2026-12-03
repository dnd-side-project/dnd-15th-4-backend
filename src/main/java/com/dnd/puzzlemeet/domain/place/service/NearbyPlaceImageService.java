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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CancellationException;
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

  @Autowired
  public NearbyPlaceImageService(
      NaverImageClient naverImageClient,
      NaverImageProperties properties,
      @Qualifier("naverImageExecutor") ExecutorService imageExecutor) {
    this(naverImageClient, properties, imageExecutor, IMAGE_TIMEOUT_NANOS);
  }

  NearbyPlaceImageService(
      NaverImageClient naverImageClient,
      NaverImageProperties properties,
      ExecutorService imageExecutor,
      long imageTimeoutNanos) {
    this.naverImageClient = naverImageClient;
    this.properties = properties;
    this.imageExecutor = imageExecutor;
    this.imageTimeoutNanos = imageTimeoutNanos;
  }

  public List<List<String>> imagesFor(List<TmapNearbyPlaceSearchResult.Place> places) {
    Objects.requireNonNull(places, "places");
    List<List<String>> imagesByPlace = new ArrayList<>(places.size());
    List<Future<List<String>>> futuresByPlace = new ArrayList<>(places.size());
    for (int index = 0; index < places.size(); index++) {
      imagesByPlace.add(List.of());
      futuresByPlace.add(null);
    }
    if (!properties.isEnabled() || places.isEmpty()) {
      return imagesByPlace;
    }

    Map<String, Future<List<String>>> futuresByKeyword = new HashMap<>();
    long deadline = System.nanoTime() + imageTimeoutNanos;

    for (int index = 0; index < places.size(); index++) {
      TmapNearbyPlaceSearchResult.Place place = places.get(index);
      PlaceImageQuery query =
          PlaceImageQuery.from(place.placeName(), place.addressName()).orElse(null);
      if (query == null) {
        continue;
      }
      String keyword = query.searchKeyword();
      Future<List<String>> existing = futuresByKeyword.get(keyword);
      if (existing != null) {
        futuresByPlace.set(index, existing);
        continue;
      }
      if (System.nanoTime() >= deadline) {
        continue;
      }
      try {
        Future<List<String>> future = imageExecutor.submit(() -> search(query, deadline));
        futuresByKeyword.put(keyword, future);
        futuresByPlace.set(index, future);
      } catch (RejectedExecutionException ignored) {
        continue;
      }
    }

    for (int index = 0; index < futuresByPlace.size(); index++) {
      Future<List<String>> future = futuresByPlace.get(index);
      if (future == null) {
        continue;
      }
      long remaining = deadline - System.nanoTime();
      if (remaining <= 0 && !future.isDone()) {
        future.cancel(true);
        continue;
      }
      try {
        List<String> result;
        if (remaining <= 0) {
          result = future.get();
        } else {
          result = future.get(remaining, TimeUnit.NANOSECONDS);
        }
        if (result != null && !result.isEmpty()) {
          imagesByPlace.set(index, result);
        }
      } catch (TimeoutException | CancellationException ignored) {
        future.cancel(true);
      } catch (InterruptedException interrupted) {
        future.cancel(true);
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

  private List<String> search(PlaceImageQuery query, long deadline) {
    if (System.nanoTime() >= deadline) {
      return List.of();
    }
    long startedAt = System.nanoTime();
    List<NaverImageItem> candidates;
    try {
      candidates = naverImageClient.searchImages(query.searchKeyword());
    } catch (ApiException e) {
      if (e.getErrorCode() != ErrorCode.PLACE_IMAGE_SEARCH_UNAVAILABLE) {
        throw e;
      }
      log.info("{} 네이버 이미지 검색 불가, 소요시간ms={}", LOG_TAG, elapsedMillis(startedAt));
      return List.of();
    }
    List<String> selected = selectImages(query, candidates);
    log.info(
        "{} 이미지 탐색 완료, 후보={}, 선택={}, 소요시간ms={}",
        LOG_TAG,
        candidates.size(),
        selected.size(),
        elapsedMillis(startedAt));
    return selected;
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
}
