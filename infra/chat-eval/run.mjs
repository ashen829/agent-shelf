// Signs up a made-up buyer, asks the chat every question of questions.mjs and says which answers are right.
// Started by run.sh. Settings: EVAL_BASE_URL, EVAL_MAILPIT_URL, EVAL_ONLY (numbers, such as 3,7).
import { mkdir, writeFile } from 'node:fs/promises';
import { randomBytes } from 'node:crypto';
import { setTimeout as sleep } from 'node:timers/promises';
import { QUESTIONS } from './questions.mjs';

const BASE = new URL(process.env.EVAL_BASE_URL ?? 'http://localhost:8088');
const MAILPIT = process.env.EVAL_MAILPIT_URL ?? 'http://localhost:8025';
const ONLY = process.env.EVAL_ONLY?.split(',').map(Number);
if (!['localhost', '127.0.0.1', '[::1]'].includes(BASE.hostname)) {
  console.error(`${BASE.host} is not this computer.`);
  process.exit(1);
}

const cookies = new Map();
async function call(method, path, body) {
  const headers = { Cookie: [...cookies].map(([k, v]) => `${k}=${v}`).join('; ') };
  if (cookies.has('XSRF-TOKEN')) headers['X-XSRF-TOKEN'] = cookies.get('XSRF-TOKEN');
  if (body) headers['Content-Type'] = 'application/json';
  const response = await fetch(new URL(path, BASE), { method, headers, body: body && JSON.stringify(body) });
  for (const cookie of response.headers.getSetCookie()) {
    const [, name, value] = /^([^=]+)=([^;]*)/.exec(cookie);
    cookies.set(name, value);
  }
  return { status: response.status, text: await response.text() };
}
async function ok(method, path, body) {
  const { status, text } = await call(method, path, body);
  if (status >= 400) throw new Error(`${method} ${path}: ${status} ${text.slice(0, 300)}`);
  return text;
}

async function signUp() {
  const email = `eval-${randomBytes(4).toString('hex')}@agentshelf.test`;
  await call('GET', '/api/v1/auth/me'); // Not signed in yet: this only sets the CSRF cookie.
  await ok('POST', '/api/v1/buyer/auth/signup', {
    companyName: 'Evaluation Ltd',
    contactName: 'Eva Luation',
    country: 'LK',
    email,
  });
  const { buyerTerms } = JSON.parse(await ok('GET', '/api/v1/site'));
  for (let i = 0; i < 40; i++) {
    const query = new URLSearchParams({ query: `to:"${email}"` });
    const found = await (await fetch(`${MAILPIT}/api/v1/search?${query}`)).json();
    if (found.messages.length) {
      const mail = await (await fetch(`${MAILPIT}/api/v1/message/${found.messages[0].ID}`)).json();
      const token = /\/verify-email#([A-Za-z0-9_-]+)/.exec(mail.Text)[1];
      await ok('POST', '/api/v1/buyer/auth/verify-email', {
        token,
        password: randomBytes(12).toString('base64url'),
        termsVersion: buyerTerms?.version ?? null,
      });
      return;
    }
    await sleep(500);
  }
  throw new Error('No sign-up email in Mailpit.');
}

async function ask(text, chatId = null) {
  const events = (await ok('POST', '/api/v1/chats/questions', { text, chatId }))
    .split('\n')
    .filter((line) => line.startsWith('data:'))
    .map((line) => JSON.parse(line.slice(5)));
  return {
    chatId: events.find((e) => e.type === 'STARTED').chatId,
    turn: events.findLast((e) => e.type === 'DONE').turn,
  };
}

/** A sentence with a hole, where the AI wrote only a product's mark and not its name. */
const HOLE = /,\s*,|\s[,.;]|\b(?:is|are|of|from|and|or|with|include|includes|at|son|und|y)\s*[,.;:]|(?:^|[.!?]\s)is\s/m;

/** What is wrong with an answer; nothing: it is right. */
async function faults(q, turn) {
  const wrong = [];
  const names = turn.products.map((p) => p.name);
  if (!['ANSWERED', 'DECLINED'].includes(turn.status)) wrong.push(`status ${turn.status}`);
  if (HOLE.test(turn.answer)) wrong.push('a sentence with a hole');
  if (q.script) {
    const own = turn.answer.match(q.script)?.length ?? 0;
    if (own <= (turn.answer.match(/[a-z]/gi)?.length ?? 0)) wrong.push('mostly in another language');
  }
  if (q.cards && (!names.length || !names.every((n) => q.cards.test(n)))) wrong.push('wrong products');
  if (q.someCards && !names.some((n) => q.someCards.test(n))) wrong.push('the product is missing');
  if (q.noCards && names.length) wrong.push('shows products');
  if (q.says && !q.says.test(turn.answer)) wrong.push(`does not say ${q.says}`);
  if (q.neverSays?.test(turn.answer) && !q.unless?.test(turn.answer)) wrong.push(`says ${q.neverSays}`);
  if (q.suggests) {
    const sorted = (list) => JSON.stringify([...list].sort((a, b) => a - b));
    const got = turn.suggested.map((s) => s.quantity);
    if (sorted(got) !== sorted(q.suggests)) wrong.push(`suggests ${got.join(', ') || 'nothing'}`);
  }
  if (q.costs && names.length) {
    const path = `/api/v1/buyer/marketplace/products/${turn.products[0].id}/price?quantity=${q.costs}`;
    const price = await call('GET', path);
    if (price.status !== 200) {
      wrong.push(`no price for ${q.costs} (${price.status})`);
    } else {
      const total = Math.round(Number(JSON.parse(price.text).total.amount));
      const numbers = [...turn.answer.matchAll(/\d[\d,]*(?:\.\d+)?/g)].map((m) =>
        Math.round(Number(m[0].replaceAll(',', ''))),
      );
      if (!numbers.includes(total)) wrong.push(`does not name the total ${total}`);
    }
  }
  return wrong;
}

await signUp();
const lines = [];
let right = 0;
let asked = 0;
for (const [i, q] of QUESTIONS.entries()) {
  if (ONLY && !ONLY.includes(i + 1)) continue;
  asked++;
  const before = q.after && (await ask(q.after));
  const { turn } = await ask(q.ask, before?.chatId);
  const wrong = await faults(q, turn);
  if (!wrong.length) right++;
  console.log(`${String(i + 1).padStart(2)} ${wrong.length ? 'WRONG' : 'right'}  ${q.ask}${wrong.length ? `  [${wrong.join('; ')}]` : ''}`);
  lines.push(
    `## ${i + 1}. ${q.ask}`,
    '',
    `**${wrong.length ? `Wrong: ${wrong.join('; ')}` : 'Right'}**`,
    '',
    turn.answer.replace(/^/gm, '> '),
    '',
    `Products: ${turn.products.map((p) => `${p.name} (${p.supplierName})`).join('; ') || 'none'}`,
    `Suggested: ${turn.suggested.map((s) => `${s.quantity} × ${s.product.name}`).join('; ') || 'nothing'}`,
    '',
  );
}
const folder = new URL('./results/', import.meta.url);
await mkdir(folder, { recursive: true });
const file = new URL(`${new Date().toISOString().slice(0, 16).replace(':', '')}.md`, folder);
await writeFile(file, [`# ${right} of ${asked} right`, '', ...lines].join('\n'));
console.log(`\n${right} of ${asked} right. Read every answer yourself too: ${file.pathname}`);
if (right < asked * 0.9) process.exitCode = 1;
