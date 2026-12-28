// Shows a QR code for T, waits for one login, shows that for 30 seconds and forgets it. Nothing is stored: all of it is in the variables below.
import qrcode from 'qrcode-generator';
import { newCode, open } from './open.js';

const SHOWN_FOR = 30_000;
const NEW_CODE_AFTER = 2 * 60_000;
/** You can be choosing a login in T when the next code comes, so the one before it still works for a while. */
const STILL_GOOD_FOR = 60_000;
const ASK_EVERY = 1_500;
/** For a page that somebody left open: it would keep the service busy for good. */
const GIVE_UP_AFTER = 10 * 60_000;
const DOTS = '••••••••';

const byId = (id) => document.getElementById(id);
const say = (id, text) => { if (byId(id).textContent !== text) byId(id).textContent = text; };
const sleep = (ms) => new Promise((done) => setTimeout(done, ms));

/** The codes that T can still answer to, newest first. */
let codes = [];
let login = null;
let shownUntil = 0;
let clock;
/** Something of the login may be in the clipboard. */
let copied = false;

function show(section) {
  for (const id of ['code', 'login', 'over']) byId(id).hidden = id !== section;
}

// Waiting for T

async function start() {
  show('code');
  say('note', 'Making a code…');
  const started = Date.now();
  try {
    while (Date.now() - started < GIVE_UP_AFTER) {
      await renew();
      try {
        const answer = await ask();
        if (answer) return arrived(answer);
        say('note', 'Waiting for T. The code changes every 2 minutes.');
      } catch {
        say('note', 'No connection. This page keeps trying.');
      }
      await sleep(ASK_EVERY);
    }
    end('This page waited for 10 minutes and nothing came.');
  } catch {
    end('This browser cannot make a safe code. Try the newest Chrome, Edge or Firefox.');
  }
}

async function renew() {
  const now = Date.now();
  // Also the newest: this PC can have been asleep.
  codes = codes.filter((code) => now - code.made < NEW_CODE_AFTER + STILL_GOOD_FOR);
  if (codes.length && now - codes[0].made < NEW_CODE_AFTER) return;
  const code = { ...(await newCode()), made: now };
  draw(code.text);
  codes.unshift(code);
}

/** Null when there is nothing yet. */
async function ask() {
  for (const code of codes) {
    const response = await fetch('/take', { headers: { 'T-Token': code.token }, signal: AbortSignal.timeout(15_000) });
    if (response.status === 200) return { code, sealed: (await response.json()).sealed };
    if (response.status !== 204) throw new Error('no answer');
  }
  return null;
}

async function arrived({ code, sealed }) {
  codes = [];
  byId('qr').replaceChildren();
  try {
    login = await open(code, sealed);
  } catch {
    return end('Something came that this page cannot open. Nothing is shown.');
  }
  showLogin();
}

function draw(text) {
  const qr = qrcode(0, 'M');
  qr.addData(text, 'Byte');
  qr.make();
  const size = qr.getModuleCount();
  let dark = '';
  for (let y = 0; y < size; y++) for (let x = 0; x < size; x++) if (qr.isDark(y, x)) dark += `M${x + 4} ${y + 4}h1v1h-1z`;
  const element = (name, attributes) => {
    const made = document.createElementNS('http://www.w3.org/2000/svg', name);
    for (const [key, value] of Object.entries(attributes)) made.setAttribute(key, value);
    return made;
  };
  const svg = element('svg', { viewBox: `0 0 ${size + 8} ${size + 8}`, 'shape-rendering': 'crispEdges' });
  svg.append(element('path', { d: dark }));
  byId('qr').replaceChildren(svg);
}

// The login

function showLogin() {
  shownUntil = Date.now() + SHOWN_FOR;
  say('title', login.title);
  say('username', login.username);
  byId('username-row').hidden = !login.username;
  byId('password-row').hidden = !login.password;
  hidePassword();
  say('copied', '');
  say('clipboard', '');
  tick();
  show('login');
  byId(login.username ? 'copy-username' : 'copy-password').focus();
  // Looks at the time itself: a browser slows down the clock of a page in the background.
  clock = setInterval(tick, 250);
}

function tick() {
  if (!login) return;
  const left = Math.ceil((shownUntil - Date.now()) / 1000);
  if (left <= 0) return end('The login is gone from this page.');
  say('left', `Gone in ${left} second${left === 1 ? '' : 's'}`);
}

function hidePassword(hide = true) {
  say('password', hide ? DOTS : login.password);
  byId('password').classList.toggle('shown', !hide);
  say('show', hide ? 'Show' : 'Hide');
  byId('show').setAttribute('aria-label', hide ? 'Show password' : 'Hide password');
}

async function copy(what) {
  tick();
  const text = login?.[what];
  if (!text) return;
  copied = true;
  try {
    await navigator.clipboard.writeText(text);
    if (login) say('copied', `The ${what} is copied.`);
  } catch {
    if (login) say('copied', `This browser did not let the page copy. ${what === 'password' ? 'Show the password, select it' : 'Select it'} and copy it yourself.`);
  }
  // It can have gone in at the last moment.
  if (!login) forgetClipboard();
}

function wipe() {
  clearInterval(clock);
  login = null;
  codes = [];
  for (const id of ['title', 'username', 'password', 'left', 'copied']) byId(id).textContent = '';
  byId('qr').replaceChildren();
  getSelection()?.removeAllRanges();
}

function end(why) {
  wipe();
  show('over');
  say('why', why);
  byId('again').focus();
  forgetClipboard();
}

/** A page cannot see what is in the clipboard without asking you, so this can also clear something newer: better that than a password that stays. */
async function forgetClipboard() {
  if (!copied || login) return;
  try {
    await navigator.clipboard.writeText('');
    copied = false;
    say('clipboard', 'The clipboard is cleared. If this PC keeps a clipboard history (Windows key + V), delete it there too.');
  } catch {
    say('clipboard', 'What you copied can still be in the clipboard: this browser does not let the page clear it now. Click on this page to clear it, or copy something else.');
  }
}

byId('copy-username').addEventListener('click', () => copy('username'));
byId('copy-password').addEventListener('click', () => copy('password'));
byId('show').addEventListener('click', () => {
  tick();
  if (login) hidePassword(byId('password').classList.contains('shown'));
});
byId('again').addEventListener('click', start);
// Selected and copied by hand.
document.addEventListener('copy', () => { copied ||= Boolean(login); });
// After a sleep of the PC, this can come before the clock.
document.addEventListener('visibilitychange', tick);
addEventListener('focus', tick);
// Browsers only let a page at the clipboard while you look at it, and Firefox only right after a click or a key.
addEventListener('focus', forgetClipboard);
addEventListener('click', forgetClipboard);
addEventListener('keyup', forgetClipboard);
// Going away and back must not bring it back.
addEventListener('pagehide', wipe);
addEventListener('pageshow', (event) => { if (event.persisted) location.reload(); });

start();
