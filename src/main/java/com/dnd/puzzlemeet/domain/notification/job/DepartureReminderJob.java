package com.dnd.puzzlemeet.domain.notification.job;

import com.dnd.puzzlemeet.domain.notification.service.DepartureReminderService;
import com.dnd.puzzlemeet.global.scheduler.ScheduledJob;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class DepartureReminderJob implements ScheduledJob {

  private final DepartureReminderService departureReminderService;

  @Override
  public String name() {
    return "departure-reminder";
  }

  @Override
  public String cron() {
    return "0 * * * * *";
  }

  @Override
  public void run() {
    int claimed = departureReminderService.claimDepartureReminders();
    if (claimed > 0) {
      log.info("[출발 리마인더] 발송 시도 선점 완료, targets={}", claimed);
    }
  }
}
