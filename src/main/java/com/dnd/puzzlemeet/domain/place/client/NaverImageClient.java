package com.dnd.puzzlemeet.domain.place.client;

import com.dnd.puzzlemeet.global.config.NaverImageProperties;
import com.dnd.puzzlemeet.global.exception.ApiException;
import com.dnd.puzzlemeet.global.response.ErrorCode;
import java.net.URI;
import java.util.List;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

@Slf4j
@Component
public class NaverImageClient {

  private static final String IMAGE_SEARCH_URI = "https://openapi.naver.com/v1/search/image";
  private static final String CLIENT_ID_HEADER = "X-Naver-Client-Id";
  private static final String CLIENT_SECRET_HEADER = "X-Naver-Client-Secret";
  private static final int START_INDEX = 1;
  private static final int DISPLAY_COUNT = 10;
  private static final long CONNECT_TIMEOUT_MILLIS = 500;
  private static final long READ_TIMEOUT_MILLIS = 1_000;

  private final RestClient restClient;
  private final String clientId;
  private final String clientSecret;

  @Autowired
  public NaverImageClient(NaverImageProperties properties) {
    this(properties, createRestClient());
  }

  NaverImageClient(NaverImageProperties properties, RestClient restClient) {
    properties.validateCredentials();
    this.restClient = restClient;
    this.clientId = properties.clientId();
    this.clientSecret = properties.clientSecret();
  }

  private static RestClient createRestClient() {
    SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
    requestFactory.setConnectTimeout((int) CONNECT_TIMEOUT_MILLIS);
    requestFactory.setReadTimeout((int) READ_TIMEOUT_MILLIS);
    return RestClient.builder().requestFactory(requestFactory).build();
  }

  public List<NaverImageSearchResponse.NaverImageItem> searchImages(String keyword) {
    long startedAt = System.nanoTime();
    try {
      NaverImageSearchResponse response =
          restClient
              .get()
              .uri(imageSearchUri(keyword))
              .header(CLIENT_ID_HEADER, clientId)
              .header(CLIENT_SECRET_HEADER, clientSecret)
              .accept(MediaType.APPLICATION_JSON)
              .retrieve()
              .body(NaverImageSearchResponse.class);
      return response == null ? List.of() : response.imageItems();
    } catch (HttpStatusCodeException e) {
      log.info(
          "[장소 이미지] 네이버 이미지 요청 실패, status={}, elapsedMs={}",
          e.getStatusCode().value(),
          elapsedMillis(startedAt));
      throw ApiException.of(ErrorCode.PLACE_IMAGE_SEARCH_UNAVAILABLE);
    } catch (HttpMessageNotReadableException e) {
      log.info("[장소 이미지] 네이버 이미지 응답 파싱 실패, elapsedMs={}", elapsedMillis(startedAt));
      throw ApiException.of(ErrorCode.PLACE_IMAGE_SEARCH_UNAVAILABLE);
    } catch (RestClientException e) {
      log.info("[장소 이미지] 네이버 이미지 통신 실패, elapsedMs={}", elapsedMillis(startedAt));
      throw ApiException.of(ErrorCode.PLACE_IMAGE_SEARCH_UNAVAILABLE);
    }
  }

  private URI imageSearchUri(String keyword) {
    return UriComponentsBuilder.fromUriString(IMAGE_SEARCH_URI)
        .queryParam("query", "{keyword}")
        .queryParam("start", START_INDEX)
        .queryParam("display", DISPLAY_COUNT)
        .queryParam("sort", "sim")
        .queryParam("filter", "all")
        .encode()
        .buildAndExpand(keyword)
        .toUri();
  }

  private static long elapsedMillis(long startedAt) {
    return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);
  }
}
