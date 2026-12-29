#!/usr/bin/env node
// Loads made-up suppliers from four industries through the public API, as a supplier would do it:
// sign up, create a category from a starter template, import a price list, add photos. Then an agent
// key of each supplier searches by a custom field and by distance, to prove it works end to end.
// Local and staging only, never production. See "Demo data" in docs/PRODUCT.md.
//
//   node infra/demo/load.mjs            (the Docker stack at http://localhost:8088)
//
// Settings: DEMO_BASE_URL, DEMO_MAILPIT_URL, DEMO_PASSWORD (else a random one), DEMO_PHOTOS (per
// supplier), and for another host than localhost DEMO_STAGING=yes and DEMO_EMAIL such as
// "you+{name}@your-company.com" (it asks for the link in each sign-up email).
import { randomBytes } from 'node:crypto';
import { createInterface } from 'node:readline/promises';
import { setTimeout as sleep } from 'node:timers/promises';
import { csv, SUPPLIERS } from './catalogs.mjs';
import { picture } from './pictures.mjs';

const BASE = new URL(process.env.DEMO_BASE_URL ?? 'http://localhost:8088');
const LOCAL = ['localhost', '127.0.0.1', '[::1]'].includes(BASE.hostname);
const MAILPIT = process.env.DEMO_MAILPIT_URL ?? 'http://localhost:8025';
const PASSWORD = process.env.DEMO_PASSWORD ?? randomBytes(12).toString('base64url');
const PHOTOS = Number(process.env.DEMO_PHOTOS ?? 8);
const RUN = randomBytes(3).toString('hex');

if (!LOCAL && process.env.DEMO_STAGING !== 'yes') {
  console.error(`${BASE.host} is not this computer. For a staging server set DEMO_STAGING=yes.`);
  console.error('Never load demo data into production.');
  process.exit(1);
}
const EMAIL = process.env.DEMO_EMAIL ?? (LOCAL ? 'demo-{name}@agentshelf.test' : '');
if (!EMAIL.includes('{name}')) {
  console.error('Set DEMO_EMAIL to an address you can read, with {name} in it.');
  process.exit(1);
}

/** A browser-like session: keeps cookies and sends the CSRF header. */
class Session {
  cookies = new Map();

  async call(method, path, body) {
    const headers = { Cookie: [...this.cookies].map(([k, v]) => `${k}=${v}`).join('; ') };
    const csrf = this.cookies.get('XSRF-TOKEN');
    if (csrf) headers['X-XSRF-TOKEN'] = csrf;
    if (body && !(body instanceof FormData)) headers['Content-Type'] = 'application/json';
    const response = await fetch(new URL(path, BASE), {
      method,
      headers,
      body: body instanceof FormData ? body : body && JSON.stringify(body),
    });
    for (const cookie of response.headers.getSetCookie()) {
      const [, name, value] = /^([^=]+)=([^;]*)/.exec(cookie);
      this.cookies.set(name, value);
    }
    const text = await response.text();
    return { status: response.status, body: text ? JSON.parse(text) : null };
  }

  /** The answer's body; stops the script on any error. */
  async ok(method, path, body) {
    const { status, body: answer } = await this.call(method, path, body);
    if (status >= 400) {
      throw new Error(`${method} ${path}: ${status} ${answer?.detail ?? ''}`);
    }
    return answer;
  }
}

/** Asks `check` until it gives a value. */
async function until(what, seconds, check) {
  for (let i = 0; i < seconds * 2; i++) {
    const value = await check();
    if (value) return value;
    await sleep(500);
  }
  throw new Error(`Waited ${seconds} seconds for ${what}.`);
}

function file(name, type, content) {
  const form = new FormData();
  form.set('file', new Blob([content], { type }), name);
  return form;
}

async function signupToken(email) {
  if (!LOCAL) {
    const terminal = createInterface({ input: process.stdin, output: process.stdout });
    const link = await terminal.question(`Paste the link from the email to ${email}: `);
    terminal.close();
    return new URL(link.trim()).hash.slice(1);
  }
  const what = `the sign-up email in Mailpit (${MAILPIT}); the backend needs AGENTSHELF_EMAIL=smtp`;
  return until(what, 20, async () => {
    const query = new URLSearchParams({ query: `to:"${email}"` });
    const found = await (await fetch(`${MAILPIT}/api/v1/search?${query}`)).json();
    if (!found.messages.length) return null;
    const mail = await (await fetch(`${MAILPIT}/api/v1/message/${found.messages[0].ID}`)).json();
    return /\/verify-email#([A-Za-z0-9_-]+)/.exec(mail.Text)?.[1];
  });
}

/** Puts categories of the price list under new ones on top. */
async function addSubcategories(session, supplier) {
  for (const [name, below] of Object.entries(supplier.subcategories ?? {})) {
    const top = await session.ok('POST', '/api/v1/categories', { name, fields: [] });
    const { items } = await session.ok('GET', '/api/v1/categories?size=100');
    for (const { id } of items.filter((c) =>
      below.some((b) => b.toLowerCase() === c.name.toLowerCase()),
    )) {
      const { name, fields, version } = await session.ok('GET', `/api/v1/categories/${id}`);
      await session.ok('PUT', `/api/v1/categories/${id}`, { name, parentId: top.id, fields, version });
    }
  }
}

