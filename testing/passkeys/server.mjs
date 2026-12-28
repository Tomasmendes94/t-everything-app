// The sites for scripts/passkey-test.sh, all from this PC. Every answer of T is checked here with @simplewebauthn/server, which is not in this repo.
// `node server.mjs <folder with node_modules> <key.pem> <certificate.pem> <SHA-256 of the test app's certificate>`
// - http://localhost:8791: a page with buttons, for Chrome (`adb reverse`), and what the page and the test app ask for.
// - https on port 8443: only the assetlinks.json of pier.example.com, which names the test app, and of buoy.example.com, which names another one.
import { readFileSync } from 'node:fs';
import { createServer as http } from 'node:http';
import { createServer as https } from 'node:https';
import { createRequire } from 'node:module';
import { pathToFileURL } from 'node:url';

const [tools, key, cert, app] = process.argv.slice(2);
const lib = await import(pathToFileURL(createRequire(`${tools}/x.js`).resolve('@simplewebauthn/server')).href);

const APP_ORIGIN = `android:apk-key-hash:${Buffer.from(app, 'hex').toString('base64url')}`;
const originOf = (rp) => (rp === 'localhost' ? 'http://localhost:8791' : APP_ORIGIN);
const users = new Map(); // `${rp} ${name}` -> { id, passkeys }
const asked = new Map(); // challenge -> what for

const createOptions = async ({ rp, user, kind }) => {
  const known = users.get(`${rp} ${user}`) ?? { id: crypto.getRandomValues(new Uint8Array(16)), passkeys: [] };
  users.set(`${rp} ${user}`, known);
  const options = await lib.generateRegistrationOptions({
    rpName: 'Jetty', rpID: rp, userName: user, userID: known.id, userDisplayName: `${user.split('.')[0]} of the harbour`,
    supportedAlgorithmIDs: kind === 'rsa' ? [-257] : [-7, -257], authenticatorSelection: { residentKey: 'required', userVerification: 'required' },
    excludeCredentials: kind === 'again' ? known.passkeys.map(({ id }) => ({ id })) : [], extensions: { credProps: true },
  });
  if (kind === 'null') options.user.displayName = null;
  asked.set(options.challenge, { rp, user });
  return options;
};

const getOptions = async ({ rp, user, kind }) => {
  const allow = kind === 'any' ? undefined : kind === 'unknown' ? [{ id: 'AAAAAAAAAAAAAAAAAAAAAA' }] : users.get(`${rp} ${user}`)?.passkeys.map(({ id }) => ({ id }));
  const options = await lib.generateAuthenticationOptions({ rpID: rp, allowCredentials: allow, userVerification: 'required' });
  asked.set(options.challenge, { rp });
  return options;
};

/** What it was asked for, once. */
const taken = (response) => {
  const { challenge } = JSON.parse(Buffer.from(response.response.clientDataJSON, 'base64url'));
  const what = asked.get(challenge);
  asked.delete(challenge);
  if (!what) throw new Error('Not asked for');
  return { ...what, challenge };
};

const created = async (response) => {
  const { rp, user, challenge } = taken(response);
  const { verified, registrationInfo: info } = await lib.verifyRegistrationResponse({
    response, expectedChallenge: challenge, expectedOrigin: originOf(rp), expectedRPID: rp, requireUserVerification: true, supportedAlgorithmIDs: [-7],
  });
  if (!verified) throw new Error('Not verified');
  if (info.fmt !== 'none' || info.aaguid !== '00000000-0000-0000-0000-000000000000') throw new Error('Another attestation');
  if (info.credentialDeviceType !== 'multiDevice' || !info.credentialBackedUp || info.credential.counter !== 0) throw new Error('Not as a passkey that syncs');
  users.get(`${rp} ${user}`).passkeys.push(info.credential);
  return `Made for ${user}`;
};

