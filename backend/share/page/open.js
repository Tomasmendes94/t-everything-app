// The part of the page that makes a code and opens what T sends for it. Also runs in the tests, without a browser.
import { Aes256Gcm, CipherSuite, DhkemP256HkdfSha256, HkdfSha256 } from '@hpke/core';

const suite = new CipherSuite({ kem: new DhkemP256HkdfSha256(), kdf: new HkdfSha256(), aead: new Aes256Gcm() });
const PUBLIC_KEY = 65; // bytes

/** `text` is for the QR code: the hash of the token, and the key to encrypt with. The token and the other key never leave this page, except the token to take the login. */
export async function newCode() {
  const token = crypto.getRandomValues(new Uint8Array(32));
  // Not even this page can read the private key out of it.
  const keys = await crypto.subtle.generateKey({ name: 'ECDH', namedCurve: 'P-256' }, false, ['deriveBits']);
  return codeOf(token, keys);
}

export async function codeOf(token, keys) {
  const id = base64(await crypto.subtle.digest('SHA-256', token));
  return { id, token: base64(token), keys, text: `T1.${id}.${base64(await crypto.subtle.exportKey('raw', keys.publicKey))}` };
}

/** Throws when it was not made for exactly this code. */
export async function open({ id, keys }, sealed) {
  const bytes = Uint8Array.from(atob(sealed.replaceAll('-', '+').replaceAll('_', '/')), (c) => c.charCodeAt(0));
  const plain = await suite.open({ recipientKey: keys, enc: bytes.slice(0, PUBLIC_KEY), info: infoFor(id) }, bytes.slice(PUBLIC_KEY));
  const { title, username, password } = JSON.parse(new TextDecoder().decode(plain));
  if (![title, username, password].every((text) => typeof text === 'string')) throw new TypeError('not a login');
  return { title, username, password };
}

/** What it is for, as in core/vault/ToPc.kt: each part with its length before it. */
export const infoFor = (id) => new TextEncoder().encode(['T vault 1 to a PC', id].map((part) => `${part.length}:${part}`).join(''));

export const base64 = (bytes) => btoa(String.fromCharCode(...new Uint8Array(bytes))).replaceAll('+', '-').replaceAll('/', '_').replaceAll('=', '');
