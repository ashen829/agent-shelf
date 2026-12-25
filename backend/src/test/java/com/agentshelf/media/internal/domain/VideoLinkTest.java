package com.agentshelf.media.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.media.internal.domain.VideoLink.Provider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class VideoLinkTest {

  @ParameterizedTest
  @CsvSource({
    "https://www.youtube.com/watch?v=dQw4w9WgXcQ, YOUTUBE, dQw4w9WgXcQ",
    "https://youtube.com/watch?feature=share&v=dQw4w9WgXcQ&t=42, YOUTUBE, dQw4w9WgXcQ",
    "http://m.youtube.com/watch?v=dQw4w9WgXcQ, YOUTUBE, dQw4w9WgXcQ",
    "https://youtu.be/dQw4w9WgXcQ?si=abc, YOUTUBE, dQw4w9WgXcQ",
    "https://www.youtube.com/shorts/dQw4w9WgXcQ, YOUTUBE, dQw4w9WgXcQ",
    "https://www.youtube.com/embed/dQw4w9WgXcQ/, YOUTUBE, dQw4w9WgXcQ",
    "https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ, YOUTUBE, dQw4w9WgXcQ",
    "'  https://WWW.YOUTUBE.COM/watch?v=dQw4w9WgXcQ  ', YOUTUBE, dQw4w9WgXcQ",
    "https://vimeo.com/76979871, VIMEO, 76979871",
    "https://vimeo.com/76979871/8272103f6e, VIMEO, 76979871/8272103f6e",
    "https://player.vimeo.com/video/76979871, VIMEO, 76979871",
    "https://player.vimeo.com/video/76979871?h=8272103f6e, VIMEO, 76979871/8272103f6e",
  })
  void readsTheVideoFromCommonLinkShapes(String url, Provider provider, String id) {
    assertThat(VideoLink.parse(url)).contains(new VideoLink(provider, id));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "   ",
        "dQw4w9WgXcQ",
        "javascript:alert(1)//https://www.youtube.com/watch?v=dQw4w9WgXcQ",
        "data:text/html,https://youtu.be/dQw4w9WgXcQ",
        "ftp://www.youtube.com/watch?v=dQw4w9WgXcQ",
        "https://www.youtube.com.evil.test/watch?v=dQw4w9WgXcQ",
        "https://evilyoutube.com/watch?v=dQw4w9WgXcQ",
        "https://www.youtube.com.:443/watch?v=dQw4w9WgXcQ",
        "https://www.youtube.com:8443/watch?v=dQw4w9WgXcQ",
        "https://www.youtube.com@evil.test/watch?v=dQw4w9WgXcQ",
        "https://user:pass@www.youtube.com/watch?v=dQw4w9WgXcQ",
        "https://www.yоutube.com/watch?v=dQw4w9WgXcQ", // Cyrillic о
        "https://www.youtube.com/redirect?q=https://evil.test",
        "https://www.youtube.com/watch?v=short",
        "https://www.youtube.com/watch?v=dQw4w9WgXcQ%22onerror",
        "https://www.youtube.com/watch?v=<script>alert(1)</script>",
        "https://youtu.be/",
        "https://vimeo.com/channels/staffpicks",
        "https://vimeo.com/76979871/../../evil",
        "https://player.vimeo.com/video/76979871?h=../x",
        "https://vimeo.com/1234567890123",
      })
  void refusesEverythingElse(String url) {
    assertThat(VideoLink.parse(url)).isEmpty();
  }

  @Test
  void refusesNullAndOverlongLinks() {
    assertThat(VideoLink.parse(null)).isEmpty();
    assertThat(
            VideoLink.parse(
                "https://www.youtube.com/watch?v=dQw4w9WgXcQ&x="
                    + "a".repeat(VideoLink.MAX_LENGTH)))
        .isEmpty();
  }

  @Test
  void buildsTheShownLinkOnlyFromTheId() {
    assertThat(VideoLink.parse("https://youtu.be/dQw4w9WgXcQ?t=5&list=x").orElseThrow().url())
        .isEqualTo("https://www.youtube.com/watch?v=dQw4w9WgXcQ");
    assertThat(VideoLink.parse("https://player.vimeo.com/video/1?h=abcdef").orElseThrow().url())
        .isEqualTo("https://vimeo.com/1/abcdef");
  }
}
