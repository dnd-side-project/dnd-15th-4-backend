package com.dnd.puzzlemeet.domain.place.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.dnd.puzzlemeet.domain.place.client.NaverImageClient;
import com.dnd.puzzlemeet.global.config.NaverImageCacheConfig;
import com.dnd.puzzlemeet.global.config.NaverImageExecutorConfig;
import com.dnd.puzzlemeet.global.config.NaverImageProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class NearbyPlaceImageContextTest {

  private final ApplicationContextRunner contextRunner =
      new ApplicationContextRunner()
          .withUserConfiguration(
              NaverImageExecutorConfig.class,
              NaverImageCacheConfig.class,
              NaverImageClient.class,
              NearbyPlaceImageService.class);

  @Test
  @DisplayName("이미지 검색이 기본값으로 꺼져 있으면 자격 증명 없이 관련 빈이 생성된다")
  void disabledImageSearchStartsWithoutCredentials() {
    contextRunner.run(
        context -> {
          assertThat(context).hasNotFailed();
          assertThat(context).hasBean("naverImageExecutor");
          assertThat(context).hasSingleBean(NaverImageClient.class);
          assertThat(context).hasSingleBean(NearbyPlaceImageService.class);
          assertThat(context.getBean(NaverImageProperties.class).isEnabled()).isFalse();
        });
  }

  @Test
  @DisplayName("이미지 검색이 켜져 있고 자격 증명이 있으면 관련 빈이 생성된다")
  void enabledImageSearchStartsWithCredentials() {
    contextRunner
        .withPropertyValues(
            "naver.image.enabled=true",
            "naver.image.client-id=test-client-id",
            "naver.image.client-secret=test-client-secret")
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              assertThat(context).hasBean("naverImageExecutor");
              assertThat(context).hasSingleBean(NaverImageClient.class);
              assertThat(context).hasSingleBean(NearbyPlaceImageService.class);
              assertThat(context.getBean(NaverImageProperties.class).isEnabled()).isTrue();
            });
  }
}
