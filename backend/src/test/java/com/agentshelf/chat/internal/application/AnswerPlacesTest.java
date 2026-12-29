package com.agentshelf.chat.internal.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.chat.internal.application.ChatService.Asker;
import com.agentshelf.chat.internal.domain.ChatOwner;
import com.agentshelf.chat.internal.model.ChatProperties;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

/** With the defaults: 40 places, 20 of them for visitors, 3 for a person, 5 for a network. */
class AnswerPlacesTest {

  private final AnswerPlaces places =
      new AnswerPlaces(
          new Binder(new MapConfigurationPropertySource())
              .bindOrCreate("agentshelf.chat", ChatProperties.class));

  private static Asker buyer() {
    return new Asker(new ChatOwner.Buyer(UUID.randomUUID()), null);
  }

  private static Asker visitor(String network) {
    return new Asker(new ChatOwner.Visitor(UUID.randomUUID().toString()), network);
  }

  private long taken(int attempts, Askers who) {
    return IntStream.range(0, attempts).filter(i -> places.take(who.get(i))).count();
  }

  private interface Askers {
    Asker get(int i);
  }

  @Test
  void onePersonGetsOnlyAFew() {
    Asker buyer = buyer();

    assertThat(taken(10, i -> buyer)).isEqualTo(3);
    assertThat(places.take(buyer())).isTrue();

    places.free(buyer);
    assertThat(taken(10, i -> buyer)).isEqualTo(1);
  }

  @Test
  void aNetworkGetsOnlyAFewHoweverManyBrowsers() {
    assertThat(taken(10, i -> visitor("office"))).isEqualTo(5);
    assertThat(places.take(visitor("home"))).isTrue();
  }

  @Test
  void visitorsNeverTakeTheBuyersPlaces() {
    assertThat(taken(50, i -> visitor("network " + i))).isEqualTo(20);
    assertThat(taken(50, i -> buyer())).isEqualTo(20);
    assertThat(places.take(buyer())).isFalse();
  }
}
