// `node --test .claude/skills/logins/logins.test.mjs`: a real Chrome without a window, made-up pages, and a made-up phone. Needs `npm ci` in backend/share.
import { after, before, test } from 'node:test'
import assert from 'node:assert/strict'
import { execFile, fork } from 'node:child_process'
import { createPublicKey, generateKeyPairSync, verify } from 'node:crypto'
import { existsSync, mkdirSync, mkdtempSync, readFileSync, readdirSync, rmSync, utimesSync } from 'node:fs'
import { createServer } from 'node:http'
import { tmpdir } from 'node:os'
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import { Aes256Gcm, CipherSuite, DhkemP256HkdfSha256, HkdfSha256 } from '../../../backend/share/node_modules/@hpke/core/esm/mod.js'
import { infoFor } from '../../../backend/share/page/open.js'
import { pairText, signed, signedText } from './logins.mjs'

const script = fileURLToPath(new URL('logins.mjs', import.meta.url))
const temp = mkdtempSync(path.join(tmpdir(), 't-logins-test-'))
const env = { ...process.env, TEMP: temp, TMP: temp, TMPDIR: temp, T_AGENT_DEV: '1', T_AGENT_HEADLESS: '1', T_AGENT_KEY: path.join(temp, 'pc-key.pem') }
const LOGIN = { title: 'Harbour', username: 'ana@example.com', password: 'Kite-"1\\é' }

const pages = {
  '/one': '<form><input name=q type=search><label>Email <input name=email></label><input type=password name=pw></form><button onclick="document.querySelector(\'[name=pw]\').type=\'text\'">Show</button>',
  '/plain': '<style>input{caret-color:transparent;font:16px monospace}</style><form><input name=email><input type=password name=pw></form><script>document.forms[0].addEventListener("change",()=>{document.forms[0].pw.type="text"})</script>',
  '/two': '<form onsubmit="location=\'/two-b\';return false"><input name=identifier autocomplete=username></form>',
  '/two-b': '<form><input type=password name=pw></form>',
  '/away': '<form onsubmit="location=\'http://127.0.0.1:8791/two-b\';return false"><input name=identifier></form>',
  '/change': '<form><input type=password><input type=password autocomplete=new-password></form>',
  '/none': '<p>Hello</p>',
  // Keeps what it heard itself, as React does: a value that is only put there would not count.
  '/heard': '<form><input name=user><input type=password name=pw></form><p id=heard></p><script>addEventListener("input",()=>heard.textContent="heard "+document.querySelector("[name=pw]").value.length)</script>',
}
let answer, asked, sites, phone, share

const run = (...args) => new Promise(done => execFile(process.execPath, [script, ...args], { env, timeout: 90_000 }, (error, stdout, stderr) => done({ ok: !error, text: stdout + stderr })))

/** What T on the phone does. */
async function give({ code }, what) {
  const [, id, key] = code.split('.')
  const suite = new CipherSuite({ kem: new DhkemP256HkdfSha256(), kdf: new HkdfSha256(), aead: new Aes256Gcm() })
  const recipientPublicKey = await suite.kem.deserializePublicKey(new Uint8Array(Buffer.from(key, 'base64url')))
  const { enc, ct } = await suite.seal({ recipientPublicKey, info: infoFor(id) }, new TextEncoder().encode(JSON.stringify(what).padEnd(2048)))
  const response = await fetch('http://localhost:8789/give', { method: 'POST', headers: { authorization: `Bearer ${'0'.repeat(64)}` },
    body: JSON.stringify({ id, sealed: Buffer.concat([Buffer.from(enc), Buffer.from(ct)]).toString('base64url') }) })
  assert.equal(response.status, 200)
}

before(async () => {
  share = fork(fileURLToPath(new URL('../../../backend/share/dev.mjs', import.meta.url)), { silent: true })
  await new Promise(done => share.stdout.once('data', done))
  phone = createServer(async (request, response) => {
    asked = JSON.parse(Buffer.concat(await request.toArray()))
    response.end(JSON.stringify({ devices: answer === null ? 0 : 1 }))
    if (answer) await give(asked, answer)
  }).listen(8788)
  sites = createServer((request, response) => response.setHeader('content-type', 'text/html; charset=utf-8').end(pages[request.url] ?? '')).listen(8791)
})
after(async () => {
  await run('close')
  for (const server of [phone, sites]) server.closeAllConnections(), server.close()
  share.kill()
  rmSync(temp, { recursive: true, force: true, maxRetries: 5, retryDelay: 500 })
})

const site = 'http://localhost:8791'
/** Nothing that the program says has any of the login. */
const quiet = ({ text }) => { assert.doesNotMatch(text, /ana@|Kite/); return text }

test('the question is signed, and the code of the PC has its key', () => {
  const { privateKey, publicKey } = generateKeyPairSync('ec', { namedCurve: 'P-256' })
  const question = signed({ site, source: 'Claude', at: 1, code: 'x' }, privateKey)
  assert.ok(verify('sha256', Buffer.from(signedText(question)), publicKey, Buffer.from(question.signature, 'base64url')))
  const [, name, point] = pairText(privateKey, 'Desk').split('.')
  assert.equal(Buffer.from(name, 'base64url').toString(), 'Desk')
  const { x } = publicKey.export({ format: 'jwk' })
  assert.equal(Buffer.from(point, 'base64url').subarray(1, 33).toString('base64url'), x)
})

test('it asks only when the PC is set up, and shows a code for that', async () => {
  answer = LOGIN
  await run('open', `${site}/one`)
  assert.match((await run('login')).text, /not set up/)
  assert.match((await run('pair')).text, /Chrome window/)
  assert.match(readFileSync(env.T_AGENT_KEY, 'utf8'), /PRIVATE KEY/)
})

