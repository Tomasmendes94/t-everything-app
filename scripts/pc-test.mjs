// The PC in scripts/pc-test.sh: the service of backend/share, and real browsers with its page. Listens on this PC only, and runs the JavaScript that it
// is sent, with `pc` (below) in it. Playwright, jsqr and pngjs come from the folder in T_PC_TOOLS, not from this repo.
import assert from 'node:assert/strict';
import { fork } from 'node:child_process';
import { writeFileSync } from 'node:fs';
import { createServer } from 'node:http';
import { createRequire } from 'node:module';
import { pathToFileURL } from 'node:url';
import { CipherSuite, DhkemP256HkdfSha256, HkdfSha256, Aes256Gcm } from '../backend/share/node_modules/@hpke/core/esm/mod.js';
import qrcode from '../backend/share/node_modules/qrcode-generator/dist/qrcode.mjs';
import { infoFor } from '../backend/share/page/open.js';

const tools = createRequire(pathToFileURL(`${process.env.T_PC_TOOLS}/x.js`));
const playwright = tools('playwright');
const jsQR = tools('jsqr');
const { PNG } = tools('pngjs');
const SITE = 'http://localhost:8789';

// `npm run dev`, with a way to look in its memory from outside.
let log = '';
const service = fork('backend/share/dev.mjs', {
  silent: true,
  execArgv: ['--import', 'data:text/javascript,import v8 from "node:v8";process.on("message",(file)=>process.send(v8.writeHeapSnapshot(file)))'],
});
for (const stream of [service.stdout, service.stderr]) stream.on('data', (text) => { log += text; });
process.on('exit', () => service.kill());

/** With white to the right and below: a chair stands there, in the room that the camera of the emulator sees. */
function onWall(path, code) {
  const wall = new PNG({ width: Math.round(code.width * 1.25), height: Math.round(code.height * 1.25) });
  wall.data.fill(255);
  PNG.bitblt(code, wall, 0, 0, code.width, code.height, 0, 0);
  writeFileSync(path, PNG.sync.write(wall));
}

const pc = {
  log: () => log,
  /** All that the service has in its memory. */
  heap: (file) => new Promise((done) => service.once('message', done).send(file)),

  /** A browser with the page. `real`: 'chrome' or 'msedge', as installed on this PC. */
  async open({ browser = 'chromium', real, width = 1280, height = 800, clock = false } = {}) {
    await pc.close();
    pc.browser = await playwright[browser].launch({ channel: real });
    pc.context = await pc.browser.newContext({ viewport: { width, height } });
    pc.page = await pc.context.newPage();
    pc.problems = [];
    // Firefox asks for an icon by itself, and the page allows no pictures.
    pc.page.on('console', (message) => message.type() === 'error' && !message.text().includes('/favicon.ico') && pc.problems.push(message.text()));
    pc.page.on('pageerror', (e) => pc.problems.push(e.message));
    if (clock) await pc.page.clock.install();
    await pc.page.goto(SITE);
    await pc.page.waitForSelector('#qr svg');
  },
  close: async () => pc.browser?.close(),

  text: () => pc.page.innerText('body'),
  /** All of the page, also what does not show. */
  html: () => pc.page.evaluate(() => document.documentElement.outerHTML + document.title + getSelection()),
  shot: (path) => pc.page.screenshot({ path, fullPage: true }),
  /** The code as the page draws it. */
  qr: async (path) => onWall(path, PNG.sync.read(await pc.page.locator('#qr').screenshot())),

  /** What a camera reads. */
  async code() {
    const { data, width, height } = PNG.sync.read(await pc.page.locator('#qr').screenshot());
    return jsQR(new Uint8ClampedArray(data), width, height).data;
  },

  /** What T does. The status of the answer. */
  async give(text, login) {
    const [, id, key] = text.split('.');
    const suite = new CipherSuite({ kem: new DhkemP256HkdfSha256(), kdf: new HkdfSha256(), aead: new Aes256Gcm() });
    const recipientPublicKey = await suite.kem.deserializePublicKey(new Uint8Array(Buffer.from(key, 'base64url')));
    const { enc, ct } = await suite.seal({ recipientPublicKey, info: infoFor(id) }, new TextEncoder().encode(JSON.stringify(login).padEnd(2048)));
    const part = (json) => Buffer.from(JSON.stringify(json)).toString('base64url');
    const answer = await fetch(`${SITE}/give`, {
      method: 'POST',
      headers: { authorization: `Bearer ${part({ alg: 'none' })}.${part({ email: 'owner@example.com' })}.` },
      body: JSON.stringify({ id, sealed: Buffer.concat([Buffer.from(enc), Buffer.from(ct)]).toString('base64url') }),
    });
    return answer.status;
  },

  /** Any QR code, as a picture. */
  picture(file, text) {
    const qr = qrcode(0, 'M');
    qr.addData(text);
    qr.make();
    const size = qr.getModuleCount() + 8;
    const png = new PNG({ width: size * 8, height: size * 8 });
    for (let i = 0; i < png.data.length / 4; i++) {
      const [x, y] = [i % png.width, Math.floor(i / png.width)].map((at) => Math.floor(at / 8) - 4);
      const inside = Math.min(x, y) >= 0 && Math.max(x, y) < size - 8;
      png.data.fill(inside && qr.isDark(y, x) ? 0 : 255, i * 4, i * 4 + 3);
      png.data[i * 4 + 3] = 255;
    }
    onWall(file, png);
  },
};

