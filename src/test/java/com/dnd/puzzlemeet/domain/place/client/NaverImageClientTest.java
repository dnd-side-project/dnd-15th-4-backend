package com.dnd.puzzlemeet.domain.place.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.dnd.puzzlemeet.global.config.NaverImageProperties;
import com.dnd.puzzlemeet.global.exception.ApiException;
import com.dnd.puzzlemeet.global.response.ErrorCode;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class NaverImageClientTest {

  private MockRestServiceServer server;
  private NaverImageClient client;

  @BeforeEach
  void setUp() {
    RestClient.Builder builder = RestClient.builder();
    server = MockRestServiceServer.bindTo(builder).build();
    client =
        new NaverImageClient(
            new NaverImageProperties("test-id", "test-secret", true), builder.build());
  }

  @AfterEach
  void tearDown() {
    server.verify();
  }

  @Test
  @DisplayName("장소명의 더하기 기호를 공백으로 바꾸지 않고 네이버 이미지 검색에 전달한다")
  void searchPreservesPlusSignInPlaceName() {
    String keyword = "카페 A+B & 쉼 서교동";
    server
        .expect(
            request -> {
              assertThat(request.getURI().getPath()).isEqualTo("/v1/search/image");
              assertThat(request.getURI().getRawQuery()).contains("%2B", "%26");
              assertThat(URLDecoder.decode(request.getURI().getRawQuery(), StandardCharsets.UTF_8))
                  .isEqualTo("query=" + keyword + "&start=1&display=10&sort=sim&filter=all");
            })
        .andExpect(method(GET))
        .andExpect(header("X-Naver-Client-Id", "test-id"))
        .andExpect(header("X-Naver-Client-Secret", "test-secret"))
        .andRespond(withSuccess("{\"items\": []}", MediaType.APPLICATION_JSON));

    assertThat(client.searchImages(keyword)).isEmpty();
  }

  @Test
  @DisplayName("네이버 응답의 추가 이미지 정보는 무시하고 제목과 원본 URL을 읽는다")
  void searchReadsTitleAndOriginalUrl() {
    server
        .expect(method(GET))
        .andRespond(
            withSuccess(
                """
                {
                  "total": 1,
                  "items": [{
                    "title": "마리짱 후기",
                    "link": "https://images.example.com/photo.jpg",
                    "thumbnail": "https://images.example.com/thumbnail.jpg",
                    "sizeheight": "800",
                    "sizewidth": "1200"
                  }]
                }
                """,
                MediaType.APPLICATION_JSON));

    assertThat(client.searchImages("마리짱 사당동"))
        .singleElement()
        .satisfies(
            image -> {
              assertThat(image.title()).isEqualTo("마리짱 후기");
              assertThat(image.link()).isEqualTo("https://images.example.com/photo.jpg");
            });
  }

  @ParameterizedTest
  @ValueSource(ints = {401, 429, 500})
  @DisplayName("네이버 인증과 호출 제한 및 서버 오류를 이미지 검색 불가 오류로 변환한다")
  void providerErrorsBecomeImageSearchUnavailable(int status) {
    server.expect(method(GET)).andRespond(withStatus(HttpStatus.valueOf(status)));

    assertThatThrownBy(() -> client.searchImages("동네카페 서교동"))
        .isInstanceOfSatisfying(
            ApiException.class,
            exception ->
                assertThat(exception.getErrorCode())
                    .isEqualTo(ErrorCode.PLACE_IMAGE_SEARCH_UNAVAILABLE));
  }

  @Test
  @DisplayName("잘못된 JSON 응답을 이미지 검색 불가 오류로 변환한다")
  void malformedResponseBecomesImageSearchUnavailable() {
    server.expect(method(GET)).andRespond(withSuccess("{broken", MediaType.APPLICATION_JSON));

    assertThatThrownBy(() -> client.searchImages("동네카페 서교동"))
        .isInstanceOfSatisfying(
            ApiException.class,
            exception ->
                assertThat(exception.getErrorCode())
                    .isEqualTo(ErrorCode.PLACE_IMAGE_SEARCH_UNAVAILABLE));
  }
}
