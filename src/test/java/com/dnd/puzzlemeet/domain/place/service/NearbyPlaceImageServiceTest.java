package com.dnd.puzzlemeet.domain.place.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.dnd.puzzlemeet.domain.place.client.NaverImageClient;
import com.dnd.puzzlemeet.domain.place.client.NaverImageSearchResponse.NaverImageItem;
import com.dnd.puzzlemeet.domain.place.client.TmapNearbyPlaceSearchResult;
import com.dnd.puzzlemeet.domain.place.client.TmapNearbyPlaceSearchResult.Place;
import com.dnd.puzzlemeet.global.config.NaverImageProperties;
import com.dnd.puzzlemeet.global.exception.ApiException;
import com.dnd.puzzlemeet.global.response.ErrorCode;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class NearbyPlaceImageServiceTest {

  private NaverImageClient naverImageClient;
  private ExecutorService executor;
  private NearbyPlaceImageService service;

  @BeforeEach
  void setUp() {
    naverImageClient = mock(NaverImageClient.class);
    executor = Executors.newFixedThreadPool(2);
    service =
        new NearbyPlaceImageService(
            naverImageClient,
            new NaverImageProperties("client-id", "client-secret", true),
            executor,
            1_000_000_000L);
  }

  @AfterEach
  void tearDown() {
    executor.shutdownNow();
  }

  @Test
  @DisplayName("동일한 검색어로 묶인 장소는 한 번만 검색하고 서로 다른 이미지 두 장을 선택한다")
  void nearbyPlacesShareOneSearchAndKeepTwoDistinctImages() {
    TmapNearbyPlaceSearchResult.Place first =
        new Place("1", "스타벅스 강남역점", "서울 강남구 역삼동 123-4", null, 37.25, 127.0, 80);
    TmapNearbyPlaceSearchResult.Place second =
        new Place("2", "스타벅스 강남역점", "서울 강남구 역삼동 123-5", null, 37.25, 127.0, 90);
    given(naverImageClient.searchImages(anyString()))
        .willReturn(
            List.of(
                image("스타벅스 강남역점", "https://search.pstatic.net/a"),
                image("스타벅스 강남역점", "https://search.pstatic.net/a"),
                image("스타벅스 강남역점 앞", "https://search.pstatic.net/b"),
                image("스타벅스 강남역점 내부", "https://search.pstatic.net/c")));

    List<List<String>> images = service.imagesFor(List.of(first, second));

    assertThat(images).hasSize(2);
    assertThat(images.get(0)).hasSize(2);
    assertThat(images.get(0))
        .containsExactly("https://search.pstatic.net/a", "https://search.pstatic.net/b");
    assertThat(images.get(1)).isEqualTo(images.get(0));
    verify(naverImageClient, times(1)).searchImages(anyString());
  }

  @Test
  @DisplayName("제목에 장소명이 포함되지 않은 사진은 빈 목록으로 남긴다")
  void unrelatedPhotoIsLeftEmpty() {
    Place place = new Place("p1", "또봉이통닭 사당역점", "서울 동작구 사당동 1031-29", null, 37.47, 126.98, 120);
    given(naverImageClient.searchImages(anyString()))
        .willReturn(List.of(image("잔치국수", "https://search.pstatic.net/c")));

    List<List<String>> images = service.imagesFor(List.of(place));

    assertThat(images).containsExactly(List.of());
    verify(naverImageClient).searchImages(anyString());
  }

  @Test
  @DisplayName("제목에 장소명만 있으면 원본 이미지 URL을 반환한다")
  void placeNameOnlyMatchReturnsImageUrls() {
    Place place = new Place("p1", "마리짱", "서울 동작구 사당동 1129", null, 37.47, 126.98, 7);
    given(naverImageClient.searchImages("마리짱 사당동"))
        .willReturn(
            List.of(image("사당역 <b>마리짱</b>에서 먹은 간식", "https://images.example.com/photo.jpg")));

    List<List<String>> images = service.imagesFor(List.of(place));

    assertThat(images).containsExactly(List.of("https://images.example.com/photo.jpg"));
    verify(naverImageClient).searchImages("마리짱 사당동");
  }

  @Test
  @DisplayName("이미지 검색이 외부 통신 불가를 알리면 재시도 없이 빈 목록으로 반환한다")
  void gatewayFailureBecomesEmptyListWithoutRetry() {
    Place place = new Place("p1", "수유리 우동집", "서울 강북구 수유동 12-3", null, 37.63, 127.01, 95);
    given(naverImageClient.searchImages(anyString()))
        .willThrow(new ApiException(ErrorCode.PLACE_IMAGE_SEARCH_UNAVAILABLE));

    List<List<String>> images = service.imagesFor(List.of(place));

    assertThat(images).containsExactly(List.of());
    verify(naverImageClient, times(1)).searchImages(anyString());
  }

  @Test
  @DisplayName("네이버 응답 오류가 세 번 연속되면 남은 검색을 멈추고 이미지 검색 불가 오류를 던진다")
  void threeConsecutiveFailuresBecomeError() {
    given(naverImageClient.searchImages(anyString()))
        .willThrow(new ApiException(ErrorCode.PLACE_IMAGE_SEARCH_UNAVAILABLE));

    assertThatThrownBy(() -> service.imagesFor(places(3)))
        .isInstanceOfSatisfying(
            ApiException.class,
            exception ->
                assertThat(exception.getErrorCode())
                    .isEqualTo(ErrorCode.PLACE_IMAGE_SEARCH_UNAVAILABLE));
  }

  @Test
  @DisplayName("중간에 성공한 검색이 있으면 연속 실패로 보지 않는다")
  void successResetsConsecutiveFailures() {
    ApiException failure = new ApiException(ErrorCode.PLACE_IMAGE_SEARCH_UNAVAILABLE);
    given(naverImageClient.searchImages(anyString())).willThrow(failure);
    willReturn(List.of(image("가게2", "https://images.example.com/2.jpg")))
        .given(naverImageClient)
        .searchImages("가게2 사당동");

    assertThat(service.imagesFor(places(5)))
        .containsExactly(
            List.of(),
            List.of(),
            List.of("https://images.example.com/2.jpg"),
            List.of(),
            List.of());
  }

  @Test
  @DisplayName("예상하지 못한 오류가 난 장소만 이미지 없이 반환한다")
  void unexpectedFailureLeavesOnlyThatPlaceEmpty() {
    given(naverImageClient.searchImages("가게0 사당동")).willThrow(new IllegalStateException());
    given(naverImageClient.searchImages("가게1 사당동"))
        .willReturn(List.of(image("가게1", "https://images.example.com/1.jpg")));

    assertThat(service.imagesFor(places(2)))
        .containsExactly(List.of(), List.of("https://images.example.com/1.jpg"));
  }

  @Test
  @DisplayName("검색 중 Error가 발생해도 같은 장소를 다시 검색할 수 있다")
  void errorDoesNotLeaveSearchInFlight() {
    given(naverImageClient.searchImages("가게0 사당동"))
        .willThrow(new AssertionError())
        .willReturn(List.of(image("가게0", "https://images.example.com/0.jpg")));

    assertThat(service.imagesFor(places(1))).containsExactly(List.of());
    assertThat(service.imagesFor(places(1)))
        .containsExactly(List.of("https://images.example.com/0.jpg"));
  }

  private static List<Place> places(int count) {
    return IntStream.range(0, count)
        .mapToObj(
            index -> new Place("p" + index, "가게" + index, "서울 동작구 사당동 1", null, 37.47, 126.98, 7))
        .toList();
  }

  private static NaverImageItem image(String title, String link) {
    return new NaverImageItem(title, link);
  }
}
