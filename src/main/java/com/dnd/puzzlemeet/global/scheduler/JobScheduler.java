package com.dnd.puzzlemeet.global.scheduler;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class JobScheduler implements SchedulingConfigurer {

  private final List<ScheduledJob> jobs;
  private final JobExecutor jobExecutor;

  @Override
  public void configureTasks(ScheduledTaskRegistrar taskRegistrar) {
    jobs.forEach(job -> taskRegistrar.addCronTask(() -> jobExecutor.execute(job), job.cron()));
  }
}