/** The page by itself, with the keyboard only. Throws what is wrong. */
pc.check = async (options) => {
  const firefox = options.browser === 'firefox';
  const login = { title: '<img src=x onerror=alert(1)> Harbour', username: 'ana.harbour@example.com', password: 'Kite-Lantern-1' };
  const secrets = /harbour|Kite-Lantern/i;
  const press = async (label) => {
    for (let i = 0; i < 6; i++) {
      if (await pc.page.evaluate(() => document.activeElement.getAttribute('aria-label') ?? document.activeElement.textContent) === label) return pc.page.keyboard.press('Enter');
      await pc.page.keyboard.press('Tab');
    }
    throw new Error(`no way to ${label} with the keyboard`);
  };
  // Firefox lets no test read it.
  const inClipboard = async (text) => firefox || assert.equal(await pc.page.evaluate(() => navigator.clipboard.readText()), text);

  await pc.open(options);
  if (!firefox) await pc.context.grantPermissions(['clipboard-read', 'clipboard-write'], { origin: SITE });
  await pc.page.waitForResponse('**/take');
  assert.equal(await pc.give(await pc.code(), login), 200);
  await pc.page.waitForSelector('#login:not([hidden])');
  const arrived = Date.now();
  assert.match(await pc.text(), /<img src=x onerror=alert\(1\)> Harbour/);
  assert.doesNotMatch(await pc.html(), /Kite-Lantern/, 'the password is there before you ask for it');
  await press('Copy username');
  await pc.page.getByText('The username is copied.').waitFor();
  await inClipboard(login.username);
  await press('Show password');
  assert.match(await pc.text(), /Kite-Lantern-1/);
  await press('Copy password');
  await pc.page.getByText('The password is copied.').waitFor();
  await inClipboard(login.password);

  // When Playwright looks in the page, Firefox takes that for a click. So nobody looks while the time runs out.
  await new Promise((done) => setTimeout(done, arrived + 27_000 - Date.now()));
  if (firefox) await new Promise((done) => setTimeout(done, 5_000));
  else assert.match(await pc.text(), /Gone in \d second/);
  await pc.page.waitForSelector('#over:not([hidden])', { timeout: 5_000 });
  assert.ok(Date.now() - arrived < 33_500, 'it was there for too long');
  assert.doesNotMatch(await pc.html(), secrets, 'something is left in the page');
  if (firefox) {
    await pc.page.getByText('What you copied can still be in the clipboard').waitFor();
    await pc.page.mouse.click(5, 5);
  }
  await pc.page.getByText('The clipboard is cleared.').waitFor();
  await inClipboard('');
  assert.deepEqual(await pc.page.evaluate(() => [localStorage.length, sessionStorage.length, document.cookie]), [0, 0, '']);

  if (!firefox) assert.equal(await pc.page.evaluate(() => document.activeElement.textContent), 'New code');
  await press('New code');
  await pc.page.waitForSelector('#code:not([hidden]) svg');
  await pc.page.waitForResponse('**/take');
  assert.equal(await pc.give(await pc.code(), login), 200);
  await pc.page.waitForSelector('#login:not([hidden])');
  // Away and back.
  await pc.page.goto('about:blank');
  await pc.page.goBack();
  await pc.page.waitForSelector('#qr svg');
  assert.doesNotMatch(await pc.html(), secrets, 'it came back');
  assert.deepEqual(pc.problems, []);
  return 'good';
};