async function importPriceList(session, supplier, category) {
  const upload = await session.ok(
    'POST',
    '/api/v1/imports',
    file(`${supplier.id}.csv`, 'text/csv', csv(supplier)),
  );
  const column = (name) => {
    const index = supplier.header.indexOf(name);
    return index < 0 ? null : index;
  };
  const id = upload.importJob.id;
  await session.ok('POST', `/api/v1/imports/${id}/start`, {
    mapping: {
      sku: column('SKU'),
      name: column('Name'),
      description: column('Description'),
      unit: column('Unit'),
      price: column('Price'),
      stockQty: column('Stock'),
      minOrderQty: column('Minimum order'),
      variantGroup: column('Variant group'),
      category: column('Category'),
      locationName: column('Place'),
      latitude: column('Latitude'),
      longitude: column('Longitude'),
    },
    category: category?.name ?? null,
    fields: (category?.fields ?? []).map((f) => ({ key: f.key, column: column(f.key) })),
    decimalSeparator: '.',
    completeCatalog: false,
  });
  const done = await until('the import', 60, async () => {
    const job = await session.ok('GET', `/api/v1/imports/${id}`);
    return ['QUEUED', 'RUNNING'].includes(job.status) ? null : job;
  });
  if (done.status !== 'COMPLETED' || done.rowsCreated !== supplier.rows.length) {
    throw new Error(`Import: ${done.status}, ${done.rowsCreated} added, ${done.rowsFailed} failed`);
  }
}

/** One photo for each of the first products; the file name says which SKU it belongs to. */
async function addPhotos(session, supplier) {
  const { enabled } = await session.ok('GET', '/api/v1/photo-settings');
  if (!enabled) {
    console.log('  Photos are switched off here: none added.');
    return;
  }
  for (const [i, row] of supplier.rows.slice(0, PHOTOS).entries()) {
    await session.ok(
      'POST',
      '/api/v1/photos',
      file(`${row[0]}.png`, 'image/png', picture(supplier.photo, i)),
    );
  }
}

async function agentSearch(key, args) {
  const response = await fetch(new URL('/mcp', BASE), {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Accept: 'application/json, text/event-stream',
      Authorization: `Bearer ${key}`,
    },
    body: JSON.stringify({
      jsonrpc: '2.0',
      id: 1,
      method: 'tools/call',
      params: { name: 'search_products', arguments: args },
    }),
  });
  const text = await response.text();
  const data = text.split('\n').find((line) => line.startsWith('data:'));
  const { result } = JSON.parse(data ? data.slice(5) : text);
  if (!result || result.isError) {
    throw new Error(`Agent search failed: ${response.status} ${text.slice(0, 300)}`);
  }
  return result.structuredContent;
}

/** An agent finds products by a custom field and by distance, with this supplier's key. */
async function checkSearch(session, supplier, category) {
  const { key, agent } = await session.ok('POST', '/api/v1/agent-keys', { name: 'Demo check' });
  try {
    const args = { ...supplier.search, ...(category && { category: category.name }) };
    const found = await agentSearch(key, args);
    const far = found.products.filter((p) => args.radiusKm && !(p.distanceKm <= args.radiusKm));
    if (found.products.length === 0 || far.length > 0) {
      throw new Error(`Unexpected answer to ${JSON.stringify(args)}`);
    }
    console.log(`  An agent asking for ${JSON.stringify(args)} finds ${found.totalProducts} products.`);
  } finally {
    await session.ok('POST', `/api/v1/agent-keys/${agent.id}/revoke`);
  }
}

const accounts = [];
for (const supplier of SUPPLIERS) {
  const email = EMAIL.replace('{name}', `${supplier.id}-${RUN}`);
  console.log(`${supplier.company}: ${supplier.rows.length} products`);
  const session = new Session();
  await session.call('GET', '/api/v1/auth/me'); // Not signed in yet: this only sets the CSRF cookie.
  await session.ok('POST', '/api/v1/auth/signup', {
    companyName: supplier.company,
    currency: 'LKR',
    email,
  });
  const { supplierAgreement } = await session.ok('GET', '/api/v1/site');
  await session.ok('POST', '/api/v1/auth/verify-email', {
    token: await signupToken(email),
    password: PASSWORD,
    termsVersion: supplierAgreement?.version ?? null,
  });

  let category = null;
  if (supplier.template) {
    const templates = await session.ok('GET', '/api/v1/category-templates?size=100');
    const { name, fields } = templates.items.find((t) => t.id === supplier.template);
    category = await session.ok('POST', '/api/v1/categories', { name, fields });
  }
  await importPriceList(session, supplier, category);
  await addSubcategories(session, supplier);
  await addPhotos(session, supplier);
  await checkSearch(session, supplier, category);
  accounts.push(email);
}

console.log(`\nLog in at ${new URL('/login', BASE)} with one of:`);
accounts.forEach((email) => console.log(`  ${email}`));
console.log(`Password: ${process.env.DEMO_PASSWORD ? 'the one in DEMO_PASSWORD' : PASSWORD}`);
