import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { codeOf, newCode, open } from './page/open.js';

const vector = JSON.parse(readFileSync(new URL('vector.json', import.meta.url), 'utf8'));

/** The code of the vector, with its private key as the page would have it. */
async function vectorCode() {
  const point = Buffer.from(vector.code.split('.')[2], 'base64url');
  const jwk = { kty: 'EC', crv: 'P-256', x: point.subarray(1, 33).toString('base64url'), y: point.subarray(33).toString('base64url') };
  const kind = { name: 'ECDH', namedCurve: 'P-256' };
  return codeOf(Buffer.from(vector.token, 'base64url'), {
    publicKey: await crypto.subtle.importKey('jwk', jwk, kind, true, []),
    privateKey: await crypto.subtle.importKey('jwk', { ...jwk, d: vector.privateKey }, kind, false, ['deriveBits']),
  });
}

test('what T encrypted opens in the page', async () => {
  const code = await vectorCode();
  assert.equal(code.text, vector.code);
  assert.deepEqual(await open(code, vector.sealedByT), vector.login);
  assert.deepEqual(await open(code, vector.sealedByPage), vector.login);
});

test('it does not open with another key, for another ID, or after a change', async () => {
  const code = await vectorCode();
  const other = await newCode();
  await assert.rejects(open({ ...code, keys: other.keys }, vector.sealedByT));
  await assert.rejects(open({ ...code, id: other.id }, vector.sealedByT));
  for (const at of [5, 100, 2800]) {
    const changed = vector.sealedByT[at] === 'A' ? 'B' : 'A';
    await assert.rejects(open(code, vector.sealedByT.slice(0, at) + changed + vector.sealedByT.slice(at + 1)));
  }
  await assert.rejects(open(code, ''));
});

test('every code is new, and the token is not in it', async () => {
  const [one, two] = [await newCode(), await newCode()];
  assert.match(one.text, /^T1\.[\w-]{43}\.[\w-]{87}$/);
  assert.notEqual(one.text, two.text);
  assert.ok(!one.text.includes(one.token));
  assert.equal(one.keys.privateKey.extractable, false);
});
