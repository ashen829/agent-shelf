package com.agentshelf.chat.internal.domain;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Takes the marks like {@code [p12]} out of the model's text while it arrives. A mark says which
 * product the text is about, so the page can show its card. Only numbers of products that were
 * found count: anything else is dropped, so the model can't make a product up. A mark can be cut
 * anywhere between two pieces of text.
 */
public final class ProductMarks {

  /** Most cards under one answer. */
  public static final int MAX_SHOWN = 6;

  private static final Pattern MARK = Pattern.compile(" ?\\[p(\\d{1,4})]");
  private static final Pattern MARK_START = Pattern.compile(" ?(\\[(p\\d{0,4})?)?$");

  private final StringBuilder waiting = new StringBuilder();
  private final Set<Integer> shown = new LinkedHashSet<>();

  /** Adds the next piece and returns the text that is ready to be read. */
  public String add(String piece, int found) {
    waiting.append(piece);
    Matcher marks = MARK.matcher(waiting);
    StringBuilder ready = new StringBuilder();
    while (marks.find()) {
      int number = Integer.parseInt(marks.group(1));
      if (number >= 1 && number <= found && shown.size() < MAX_SHOWN) {
        shown.add(number);
      }
      marks.appendReplacement(ready, "");
    }
    marks.appendTail(ready);
    Matcher start = MARK_START.matcher(ready);
    int keep = start.find() ? start.start() : ready.length();
    waiting.setLength(0);
    waiting.append(ready, keep, ready.length());
    return ready.substring(0, keep);
  }

  /** What was held back in case it was the start of a mark. */
  public String rest() {
    String rest = waiting.toString();
    waiting.setLength(0);
    return rest;
  }

  /** The numbers of the products mentioned so far, in order. */
  public List<Integer> shown() {
    return new ArrayList<>(shown);
  }
}
