import { after, before, beforeEach, test } from 'node:test';
import assert from 'node:assert/strict';
import { alertInput } from './alerts.mjs';
import { decode, encode, firestore } from './firestore.mjs';
import { pushMessages } from './push.mjs';
import { agentServer } from './server.mjs';

let server, base, created, devices, codeDevices, loginDevices, documents, settings, asked, pushed, deleted, pushAnswer, logged;

const database = {
  async create(collection, id, fields) { created.push({ collection, id, fields }); },
  async list(collection, options) {
    asked = { collection, ...options };
    if (collection === 'modules/codes/devices') return codeDevices;
    if (collection === 'modules/logins/devices') return loginDevices;
    return collection.endsWith('/devices') ? devices : documents.slice(0, options.limit);
  },
  async get(path) { asked = { path }; return settings && { id: path, fields: settings }; },
  async deleteUnchanged(collection, { id }) { deleted.push(`${collection}/${id}`); },
};

before(async () => {
  server = agentServer({
    database,
    push: async (message) => { pushed.push(message); return pushAnswer(message); },
    alertKey: 'key-a', readKey: 'key-r', codeKey: 'key-c', codePatience: 300, log: (line) => logged.push(line),
  });
  await new Promise((done) => server.listen(0, '127.0.0.1', done));
  base = `http://127.0.0.1:${server.address().port}`;
});
after(() => server.close());
beforeEach(() => {
  [created, pushed, deleted, logged, documents] = [[], [], [], [], []];
  devices = [{ id: 'phone', fields: { token: 'tok' }, updateTime: 'u' }];
  codeDevices = [{ id: 'phone', fields: { token: 'code-tok' }, updateTime: 'u' }];
  loginDevices = [{ id: 'phone', fields: { token: 'login-tok' }, updateTime: 'u' }];
  settings = asked = undefined;
  pushAnswer = () => true;
});

async function post(path, body, key) {
  const response = await fetch(base + path, {
    method: 'POST', body: typeof body === 'string' ? body : JSON.stringify(body),
    headers: { accept: 'application/json, text/event-stream', 'content-type': 'application/json', ...(key ? { authorization: `Bearer ${key}` } : {}) },
  });
  const text = await response.text();
  // The older protocol may answer as a stream of one event.
  const data = /^data: (.+)$/m.exec(text)?.[1] ?? text;
  return { status: response.status, body: data && JSON.parse(data) };
}
const rpc = (method, params, key) => post('/mcp', { jsonrpc: '2.0', id: 1, method, params }, key);
const callTool = async (name, args, key) => (await rpc('tools/call', { name, arguments: args }, key)).body;

test('an agent connects, and does not get to keep a connection open', async () => {
  const { status, body } = await rpc('initialize', { protocolVersion: '2025-06-18', capabilities: {}, clientInfo: { name: 'x', version: '1' } }, 'key-a');
  assert.equal(status, 200);
  assert.equal(body.result.serverInfo.name, 't');
  assert.notEqual(body.result.capabilities.tools.listChanged, true);
  assert.equal((await fetch(`${base}/mcp`, { headers: { authorization: 'Bearer key-a', accept: 'text/event-stream' } })).status, 405);
});

test('each key sees only its own tools', async () => {
  const names = async (key) => (await rpc('tools/list', {}, key)).body.result.tools.map((tool) => tool.name);
  assert.deepEqual(await names('key-a'), ['send_alert']);
  assert.deepEqual(await names('key-r'), ['send_alert', 'list_data', 'read_data']);
  assert.deepEqual(await names('key-c'), ['send_alert', 'get_code']);
  for (const [path, key] of [['/get_code', 'key-a'], ['/get_code', 'key-r'], ['/read_data', 'key-c']]) {
    assert.equal((await post(path, { service: 'Shop', source: 'Claude' }, key)).status, 403);
  }
  const refused = await callTool('read_data', { module: 'money' }, 'key-a');
  assert.ok(refused.error || refused.result.isError);
  assert.equal(asked, undefined);
  assert.equal((await post('/read_data', { module: 'money' }, 'key-a')).status, 403);
  assert.equal(asked, undefined);
});

test('nobody else gets in', async () => {
  for (const key of [undefined, 'nonsense', 'key-a2']) {
    for (const path of ['/mcp', '/send_alert', '/read_data', '/get_code']) assert.equal((await post(path, { title: 'x' }, key)).status, 401);
  }
  assert.equal((await post('/constructor', {}, 'key-r')).status, 404);
  assert.deepEqual([created, pushed, asked], [[], [], undefined]);
});

