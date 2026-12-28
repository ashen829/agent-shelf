// The marketplace target (M9): buyers' assistants search every listed supplier at once, at 50 calls
// per second with p95 under 300 ms, over 100,000 products of 20 suppliers. 85% search_products, 10%
// get_product, 5% list_categories, shown apart. Needs the backend with the marketplace switched on.
import {
  callTool,
  searchArguments,
  BUYERS,
  RATE,
  DURATION,
  WARMUP,
} from './lib.js';
import exec from 'k6/execution';

const KINDS = ['words', 'fields', 'near', 'product', 'categories'];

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
    marketplace: {
      executor: 'constant-arrival-rate',
      rate: RATE,
      timeUnit: '1s',
      duration: DURATION,
      startTime: WARMUP,
      preAllocatedVUs: 50,
      maxVUs: 200,
    },
  },
  thresholds: Object.assign(
    {
      'http_req_duration{scenario:marketplace}': ['p(95)<300'],
      'http_req_failed{scenario:marketplace}': ['rate<0.01'],
      'checks{scenario:marketplace}': ['rate>0.99'],
      dropped_iterations: ['count<1'],
    },
    Object.fromEntries(
      KINDS.map((k) => [`http_req_duration{scenario:marketplace,kind:${k}}`, ['p(95)<300']]),
    ),
  ),
  summaryTrendStats: ['avg', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
};

/** Some products to open, found once. */
export function setup() {
  const result = callTool(BUYERS[0], 'search_products', { query: 'pipe', size: 50 });
  const products = (result && result.structuredContent && result.structuredContent.products) || [];
  if (products.length === 0) exec.test.abort('No products: seed the data and switch the marketplace on.');
  return { ids: products.map((p) => p.id) };
}

export default function (data) {
  const buyer = BUYERS[exec.scenario.iterationInTest % BUYERS.length];
  const roll = Math.random();
  if (roll < 0.85) {
    const { kind, args } = searchArguments();
    // A price limit across suppliers needs a currency.
    if (args.maxPrice) args.currency = 'USD';
    callTool(buyer, 'search_products', args, { kind });
  } else if (roll < 0.95) {
    const productId = data.ids[Math.floor(Math.random() * data.ids.length)];
    callTool(buyer, 'get_product', { productId }, { kind: 'product' });
  } else {
    callTool(buyer, 'list_categories', {}, { kind: 'categories' });
  }
}
