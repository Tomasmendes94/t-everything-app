import { after, before, test } from 'node:test';
import assert from 'node:assert/strict';
import { createHash, randomBytes } from 'node:crypto';
import { setTimeout as sleep } from 'node:timers/promises';
import { SignJWT, exportJWK, generateKeyPair, createLocalJWKSet } from 'jose';
import { ownerCheck } from './auth.mjs';
import { pageFiles } from './files.mjs';
import { shareServer } from './server.mjs';

const project = 'demo-t';
const owner = 'owner@example.com';
const sealed = 'x'.repeat(2839); // as long as what T sends

let google, stranger, isOwner;
const logged = [];
const servers = [];

before(async () => {
  google = await generateKeyPair('RS256');
  stranger = await generateKeyPair('RS256');
  isOwner = ownerCheck({ project, owner, keys: createLocalJWKSet({ keys: [{ ...(await exportJWK(google.publicKey)), kid: 'k', alg: 'RS256' }] }) });
});
after(() => servers.forEach((server) => server.close()));

/** A service of its own, so that no test sees what another one left. */
async function service(options = {}) {
  const server = shareServer({ isOwner, files: pageFiles(), log: (line) => logged.push(line), ...options });
  servers.push(server);
  await new Promise((done) => server.listen(0, '127.0.0.1', done));
  const base = `http://127.0.0.1:${server.address().port}`;
  return {
    base,
    async give(body, bearer) {
      const answer = await fetch(`${base}/give`, {
        method: 'POST', body: typeof body === 'string' ? body : JSON.stringify(body), headers: bearer ? { authorization: `Bearer ${bearer}` } : {},
      });
      return answer.status;
    },
    async take(token) {
      const answer = await fetch(`${base}/take`, { headers: token ? { 'T-Token': token } : {} });
      return answer.status === 200 ? (await answer.json()).sealed : answer.status;
    },
  };
}

const signIn = ({ claims = {}, key = google.privateKey, audience = project, expires = '1h' } = {}) =>
  new SignJWT({ email: owner, email_verified: true, firebase: { sign_in_provider: 'google.com' }, ...claims })
    .setProtectedHeader({ alg: 'RS256', kid: 'k' }).setSubject('u').setIssuedAt()
    .setIssuer(`https://securetoken.google.com/${project}`).setAudience(audience).setExpirationTime(expires).sign(key);

/** What a page makes. */
function page() {
  const token = randomBytes(32);
  return { token: token.toString('base64url'), id: createHash('sha256').update(token).digest('base64url') };
}

test('the page that waits gets what the owner gives, once', async () => {
  const { give, take } = await service();
  const { token, id } = page();
  assert.equal(await take(token), 204);
  assert.equal(await give({ id, sealed }, await signIn()), 200);
  assert.equal(await take(token), sealed);
  assert.equal(await take(token), 204);
});

test('only the owner can give', async () => {
  const { give, take } = await service();
  const { token, id } = page();
  await take(token);
  for (const bearer of [
    undefined, 'nonsense',
    await signIn({ claims: { email: 'someone@example.com' } }),
    await signIn({ claims: { email_verified: false } }),
    await signIn({ claims: { firebase: { sign_in_provider: 'password' } } }),
    await signIn({ key: stranger.privateKey }),
    await signIn({ audience: 'another-project' }),
    await signIn({ expires: new Date(Date.now() - 60_000) }),
  ]) assert.equal(await give({ id, sealed }, bearer), 401);
  assert.equal(await take(token), 204);
});

test('who only saw the QR code cannot take it', async () => {
  const { give, take, base } = await service();
  const { token, id } = page();
  await take(token);
  await give({ id, sealed }, await signIn());
  assert.equal(await take(id), 204);
  assert.equal(await take(page().token), 204);
  assert.equal(await take(), 400);
  assert.equal(await take(`${token}x`), 400);
  // Not in the address either, where it would end up in a log.
  assert.equal((await fetch(`${base}/take?token=${token}`)).status, 400);
  assert.equal(await take(token), sealed);
});

test('after a while it is gone', async () => {
  const { give, take } = await service({ keepFor: 100 });
  const { token, id } = page();
  await take(token);
  await give({ id, sealed }, await signIn());
  await sleep(250);
  assert.equal(await take(token), 204);
});

test('a code that no page waits for any more is too old', async () => {
  const { give, take } = await service({ waitFor: 100 });
  const { token, id } = page();
  assert.equal(await give({ id, sealed }, await signIn()), 410);
  await take(token);
  await sleep(250);
  assert.equal(await give({ id, sealed }, await signIn()), 410);
  assert.equal(await take(token), 204);
  // It has its login already.
  assert.equal(await give({ id, sealed }, await signIn()), 200);
  assert.equal(await take(token), sealed);
  assert.equal(await give({ id, sealed }, await signIn()), 410);
});