test('username and password on one page, and nobody reads them', async () => {
  answer = LOGIN
  await run('open', `${site}/one`)
  assert.match(quiet(await run('login', 'Claude')), /Typed: username and password/)
  assert.deepEqual([asked.site, asked.source], [site, 'Claude'])
  const key = createPublicKey(readFileSync(env.T_AGENT_KEY))
  assert.ok(verify('sha256', Buffer.from(signedText(asked)), key, Buffer.from(asked.signature, 'base64url')))
  const page = quiet(await run('read'))
  assert.equal(page.match(/\(filled in\)/g).length, 2)
  // The page's own "show password".
  assert.match(quiet(await run('click', /(\d+) click: Show/.exec(page)[1])), /\(filled in\)/)
})

test('a picture has dots, although the page shows the password', async () => {
  answer = LOGIN
  await run('open', `${site}/plain`)
  const before = readFileSync((await run('shot')).text.trim())
  quiet(await run('login'))
  const one = readFileSync((await run('shot')).text.trim())
  // As long, but with other letters: the picture is the same, so the letters are not in it.
  answer = { ...LOGIN, username: 'ANA@EXAMPLE.COM', password: 'WWWWWWWWW' }
  await run('open', `${site}/plain`)
  quiet(await run('login'))
  assert.ok(!before.equals(one))
  assert.ok(one.equals(readFileSync((await run('shot')).text.trim())))
})

test('the password on a second page', async () => {
  answer = LOGIN
  await run('open', `${site}/two`)
  assert.match(quiet(await run('login')), /Typed: username and password/)
  assert.match(quiet(await run('read')), /two-b[^]*\(filled in\)/)
})

test('a second page at another address gets no password', async () => {
  answer = LOGIN
  await run('open', `${site}/away`)
  assert.match(quiet(await run('login')), /now at http:\/\/127\.0\.0\.1:8791/)
  assert.doesNotMatch((await run('read')).text, /filled in/)
})

test('the page itself hears what was typed', async () => {
  answer = LOGIN
  await run('open', `${site}/heard`)
  quiet(await run('login'))
  assert.match((await run('read')).text, new RegExp(`heard ${LOGIN.password.length}`))
})

test('no login where a password is changed, or without a field, or at an unsafe address', async () => {
  answer = LOGIN
  await run('open', `${site}/change`)
  asked = undefined
  assert.match((await run('login')).text, /more than one password field/)
  await run('open', 'http://127.0.0.1:8791/one')
  assert.match((await run('login')).text, /not a safe address/)
  assert.equal(asked, undefined)
  await run('open', `${site}/none`)
  assert.match(quiet(await run('login')), /no field/)
})

test('the owner refuses, or no phone is set up', async () => {
  await run('open', `${site}/one`)
  answer = { refused: true }
  const no = await run('login')
  assert.deepEqual([no.ok, /refused/.test(no.text)], [false, true])
  assert.doesNotMatch((await run('read')).text, /filled in/)
  answer = null
  assert.match((await run('login')).text, /No phone could be asked/)
})

test('a secret goes to a file without a browser, and no line has it', async () => {
  const folder = path.join(temp, 'secrets')
  answer = LOGIN
  const text = quiet(await run('secret', 'Weather API key', 'Test the forecast'))
  assert.deepEqual([asked.secret, asked.use, asked.site, asked.source], ['Weather API key', 'Test the forecast', undefined, 'Claude'])
  assert.ok(verify('sha256', Buffer.from(signedText(asked)), createPublicKey(readFileSync(env.T_AGENT_KEY)), Buffer.from(asked.signature, 'base64url')))
  const file = name => readFileSync(new RegExp(`^${name}: (.+)$`, 'm').exec(text)[1].trim(), 'utf8')
  assert.deepEqual([file('username'), file('password')], [LOGIN.username, LOGIN.password])
  assert.match((await run('delete')).text, /deleted/)
  assert.deepEqual(readdirSync(folder), [])

  answer = { refused: true }
  assert.match((await run('secret', 'x', 'y')).text, /refused/)
  answer = { ...LOGIN, password: '' }
  assert.match((await run('secret', 'x', 'y')).text, /no password/)
  assert.match((await run('secret', 'x')).text, /Give two texts/)
  assert.deepEqual(readdirSync(folder), [])

  // One that an agent forgot goes with the next command, a new one stays.
  for (const [name, hours] of [['s-old', 2], ['s-new', 0]]) {
    mkdirSync(path.join(folder, name))
    utimesSync(path.join(folder, name), new Date(), new Date(Date.now() - hours * 3_600_000))
  }
  await run('close')
  assert.deepEqual(readdirSync(folder), ['s-new'])
})

test('after it is closed nothing is left, also when the window was closed or Chrome crashed', async () => {
  const work = path.join(temp, 't-agent-browser')
  assert.match((await run('close')).text, /deleted/)
  assert.ok(!existsSync(work))
  await run('open', `${site}/one`)
  const port = readFileSync(path.join(work, 'profile/DevToolsActivePort'), 'utf8').split('\n')[0]
  const browser = new WebSocket((await (await fetch(`http://127.0.0.1:${port}/json/version`)).json()).webSocketDebuggerUrl)
  await new Promise(done => (browser.onopen = done))
  browser.send(JSON.stringify({ id: 1, method: 'Browser.crash' }))
  await new Promise(done => (browser.onclose = done))
  assert.match((await run('login')).text, /not open/)
  assert.ok(!existsSync(work))
  // One that runs and does not answer.
  await run('open', `${site}/one`)
  rmSync(path.join(work, 'profile/DevToolsActivePort'))
  assert.match((await run('close')).text, /deleted/)
  assert.ok(!existsSync(work))
})
