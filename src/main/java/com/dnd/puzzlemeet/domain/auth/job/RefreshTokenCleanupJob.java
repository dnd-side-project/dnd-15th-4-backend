package com.dnd.puzzlemeet.domain.auth.job;

import com.dnd.puzzlemeet.domain.auth.service.AuthService;
import com.dnd.puzzlemeet.global.scheduler.ScheduledJob;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class RefreshTokenCleanupJob implements ScheduledJob {

  private final AuthService authService;

  @Override
  public String name() {
    return "refresh-token-cleanup";
  }

  @Override
  public String cron() {
    return "0 0 3 * * *";
  }

  @Override
  public void run() {
    int deleted = authService.deleteExpiredRefreshTokens();
    if (deleted > 0) {
      log.info("[만료 토큰 정리] 삭제 완료, deleted={}", deleted);
    }
  }
}
