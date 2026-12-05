package com.agentshelf.agentgateway.internal.web;

import com.agentshelf.agentgateway.internal.domain.BuyerAgent;
import java.util.List;
import org.springframework.data.domain.Page;

/** A page of agent keys, newest first. */
record AgentKeyPage(
    List<AgentKeyResponse> items, int page, int size, long totalItems, int totalPages) {

  static AgentKeyPage from(Page<BuyerAgent> page) {
    return new AgentKeyPage(
        page.getContent().stream().map(AgentKeyResponse::from).toList(),
        page.getNumber(),
        page.getSize(),
        page.getTotalElements(),
        page.getTotalPages());
  }
}
