package com.dnd.puzzlemeet.domain.place.job;

import com.dnd.puzzlemeet.domain.place.service.NearbyPlaceImageService;
import com.dnd.puzzlemeet.global.scheduler.ScheduledJob;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class StationImageRefreshJob implements ScheduledJob {

  private final NearbyPlaceImageService nearbyPlaceImageService;

  @Override
  public String name() {
    return "station-image-refresh";
  }

  @Override
  public String cron() {
    return "0 0 2 * * *";
  }

  @Override
  public void run() {
    nearbyPlaceImageService.refreshStationImages();
  }
}