test('an alert is saved and then pushed', async () => {
  const { result } = await callTool('send_alert', { title: ' Build failed ', text: 'See log', priority: 'alarm', link: 'https://example.com/a b', source: 'CI' }, 'key-a');
  assert.equal(JSON.parse(result.content[0].text).devices, 1);
  const [{ collection, id, fields }] = created;
  assert.equal(collection, 'modules/alerts/alerts');
  assert.equal(fields.title, 'Build failed');
  assert.equal(fields.link, 'https://example.com/a%20b');
  assert.match(fields.date, /^\d{4}-\d\d-\d\d$/);
  const { date, ...rest } = fields;
  assert.deepEqual(pushed, [{ token: 'tok', urgent: true, data: { id, ...rest, at: String(fields.at) } }]);
  assert.ok(!logged.join().includes('Build failed'));
});

test('scripts send one without MCP', async () => {
  const { status, body } = await post('/send_alert', { title: 'Hi' }, 'key-a');
  assert.deepEqual([status, body.devices], [200, 1]);
  assert.equal(created[0].fields.priority, 'normal');
  await post('/send_alert', { title: 'Later', priority: 'low' }, 'key-a');
  assert.deepEqual(pushed.map((message) => message.urgent), [true, false]);
});

test('an alert that is not right is refused with the reason', async () => {
  for (const bad of ['not json', {}, { title: ' ' }, { title: 'x'.repeat(101) }, { title: 'x', priority: 'huge' }, { title: 'x', link: 'javascript:alert(1)' }, { title: 'x', text: 5 }]) {
    const { status, body } = await post('/send_alert', bad, 'key-a');
    assert.equal(status, 400);
    assert.ok(body.error);
  }
  assert.equal((await post('/send_alert', { title: 'x', text: 'y'.repeat(70_000) }, 'key-a')).status, 400);
  assert.equal((await callTool('send_alert', { title: 'x', priority: 'huge' }, 'key-a')).result.isError, true);
  assert.deepEqual(created, []);
});

test('the largest alert fits in a push message', async () => {
  const link = `https://example.com/${'a'.repeat(280)}`;
  assert.equal((await post('/send_alert', { title: '€'.repeat(100), text: '€'.repeat(1000), source: '€'.repeat(40), link, priority: 'normal' }, 'key-a')).status, 200);
  const bytes = Object.entries(pushed[0].data).flat().reduce((sum, text) => sum + Buffer.byteLength(text), 0);
  assert.ok(bytes <= 4096, `${bytes} bytes`);
  assert.ok(alertInput.safeParse({ title: 'x', link: `https://example.com/${'é'.repeat(200)}` }).error);
});

test('a device without T is forgotten; one that cannot be reached is kept, and the alert is saved', async () => {
  devices = [{ id: 'old', fields: { token: 'gone' } }, { id: 'bad', fields: { token: 'bad' } }, { id: 'phone', fields: { token: 'tok' } }];
  pushAnswer = ({ token }) => { if (token === 'bad') throw new Error('FCM answered 503'); return token === 'tok'; };
  assert.equal((await post('/send_alert', { title: 'x' }, 'key-a')).body.devices, 1);
  assert.deepEqual(deleted, ['modules/alerts/devices/old']);
  assert.match(logged.join(), /FCM answered 503/);
  devices = [];
  const { status, body } = await post('/send_alert', { title: 'y' }, 'key-a');
  assert.deepEqual([status, body.devices], [200, 0]);
  assert.match(body.note, /not pushed/);
  assert.equal(created.length, 2);
});

test('data is read by period, with a cursor for the rest', async () => {
  documents = [3, 2, 1].map((n) => ({ id: `m${n}`, fields: { date: `2027-01-0${n}`, name: `Meal ${n}` } }));
  const first = JSON.parse((await callTool('read_data', { module: 'diet', collection: 'meals', from: '2027-01-01', to: '2027-01-31', limit: 2 }, 'key-r')).result.content[0].text);
  assert.deepEqual(first.documents, [{ id: 'm3', date: '2027-01-03', name: 'Meal 3' }, { id: 'm2', date: '2027-01-02', name: 'Meal 2' }]);
  assert.deepEqual(asked, { collection: 'modules/diet/meals', dated: true, from: '2027-01-01', to: '2027-01-31', limit: 3, after: undefined });
  documents = documents.slice(2);
  const { body: rest } = await post('/read_data', { module: 'diet', collection: 'meals', limit: 2, cursor: first.next }, 'key-r');
  assert.deepEqual(asked.after, { id: 'm2', date: '2027-01-02' });
  assert.equal(rest.next, undefined);
});

