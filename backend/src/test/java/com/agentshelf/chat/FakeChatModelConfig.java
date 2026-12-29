package com.agentshelf.chat;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** Replaces Claude in tests, which never call the real API. */
@TestConfiguration(proxyBeanMethods = false)
public class FakeChatModelConfig {

  @Bean
  @Primary
  FakeChatModel fakeChatModel() {
    return new FakeChatModel();
  }
}
