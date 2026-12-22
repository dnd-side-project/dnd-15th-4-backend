package com.dnd.puzzlemeet.global.scheduler;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class JobExecutorTest {

  private final AtomicInteger runs = new AtomicInteger();

  @Test
  @DisplayName("같은 작업이 끝나기 전에는 중복 실행하지 않고 끝나면 다시 실행한다")
  void skipsOverlappingRun() {
    Queue<Runnable> submitted = new ArrayDeque<>();
    JobExecutor jobExecutor = new JobExecutor(submitted::add);
    ScheduledJob job = job(runs::incrementAndGet);

    jobExecutor.execute(job);
    jobExecutor.execute(job);
    assertThat(submitted).hasSize(1);

    submitted.remove().run();
    jobExecutor.execute(job);
    submitted.remove().run();
    assertThat(runs).hasValue(2);
  }

  @Test
  @DisplayName("작업이 실패해도 예외를 전파하지 않고 다음 주기에 다시 실행한다")
  void runsAgainAfterFailure() {
    JobExecutor jobExecutor = new JobExecutor(Runnable::run);
    ScheduledJob job =
        job(
            () -> {
              runs.incrementAndGet();
              throw new IllegalStateException("실패");
            });

    jobExecutor.execute(job);
    jobExecutor.execute(job);

    assertThat(runs).hasValue(2);
  }

  @Test
  @DisplayName("실행이 거절된 작업은 다음 주기에 다시 실행할 수 있다")
  void runsAgainAfterRejection() {
    AtomicInteger attempts = new AtomicInteger();
    JobExecutor jobExecutor =
        new JobExecutor(
            task -> {
              if (attempts.incrementAndGet() == 1) {
                throw new RejectedExecutionException();
              }
              task.run();
            });
    ScheduledJob job = job(runs::incrementAndGet);

    jobExecutor.execute(job);
    jobExecutor.execute(job);

    assertThat(runs).hasValue(1);
  }

  private static ScheduledJob job(Runnable action) {
    return new ScheduledJob() {
      @Override
      public String name() {
        return "test-job";
      }

      @Override
      public String cron() {
        return "0 0 0 * * *";
      }

      @Override
      public void run() {
        action.run();
      }
    };
  }
}
