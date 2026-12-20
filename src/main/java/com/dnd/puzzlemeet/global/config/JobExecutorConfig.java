package com.dnd.puzzlemeet.global.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration(proxyBeanMethods = false)
public class JobExecutorConfig {

  private static final int POOL_SIZE = 4;
  private static final int QUEUE_CAPACITY = 20;
  private static final int AWAIT_TERMINATION_SECONDS = 10;

  @Bean(name = "jobTaskExecutor")
  public ThreadPoolTaskExecutor jobTaskExecutor() {
    ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
    executor.setCorePoolSize(POOL_SIZE);
    executor.setMaxPoolSize(POOL_SIZE);
    executor.setQueueCapacity(QUEUE_CAPACITY);
    executor.setThreadNamePrefix("job-");
    executor.setWaitForTasksToCompleteOnShutdown(true);
    executor.setAwaitTerminationSeconds(AWAIT_TERMINATION_SECONDS);
    return executor;
  }
}
