package com.dnd.puzzlemeet.global.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "naver.image")
public record NaverImageProperties(String clientId, String clientSecret, Boolean enabled) {

  public boolean isEnabled() {
    return Boolean.TRUE.equals(enabled);
  }

  public void validateCredentials() {
    if (isEnabled() && (isBlank(clientId) || isBlank(clientSecret))) {
      throw new IllegalStateException(
          "naver.image.enabled=true인데 클라이언트 자격 증명이 없습니다."
              + " NAVER_CLIENT_ID와 NAVER_CLIENT_SECRET을 설정해 주세요.");
    }
  }

  private static boolean isBlank(String value) {
    return value == null || value.isBlank();
  }
}
