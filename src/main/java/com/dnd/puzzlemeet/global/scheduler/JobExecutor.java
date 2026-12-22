package com.dnd.puzzlemeet.global.scheduler;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class JobExecutor {

  private final Executor taskExecutor;
  private final Set<String> runningJobs = ConcurrentHashMap.newKeySet();

  public JobExecutor(@Qualifier("jobTaskExecutor") Executor taskExecutor) {
    this.taskExecutor = taskExecutor;
  }

  public void execute(ScheduledJob job) {
    if (!runningJobs.add(job.name())) {
      log.info("[스케줄 작업] 이전 실행이 끝나지 않아 건너뜀, job={}", job.name());
      return;
    }
    try {
      taskExecutor.execute(() -> run(job));
    } catch (RejectedExecutionException rejected) {
      runningJobs.remove(job.name());
      log.info("[스케줄 작업] 실행 거절, job={}", job.name());
    }
  }

  private void run(ScheduledJob job) {
    try {
      job.run();
    } catch (RuntimeException e) {
      log.error("[스케줄 작업 실패] job={}, message={}", job.name(), e.getMessage(), e);
    } finally {
      runningJobs.remove(job.name());
    }
  }
}
