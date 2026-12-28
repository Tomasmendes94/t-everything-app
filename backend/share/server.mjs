import { createHash } from 'node:crypto';
import { createServer } from 'node:http';

const MAX_BODY = 4 * 1024; // what T sends is always 2,900 bytes
const MAX_HELD = 10;
const MAX_WAITING = 1_000;

const ID = /^[\w-]{42}[AEIMQUYcgkosw048]$/; // 32 bytes in base64url. The end has only one spelling, so an ID has too.
const SEALED = /^[\w-]+$/;

/**
 * Between T and a web page on a PC. The page makes a random token and shows its hash, the ID, in a QR code. T leaves one encrypted login under the ID,
 * and only who has the token can take it, once.
 *
 * POST /give {id, sealed} with the Firebase sign-in token of the owner. 410: no page is waiting for it, so the code is too old. 409: there is one already.
 * GET /take with the token in the header T-Token. 204: nothing yet.
 * Anything else is a file of the page: [files] by path, see files.mjs.
 *
 * All of it is only in memory, so it has to run as one instance. The log has the kind of an unexpected error and nothing else.
 */
export function shareServer({ isOwner, files, keepFor = 60_000, waitFor = 15_000, log = console.log }) {
  /** What was left, by ID, with the timer that ends it. */
  const held = new Map();
  /** When a page last asked, by ID, the longest ago first. */
  const waiting = new Map();
  /** When a page last did not fit in there. */
  let fullAt = -Infinity;

  function forgetWhoLeft() {
    for (const [id, at] of waiting) {
      if (Date.now() - at < waitFor) return;
      waiting.delete(id);
    }
  }

  async function give(request) {
    const token = /^Bearer (\S+)$/.exec(request.headers.authorization ?? '')?.[1];
    if (!token || !(await isOwner(token))) return [401];
    const body = await readBody(request);
    if (body === null) return [413];
    const { id, sealed } = parse(body);
    if (!ID.test(id) || !SEALED.test(sealed)) return [400];
    // The same once more: T did not hear the answer.
    if (held.has(id)) return held.get(id).sealed === sealed ? [200] : [409];
    if (held.size >= MAX_HELD) return [429];
    forgetWhoLeft();
    // When strangers have filled the list, nobody can tell who is waiting. Then T only does not hear that a code is too old.
    if (!waiting.has(id) && Date.now() - fullAt >= waitFor) return [410];
    held.set(id, { sealed, end: setTimeout(() => held.delete(id), keepFor).unref() });
    return [200];
  }

  function take(request) {
    const token = request.headers['t-token'];
    if (!ID.test(token)) return [400];
    const id = createHash('sha256').update(Buffer.from(token, 'base64url')).digest('base64url');
    const { sealed, end } = held.get(id) ?? {};
    clearTimeout(end); // it would keep the login in memory
    held.delete(id);
    waiting.delete(id);
    if (sealed) return [200, JSON.stringify({ sealed })];
    forgetWhoLeft();
    if (waiting.size < MAX_WAITING) waiting.set(id, Date.now());
    else fullAt = Date.now();
    return [204];
  }

  async function handle(request) {
    const path = request.url.split('?')[0];
    if (path === '/give') return request.method === 'POST' ? give(request) : [405];
    if (request.method !== 'GET') return [405];
    if (path === '/take') return take(request);
    const file = files.get(path);
    return file ? [200, file.body, file.type] : [404];
  }

  return createServer(async (request, response) => {
    let status = 500;
    let body, type;
    try {
      [status, body, type = 'application/json'] = await handle(request);
    } catch (e) {
      log(JSON.stringify({ severity: 'ERROR', message: e.name })); // never its message, which can quote something
    }
    response.writeHead(status, { ...headers, ...(body && { 'content-type': type }) }).end(body);
    // What is left of a body that nobody wants to read.
    if (status >= 400 && !request.complete) response.once('finish', () => request.destroy());
  });
}

const headers = {
  'content-security-policy': "default-src 'none'; script-src 'self'; style-src 'self'; font-src 'self'; connect-src 'self'; "
    + "base-uri 'none'; form-action 'none'; frame-ancestors 'none'",
  'x-frame-options': 'DENY',
  'x-content-type-options': 'nosniff',
  'referrer-policy': 'no-referrer',
  'cross-origin-opener-policy': 'same-origin',
  'cross-origin-resource-policy': 'same-origin',
  'cache-control': 'no-store',
};

/** Empty for anything that is not what it should be. */
function parse(body) {
  try {
    const { id, sealed } = JSON.parse(body);
    if (typeof id === 'string' && typeof sealed === 'string') return { id, sealed };
  } catch {} // not JSON, or null
  return { id: '', sealed: '' };
}

/** Null when it is too large. */
async function readBody(request) {
  const chunks = [];
  let size = 0;
  // Leaving this loop would close the connection before there is an answer.
  for await (const chunk of request.iterator({ destroyOnReturn: false })) {
    size += chunk.length;
    if (size > MAX_BODY) return null;
    chunks.push(chunk);
  }
  return Buffer.concat(chunks).toString('utf8');
}
