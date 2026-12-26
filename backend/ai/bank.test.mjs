import { after, before, beforeEach, test } from 'node:test';
import assert from 'node:assert/strict';
import { createServer } from 'node:http';
import { exportPKCS8, generateKeyPair, jwtVerify } from 'jose';
import { cents, enableBanking } from './bank.mjs';
import { aiServer } from './server.mjs';

// Everything here is made up, the bank too.

const app = 'io.github.tomasmendes94.everything';
const redirect = 'https://t.example.com/bank/return';
const now = new Date('2027-03-10T23:30:00Z');

let keys, eb, server, bare, base, bareBase, asked, replies, logged;

const listen = async (it) => {
  await new Promise((done) => it.listen(0, '127.0.0.1', done));
  return `http://127.0.0.1:${it.address().port}`;
};

before(async () => {
  keys = await generateKeyPair('RS256', { extractable: true });
  eb = createServer(async (request, response) => {
    let body = '';
    for await (const chunk of request) body += chunk;
    const url = new URL(request.url, 'http://eb');
    asked.push({ method: request.method, path: url.pathname, query: Object.fromEntries(url.searchParams), headers: request.headers, body: body && JSON.parse(body) });
    const key = `${request.method} ${url.pathname}`;
    const [status, answer] = replies[key]?.(url.searchParams) ?? [404, { error: 'ACCOUNT_DOES_NOT_EXIST' }];
    response.writeHead(status, { 'content-type': 'application/json' }).end(typeof answer === 'string' ? answer : JSON.stringify(answer));
  });
  const bank = enableBanking({ appId: 'app-1', key: await exportPKCS8(keys.privateKey), redirect, base: await listen(eb), now: () => now });
  const settings = { isOwner: async (token) => token === 'owner', providers: {}, log: (line) => logged.push(line) };
  server = aiServer({ ...settings, bank });
  bare = aiServer(settings);
  base = await listen(server);
  bareBase = await listen(bare);
});
after(() => { eb.close(); server.close(); bare.close(); });

beforeEach(() => {
  asked = [];
  logged = [];
  replies = {
    'GET /aspsps': () => [200, { aspsps: [
      { name: 'Trade Republic', maximum_consent_validity: 7_776_000 },
      { name: 'Caixa Geral de Depósitos', maximum_consent_validity: 15_552_000, required_psu_headers: ['Psu-Ip-Address', 'Psu-User-Agent'] },
    ] }],
    'POST /auth': () => [200, { url: 'https://bank.example.com/approve' }],
    'GET /accounts/a1/transactions': () => [200, { transactions: [] }],
    'GET /accounts/a1/balances': () => [200, { balances: [] }],
  };
});

async function post(path, body, { bearer = 'owner', headers = {}, to = base } = {}) {
  const response = await fetch(to + path, {
    method: 'POST', body: typeof body === 'string' ? body : JSON.stringify(body),
    headers: { ...headers, ...(bearer && { authorization: `Bearer ${bearer}` }) },
  });
  return { status: response.status, body: await response.json() };
}

const movement = (amount, sign, more = {}) =>
  ({ status: 'BOOK', booking_date: '2027-03-01', transaction_amount: { currency: 'EUR', amount }, credit_debit_indicator: sign, ...more });
const fetchMovements = async (input = {}) => post('/bank/movements', { account: 'a1', from: '2027-03-01', ...input });

test('start asks for the longest consent, signed with the key', async () => {
  const state = `${app}~abc`;
  assert.deepEqual(await post('/bank/start', { state }), { status: 200, body: { url: 'https://bank.example.com/approve' } });
  const auth = asked.find((it) => it.path === '/auth');
  assert.deepEqual(auth.body, {
    access: { valid_until: new Date(now.getTime() + (15_552_000 - 60) * 1000).toISOString() },
    aspsp: { name: 'Caixa Geral de Depósitos', country: 'PT' }, state, redirect_url: redirect, psu_type: 'personal',
  });
  assert.deepEqual(asked[0].query, { country: 'PT', psu_type: 'personal' });
  const { payload, protectedHeader } = await jwtVerify(auth.headers.authorization.slice(7), keys.publicKey,
    { issuer: 'enablebanking.com', audience: 'api.enablebanking.com', currentDate: now });
  assert.deepEqual(protectedHeader, { typ: 'JWT', alg: 'RS256', kid: 'app-1' });
  assert.ok(payload.exp - payload.iat <= 86_400);
});

