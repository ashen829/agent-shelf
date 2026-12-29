// The public shop (M12): visitors search and open pages at 50 calls per second with p95 under 300 ms,
// over 100,000 products of 20 suppliers. Needs the marketplace and the storefront switched on.
import http from 'k6/http';
import { check } from 'k6';
import exec from 'k6/execution';
import { searchArguments, pick, CATEGORIES, BASE_URL, RATE, DURATION, WARMUP } from './lib.js';

const SHOP = `${BASE_URL}/api/v1/shop`;
const KINDS = ['words', 'browse', 'price', 'home', 'options', 'product', 'similar', 'suppliers', 'suggest', 'category', 'filters', 'details'];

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
    shop: {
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
      'http_req_duration{scenario:shop}': ['p(95)<300'],
      'http_req_failed{scenario:shop}': ['rate<0.01'],
      dropped_iterations: ['count<1'],
    },
    Object.fromEntries(
      KINDS.map((k) => [`http_req_duration{scenario:shop,kind:${k}}`, ['p(95)<300']]),
    ),
  ),
  summaryTrendStats: ['avg', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
};

function get(path, kind) {
  const response = http.get(SHOP + path, { tags: { kind, name: kind } });
  check(response, { 'answered 200': (r) => r.status === 200 });
  return response;
}

// What people have typed when the pause is long enough to ask, from two letters on.
const TYPED = ['pv', 'pi', 'st', 'co', 'pip', 'val', 'copp', 'pvc pi', 'steel p', 'brass va', 'zzqx'];

export function setup() {
  const found = http.get(`${SHOP}/products?q=pipe`);
  const items = found.status === 200 ? found.json('items') : [];
  if (items.length === 0) exec.test.abort('No products: seed the data and switch the shop on.');
  return { ids: items.map((p) => p.id) };
}

export default function (data) {
  const roll = Math.random();
  const id = data.ids[Math.floor(Math.random() * data.ids.length)];
  const words = encodeURIComponent(searchArguments().args.query || 'pipe');
  if (roll < 0.2) {
    const typed = TYPED[Math.floor(Math.random() * TYPED.length)];
    get(`/suggestions?q=${encodeURIComponent(typed)}`, 'suggest');
  } else if (roll < 0.35) get(`/products?q=${words}`, 'words');
  else if (roll < 0.45) get(`/products?page=${Math.floor(Math.random() * 10)}`, 'browse');
  else if (roll < 0.6) get(`/products?q=${words}&currency=USD&maxPrice=50&sort=PRICE_LOW`, 'price');
  else if (roll < 0.7) get('/home', 'home');
  else if (roll < 0.8) get('/options', 'options');
  else if (roll < 0.83) get(`/products/${id}`, 'product');
  else if (roll < 0.87) get(`/products/${id}/similar`, 'similar');
  else if (roll < 0.91) get(`/products?category=${pick(CATEGORIES)}`, 'category');
  else if (roll < 0.95) get(`/filters?category=${pick(CATEGORIES)}`, 'filters');
  else if (roll < 0.98) get(`/products?category=${pick(CATEGORIES)}&f=size:25mm&f=grade.min:2`, 'details');
  else get('/suppliers', 'suppliers');
}
