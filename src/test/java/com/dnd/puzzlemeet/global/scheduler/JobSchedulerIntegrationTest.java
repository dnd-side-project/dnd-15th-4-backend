package com.dnd.puzzlemeet.global.scheduler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.dnd.puzzlemeet.TestcontainersConfiguration;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class JobSchedulerIntegrationTest {

  @Autowired private List<ScheduledJob> jobs;
  @Autowired private JobScheduler jobScheduler;

  @Test
  @DisplayName("모든 작업이 정해진 주기로 공용 스케줄러에 등록된다")
  void registersAllJobs() {
    ScheduledTaskRegistrar registrar = new ScheduledTaskRegistrar();

    jobScheduler.configureTasks(registrar);

    assertThat(jobs)
        .extracting(ScheduledJob::name, ScheduledJob::cron)
        .containsExactlyInAnyOrder(
            tuple("meeting-transition", "0 0 2 * * *"),
            tuple("station-image-refresh", "0 0 2 * * *"),
            tuple("refresh-token-cleanup", "0 0 3 * * *"),
            tuple("departure-reminder", "0 * * * * *"));
    assertThat(registrar.getCronTaskList()).hasSameSizeAs(jobs);
  }
}
