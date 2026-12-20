package com.dnd.puzzlemeet.domain.place.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.dnd.puzzlemeet.domain.place.client.NaverImageClient;
import com.dnd.puzzlemeet.domain.place.client.NaverImageSearchResponse.NaverImageItem;
import com.dnd.puzzlemeet.domain.place.client.TmapNearbyPlaceSearchResult.Place;
import com.dnd.puzzlemeet.global.config.NaverImageProperties;
import com.dnd.puzzlemeet.global.exception.ApiException;
import com.dnd.puzzlemeet.global.response.ErrorCode;
import com.github.benmanes.caffeine.cache.Ticker;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class NearbyPlaceImageServiceCacheTest {

  private NaverImageClient naverImageClient;
  private ExecutorService executor;
  private MutableTicker ticker;
  private PlaceImageCache imageCache;
  private NearbyPlaceImageService service;

  @BeforeEach
  void setUp() {
    naverImageClient = mock(NaverImageClient.class);
    executor = Executors.newFixedThreadPool(2);
    ticker = new MutableTicker();
    imageCache = new PlaceImageCache(ticker);
    service =
        new NearbyPlaceImageService(
            naverImageClient,
            new NaverImageProperties("client-id", "client-secret", true),
            executor,
            TimeUnit.SECONDS.toNanos(5),
            imageCache);
  }

  @AfterEach
  void tearDown() {
    executor.shutdownNow();
  }

  @Test
  @DisplayName("24시간 동안 같은 장소의 이미지는 다시 검색하지 않는다")
  void cachedImagesAreReusedUntilTwentyFourHours() {
    Place place = new Place("p1", "마리짱", "서울 동작구 사당동 1129", null, 37.47, 126.98, 7);
    given(naverImageClient.searchImages("마리짱 사당동"))
        .willReturn(List.of(image("마리짱 사당동", "https://images.example.com/photo.jpg")));

    List<List<String>> first = service.imagesFor(List.of(place));
    assertThat(first).containsExactly(List.of("https://images.example.com/photo.jpg"));

    ticker.advance(Duration.ofHours(23).plusMinutes(59));
    List<List<String>> justBeforeExpiry = service.imagesFor(List.of(place));

    assertThat(justBeforeExpiry).isEqualTo(first);
    verify(naverImageClient, times(1)).searchImages("마리짱 사당동");

    ticker.advance(Duration.ofMinutes(1));
    service.imagesFor(List.of(place));

    verify(naverImageClient, times(2)).searchImages("마리짱 사당동");
  }

  @Test
  @DisplayName("검색 결과가 비어 있으면 캐시하지 않고 다음 요청에 다시 검색한다")
  void emptyResultIsNotCached() {
    Place place = new Place("p1", "조용한집", "서울 동작구 사당동 1130", null, 37.47, 126.98, 9);
    given(naverImageClient.searchImages("조용한집 사당동")).willReturn(List.of());

    assertThat(service.imagesFor(List.of(place))).containsExactly(List.of());
    assertThat(service.imagesFor(List.of(place))).containsExactly(List.of());

    verify(naverImageClient, times(2)).searchImages("조용한집 사당동");
  }

  @Test
  @DisplayName("이미지를 가져오지 못한 검색 실패는 다음 요청에 다시 시도한다")
  void failedSearchIsNotCached() {
    Place place = new Place("p1", "재시도집", "서울 동작구 사당동 1131", null, 37.47, 126.98, 11);
    given(naverImageClient.searchImages("재시도집 사당동"))
        .willThrow(new ApiException(ErrorCode.PLACE_IMAGE_SEARCH_UNAVAILABLE))
        .willReturn(List.of());

    assertThat(service.imagesFor(List.of(place))).containsExactly(List.of());
    assertThat(service.imagesFor(List.of(place))).containsExactly(List.of());

    verify(naverImageClient, times(2)).searchImages("재시도집 사당동");
  }

  @Test
  @DisplayName("동시에 요청한 같은 장소도 네이버 이미지 검색을 한 번만 수행한다")
  void concurrentRequestsForSamePlaceShareOneSearch() throws Exception {
    Place place = new Place("concurrent", "동시집", "서울 동작구 사당동 1132", null, 37.47, 126.98, 13);
    Place nextPlace = new Place("next", "옆집", "서울 동작구 사당동 1133", null, 37.47, 126.98, 15);
    String sharedUrl = "https://images.example.com/concurrent.jpg";
    String nextUrl = "https://images.example.com/next.jpg";
    List<NaverImageItem> sharedImages = List.of(image("동시집 사당동", sharedUrl));
    CountDownLatch searchStarted = new CountDownLatch(1);
    CountDownLatch nextSearchStarted = new CountDownLatch(1);
    given(naverImageClient.searchImages("동시집 사당동"))
        .willAnswer(
            invocation -> {
              searchStarted.countDown();
              assertThat(nextSearchStarted.await(5, TimeUnit.SECONDS)).isTrue();
              return sharedImages;
            })
        .willReturn(sharedImages);
    given(naverImageClient.searchImages("옆집 사당동"))
        .willAnswer(
            invocation -> {
              nextSearchStarted.countDown();
              return List.of(image("옆집 사당동", nextUrl));
            });

    ExecutorService caller = Executors.newSingleThreadExecutor();
    try {
      Future<List<List<String>>> first = caller.submit(() -> service.imagesFor(List.of(place)));
      assertThat(searchStarted.await(5, TimeUnit.SECONDS)).isTrue();

      List<List<String>> second = service.imagesFor(List.of(place, nextPlace));

      assertThat(first.get(5, TimeUnit.SECONDS)).containsExactly(List.of(sharedUrl));
      assertThat(second).containsExactly(List.of(sharedUrl), List.of(nextUrl));
      verify(naverImageClient, times(1)).searchImages("동시집 사당동");
    } finally {
      nextSearchStarted.countDown();
      caller.shutdownNow();
    }
  }

  @Test
  @DisplayName("같은 역의 출구들은 역 이름으로 한 번만 검색한 이미지를 함께 사용한다")
  void stationExitsShareStationImages() {
    given(naverImageClient.searchImages("사당역 서울"))
        .willReturn(List.of(image("사당역 전경", "https://images.example.com/station.jpg")));

    assertThat(service.imagesFor(List.of(stationExit("1", "사당역 6번출구"))))
        .containsExactly(List.of("https://images.example.com/station.jpg"));
    assertThat(service.imagesFor(List.of(stationExit("2", "사당역[2호선]"))))
        .containsExactly(List.of("https://images.example.com/station.jpg"));

    verify(naverImageClient, times(1)).searchImages("사당역 서울");
  }

  @Test
  @DisplayName("조회된 적 있는 역 이미지는 일괄 갱신 후 다시 하루 동안 사용한다")
  void refreshedStationImagesAreUsedForAnotherDay() throws Exception {
    given(naverImageClient.searchImages("사당역 서울"))
        .willReturn(List.of(image("사당역", "https://images.example.com/old.jpg")))
        .willReturn(List.of(image("사당역", "https://images.example.com/new.jpg")));
    Place station = stationExit("1", "사당역 6번출구");
    service.imagesFor(List.of(station));
    ticker.advance(Duration.ofHours(20));

    service.refreshStationImages();
    executor.shutdown();
    assertThat(executor.awaitTermination(5, TimeUnit.SECONDS)).isTrue();
    ticker.advance(Duration.ofHours(23));

    assertThat(service.imagesFor(List.of(station)))
        .containsExactly(List.of("https://images.example.com/new.jpg"));
    verify(naverImageClient, times(2)).searchImages("사당역 서울");
  }

  private static Place stationExit(String placeId, String name) {
    return new Place(placeId, name, "서울 동작구 사당동 1", null, 37.47, 126.98, 10);
  }

  private static NaverImageItem image(String title, String link) {
    return new NaverImageItem(title, link);
  }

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
}
