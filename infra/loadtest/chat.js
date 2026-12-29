// The chat (M11, ADR 0034): while 18 visitors get answers all the time, buyers' assistants go on
// searching at 50 calls per second with p95 under 300 ms. Then 60 visitors ask at once: more than one
// instance answers, so the rest must be told to wait at once, without an error.
// Needs the add-on chat.yml, whose made-up AI takes 2 seconds per call and costs nothing.
import http from 'k6/http';
import { check } from 'k6';
import { Trend } from 'k6/metrics';
import exec from 'k6/execution';
import { BASE_URL, BUYERS, RATE, callTool, searchArguments } from './lib.js';

const DURATION = __ENV.CHAT_DURATION || '40s';
const refusals = new Trend('refusals', true);
const API = `${BASE_URL}/api/v1/visitor/chats`;

export const options = {
  scenarios: {
    chat: { executor: 'constant-vus', vus: 18, duration: DURATION, exec: 'chat' },
    search: {
      executor: 'constant-arrival-rate',
      rate: RATE,
      timeUnit: '1s',
      startTime: '5s',
      duration: '35s',
      preAllocatedVUs: 50,
      maxVUs: 200,
      exec: 'search',
    },
    crowd: {
      executor: 'per-vu-iterations',
      vus: 60,
      iterations: 1,
      startTime: '55s',
      maxDuration: '30s',
      exec: 'crowd',
    },
  },
  thresholds: {
    'http_req_duration{scenario:search}': ['p(95)<300'],
    'http_req_waiting{scenario:chat,step:ask}': ['p(95)<300'],
    'http_req_duration{scenario:chat,step:ask}': ['p(95)<6000'],
    refusals: ['p(95)<500'],
    checks: ['rate>0.99'],
  },
  summaryTrendStats: ['avg', 'med', 'p(95)', 'p(99)', 'max'],
};

http.setResponseCallback(http.expectedStatuses(200, 429));

/** One question of a new visitor: every iteration starts without cookies. */
function ask() {
  http.cookieJar().clear(BASE_URL);
  const opened = http.get(`${API}/allowance`, { tags: { step: 'open' } });
  const token = opened.cookies['XSRF-TOKEN'] && opened.cookies['XSRF-TOKEN'][0].value;
  return http.post(`${API}/questions`, JSON.stringify({ text: 'Please find pipe' }), {
    headers: { 'Content-Type': 'application/json', 'X-XSRF-TOKEN': token },
    tags: { step: 'ask' },
  });
}

export function chat() {
  const res = ask();
  check(res, { 'the answer is complete': (r) => r.status === 200 && r.body.includes('"ANSWERED"') });
}

export function crowd() {
  const res = ask();
  if (res.status === 429) refusals.add(res.timings.duration);
  check(res, {
    'answered, or told to wait': (r) =>
      (r.status === 200 && r.body.includes('"ANSWERED"')) ||
      (r.status === 429 && r.headers['Retry-After'] !== undefined),
  });
}

export function search() {
  const { args } = searchArguments();
  if (args.maxPrice) args.currency = 'USD';
  callTool(BUYERS[exec.scenario.iterationInTest % BUYERS.length], 'search_products', args);
}
