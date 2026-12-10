package com.dnd.puzzlemeet.domain.place.client;

import java.util.List;

public record NaverImageSearchResponse(List<NaverImageItem> items) {

  public List<NaverImageItem> imageItems() {
    return items == null ? List.of() : items;
  }

  public record NaverImageItem(String title, String link) {}
}
