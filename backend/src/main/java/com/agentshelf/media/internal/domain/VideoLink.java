package com.agentshelf.media.internal.domain;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * A link to a video on YouTube or Vimeo (ADR 0021). Only a few exact hosts and path shapes are
 * accepted; the ID is taken out and the shown link is rebuilt from it, so nothing else in the
 * supplier's text (other hosts, user info, ports, extra parameters, scripts) ever reaches a buyer.
 * The link is never fetched.
 */
public record VideoLink(Provider provider, String videoId) {

  /** Longest link accepted, far longer than any real one. */
  public static final int MAX_LENGTH = 500;

  public enum Provider {
    YOUTUBE,
    VIMEO
  }

  private static final Pattern YOUTUBE_ID = Pattern.compile("[A-Za-z0-9_-]{11}");
  private static final Pattern VIMEO_ID = Pattern.compile("[0-9]{1,12}(/[0-9a-f]{6,20})?");
  private static final Set<String> YOUTUBE_HOSTS =
      Set.of("youtube.com", "www.youtube.com", "m.youtube.com");
  private static final Set<String> YOUTUBE_EMBED_HOSTS =
      Set.of("youtube-nocookie.com", "www.youtube-nocookie.com");
  private static final Set<String> VIMEO_HOSTS = Set.of("vimeo.com", "www.vimeo.com");
  private static final List<String> YOUTUBE_PATHS = List.of("/shorts/", "/embed/", "/live/");

  public VideoLink {
    Pattern id = provider == Provider.YOUTUBE ? YOUTUBE_ID : VIMEO_ID;
    if (!id.matcher(videoId).matches()) {
      throw new IllegalArgumentException("Not a " + provider + " video ID");
    }
  }

  /** The video this link points to, or empty if it isn't a YouTube or Vimeo video link. */
  public static Optional<VideoLink> parse(@Nullable String text) {
    if (text == null || text.isBlank() || text.length() > MAX_LENGTH) {
      return Optional.empty();
    }
    URI uri;
    try {
      uri = new URI(text.strip());
    } catch (URISyntaxException e) {
      return Optional.empty();
    }
    String scheme = uri.getScheme();
    String host = uri.getHost();
    if (scheme == null
        || !(scheme.equalsIgnoreCase("https") || scheme.equalsIgnoreCase("http"))
        || host == null
        || uri.getRawUserInfo() != null
        || uri.getPort() != -1) {
      return Optional.empty();
    }
    host = host.toLowerCase(Locale.ROOT);
    String path = uri.getRawPath() == null ? "" : uri.getRawPath();
    if (path.endsWith("/") && path.length() > 1) {
      path = path.substring(0, path.length() - 1);
    }
    String id = null;
    Provider provider = Provider.YOUTUBE;
    if (YOUTUBE_HOSTS.contains(host)) {
      if (path.equals("/watch")) {
        id = queryValue(uri.getRawQuery(), "v");
      } else {
        for (String prefix : YOUTUBE_PATHS) {
          if (path.startsWith(prefix)) {
            id = path.substring(prefix.length());
          }
        }
      }
    } else if (YOUTUBE_EMBED_HOSTS.contains(host) && path.startsWith("/embed/")) {
      id = path.substring("/embed/".length());
    } else if (host.equals("youtu.be") && path.length() > 1) {
      id = path.substring(1);
    } else if (VIMEO_HOSTS.contains(host) && path.length() > 1) {
      provider = Provider.VIMEO;
      id = path.substring(1);
    } else if (host.equals("player.vimeo.com") && path.startsWith("/video/")) {
      provider = Provider.VIMEO;
      id = path.substring("/video/".length());
      String hash = queryValue(uri.getRawQuery(), "h");
      if (hash != null) {
        id = id + "/" + hash;
      }
    }
    Pattern expected = provider == Provider.YOUTUBE ? YOUTUBE_ID : VIMEO_ID;
    if (id == null || !expected.matcher(id).matches()) {
      return Optional.empty();
    }
    return Optional.of(new VideoLink(provider, id));
  }

  /** The link shown to buyers, built only from the provider and the checked ID. */
  public String url() {
    return switch (provider) {
      case YOUTUBE -> "https://www.youtube.com/watch?v=" + videoId;
      case VIMEO -> "https://vimeo.com/" + videoId;
    };
  }

  private static @Nullable String queryValue(@Nullable String rawQuery, String name) {
    if (rawQuery == null) {
      return null;
    }
    for (String pair : rawQuery.split("&")) {
      int eq = pair.indexOf('=');
      if (eq > 0 && pair.substring(0, eq).equals(name)) {
        return pair.substring(eq + 1);
      }
    }
    return null;
  }
}
