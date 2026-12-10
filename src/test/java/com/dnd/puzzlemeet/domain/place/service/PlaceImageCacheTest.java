package com.dnd.puzzlemeet.domain.place.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.github.benmanes.caffeine.cache.Ticker;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PlaceImageCacheTest {

  private static final class MutableTicker implements Ticker {
    private final AtomicLong offsetNanos = new AtomicLong();

    @Override
    public long read() {
      return System.nanoTime() + offsetNanos.get();
    }

    void advance(Duration duration) {
      offsetNanos.addAndGet(duration.toNanos());
    }
  }

  @Test
  @DisplayName("캐시 항목은 저장 시점부터 24시간 동안만 유지된다")
  void imagesExpireAfter24Hours() {
    MutableTicker ticker = new MutableTicker();
    PlaceImageCache cache = new PlaceImageCache(ticker);
    cache.store("place-1", List.of("https://images.example.com/a.jpg"));

    assertThat(cache.find("place-1")).contains(List.of("https://images.example.com/a.jpg"));

    ticker.advance(Duration.ofHours(23).plusMinutes(59));
    assertThat(cache.find("place-1")).contains(List.of("https://images.example.com/a.jpg"));

    ticker.advance(Duration.ofMinutes(1));
    assertThat(cache.find("place-1")).isEmpty();
  }

  @Test
  @DisplayName("정상 빈 결과도 캐시에 저장되어 반복 호출을 방지한다")
  void emptyResultIsCached() {
    PlaceImageCache cache = new PlaceImageCache(new MutableTicker());

    cache.store("place-1", List.of());

    assertThat(cache.find("place-1")).contains(List.of());
  }
}
