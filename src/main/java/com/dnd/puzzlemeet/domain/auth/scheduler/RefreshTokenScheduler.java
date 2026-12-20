package com.dnd.puzzlemeet.domain.auth.scheduler;

import com.dnd.puzzlemeet.domain.auth.service.AuthService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class RefreshTokenScheduler {

  private final AuthService authService;

  @Scheduled(cron = "0 0 3 * * *")
  public void deleteExpiredRefreshTokens() {
    int deleted = authService.deleteExpiredRefreshTokens();
    if (deleted > 0) {
      log.info("[만료 토큰 정리] 삭제 완료, deleted={}", deleted);
    }
  }
}
