package com.dnd.puzzlemeet.domain.place.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public class PlaceImageCache {

  public static final int MAX_ENTRIES = 10_000;
  private static final Duration CACHE_TTL = Duration.ofHours(24);

  private final Cache<String, List<String>> imageCache;

  public PlaceImageCache() {
    this(Ticker.systemTicker());
  }

  PlaceImageCache(Ticker ticker) {
    Objects.requireNonNull(ticker);
    this.imageCache =
        Caffeine.newBuilder()
            .ticker(ticker)
            .expireAfterWrite(CACHE_TTL)
            .maximumSize(MAX_ENTRIES)
            .build();
  }

  Optional<List<String>> find(String cacheKey) {
    List<String> cached = imageCache.getIfPresent(cacheKey);
    return cached == null ? Optional.empty() : Optional.of(List.copyOf(cached));
  }

  void store(String cacheKey, List<String> imageUrls) {
    Objects.requireNonNull(cacheKey, "cacheKey");
    imageCache.put(cacheKey, List.copyOf(imageUrls));
  }
}
