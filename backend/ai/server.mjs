import { createServer } from 'node:http';
import { BadRequest, defaultModels, tasks } from './tasks.mjs';

const MAX_BODY = 6 * 1024 * 1024;

/**
 * POST /ai/<task> with a JSON body and the Firebase sign-in token of the owner. Nothing you send is stored,
 * and the log has only the task, the time and the number of tokens.
 */
export function aiServer({ isOwner, providers, models = defaultModels, timeout = 60_000, log = console.log }) {
  async function handle(request) {
    const task = request.method === 'POST' && /^\/ai\/([a-z-]+)$/.exec(request.url)?.[1];
    if (!task || !Object.hasOwn(tasks, task)) return [404, { error: 'not found' }];
    const token = /^Bearer (\S+)$/.exec(request.headers.authorization ?? '')?.[1];
    if (!token || !(await isOwner(token))) return [401, { error: 'not allowed' }];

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
    try {
      [status, body] = await handle(request);
    } catch (e) {
      log(JSON.stringify({ severity: 'ERROR', message: `${e.name}: ${e.message}` }));
    }
    response.writeHead(status, { 'content-type': 'application/json' }).end(JSON.stringify(body));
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
