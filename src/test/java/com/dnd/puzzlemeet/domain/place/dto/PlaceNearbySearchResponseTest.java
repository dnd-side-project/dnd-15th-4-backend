package com.dnd.puzzlemeet.domain.place.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.dnd.puzzlemeet.domain.place.client.TmapNearbyPlaceSearchResult;
import com.dnd.puzzlemeet.domain.place.client.TmapNearbyPlaceSearchResult.Place;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class PlaceNearbySearchResponseTest {

  @Test
  @DisplayName("주변 장소의 이미지는 URL 문자열 배열이며 사진이 없으면 빈 배열로 응답한다")
  void imagesSerializeAsUrlArrays() {
    TmapNearbyPlaceSearchResult result =
        new TmapNearbyPlaceSearchResult(
            2,
            2,
            List.of(
                new Place("1", "마리짱", "서울 동작구 사당동 1129", null, 37.47, 126.98, 7),
                new Place("2", "동네카페", "서울 동작구 사당동 1129", null, 37.47, 126.98, 10)));
    PlaceNearbySearchResponse response =
        PlaceNearbySearchResponse.of(
            result,
            0,
            20,
            List.of(
                List.of("https://images.example.com/1.jpg", "https://images.example.com/2.jpg"),
                List.of()));
    JsonMapper mapper = JsonMapper.builder().build();

    JsonNode json = mapper.readTree(mapper.writeValueAsString(response));

    assertThat(json.at("/places/0/images"))
        .isEqualTo(
            mapper.readTree(
                """
                ["https://images.example.com/1.jpg", "https://images.example.com/2.jpg"]
                """));
    assertThat(json.at("/places/1/images")).isEqualTo(mapper.readTree("[]"));
  }
}
