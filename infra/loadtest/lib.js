// Shared parts of the k6 scenarios: the agent keys, one MCP tool call, and random search input
// drawn from the words seed.sql builds product names from.
import http from 'k6/http';
import { check } from 'k6';
import exec from 'k6/execution';
import { SharedArray } from 'k6/data';

export const BASE_URL = __ENV.BASE_URL || 'http://backend:8080';
export const RATE = Number(__ENV.RATE || 50);
export const DURATION = __ENV.DURATION || '5m';
export const WARMUP = __ENV.WARMUP || '1m';

// keys.txt is written by seed.sh: 100 keys, 5 per supplier, grouped by supplier.
export const KEYS = new SharedArray('keys', () =>
  open('./keys.txt')
    .split('\n')
    .map((line) => line.trim())
    .filter((line) => line.startsWith('ash_')),
);
export const KEYS_PER_SUPPLIER = 5;

// buyers.txt is written by seed.sh too: the access tokens of 100 buyers' assistants.
export const BUYERS = new SharedArray('buyers', () =>
  open('./buyers.txt')
    .split('\n')
    .map((line) => line.trim())
    .filter((line) => line.length === 43),
);

const MATERIALS = ['pvc', 'copper', 'brass', 'steel', 'galvanized', 'stainless', 'plastic', 'aluminium', 'rubber', 'nylon'];
const ITEMS = ['pipe', 'elbow', 'tee', 'coupling', 'valve', 'hose', 'clamp', 'bolt', 'screw', 'nut', 'washer', 'bracket', 'hinge', 'cable', 'tape', 'sealant', 'adapter', 'flange', 'cap', 'union'];
const SIZES = ['10mm', '15mm', '20mm', '25mm', '32mm', 'm6', 'm8', 'm10', '50m', '100m'];
export const CATEGORIES = ['Plumbing', 'Fasteners', 'Electrical', 'Hardware', 'Fittings', 'Sealants', 'Hoses', 'Valves', 'Brackets', 'Tools', 'Cables', 'Pipes', 'Adhesives', 'Safety', 'Garden'];
// Words no product has: the "searches with no results" an agent makes too.
const MISSES = ['drill', 'ladder', 'paint brush', 'solar panel', 'gloves'];

export function pick(list) {
  return list[Math.floor(Math.random() * list.length)];
}

const MATERIAL_CHOICES = ['PVC', 'Copper', 'Brass', 'Steel', 'Galvanized', 'Stainless', 'Plastic', 'Aluminium', 'Rubber', 'Nylon'];
const PLACES = [[6.9271, 79.8612], [7.2906, 80.6337], [6.0329, 80.2168], [9.6615, 80.0255]];

/**
 * Arguments of one search_products call, a mix like agents send, with the kind of search they make:
 * 60% words, 25% a category with field filters, 15% near a place. Half of the last two have no
 * words, so they match far more products (and "near" then sorts by distance).
 */
export function searchArguments() {
  const roll = Math.random();
  if (roll < 0.6) return { kind: 'words', args: wordArguments() };
  const args = Math.random() < 0.5 ? { query: pick(ITEMS) } : {};
  if (roll < 0.85) {
    args.category = pick(CATEGORIES);
    args.filters = fieldFilters();
    return { kind: 'fields', args };
  }
  const [latitude, longitude] = pick(PLACES);
  return { kind: 'near', args: { ...args, latitude, longitude, radiusKm: pick([10, 25, 50, 200]) } };
}

/** One or two filters: a choice, a number range, a yes/no or dates. */
function fieldFilters() {
  const low = Math.floor(Math.random() * 30);
  const filters = [
    { material: pick(MATERIAL_CHOICES) },
    { material: [pick(MATERIAL_CHOICES), pick(MATERIAL_CHOICES)] },
    { weight: { min: low, max: low + 10 } },
    { certified: true },
    { made_on: { min: '2025-01-01' } },
  ];
  return Math.random() < 0.5 ? pick(filters) : { grade: { min: 3 }, ...pick(filters) };
}

function wordArguments() {
  const roll = Math.random();
  let query;
  if (roll < 0.05) {
    query = pick(MISSES);
  } else if (roll < 0.4) {
    query = pick(ITEMS);
  } else if (roll < 0.8) {
    query = `${pick(MATERIALS)} ${pick(ITEMS)}`;
  } else {
    query = `${pick(MATERIALS)} ${pick(ITEMS)} ${pick(SIZES)}`;
  }
  const args = { query };
  if (Math.random() < 0.15) args.category = pick(CATEGORIES);
  if (Math.random() < 0.15) args.maxPrice = String(5 + Math.floor(Math.random() * 100));
  if (Math.random() < 0.1) args.page = 1;
  return args;
}

/**
 * The next key, round robin over every iteration of the test, so each key gets the same share of
 * the calls (50 per second over 100 keys: 30 a minute, half the default limit).
 */
export function nextKey() {
  return KEYS[nextKeyIndex()];
}

/** The index in KEYS of the key nextKey would give. */
export function nextKeyIndex() {
  return exec.scenario.iterationInTest % KEYS.length;
}

let requestId = 0;

/** One tools/call over the stateless Streamable HTTP transport. Returns the parsed result or null. */
export function callTool(key, tool, args, tags = {}) {
  requestId += 1;
  const res = http.post(
    `${BASE_URL}/mcp`,
    JSON.stringify({
      jsonrpc: '2.0',
      id: requestId,
      method: 'tools/call',
      params: { name: tool, arguments: args },
    }),
    {
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json, text/event-stream',
        Authorization: `Bearer ${key}`,
      },
      tags: { tool, ...tags },
    },
  );
  const result = parse(res);
  check(res, {
    'status is 200': (r) => r.status === 200,
    'tool answered without error': () => result !== null && result.isError !== true,
  });
  return result;
}

function parse(res) {
  if (res.status !== 200 || !res.body) return null;
  let body = res.body;
  // The transport may answer as an event stream: take the JSON of the data line.
  if (body.startsWith('event:') || body.startsWith('data:')) {
    const data = body.split('\n').find((line) => line.startsWith('data:'));
    if (!data) return null;
    body = data.slice('data:'.length).trim();
  }
  try {
    const message = JSON.parse(body);
    return message.result || null;
  } catch (e) {
    return null;
  }
}