const signedIn = async (response) => {
  const { rp, challenge } = taken(response);
  const [name, user] = [...users].find(([at, one]) => at.startsWith(`${rp} `) && one.passkeys.some(({ id }) => id === response.id)) ?? [];
  if (!user) throw new Error('Nobody has this passkey');
  if (response.response.userHandle !== Buffer.from(user.id).toString('base64url')) throw new Error('Another user');
  const credential = user.passkeys.find(({ id }) => id === response.id);
  const { verified, authenticationInfo: info } = await lib.verifyAuthenticationResponse({
    response, expectedChallenge: challenge, expectedOrigin: originOf(rp), expectedRPID: rp, credential, requireUserVerification: true,
  });
  if (!verified || !info.userVerified || info.newCounter !== 0) throw new Error('Not verified');
  return `Welcome ${name.split(' ')[1]}`;
};

const page = `<!doctype html><meta name="viewport" content="width=device-width"><title>Jetty</title>
<style>body{font:18px sans-serif;margin:20px}button{display:block;font-size:18px;margin:12px 0;padding:10px;width:85%}</style>
<h2>Jetty</h2><p id="out" role="status">Ready</p>
<button onclick="make('new')">Make a passkey</button><button onclick="make('again')">Make another one</button><button onclick="make('rsa')">Make an RSA one</button>
<button onclick="use('any')">Sign in</button><button onclick="use('mine')">Sign in as this user</button><button onclick="use('unknown')">Sign in with a lost one</button>
<script>
const rp = 'localhost', user = new URLSearchParams(location.search).get('who') + '.harbour@example.com';
const ask = async (path, body) => { const answer = await fetch(path, { method: 'POST', body: JSON.stringify(body) }); if (!answer.ok) throw new Error(await answer.text()); return answer; };
const show = async (work) => { out.textContent = 'Busy'; try { out.textContent = await work(); } catch (e) { out.textContent = 'Error: ' + (e.name === 'Error' ? e.message : e.name); ask('/shown', out.textContent); } };
const make = (kind) => show(async () => {
  const publicKey = PublicKeyCredential.parseCreationOptionsFromJSON(await (await ask('/create', { rp, user, kind })).json());
  return (await ask('/created', (await navigator.credentials.create({ publicKey })).toJSON())).text();
});
const use = (kind) => show(async () => {
  const publicKey = PublicKeyCredential.parseRequestOptionsFromJSON(await (await ask('/get', { rp, user, kind })).json());
  return (await ask('/got', (await navigator.credentials.get({ publicKey })).toJSON())).text();
});
</script>`;

const posts = { '/create': createOptions, '/created': created, '/get': getOptions, '/got': signedIn, '/shown': (text) => `The page shows ${text}` };
http((request, response) => {
  let body = '';
  request.on('data', (part) => { body += part; });
  request.on('end', async () => {
    if (request.method === 'GET') return response.writeHead(200, { 'content-type': 'text/html; charset=utf-8' }).end(page);
    try {
      const answer = await posts[request.url](JSON.parse(body));
      response.writeHead(200).end(typeof answer === 'string' ? answer : JSON.stringify(answer));
      if (typeof answer === 'string') console.log(answer);
    } catch (e) {
      console.log(`Refused: ${e.message}`);
      response.writeHead(400).end(`Refused: ${e.message}`);
    }
  });
}).listen(8791, '127.0.0.1');

https({ key: readFileSync(key), cert: readFileSync(cert) }, (request, response) => {
  const host = (request.headers.host ?? '').split(':')[0];
  const names = { 'pier.example.com': 'com.example.jetty', 'buoy.example.com': 'com.example.other' }[host];
  console.log(`Asked: ${host}${request.url}`);
  if (request.url !== '/.well-known/assetlinks.json' || !names) return response.writeHead(404).end();
  response.writeHead(200, { 'content-type': 'application/json' }).end(JSON.stringify([{
    relation: ['delegate_permission/common.get_login_creds'],
    target: { namespace: 'android_app', package_name: names, sha256_cert_fingerprints: [app.toUpperCase().match(/../g).join(':')] },
  }]));
}).listen(8443, '127.0.0.1');
console.log('ready');
