package com.dnd.puzzlemeet.domain.auth.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.dnd.puzzlemeet.TestcontainersConfiguration;
import com.dnd.puzzlemeet.domain.auth.entity.RefreshToken;
import com.dnd.puzzlemeet.domain.auth.repository.RefreshTokenRepository;
import com.dnd.puzzlemeet.domain.user.entity.User;
import com.dnd.puzzlemeet.domain.user.repository.UserRepository;
import java.time.LocalDateTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class RefreshTokenCleanupIntegrationTest {

  @Autowired private AuthService authService;
  @Autowired private RefreshTokenRepository refreshTokenRepository;
  @Autowired private UserRepository userRepository;

  @BeforeEach
  void cleanBeforeTest() {
    deleteTestData();
  }

  @AfterEach
  void cleanAfterTest() {
    deleteTestData();
  }

  @Test
  @DisplayName("만료된 refresh token만 삭제하고 유효한 refresh token은 남긴다")
  void deletesOnlyExpiredRefreshTokens() {
    User user = userRepository.save(new User(100L, "효창", "https://img.kakao.com/profile.png"));
    LocalDateTime now = LocalDateTime.now();
    refreshTokenRepository.save(new RefreshToken(user, "expired-1", now.minusDays(1)));
    refreshTokenRepository.save(new RefreshToken(user, "expired-2", now.minusMinutes(1)));
    refreshTokenRepository.save(new RefreshToken(user, "valid", now.plusDays(1)));

    int deleted = authService.deleteExpiredRefreshTokens();

    assertThat(deleted).isEqualTo(2);
    assertThat(refreshTokenRepository.findAll())
        .extracting(RefreshToken::getTokenHash)
        .containsExactly("valid");
  }

  private void deleteTestData() {
    refreshTokenRepository.deleteAll();
    userRepository.deleteAll();
  }
}
