package com.dnd.puzzlemeet.domain.meeting.job;

import com.dnd.puzzlemeet.domain.meeting.service.MeetingService;
import com.dnd.puzzlemeet.global.scheduler.ScheduledJob;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MeetingTransitionJob implements ScheduledJob {

  private final MeetingService meetingService;

  @Override
  public String name() {
    return "meeting-transition";
  }

  @Override
  public String cron() {
    return "0 0 2 * * *";
  }

  @Override
  public void run() {
    meetingService.completeExpiredMeetings();
    meetingService.startTodaysMeetings();
  }
}
