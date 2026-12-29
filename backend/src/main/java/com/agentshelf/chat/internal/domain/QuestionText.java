package com.agentshelf.chat.internal.domain;

import com.agentshelf.shared.DomainException;
import java.util.regex.Pattern;

/** What somebody typed: tidied, and never longer than {@link #MAX}. */
public record QuestionText(String value) {

  public static final int MAX = 1_000;
  private static final int MAX_TITLE = 60;

  private static final Pattern CONTROL = Pattern.compile("[\\p{Cntrl}&&[^\\n]]");

  public QuestionText {
    value = CONTROL.matcher(value.replace("\r\n", "\n")).replaceAll(" ").strip();
    if (value.isEmpty()) {
      throw new DomainException("Write what you are looking for.", "text");
    }
    if (value.length() > MAX) {
      throw new DomainException("A question can have at most " + MAX + " characters.", "text");
    }
  }

  /** A name for a conversation that starts with this question: its first words. */
  public String title() {
    String line = value.replaceAll("\\s+", " ");
    if (line.length() <= MAX_TITLE) {
      return line;
    }
    int end = line.lastIndexOf(' ', MAX_TITLE);
    end = end < MAX_TITLE / 2 ? MAX_TITLE : end;
    if (Character.isHighSurrogate(line.charAt(end - 1))) {
      end--;
    }
    return line.substring(0, end) + "…";
  }
}