test('a session has the euro current accounts only', async () => {
  const account = (uid, currency, type, more) => ({ uid, currency, cash_account_type: type, ...more });
  replies['POST /sessions'] = () => [200, {
    session_id: 's-1', access: { valid_until: '2027-09-05T10:00:00.000000+00:00' },
    accounts: [account('a1', 'EUR', 'CACC', { product: 'Current' }), account('a2', 'EUR', 'CARD'), account('a3', 'USD', 'CACC'), account('a4', 'EUR', 'CACC')],
  }];
  const { body } = await post('/bank/session', { code: 'the-code' });
  assert.deepEqual(body, { session: 's-1', until: '2027-09-05', accounts: [{ uid: 'a1', name: 'Current' }, { uid: 'a4', name: 'Current account' }] });
  assert.deepEqual(asked[0].body, { code: 'the-code' });
});

test('every page is followed, also an empty one with a key, and only booked movements come back', async () => {
  const pages = {
    undefined: { transactions: [movement('1.10', 'DBIT', { remittance_information: ['COMPRA', 'CAFE'] })], continuation_key: 'b' },
    b: { transactions: [], continuation_key: 'c' },
    c: { transactions: [movement('1850', 'CRDT', { debtor: { name: 'EMPRESA' } }), movement('500', 'DBIT', { remittance_information: ['Poupanca'], creditor: { name: 'Trade Republic' } }),
      movement('2', 'DBIT', { remittance_information: ['COMPRA PADARIA SOL'], creditor: { name: 'Padaria Sol' } }), movement('9.99', 'DBIT', { status: 'PDNG' })], continuation_key: null },
  };
  replies['GET /accounts/a1/transactions'] = (query) => [200, pages[query.get('continuation_key') ?? undefined]];
  const { status, body } = await fetchMovements();
  assert.equal(status, 200);
  assert.deepEqual(body, {
    movements: [{ date: '2027-03-01', cents: -110, text: 'COMPRA CAFE' }, { date: '2027-03-01', cents: 185_000, text: 'EMPRESA' },
      { date: '2027-03-01', cents: -50_000, text: 'Poupanca Trade Republic' }, { date: '2027-03-01', cents: -200, text: 'COMPRA PADARIA SOL' }],
    balance: null,
    to: '2027-03-10',
  });
  const queries = asked.filter((it) => it.path.endsWith('transactions')).map((it) => it.query);
  assert.deepEqual(queries[0], { date_from: '2027-03-01', transaction_status: 'BOOK' });
  assert.deepEqual(queries[2], { date_from: '2027-03-01', transaction_status: 'BOOK', continuation_key: 'c' });
});

test('all the history is asked for without a date', async () => {
  await fetchMovements({ all: true });
  assert.deepEqual(asked[0].query, { strategy: 'longest', transaction_status: 'BOOK' });
});

test('amounts become cents without floating point', async () => {
  for (const [amount, expected] of [['0.29', 29], ['1.15', 115], ['4.1', 410], ['7', 700], ['-12.30', -1230], ['5.000', 500], ['1234567.89', 123_456_789]]) {
    assert.equal(cents(amount), expected, amount);
  }
  for (const amount of ['1,5', '1.234', '', undefined, '1e3']) assert.throws(() => cents(amount), /cents/, String(amount));
});

test('an id is only a reference that is its own and not a place in the list', async () => {
  const ids = ['REF1', '9__15', 'TWICE', 'TWICE', undefined];
  replies['GET /accounts/a1/transactions'] = () => [200, { transactions: ids.map((entry_reference) => movement('1.00', 'DBIT', { entry_reference })) }];
  assert.deepEqual((await fetchMovements()).body.movements.map((it) => it.id), ['REF1', undefined, undefined, undefined, undefined]);
});

