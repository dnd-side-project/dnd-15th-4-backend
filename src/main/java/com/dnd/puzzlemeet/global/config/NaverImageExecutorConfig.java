package com.dnd.puzzlemeet.global.config;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(NaverImageProperties.class)
public class NaverImageExecutorConfig {

  public static final int CONCURRENCY = 4;
  public static final int QUEUE_CAPACITY = 20;
  private static final AtomicLong THREAD_SEQUENCE = new AtomicLong();

  @Bean(name = "naverImageExecutor")
  public ThreadPoolExecutor naverImageExecutor() {
    ThreadFactory threadFactory =
        runnable -> {
          Thread thread = new Thread(runnable, "naver-image-" + THREAD_SEQUENCE.incrementAndGet());
          thread.setDaemon(true);
          return thread;
        };
    ThreadPoolExecutor executor =
        new ThreadPoolExecutor(
            CONCURRENCY,
            CONCURRENCY,
            60L,
            TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(QUEUE_CAPACITY),
            threadFactory,
            new ThreadPoolExecutor.AbortPolicy());
    executor.allowCoreThreadTimeOut(true);
    return executor;
  }
}
