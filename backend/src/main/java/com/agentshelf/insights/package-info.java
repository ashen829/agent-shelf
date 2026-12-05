/**
 * Insights module: what AI buying agents do. For now it only stores one row for every tool call
 * (ADR 0011); the dashboard that reads them comes in M6. It listens to events and never calls
 * another module.
 */
@NullMarked
package com.agentshelf.insights;

import org.jspecify.annotations.NullMarked;