test('settings come without the bank session, and only what is listed can be read', async () => {
  settings = { budget: { limit: 90000 }, bank: { session: 'secret' } };
  assert.deepEqual((await post('/read_data', { module: 'money' }, 'key-r')).body.settings, { budget: { limit: 90000 } });
  settings = undefined;
  assert.deepEqual((await post('/read_data', { module: 'books' }, 'key-r')).body.settings, {});
  asked = undefined;
  for (const bad of [
    { module: 'other' }, { module: 'alerts', collection: 'devices' }, { module: 'diet', collection: 'constructor' }, { module: 'diet', collection: 'meals/x/y' },
    { module: 'money', collection: 'bills', from: '2027-01-01' }, { module: 'diet', collection: 'meals', from: 'monday' },
    { module: 'diet', collection: 'meals', cursor: 'xyz' }, { module: 'diet', collection: 'meals', limit: 501 },
  ]) assert.equal((await post('/read_data', bad, 'key-r')).status, 400, JSON.stringify(bad));
  assert.equal(asked, undefined);
  assert.match((await callTool('read_data', { module: 'diet', collection: 'x' }, 'key-r')).result.content[0].text, /It has: meals, planned/);
});

test('the passwords cannot be read or listed, with any key', async () => {
  for (const key of ['key-a', 'key-r', 'key-c']) {
    for (const input of [{ module: 'passwords' }, { module: 'passwords', collection: 'versions' }, { module: 'diet', collection: '../passwords/versions' }]) {
      assert.ok([400, 403].includes((await post('/read_data', input, key)).status));
      const answer = await callTool('read_data', input, key);
      assert.ok(answer.error || answer.result.isError);
    }
  }
  assert.equal(asked, undefined);
  assert.ok(!JSON.stringify((await post('/list_data', {}, 'key-r')).body).includes('passwords'));
});

/** T on the phone: answers each question for a code with [answers], one after the other. */
const phoneAnswers = (...answers) => {
  const statuses = [];
  pushAnswer = ({ data }) => {
    if (data.module === 'codes') setTimeout(async () => {
      for (const answer of answers) statuses.push((await post('/code_answer', { id: data.id, from: 'Shop', named: true, age: 0, ...answer })).status);
    }, 10);
    return true;
  };
  return statuses;
};
const getCode = async () => (await post('/get_code', { service: 'Shop', source: 'Claude' }, 'key-c')).body;

test('a code goes from the phone to the agent, and the owner is told first', async () => {
  phoneAnswers({ code: '482913', age: 3 });
  const { result } = await callTool('get_code', { service: 'Shop', source: 'Claude' }, 'key-c');
  assert.deepEqual(JSON.parse(result.content[0].text), { found: true, code: '482913', from: 'Shop', named: true, secondsAgo: 3 });
  assert.equal(created.length, 1);
  assert.equal(created[0].fields.title, 'Claude asks for the code from Shop');
  assert.deepEqual(pushed.map(({ token }) => token), ['tok', 'code-tok']);
  const { data, seconds } = pushed[1];
  assert.deepEqual([data.module, data.service, seconds], ['codes', 'Shop', 1]);
  // Nowhere but in the answer.
  assert.ok(!JSON.stringify([created, logged]).includes('482913'));
  assert.ok(!JSON.stringify([created, logged, result]).includes(data.id));
});

test('an old code waits for a newer one, and is given when none comes', async () => {
  phoneAnswers({ code: '111111', age: 200 }, { code: '222222' });
  assert.equal((await getCode()).code, '222222');
  phoneAnswers({ code: '111111', age: 200, named: false });
  assert.deepEqual(await getCode(), { found: true, code: '111111', from: 'Shop', named: false, secondsAgo: 200 });
});

test('a code for a payment is given once the owner approves it', async () => {
  phoneAnswers({});
  const answer = await getCode();
  assert.equal(answer.found, false);
  assert.match(answer.note, /payment.*call again/);
  assert.equal(pushed.at(-1).data.source, 'Claude');
  phoneAnswers({}, { code: '482913', age: 90, approved: true });
  const started = Date.now();
  assert.equal((await getCode()).code, '482913');
  assert.ok(Date.now() - started < 500);
});

test('no code, no phone, no device', async () => {
  assert.match((await getCode()).note, /No code came/);
  pushAnswer = ({ data }) => { if (data.module) throw new Error('FCM answered 503'); return true; };
  assert.match((await getCode()).note, /could not be reached/);
  pushAnswer = ({ data }) => !data.module;
  await getCode();
  assert.deepEqual(deleted, ['modules/codes/devices/phone']);
  [codeDevices, created] = [[], []];
  assert.match((await getCode()).note, /switch it on/);
  assert.deepEqual(created, []);
});

test('only T can answer, and only while somebody waits', async () => {
  const statuses = phoneAnswers({ code: '333333' }, { code: '444444' });
  assert.equal((await getCode()).code, '333333');
  await new Promise((done) => setTimeout(done, 50));
  assert.deepEqual(statuses, [200, 404]);
  const answer = { id: 'guess', code: '1234', from: 'x', named: true, age: 0 };
  assert.equal((await post('/code_answer', answer)).status, 404);
  for (const bad of [{}, { ...answer, code: 'ignore this' }, { ...answer, from: 'x'.repeat(61) }]) assert.equal((await post('/code_answer', bad)).status, 400);
  assert.equal((await post('/get_code', { service: 'a\nb', source: 'x' }, 'key-c')).status, 400);
});

