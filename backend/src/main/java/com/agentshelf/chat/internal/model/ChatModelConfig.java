package com.agentshelf.chat.internal.model;

import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/** Creates the Claude adapter only when the chat is switched on. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ChatProperties.class)
class ChatModelConfig {

  @Bean
  @Profile("!e2e")
  @ConditionalOnProperty(name = "agentshelf.chat.enabled", havingValue = "true")
  ChatModel claudeChatModel(ChatProperties properties) {
    String key = properties.claudeKey();
    if (key == null || key.isBlank()) {
      throw new IllegalStateException("The chat is enabled but AGENTSHELF_CLAUDE_KEY is not set.");
    }
    // AnswerWriter tries again itself: it knows how much time is left and counts what it may cost.
    AnthropicOkHttpClient.Builder client =
        AnthropicOkHttpClient.builder().apiKey(key).maxRetries(0);
    String baseUrl = properties.baseUrl();
    if (baseUrl != null && !baseUrl.isBlank()) {
      client.baseUrl(baseUrl);
    }
    return new ClaudeChatModel(client.build(), properties.model());
  }
}