test('the balance is the booked one, except a zero that is not true', async () => {
  const balance = (balance_type, amount, reference_date = '2027-03-09') => ({ balance_type, reference_date, balance_amount: { currency: 'EUR', amount } });
  const of = async (...balances) => {
    replies['GET /accounts/a1/balances'] = () => [200, { balances }];
    return (await fetchMovements()).body.balance;
  };
  assert.deepEqual(await of(balance('ITAV', '90.00'), balance('CLBD', '100.00')), { date: '2027-03-09', cents: 10_000 });
  assert.deepEqual(await of(balance('CLBD', '0.00'), balance('ITAV', '90.00', '2027-03-10')), { date: '2027-03-10', cents: 9000 });
  assert.deepEqual(await of(balance('CLBD', '0.00'), balance('ITAV', '0.00')), { date: '2027-03-09', cents: 0 });
  assert.deepEqual(await of(balance('CLBD', '-5.00')), { date: '2027-03-09', cents: -500 });
  assert.equal(await of(balance('OPBD', '80.00')), null);
});

test('Trade Republic: its own permission, and only the balance', async () => {
  assert.equal((await post('/bank/start', { state: 'x', bank: 'TRADE_REPUBLIC' })).status, 200);
  const { body } = asked.find((it) => it.path === '/auth');
  assert.deepEqual(body.aspsp, { name: 'Trade Republic', country: 'PT' });
  assert.equal(body.access.valid_until, new Date(now.getTime() + (7_776_000 - 60) * 1000).toISOString());

  asked = [];
  replies['GET /accounts/a1/balances'] = () => [200, { balances: [{ balance_type: 'OTHR', name: 'AVAILABLE', reference_date: '2027-03-10', balance_amount: { currency: 'EUR', amount: '812.40' } }] }];
  const headers = { 'x-forwarded-for': '192.0.2.7', 'user-agent': 'T test' };
  assert.deepEqual(await post('/bank/balance', { account: 'a1', bank: 'TRADE_REPUBLIC', present: true }, { headers }), { status: 200, body: { balance: { date: '2027-03-10', cents: 81_240 } } });
  assert.ok(!asked.some((it) => it.path.endsWith('transactions')));
  assert.equal(asked.at(-1).headers['psu-ip-address'], '192.0.2.7');
  // Of Caixa, a type that says nothing is not taken for the booked balance.
  assert.equal((await fetchMovements()).body.balance, null);
  replies['GET /accounts/a1/balances'] = () => [200, { balances: [] }];
  assert.deepEqual((await post('/bank/balance', { account: 'a1', bank: 'TRADE_REPUBLIC' })).body, { balance: null });
});

test('when the owner is there, the bank is told what it asks for', async () => {
  const headers = { 'x-forwarded-for': '10.1.1.1, 192.0.2.7', 'user-agent': 'T test' };
  await post('/bank/movements', { account: 'a1', from: '2027-03-01', present: true }, { headers });
  for (const request of asked.filter((it) => it.path.startsWith('/accounts/'))) {
    assert.equal(request.headers['psu-ip-address'], '192.0.2.7');
    assert.equal(request.headers['psu-user-agent'], 'T test');
  }
  asked = [];
  await post('/bank/movements', { account: 'a1', from: '2027-03-01' }, { headers });
  assert.ok(asked.every((it) => !it.headers['psu-ip-address'] && !it.headers['psu-user-agent']));
});

test('what the app can act on has its own status, and nothing private is logged', async () => {
  replies['GET /accounts/a1/transactions'] = () => [200, { transactions: [movement('1.00', 'DBIT', { remittance_information: ['SECRET TEXT'] })] }];
  await fetchMovements();
  for (const [error, status] of [['EXPIRED_SESSION', 409], ['REVOKED_SESSION', 409], ['ASPSP_RATE_LIMIT_EXCEEDED', 429], ['ASPSP_ERROR', 502], ['UNAUTHORIZED_ACCESS', 502]]) {
    replies['GET /accounts/a1/transactions'] = () => [error === 'UNAUTHORIZED_ACCESS' ? 401 : 400, { error, message: 'SECRET TEXT' }];
    assert.equal((await fetchMovements()).status, status, error);
  }
  replies['POST /sessions'] = () => [422, { error: 'WRONG_AUTHORIZATION_CODE' }];
  assert.equal((await post('/bank/session', { code: 'SECRET-CODE' })).status, 410);
  replies['GET /accounts/a1/transactions'] = () => [200, 'SECRET TEXT, not JSON'];
  assert.equal((await fetchMovements()).status, 502);
  replies['GET /accounts/a1/transactions'] = () => [200, { transactions: [movement('1,00', 'DBIT')] }];
  assert.equal((await fetchMovements()).status, 502);
  const log = logged.join('\n');
  assert.ok(log.includes('bank/movements'));
  for (const secret of ['SECRET', 'a1', '1,00']) assert.ok(!log.includes(secret), secret);
});