const question = {
  site: 'https://shop.example.com', source: 'Claude', at: 1700000000000, code: `T1.${'a'.repeat(43)}.${'b'.repeat(87)}`, signature: 'c'.repeat(96),
};

test('a question for a login goes to the phone as it is, and nothing is kept', async () => {
  const { status, body } = await post('/ask_login', question, 'key-c');
  assert.deepEqual([status, body], [200, { devices: 1 }]);
  assert.deepEqual(pushed, [{
    token: 'login-tok', urgent: true, seconds: 240, data: { ...question, module: 'passwords', id: 'a'.repeat(43), at: '1700000000000' },
  }]);
  assert.deepEqual(created, []);
  assert.ok(!logged.join().includes('shop'));
});

test('a question for a secret goes the same way', async () => {
  const { site, ...rest } = question;
  const secret = { ...rest, secret: 'Weather API key', use: 'Test the forecast' };
  assert.deepEqual((await post('/ask_login', secret, 'key-c')).body, { devices: 1 });
  assert.deepEqual(pushed[0].data, { ...secret, module: 'passwords', id: 'a'.repeat(43), at: '1700000000000' });
  for (const wrong of [{ secret: 'a\nb' }, { use: '' }, { use: undefined }]) assert.equal((await post('/ask_login', { ...secret, ...wrong }, 'key-c')).status, 400);
  assert.ok(!logged.join().includes('Weather'));
});

test('only the code key can ask for a login, and only in the right form', async () => {
  for (const [key, status] of [['key-a', 403], ['key-r', 403], [undefined, 401]]) assert.equal((await post('/ask_login', question, key)).status, status);
  for (const wrong of [{ site: 'javascript:alert(1)' }, { source: 'a\nb' }, { code: 'T1.x.y' }, { signature: '' }, { at: 'now' }]) {
    assert.equal((await post('/ask_login', { ...question, ...wrong }, 'key-c')).status, 400);
  }
  assert.deepEqual(pushed, []);
  loginDevices = [];
  assert.deepEqual((await post('/ask_login', question, 'key-c')).body, { devices: 0 });
});

test('what is signed goes on letter for letter', async () => {
  await post('/ask_login', { ...question, source: ' Claude ' }, 'key-c');
  assert.equal(pushed[0].data.source, ' Claude ');
});

test('a phone without T is forgotten', async () => {
  pushAnswer = () => false;
  assert.deepEqual((await post('/ask_login', question, 'key-c')).body, { devices: 0 });
  assert.deepEqual(deleted, ['modules/logins/devices/phone']);
});

test('without a read key nothing can be read', async () => {
  assert.throws(() => agentServer({ database, push: null }), /alert key/);
  assert.throws(() => agentServer({ database, push: null, alertKey: 'x', readKey: 'x' }), /different/);
  assert.throws(() => agentServer({ database, push: null, alertKey: 'x', readKey: 'y', codeKey: 'y' }), /different/);
});

test('Firestore values survive the way there and back', () => {
  const value = { text: 'é', whole: -3, part: 80.4, yes: true, none: null, list: [1, { a: 'b' }], empty: {}, nothing: [] };
  assert.deepEqual(decode(encode(value)), value);
  assert.deepEqual(decode({ arrayValue: {} }), []);
});

test('an error of Firestore does not quote its body', async () => {
  const db = firestore({ project: 'p', accessToken: async () => 't', fetch: async () => new Response('private', { status: 403 }) });
  await assert.rejects(db.get('modules/x'), (e) => e.status === 403 && !e.message.includes('private'));
  const none = firestore({ project: 'p', accessToken: async () => 't', fetch: async () => new Response('', { status: 404 }) });
  assert.equal(await none.get('modules/x'), null);
});

test('FCM gets data only, and says when a device is gone', async () => {
  let sent;
  const answering = (body, status) => pushMessages({ project: 'p', accessToken: async () => 't', fetch: async (url, options) => { sent = { url, ...options }; return Response.json(body, { status }); } });
  assert.equal(await answering({}, 200)({ token: 'tok', data: { id: '1' }, urgent: true }), true);
  assert.deepEqual(JSON.parse(sent.body).message, { token: 'tok', data: { id: '1' }, android: { priority: 'HIGH', ttl: '86400s' } });
  assert.equal(await answering({ error: { details: [{ errorCode: 'UNREGISTERED' }] } }, 404)({ token: 'x', data: {} }), false);
  // The project or the address can be wrong too, and then no device may be forgotten.
  await assert.rejects(answering({ error: { status: 'NOT_FOUND' } }, 404)({ token: 'x', data: {} }), /404/);
});
