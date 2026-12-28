// The target (M6, M7): search_products at 50 calls per second with p95 under 300 ms, over 100,000
// products with custom fields. Results are also shown per kind of search.
// A warm-up at a lower rate first (JIT, connection pool, PostgreSQL cache), then the measured run.
// Fails if p95 is 300 ms or more, or if more than 1% of calls fail.
import { callTool, nextKey, searchArguments, RATE, DURATION, WARMUP } from './lib.js';

export const options = {
  scenarios: {
    warmup: {
      executor: 'constant-arrival-rate',
      rate: Math.max(1, Math.floor(RATE / 2)),
      timeUnit: '1s',
      duration: WARMUP,
      preAllocatedVUs: 20,
      maxVUs: 100,
    },
    search: {
      executor: 'constant-arrival-rate',
      rate: RATE,
      timeUnit: '1s',
      duration: DURATION,
      startTime: WARMUP,
      preAllocatedVUs: 50,
      maxVUs: 200,
    },
  },
  thresholds: {
    'http_req_duration{scenario:search}': ['p(95)<300'],
    'http_req_duration{scenario:search,kind:words}': ['p(95)<300'],
    'http_req_duration{scenario:search,kind:fields}': ['p(95)<300'],
    'http_req_duration{scenario:search,kind:near}': ['p(95)<300'],
    'http_req_failed{scenario:search}': ['rate<0.01'],
    'checks{scenario:search}': ['rate>0.99'],
  },
  summaryTrendStats: ['avg', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
};

export default function () {
  const { kind, args } = searchArguments();
  callTool(nextKey(), 'search_products', args, { kind });
}
