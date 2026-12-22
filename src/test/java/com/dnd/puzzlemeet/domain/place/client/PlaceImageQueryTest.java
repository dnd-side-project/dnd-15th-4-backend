package com.dnd.puzzlemeet.domain.place.client;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PlaceImageQueryTest {

  @Test
  @DisplayName("제목에 장소명이 있으면 지역 단서가 없어도 사진을 선택한다")
  void placeNameMatchesWithoutAreaClue() {
    PlaceImageQuery query = PlaceImageQuery.from("동네서점", "서울 마포구 서교동 123").orElseThrow();

    assertThat(query.matchesTitle("동네서점 방문 후기")).isTrue();
    assertThat(query.matchesTitle("서교동 동네서점 방문 후기")).isTrue();
  }

  @Test
  @DisplayName("주소와 지점 단서가 없어도 장소명으로 이미지를 검색한다")
  void placeNameWithoutAreaCanBeSearched() {
    PlaceImageQuery query = PlaceImageQuery.from("동네서점", null).orElseThrow();

    assertThat(query.searchKeyword()).isEqualTo("동네서점");
    assertThat(query.matchesTitle("동네서점 방문 후기")).isTrue();
  }

  @Test
  @DisplayName("이름 중간의 강조 태그를 제거해도 원래 장소명과 지점명이 유지된다")
  void highlightingPreservesPlaceAndBranchNames() {
    PlaceImageQuery query = PlaceImageQuery.from("스타벅스 강남역점", "서울 강남구 역삼동 123").orElseThrow();
    String title = "<b>스타</b>벅스 <b>강남</b>역점 &amp; 후기";

    assertThat(query.displayTitle(title)).isEqualTo("스타벅스 강남역점 & 후기");
    assertThat(query.matchesTitle(title)).isTrue();
  }

  @Test
  @DisplayName("주소의 가장 구체적인 리는 검색어에만 반영하고 제목에는 요구하지 않는다")
  void villageTakesPrecedenceOverTownship() {
    PlaceImageQuery query = PlaceImageQuery.from("동네카페", "경기도 가평군 청평면 청평리 123").orElseThrow();

    assertThat(query.searchKeyword()).isEqualTo("동네카페 청평리");
    assertThat(query.matchesTitle("청평리 동네카페")).isTrue();
    assertThat(query.matchesTitle("청평면 동네카페")).isTrue();
    assertThat(query.matchesTitle("동네카페 후기")).isTrue();
  }

  @Test
  @DisplayName("장소명에 다른 글자가 붙어 있어도 제목에 포함되면 사진을 선택한다")
  void placeNameSubstringMatchesTitle() {
    PlaceImageQuery query = PlaceImageQuery.from("마리짱", "서울 동작구 사당동 123").orElseThrow();

    assertThat(query.matchesTitle("사당역 마리짱에서 먹은 간식")).isTrue();
    assertThat(query.matchesTitle("사당역 간식")).isFalse();
    assertThat(query.matchesTitle(null)).isFalse();
  }

  @Test
  @DisplayName("빈 장소명으로는 이미지를 검색하지 않는다")
  void blankPlaceNameIsNotSearched() {
    assertThat(PlaceImageQuery.from("  ", "서울 동작구 사당동 123")).isEmpty();
    assertThat(PlaceImageQuery.from(null, null)).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {"사당역", "사당역 6번출구", "사당역[2호선]", "사당역 2호선", "사당역 (4호선) 1번 출구"})
  @DisplayName("역과 출구는 모두 역 이름과 시도로 검색한다")
  void stationNamesShareOneQuery(String placeName) {
    assertThat(PlaceImageQuery.forStation(placeName, "서울 동작구 사당동 1"))
        .contains(new PlaceImageQuery("사당역", "서울"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"또봉이통닭 사당역점", "사당역 김밥", "스타벅스 강남역", "사당역점", ""})
  @DisplayName("역 이름이 들어간 가게는 역으로 보지 않는다")
  void shopsNearStationAreNotStations(String placeName) {
    assertThat(PlaceImageQuery.forStation(placeName, "서울 동작구 사당동 1")).isEmpty();
  }
}
