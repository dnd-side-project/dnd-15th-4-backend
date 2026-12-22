package com.dnd.puzzlemeet.domain.place.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.dnd.puzzlemeet.domain.place.entity.PlaceCategory;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TmapPlaceCategoryMapperTest {

  @ParameterizedTest
  @CsvSource({
    "생활편의, 술집, 바, ENTERTAINMENT",
    "음식점, 한식, '', RESTAURANT",
    "음식점, 카페, '', CAFE",
    "생활편의, 쇼핑, 편의점, SHOPPING",
    "교통편의, 교통시설, 지하철출구번호, TRANSIT",
    "교통편의, 주유소, '', ETC",
    "교통편의, 주차장, 모르는값, ETC",
    "생활편의, 숙박, 모텔, LODGING",
    "생활편의, 병원, '', ETC",
    "생활편의, 모르는값, '', ETC",
    "'', '', '', ETC"
  })
  @DisplayName("소분류, 중분류, 대분류 순으로 처음 매핑되는 업종의 카테고리를 쓴다")
  void mapsBizNames(String upper, String middle, String lower, PlaceCategory expected) {
    assertThat(TmapPlaceCategoryMapper.toCategory(poi(upper, middle, lower))).isEqualTo(expected);
  }

  @Test
  @DisplayName("매핑표에 없는 업종명만 중복 없이 모은다")
  void collectsUnmappedBizNames() {
    TmapPoiSearchResponse response =
        new TmapPoiSearchResponse(
            new TmapPoiSearchResponse.SearchPoiInfo(
                "4",
                "4",
                "1",
                new TmapPoiSearchResponse.Pois(
                    List.of(
                        poi("생활편의", "모르는값", null),
                        poi("생활편의", "모르는값", null),
                        poi("음식점", "한식", null),
                        poi(null, null, null)))));

    assertThat(TmapPlaceCategoryMapper.unmappedBizNames(response)).containsExactly("모르는값>생활편의");
  }

  private static TmapPoiSearchResponse.Poi poi(String upper, String middle, String lower) {
    return new TmapPoiSearchResponse.Poi(
        null, null, null, null, null, null, null, null, null, null, null, null, null, null, null,
        null, upper, middle, lower);
  }
}
