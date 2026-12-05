package com.agentshelf.agentgateway;

import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/** Without AGENTSHELF_MCP_ENABLED the MCP server is not there, even for a valid key. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "agentshelf.agentgateway.enabled=false")
@Import(TestcontainersConfiguration.class)
class McpDisabledIT {

  @LocalServerPort private int port;

  @Test
  void aValidKeyOpensNothingWhileTheServerIsOff() {
    var supplier = signedInSupplier(port, "LKR");
    String key =
        json(supplier.post("/api/v1/agent-keys", "{\"name\": \"Bot\"}")).path("key").asString();

    // The dashboard's rules apply to /mcp then: turned away (no session, no CSRF token), and no
    // MCP answer.
    var withKey = McpTestSupport.rawInitialize(port, "Bearer " + key, null, null);
    var withoutKey = McpTestSupport.rawInitialize(port, null, null, null);

    assertThat(withKey.statusCode()).isIn(401, 403);
    assertThat(withoutKey.statusCode()).isIn(401, 403);
    assertThat(withKey.body()).doesNotContain("serverInfo").doesNotContain("protocolVersion");
  }
}
