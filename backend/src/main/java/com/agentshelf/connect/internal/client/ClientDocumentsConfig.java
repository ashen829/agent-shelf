package com.agentshelf.connect.internal.client;

import com.agentshelf.connect.internal.application.ClientDocuments;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
class ClientDocumentsConfig {

  @Bean
  @Profile("!e2e")
  ClientDocuments clientDocuments(JsonMapper json) {
    return new HttpClientDocuments(json);
  }

  @Bean
  @Profile("e2e")
  ClientDocuments e2eClientDocuments() {
    return new E2eClientDocuments();
  }
}
