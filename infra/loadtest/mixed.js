// For information, no target: the read tools in the mix an agent uses them
// (60% search_products, 20% get_product, 10% get_price, 10% check_stock), at the same rate.
import {
  callTool,
  nextKeyIndex,
  searchArguments,
  KEYS,
  KEYS_PER_SUPPLIER,
  RATE,
  DURATION,
  WARMUP,
} from './lib.js';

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
    mixed: {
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
    // Reported per tool; only errors fail the run.
    'http_req_duration{scenario:mixed,tool:search_products}': ['p(95)>=0'],
    'http_req_duration{scenario:mixed,tool:get_product}': ['p(95)>=0'],
    'http_req_duration{scenario:mixed,tool:get_price}': ['p(95)>=0'],
    'http_req_duration{scenario:mixed,tool:check_stock}': ['p(95)>=0'],
    'http_req_failed{scenario:mixed}': ['rate<0.01'],
  },
  summaryTrendStats: ['avg', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
};

/** Product IDs of each supplier, found once with one of its keys. */
export function setup() {
  const ids = [];
  for (let s = 0; s * KEYS_PER_SUPPLIER < KEYS.length; s++) {
    const result = callTool(KEYS[s * KEYS_PER_SUPPLIER], 'search_products', {
      query: 'pipe',
      size: 50,
    }, { phase: 'setup' });
    const hits = (result && result.structuredContent && result.structuredContent.products) || [];
    ids.push(hits.map((p) => p.id));
  }
  return { ids };
}

export default function (data) {
  const index = nextKeyIndex();
  const key = KEYS[index];
  const supplier = Math.floor(index / KEYS_PER_SUPPLIER);
  const products = data.ids[supplier] || [];
  const roll = Math.random();
  if (roll < 0.6 || products.length === 0) {
    callTool(key, 'search_products', searchArguments().args);
    return;
  }
  const productId = products[Math.floor(Math.random() * products.length)];
  const quantity = 1 + Math.floor(Math.random() * 200);
  if (roll < 0.8) {
    callTool(key, 'get_product', { productId });
  } else if (roll < 0.9) {
    callTool(key, 'get_price', { productId, quantity });
  } else {
    callTool(key, 'check_stock', { productId, quantity });
  }
}
