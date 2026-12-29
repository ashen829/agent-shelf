package com.agentshelf.connect.internal.web;

import com.agentshelf.connect.internal.domain.Scope;
import com.agentshelf.connect.internal.security.ConnectAddresses;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Tells an assistant where to sign in for the MCP server (RFC 9728). Public by design. */
@ConditionalOnProperty(name = "agentshelf.marketplace.enabled", havingValue = "true")
@RestController
class ResourceMetadataController {

  private final ConnectAddresses addresses;

  ResourceMetadataController(ConnectAddresses addresses) {
    this.addresses = addresses;
  }

  @GetMapping(
      path = {"/.well-known/oauth-protected-resource", "/.well-known/oauth-protected-resource/mcp"},
      produces = MediaType.APPLICATION_JSON_VALUE)
  Map<String, Object> metadata() {
    return Map.of(
        "resource", addresses.resource(),
        "resource_name", "AgentShelf",
        "authorization_servers", List.of(addresses.issuer()),
        "scopes_supported", Scope.all().stream().sorted().toList(),
        "bearer_methods_supported", List.of("header"));
  }
}
