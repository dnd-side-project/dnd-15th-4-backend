package com.dnd.puzzlemeet.global.config;

import com.dnd.puzzlemeet.domain.place.service.PlaceImageCache;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class NaverImageCacheConfig {

  @Bean
  public PlaceImageCache placeImageCache() {
    return new PlaceImageCache();
  }
}