/** How long a code is good, with a clock that runs ahead. */
pc.checkCodes = async () => {
  await pc.open({ clock: true });
  const pass = async (ms) => { await pc.page.clock.runFor(ms); await pc.page.waitForTimeout(500); };
  await pass(2_000);
  const first = await pc.code();
  await pass(121_000);
  await pass(2_000);
  assert.notEqual(await pc.code(), first);
  assert.equal(await pc.give(first, { title: 'Harbour', username: '', password: 'Kite-Lantern-1' }), 200, 'the code before this one does not work any more');
  await pass(2_000);
  await pass(2_000);
  assert.match(await pc.text(), /Harbour/);
  assert.doesNotMatch(await pc.text(), /Username/);
  await pass(31_000);
  assert.match(await pc.text(), /The login is gone/);

  await pc.page.getByText('New code').click();
  await pass(2_000);
  const other = await pc.code();
  for (let i = 0; i < 20; i++) await pass(10_000);
  await new Promise((done) => setTimeout(done, 16_000)); // the clock of the service is a real one
  assert.equal(await pc.give(other, { title: '', username: '', password: 'x' }), 410, 'after three minutes it still works');
  for (let i = 0; i < 45; i++) await pass(10_000);
  assert.match(await pc.text(), /waited for 10 minutes/);
  assert.doesNotMatch(await pc.html(), /<svg/);
  return 'good';
};

/** The PC slept: its time went on, but no timer of the page ran. */
pc.checkSleep = async () => {
  const later = async (ms) => {
    const now = await pc.page.evaluate(() => Date.now());
    await pc.page.clock.pauseAt(now + 1_000); // not in its past, also when this PC is slow
    await pc.page.clock.setSystemTime(now + ms);
  };
  for (const button of ['show', 'copy-password']) {
    await pc.open({ clock: true });
    await pc.page.waitForResponse('**/take');
    assert.equal(await pc.give(await pc.code(), { title: 'Harbour', username: '', password: 'Kite-Lantern-1' }), 200);
    await pc.page.waitForSelector('#login:not([hidden])');
    await later(40_000);
    await pc.page.evaluate((id) => document.getElementById(id).click(), button);
    assert.match(await pc.text(), /The login is gone/, `${button} still works after its time`);
    assert.doesNotMatch(await pc.html(), /harbour|Kite-Lantern/i);
  }

  await pc.open({ clock: true });
  await pc.page.waitForResponse('**/take');
  const old = await pc.code();
  await later(6 * 60_000);
  await pc.page.clock.resume();
  await pc.page.waitForTimeout(3_000);
  assert.notEqual(await pc.code(), old);
  assert.equal(await pc.give(old, { title: 'Harbour', username: '', password: 'Kite-Lantern-1' }), 200);
  await pc.page.waitForTimeout(4_000);
  assert.match(await pc.text(), /Waiting for T/, 'a code from before the sleep still works');
  return 'good';
};

/** No part of the page has to be scrolled to the side. Pictures of the page go to `folder`. */
pc.checkSizes = async (folder) => {
  for (const [name, width, height] of [['wide', 1280, 800], ['narrow', 320, 568]]) {
    await pc.open({ width, height });
    await pc.context.grantPermissions(['clipboard-read', 'clipboard-write'], { origin: SITE });
    const look = async (what) => {
      assert.ok(await pc.page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), `${what} is too wide at ${width}`);
      await pc.shot(`${folder}/page-${name}-${what}.png`);
    };
    await pc.page.getByText('Waiting for T').waitFor();
    await look('1-code');
    const login = { title: 'Harbour Library', username: 'ana.harbour.with.a.long.name@library.example.com', password: 'Kite-Lantern-1-and-a-very-long-rest-of-it' };
    assert.equal(await pc.give(await pc.code(), login), 200);
    await pc.page.waitForSelector('#login:not([hidden])');
    await look('2-login');
    await pc.page.getByLabel('Show password').click();
    await pc.page.getByLabel('Copy password').click();
    await pc.page.getByText('The password is copied.').waitFor();
    await look('3-shown');
    await pc.page.waitForSelector('#over:not([hidden])', { timeout: 40_000 });
    await pc.page.getByText('The clipboard is cleared.').waitFor();
    await look('4-after');
  }
  return 'good';
};

const run = Object.getPrototypeOf(async () => {}).constructor;
createServer(async (request, response) => {
  const chunks = [];
  for await (const chunk of request) chunks.push(chunk);
  try {
    if (request.url === '/stop') {
      await pc.close();
      response.end();
      process.exit();
    }
    const answer = await new run('pc', 'page', Buffer.concat(chunks).toString('utf8'))(pc, pc.page);
    response.end(typeof answer === 'string' ? answer : JSON.stringify(answer) ?? '');
  } catch (e) {
    response.writeHead(500).end(`${e.message}`);
  }
}).listen(8790, '127.0.0.1', () => console.log('ready'));
