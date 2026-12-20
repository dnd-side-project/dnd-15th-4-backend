package com.dnd.puzzlemeet.domain.place.scheduler;

import com.dnd.puzzlemeet.domain.place.service.NearbyPlaceImageService;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PlaceImageScheduler {

  private final NearbyPlaceImageService nearbyPlaceImageService;

  @Scheduled(cron = "0 0 2 * * *")
  public void refreshStationImages() {
    nearbyPlaceImageService.refreshStationImages();
  }
}