test('one per code, but the same one may come again', async () => {
  const { give, take } = await service();
  const { token, id } = page();
  await take(token);
  assert.equal(await give({ id, sealed }, await signIn()), 200);
  assert.equal(await give({ id, sealed }, await signIn()), 200);
  assert.equal(await give({ id, sealed: `${sealed}y` }, await signIn()), 409);
  assert.equal(await take(token), sealed);
});

test('nothing that is too large or not what it should be', async () => {
  const { give, take } = await service();
  const { token, id } = page();
  await take(token);
  const bearer = await signIn();
  assert.equal(await give({ id, sealed: 'x'.repeat(5_000) }, bearer), 413);
  // A huge one can be cut off before the answer is read.
  assert.ok([413, 'cut'].includes(await give({ id, sealed: 'x'.repeat(5_000_000) }, bearer).catch(() => 'cut')));
  for (const body of ['', 'null', '[]', '{', { id }, { sealed }, { id, sealed: '' }, { id, sealed: '<b>' }, { id: [id], sealed }, { id: `${id}x`, sealed }, { id: '__proto__', sealed }]) {
    assert.equal(await give(body, bearer), 400);
  }
  assert.equal(await take(token), 204);
});

test('not too many at once', async () => {
  const { give, take } = await service();
  const pages = Array.from({ length: 11 }, page);
  const bearer = await signIn();
  for (const { token } of pages) await take(token);
  const answers = [];
  for (const { id } of pages) answers.push(await give({ id, sealed }, bearer));
  assert.deepEqual(answers, [...Array(10).fill(200), 429]);
  assert.equal(await take(pages[0].token), sealed);
  assert.equal(await give({ id: pages[10].id, sealed }, bearer), 200);
});

test('strangers that ask for a lot do not keep the owner out', async () => {
  const { give, take } = await service();
  for (let i = 0; i < 20; i++) await Promise.all(Array.from({ length: 50 }, () => take(page().token)));
  const { token, id } = page();
  assert.equal(await take(token), 204);
  assert.equal(await give({ id, sealed }, await signIn()), 200);
  assert.equal(await take(token), sealed);
});

test('nor when they stop asking just then', async () => {
  const { give, take } = await service({ waitFor: 1_500 });
  for (let i = 0; i < 20; i++) await Promise.all(Array.from({ length: 50 }, () => take(page().token)));
  await sleep(900);
  const { token, id } = page();
  await take(token);
  await sleep(800);
  assert.equal(await give({ id, sealed }, await signIn()), 200);
  assert.equal(await take(token), sealed);
});

test('the page comes with all its files, and nothing else does', async () => {
  const { base } = await service();
  const seen = new Set();
  async function load(path) {
    if (seen.has(path)) return;
    seen.add(path);
    const answer = await fetch(base + path);
    assert.equal(answer.status, 200, path);
    assert.match(answer.headers.get('content-security-policy'), /default-src 'none'; script-src 'self';.*frame-ancestors 'none'/);
    assert.doesNotMatch(answer.headers.get('content-security-policy'), /unsafe|http|\*/);
    assert.equal(answer.headers.get('cache-control'), 'no-store');
    assert.equal(answer.headers.get('referrer-policy'), 'no-referrer');
    if (!/html|css|javascript/.test(answer.headers.get('content-type'))) return;
    const text = await answer.text();
    for (const [, link] of text.matchAll(/(?:^(?:import|export)\b[^;]*?from |src=|href=|url\()["']([^"']+)["']/gm)) await load(new URL(link, base + path).pathname);
  }
  await load('/');
  assert.ok(seen.has('/lib/@hpke/common/esm/mod.js') && seen.has('/google_sans_flex.ttf') && seen.has('/lib/qrcode-generator/dist/qrcode.mjs'), [...seen].join());
  for (const path of ['/server.mjs', '/package.json', '/page/index.html', '/%2e%2e/server.mjs', '/lib/jose/package.json', '//', '/give', '/constructor']) {
    assert.ok([404, 405].includes((await fetch(base + path)).status), path);
  }
});

test('the log says nothing of all this', async () => {
  const { base } = await service({ isOwner: async () => { throw new Error('secret in a message'); } });
  assert.equal((await fetch(`${base}/give`, { method: 'POST', headers: { authorization: 'Bearer x' }, body: '{}' })).status, 500);
  assert.deepEqual(logged, ['{"severity":"ERROR","message":"Error"}']);
});
