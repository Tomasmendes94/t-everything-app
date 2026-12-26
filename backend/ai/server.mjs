import { createServer } from 'node:http';
import { returnHeaders, returnPage } from './bank.mjs';
import { BadRequest, defaultModels, tasks } from './tasks.mjs';

const MAX_BODY = 6 * 1024 * 1024;

/**
 * POST /ai/<task> with a JSON body and the Firebase sign-in token of the owner. Nothing you send is stored,
 * and the log has only the task, the time and the number of tokens.
 *
 * The routes under /bank are the bank connection (bank.mjs), with the same sign-in check. [bank] is missing
 * when it is not set up.
 */
export function aiServer({ isOwner, providers, bank, models = defaultModels, timeout = 60_000, bankTimeout = 70_000, log = console.log }) {
  async function allowed(request) {
    const token = /^Bearer (\S+)$/.exec(request.headers.authorization ?? '')?.[1];
    return Boolean(token) && isOwner(token);
  }

  async function handleBank(request) {
    const url = new URL(request.url, 'http://t');
    const notSetUp = [503, { error: 'bank-not-set-up' }];
    // The browser comes here from the bank, so without a sign-in. The page does nothing but go back to the app.
    if (request.method === 'GET' && url.pathname === '/bank/return') {
      return bank ? [200, returnPage(url.searchParams), returnHeaders] : notSetUp;
    }
    const route = request.method === 'POST' && /^\/bank\/(start|session|movements|balance|disconnect)$/.exec(request.url)?.[1];
    if (!route) return [404, { error: 'not found' }];
    if (!(await allowed(request))) return [401, { error: 'not allowed' }];
    if (!bank) return notSetUp;

    const started = Date.now();
    try {
      const answer = await bank[route](JSON.parse(await readBody(request)), request, AbortSignal.timeout(bankTimeout));
      log(JSON.stringify({ task: `bank/${route}`, ms: Date.now() - started }));
      return [200, answer];
    } catch (e) {
      if (e instanceof BadRequest || e instanceof SyntaxError) return [400, { error: 'bad request' }];
      // Never the message of an unknown error: it can quote what the bank sent.
      log(JSON.stringify({ severity: 'ERROR', message: `bank/${route}: ${e.name === 'BankError' ? e.message : e.name}` }));
      return e.name === 'BankError' ? [e.status, { error: e.code }] : [502, { error: 'bank-failed' }];
    }
  }

  async function handle(request) {
    if (request.url.startsWith('/bank/')) return handleBank(request);
    const task = request.method === 'POST' && /^\/ai\/([a-z-]+)$/.exec(request.url)?.[1];
    if (!task || !Object.hasOwn(tasks, task)) return [404, { error: 'not found' }];
    if (!(await allowed(request))) return [401, { error: 'not allowed' }];

    const { request: prepare, schema, maxOutputTokens, answer: check } = tasks[task];
    let input;
    try {
      input = prepare(JSON.parse(await readBody(request)));
    } catch (e) {
      if (e instanceof BadRequest || e instanceof SyntaxError) return [400, { error: e.message }];
      throw e;
    }
    const { provider, model, thinking } = models[task];
    const started = Date.now();
    const { answer, usage } = await providers[provider]({
      model, thinking, schema, maxOutputTokens, ...input, signal: AbortSignal.timeout(timeout),
    });
    log(JSON.stringify({ task, model, ms: Date.now() - started, in: usage?.promptTokenCount, out: usage?.candidatesTokenCount, thought: usage?.thoughtsTokenCount }));
    return [200, check(answer, input)];
  }

  return createServer(async (request, response) => {
    let status = 502;
    let body = { error: 'the AI gave no usable answer' };
    const json = { 'content-type': 'application/json' };
    let headers = json;
    try {
      [status, body, headers = json] = await handle(request);
    } catch (e) {
      log(JSON.stringify({ severity: 'ERROR', message: `${e.name}: ${e.message}` }));
    }
    response.writeHead(status, headers).end(typeof body === 'string' ? body : JSON.stringify(body));
  });
}

async function readBody(request) {
  const chunks = [];
  let size = 0;
  for await (const chunk of request) {
    size += chunk.length;
    if (size > MAX_BODY) throw new BadRequest('too large');
    chunks.push(chunk);
  }
  return Buffer.concat(chunks).toString('utf8');
}
