// Checks what the telemetry provider would receive (one OTLP JSON message per line).
import { readFileSync } from 'node:fs';

const raw = readFileSync(process.argv[2], 'utf8');
const messages = raw.trim().split('\n').map((line) => JSON.parse(line));
const attribute = (list, key) => list?.find((a) => a.key === key)?.value.stringValue;

const spans = messages
  .flatMap((m) => m.resourceSpans ?? [])
  .flatMap((r) => r.scopeSpans)
  .flatMap((s) => s.spans);
const logs = messages
  .flatMap((m) => m.resourceLogs ?? [])
  .flatMap((r) =>
    r.scopeLogs
      .flatMap((s) => s.logRecords)
      .map((l) => ({ ...l, service: attribute(r.resource.attributes, 'service.name') ?? '' })),
  );

const problems = [];
const check = (good, problem) => good || problems.push(problem);

check(
  spans.some((s) => s.name.startsWith('agentshelf.mcp.call')),
  'no trace of an agent call',
);
check(
  spans.some((s) => s.name.startsWith('agentshelf.job')),
  'no trace of a background job',
);
for (const service of ['backend', 'postgres', 'caddy']) {
  check(
    logs.some((l) => l.service.includes(service)),
    `no logs of ${service}`,
  );
}
const traces = new Set(spans.map((s) => s.traceId));
const call = logs.find((l) => l.body?.stringValue?.includes('Agent tool call:'));
check(call && traces.has(call.traceId), 'the log line of an agent call does not lead to its trace');
check(
  logs.some((l) => l.severityText?.toUpperCase() === 'INFO'),
  'log lines have no level',
);

check(
  logs.every((l) => l.service),
  'log lines of containers outside this stack',
);

// Demo sign-ups use *@agentshelf.test, agent keys start with ash_.
check(!/@agentshelf\.test/.test(raw), 'an email address is in the telemetry');
check(!/ash_[A-Za-z0-9]{8}/.test(raw), 'an agent key is in the telemetry');
check(!/(verify-email|reset-password)#/.test(raw), 'a sign-up token is in the telemetry');

if (problems.length) {
  console.error(problems.join('\n'));
  console.error('Services with logs:', [...new Set(logs.map((l) => l.service))]);
  console.error('Span names:', [...new Set(spans.map((s) => s.name))].slice(0, 40));
  process.exit(1);
}
