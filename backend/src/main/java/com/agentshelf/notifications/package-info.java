/**
 * Notifications module: email to suppliers. A digest tells each supplier about new quote requests
 * (ADR 0014). Mail goes through the {@link com.agentshelf.notifications.EmailSender} port, so the
 * provider can be swapped. Nothing here is called from a request: it runs as a background job.
 */
@NullMarked
package com.agentshelf.notifications;

import org.jspecify.annotations.NullMarked;
