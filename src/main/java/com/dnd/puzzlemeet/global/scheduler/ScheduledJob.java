package com.dnd.puzzlemeet.global.scheduler;

public interface ScheduledJob {

  String name();

  String cron();

  void run();
}