test('disconnect takes back the permission, also one that is already gone', async () => {
  replies['DELETE /sessions/s-1'] = () => [200, { message: 'OK' }];
  assert.deepEqual(await post('/bank/disconnect', { session: 's-1' }), { status: 200, body: {} });
  replies['DELETE /sessions/s-1'] = () => [404, { error: 'SESSION_DOES_NOT_EXIST' }];
  assert.equal((await post('/bank/disconnect', { session: 's-1' })).status, 200);
  replies['DELETE /sessions/s-1'] = () => [500, {}];
  assert.equal((await post('/bank/disconnect', { session: 's-1' })).status, 502);
});

const routes = { start: { state: 'x' }, session: { code: 'x' }, movements: { account: 'a1', from: '2027-03-01' }, balance: { account: 'a1' }, disconnect: { session: 's' } };

test('every route refuses a stranger, and the bank is not asked', async () => {
  for (const [route, input] of Object.entries(routes)) {
    for (const bearer of [null, 'stranger']) {
      assert.equal((await post(`/bank/${route}`, input, { bearer })).status, 401, route);
      assert.equal((await post(`/bank/${route}`, input, { bearer, to: bareBase })).status, 401, route);
    }
  }
  assert.deepEqual(asked, []);
  assert.equal((await post('/bank/other', {})).status, 404);
});

test('bad requests do not reach the bank', async () => {
  for (const [route, input] of [['start', {}], ['start', { state: 'x', bank: 'toString' }], ['balance', { account: '../sessions' }], ['session', 'not json'], ['movements', { account: '../sessions', from: '2027-03-01' }],
    ['movements', { account: 'a1', from: 'yesterday' }], ['disconnect', null]]) {
    assert.equal((await post(`/bank/${route}`, input)).status, 400, route);
  }
  assert.deepEqual(asked, []);
});

test('without the settings the bank answers 503 and the AI is not touched', async () => {
  for (const [route, input] of Object.entries(routes)) {
    assert.deepEqual(await post(`/bank/${route}`, input, { to: bareBase }), { status: 503, body: { error: 'bank-not-set-up' } });
  }
  assert.equal((await fetch(`${bareBase}/bank/return?code=x`)).status, 503);
  assert.equal((await post('/ai/other', {}, { to: bareBase })).status, 404);
});

test('the return page goes back to the app, with nothing else and nothing unescaped', async () => {
  const page = async (query) => {
    const response = await fetch(`${base}/bank/return?${query}`);
    assert.equal(response.status, 200);
    assert.match(response.headers.get('content-type'), /^text\/html/);
    assert.match(response.headers.get('content-security-policy'), /default-src 'none'/);
    return response.text();
  };
  const html = await page(new URLSearchParams({ code: '"><script>alert(1)</script>', state: `${app}~n`, extra: 'no' }));
  assert.ok(!html.includes('<script') && !html.includes('extra'));
  assert.ok(html.includes(`href="${app}://bank?code=%22%3E%3Cscript%3E`));
  assert.ok(html.includes(`&#38;state=${app}%7En"`));
  assert.ok(html.includes('Back to T'));
  assert.ok((await page(`state=${app}.debug~n&error=access_denied`)).includes(`href="${app}.debug://bank?state=`));
  assert.ok((await page('state=javascript:alert(1)~n')).includes(`href="${app}://bank?`));
  assert.deepEqual(asked, []);
});

test('a broken key breaks the bank only', async () => {
  const broken = aiServer({ isOwner: async () => true, providers: {}, log: (line) => logged.push(line), bank: enableBanking({ appId: 'x', key: 'nonsense', redirect }) });
  const to = await listen(broken);
  assert.equal((await post('/bank/start', { state: 'x' }, { to })).status, 502);
  assert.ok(!logged.join().includes('nonsense'));
  broken.close();
});
