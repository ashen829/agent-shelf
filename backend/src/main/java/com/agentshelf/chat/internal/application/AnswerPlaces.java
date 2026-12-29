package com.agentshelf.chat.internal.application;

import com.agentshelf.chat.internal.model.ChatProperties;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The answers this instance writes at the same time. Nobody can take all the places: visitors get
 * half of them at most, and one person or network only a few. These protect the instance's own
 * threads, so they are kept in memory; what counts over all instances is in {@link
 * com.agentshelf.chat.internal.persistence.ChatLimits}.
 */
final class AnswerPlaces {

  private static final String ALL = "all";
  private static final String VISITORS = "visitors";

  /** Something that has a limited number of places. */
  private record Limit(String key, int most) {}

  private final ChatProperties settings;
  private final Map<String, Integer> taken = new HashMap<>();

  AnswerPlaces(ChatProperties settings) {
    this.settings = settings;
  }

  /** Takes a place, if everything it counts for has room. */
  synchronized boolean take(ChatService.Asker asker) {
    List<Limit> limits = limits(asker);
    if (limits.stream().anyMatch(l -> taken.getOrDefault(l.key(), 0) >= l.most())) {
      return false;
    }
    limits.forEach(l -> taken.merge(l.key(), 1, Integer::sum));
    return true;
  }

  synchronized void free(ChatService.Asker asker) {
    limits(asker).forEach(l -> taken.computeIfPresent(l.key(), (key, n) -> n == 1 ? null : n - 1));
  }

  private List<Limit> limits(ChatService.Asker asker) {
    Limit all = new Limit(ALL, settings.answersAtOnce());
    Limit person = new Limit("person " + asker.owner().key(), settings.answersPerPerson());
    String network = asker.network();
    return network == null
        ? List.of(all, person)
        : List.of(
            all,
            person,
            new Limit(VISITORS, Math.max(1, settings.answersAtOnce() / 2)),
            new Limit("network " + network, settings.answersPerNetwork()));
  }
}
