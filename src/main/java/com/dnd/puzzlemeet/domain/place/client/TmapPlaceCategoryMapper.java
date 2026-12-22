package com.dnd.puzzlemeet.domain.place.client;

import com.dnd.puzzlemeet.domain.place.entity.PlaceCategory;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

final class TmapPlaceCategoryMapper {

  // 대분류 '생활편의'는 술집·병원 등이 섞여 있어 일부러 넣지 않는다.
  // ETC 업종은 대분류(예: 교통편의)로 넘어가 다른 카테고리가 되지 않도록 직접 적는다.
  private static final Map<PlaceCategory, List<String>> BIZ_NAMES_BY_CATEGORY =
      Map.of(
          PlaceCategory.RESTAURANT,
          List.of(
              "음식점", "음식", "식음료", "TV맛집", "한식", "중식", "일식", "패밀리레스토랑", "전문음식점", "피자", "치킨",
              "패스트푸드"),
          PlaceCategory.CAFE,
          List.of("카페", "커피", "디저트", "제과점", "베스킨라빈스", "하겐다즈", "나뚜루", "콜드스톤"),
          PlaceCategory.ENTERTAINMENT,
          List.of("술집", "바", "놀거리", "영화관", "노래방", "PC방", "공연장", "문화시설", "스크린골프장", "레저"),
          PlaceCategory.SHOPPING,
          List.of("쇼핑", "대형마트", "마트", "편의점"),
          PlaceCategory.PARK,
          List.of("공원"),
          PlaceCategory.TRANSIT,
          List.of("교통", "교통편의", "교통시설", "지하철", "지하철출구번호", "버스", "버스정류장"),
          PlaceCategory.LODGING,
          List.of("숙박", "호텔"),
          PlaceCategory.ETC,
          List.of(
              "주유소",
              "충전소",
              "EV충전소",
              "EV/가스충전소",
              "주차장",
              "정비소",
              "병원",
              "약국",
              "내과",
              "소아과",
              "외과",
              "치과",
              "안과",
              "의원",
              "보건소",
              "한의원",
              "은행",
              "ATM",
              "관공서",
              "주요시설물",
              "화장실",
              "목욕탕",
              "미용실",
              "이발소",
              "T와이파이존"));

  private static final Map<String, PlaceCategory> CATEGORY_BY_BIZ_NAME = categoryByBizName();

  private TmapPlaceCategoryMapper() {}

  static PlaceCategory toCategory(TmapPoiSearchResponse.Poi poi) {
    return findCategory(poi).orElse(PlaceCategory.ETC);
  }

  /** 매핑표에 없어 ETC로 처리된 업종명을 중복 없이 모은다. */
  static List<String> unmappedBizNames(TmapPoiSearchResponse response) {
    if (response.searchPoiInfo().pois() == null || response.searchPoiInfo().pois().poi() == null) {
      return List.of();
    }
    return response.searchPoiInfo().pois().poi().stream()
        .filter(poi -> findCategory(poi).isEmpty())
        .map(poi -> bizNames(poi).collect(Collectors.joining(">")))
        .filter(bizNames -> !bizNames.isEmpty())
        .distinct()
        .toList();
  }

  private static Optional<PlaceCategory> findCategory(TmapPoiSearchResponse.Poi poi) {
    return bizNames(poi).map(CATEGORY_BY_BIZ_NAME::get).filter(Objects::nonNull).findFirst();
  }

  /** 구체적인 분류가 우선하도록 소분류, 중분류, 대분류 순으로 돌려준다. */
  private static Stream<String> bizNames(TmapPoiSearchResponse.Poi poi) {
    return Stream.of(poi.lowerBizName(), poi.middleBizName(), poi.upperBizName())
        .filter(Objects::nonNull)
        .map(String::strip)
        .filter(bizName -> !bizName.isEmpty());
  }

  private static Map<String, PlaceCategory> categoryByBizName() {
    Map<String, PlaceCategory> categories = new HashMap<>();
    BIZ_NAMES_BY_CATEGORY.forEach(
        (category, bizNames) -> bizNames.forEach(bizName -> categories.put(bizName, category)));
    return Map.copyOf(categories);
  }
}
