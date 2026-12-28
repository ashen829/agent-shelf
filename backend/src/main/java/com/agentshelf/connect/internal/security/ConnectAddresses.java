package com.agentshelf.connect.internal.security;

/**
 * Our own addresses as assistants know them.
 *
 * @param issuer who signs buyers in: the app's address, without a slash at the end
 * @param resource what the tokens are for: the MCP server
 */
public record ConnectAddresses(String issuer, String resource) {

  static ConnectAddresses of(String appUrl) {
    String issuer = appUrl.replaceAll("/+$", "");
    return new ConnectAddresses(issuer, issuer + "/mcp");
  }
}
