package com.dnd.puzzlemeet.domain.place.client;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public record PlaceImageQuery(String placeName, String adminAreaName) {

  private static final Pattern HTML_TAG = Pattern.compile("<[\\s\\S]*?>");
  private static final Pattern WHITESPACE =
      Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);
  private static final Pattern NUMERIC_ENTITY_HEX = Pattern.compile("^#(?:x|X)([0-9a-fA-F]+)$");
  private static final Pattern NUMERIC_ENTITY_DEC = Pattern.compile("^#([0-9]+)$");

  private static final Pattern STATION_NAME =
      Pattern.compile(
          "^([가-힣A-Za-z0-9·.]+역)"
              + "(?:\\s*(?:\\[[^\\]]*]|\\([^)]*\\)|[가-힣0-9]+선|\\d+(?:-\\d+)?번\\s*출구))*$");

  private static final String AMP = "amp";
  private static final String LT = "lt";
  private static final String GT = "gt";
  private static final String QUOTE = "quot";
  private static final String APOS = "apos";
  private static final String NBSP = "nbsp";

  public PlaceImageQuery(String placeName, String adminAreaName) {
    this.placeName = stripWhitespace(placeName);
    this.adminAreaName = adminAreaName == null ? null : stripWhitespace(adminAreaName);
  }

  public static Optional<PlaceImageQuery> from(String placeName, String addressName) {
    String name = stripWhitespace(placeName);
    if (name.isEmpty()) {
      return Optional.empty();
    }

    return Optional.of(new PlaceImageQuery(name, mostSpecificArea(addressName)));
  }

  public static Optional<PlaceImageQuery> forStation(String placeName, String addressName) {
    Matcher matcher = STATION_NAME.matcher(stripWhitespace(placeName));
    if (!matcher.matches()) {
      return Optional.empty();
    }
    String address = stripWhitespace(addressName);
    String region = address.isEmpty() ? null : address.split(" ")[0];
    return Optional.of(new PlaceImageQuery(matcher.group(1), region));
  }

  public String searchKeyword() {
    if (adminAreaName == null) {
      return placeName;
    }
    return placeName + " " + adminAreaName;
  }

  public String displayTitle(String rawTitle) {
    if (rawTitle == null) {
      return "";
    }
    String withoutTags = HTML_TAG.matcher(rawTitle).replaceAll("");
    String decoded = decodeHtmlEntities(withoutTags);
    return WHITESPACE.matcher(decoded).replaceAll(" ").strip();
  }

  public boolean matchesTitle(String rawTitle) {
    return !placeName.isEmpty()
        && displayTitle(rawTitle)
            .toLowerCase(Locale.ROOT)
            .contains(placeName.toLowerCase(Locale.ROOT));
  }

  private static String mostSpecificArea(String addressName) {
    if (addressName == null || addressName.isBlank()) {
      return null;
    }
    String[] tokens = stripWhitespace(addressName).split(" ");
    for (int index = tokens.length - 1; index >= 0; index--) {
      String token = tokens[index];
      for (String suffix : new String[] {"동", "읍", "면", "리"}) {
        if (token.length() > suffix.length() && token.endsWith(suffix)) {
          return token;
        }
      }
    }
    for (int index = tokens.length - 1; index >= 0; index--) {
      String token = tokens[index];
      for (String suffix : new String[] {"구", "군", "시"}) {
        if (token.length() > suffix.length() && token.endsWith(suffix)) {
          return token;
        }
      }
    }
    return null;
  }

  private static String decodeHtmlEntities(String value) {
    StringBuilder decoded = new StringBuilder(value.length());
    int index = 0;
    while (index < value.length()) {
      char current = value.charAt(index);
      if (current != '&') {
        decoded.append(current);
        index++;
        continue;
      }
      int semicolon = value.indexOf(';', index + 1);
      if (semicolon < 0 || semicolon - index > 32) {
        decoded.append(current);
        index++;
        continue;
      }
      String entity = value.substring(index + 1, semicolon);
      String decodedEntity = decodeEntity(entity);
      if (decodedEntity == null) {
        decoded.append(current);
        index++;
        continue;
      }
      decoded.append(decodedEntity);
      index = semicolon + 1;
    }
    return decoded.toString();
  }

  private static String decodeEntity(String entity) {
    return switch (entity) {
      case AMP -> "&";
      case LT -> "<";
      case GT -> ">";
      case QUOTE -> "\"";
      case APOS -> "'";
      case NBSP -> " ";
      default -> decodeNumericEntity(entity);
    };
  }

  private static String decodeNumericEntity(String entity) {
    Matcher hex = NUMERIC_ENTITY_HEX.matcher(entity);
    Matcher decimal = NUMERIC_ENTITY_DEC.matcher(entity);
    if (hex.matches()) {
      try {
        int codePoint = Integer.parseInt(hex.group(1), 16);
        if (Character.isValidCodePoint(codePoint)) {
          return new String(Character.toChars(codePoint));
        }
      } catch (NumberFormatException ignored) {
        return null;
      }
      return null;
    }
    if (decimal.matches()) {
      try {
        int codePoint = Integer.parseInt(decimal.group(1));
        if (Character.isValidCodePoint(codePoint)) {
          return new String(Character.toChars(codePoint));
        }
      } catch (NumberFormatException ignored) {
        return null;
      }
    }
    return null;
  }

  private static String stripWhitespace(String value) {
    return value == null ? "" : WHITESPACE.matcher(value).replaceAll(" ").strip();
  }
}
