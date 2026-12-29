// A separate, temporary Chrome for an agent, that gets a login from T on the owner's phone and types it itself. SKILL.md says when to run what.
// It never prints a username or a password. What "read" and "shot" show of a page can be private.
import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import { createPrivateKey, createPublicKey, generateKeyPairSync, sign } from 'node:crypto'
import { spawn, spawnSync } from 'node:child_process'
import { fileURLToPath, pathToFileURL } from 'node:url'

const HERE = path.dirname(fileURLToPath(import.meta.url))
const SHARE = path.resolve(HERE, '../../../backend/share')
const COMMANDS = 'pair | open <address> | login [who asks] | read | click <number> | fill <number> <text> | key <name> | shot | where | close | secret <name> <what for> | delete'
const PATIENCE = 230_000 // T takes a question for 4 minutes
const sleep = ms => new Promise(done => setTimeout(done, ms))

// ---- the question. pc/Agents.kt reads it.

/** Each part with its length before it, so that no two questions have the same text. */
export const signedText = ({ site, secret, use, source, at, code }) => [...(site ? ['T vault 1 asks for a login', site] : ['T vault 1 asks for a secret', secret, use]), source, String(at), code].map(part => `${part.length}:${part}`).join('')

export const signed = (question, key) => ({ ...question, signature: sign('sha256', Buffer.from(signedText(question)), key).toString('base64url') })

/** For the QR code: the name of this PC, and the public key as a point. */
export function pairText(key, name) {
  const { x, y } = createPublicKey(key).export({ format: 'jwk' })
  const point = Buffer.concat([Buffer.from([4]), Buffer.from(x, 'base64url'), Buffer.from(y, 'base64url')])
  return `TA1.${Buffer.from(name.slice(0, 40)).toString('base64url')}.${point.toString('base64url')}`
}

/** Says who asks, and opens nothing. In the folder of the owner, outside every repository. */
function pcKey(make = false) {
  const file = process.env.T_AGENT_KEY ?? path.join(os.homedir(), '.t-agent', 'pc-key.pem')
  if (!fs.existsSync(file)) {
    if (!make) throw Error('This PC is not set up in T yet. Run "pair".')
    fs.mkdirSync(path.dirname(file), { recursive: true })
    fs.writeFileSync(file, generateKeyPairSync('ec', { namedCurve: 'P-256' }).privateKey.export({ type: 'pkcs8', format: 'pem' }), { flag: 'wx', mode: 0o600 })
  }
  return createPrivateKey(fs.readFileSync(file))
}

/** The addresses of T's two services, and the key for the first. T_AGENT_DEV: those of `npm run dev`. */
function services() {
  if (process.env.T_AGENT_DEV) return { agent: 'http://localhost:8788', headers: { authorization: 'Bearer code' }, share: 'http://localhost:8789' }
  const home = os.homedir()
  const t = [process.env.CLAUDE_CONFIG_DIR, path.join(home, '.claude-personal'), home].filter(Boolean).map(folder => path.join(folder, '.claude.json'))
    .filter(file => fs.existsSync(file)).map(file => JSON.parse(fs.readFileSync(file, 'utf8')).mcpServers?.t).find(Boolean)
  if (!t) throw Error('The MCP server "t" is not set up in Claude Code.')
  const agent = t.url.replace(/\/mcp$/, '')
  return { agent, headers: t.headers, share: agent.replace('//t-agent-', '//t-share-') }
}

/** Asks for a login for the page at { site }, or for { secret, use }: its name and what it is for. Waits until the owner approves or refuses it. */
export async function ask(what, source) {
  const { newCode, open } = await import(pathToFileURL(path.join(SHARE, 'page/open.js')))
  const { agent, headers, share } = services()
  const code = await newCode()
  const take = () => fetch(`${share}/take`, { headers: { 'T-Token': code.token }, signal: AbortSignal.timeout(15_000) })
  const first = await take() // T only gives something to who is waiting for it
  if (first.status !== 204) throw Error(`The service between T and this PC answered ${first.status}.`)
  const response = await fetch(`${agent}/ask_login`, { method: 'POST', headers: { ...headers, 'content-type': 'application/json' },
    body: JSON.stringify(signed({ ...what, source, at: Date.now(), code: code.text }, pcKey())), signal: AbortSignal.timeout(30_000) })
  const answer = await response.json().catch(() => ({}))
  if (!response.ok) throw Error(`T refused the question: ${answer.error ?? response.status}`)
  if (!answer.devices) throw Error('No phone could be asked. Is this PC set up in T: Passwords > settings > Logins for agents?')
  console.log(`Asked on the phone for ${what.site ? `a login for ${what.site}` : `“${what.secret}”`}. Waiting for the owner…`)
  for (const end = Date.now() + PATIENCE; Date.now() < end; await sleep(1500)) {
    const got = await take().catch(() => null) // the next one can work again
    if (got?.status !== 200) continue
    const { sealed } = await got.json().catch(() => null) ?? {}
    if (typeof sealed !== 'string') throw Error('The service between T and this PC gave a wrong answer.')
    try {
      return await open(code, sealed)
    } catch (error) {
      // It opened, so it is from T, but there is no login in it.
      if (error instanceof TypeError) throw Error('The owner refused. Do not ask again without a word from the owner.')
      throw Error('Something came that does not open.')
    }
  }
  throw Error('No answer from the phone within 4 minutes. Ask the owner before you try again.')
}

// ---- in the page

/**
 * Runs inside the page, in a world of its own. Looks at the address and types in the same moment, so that the page cannot become another one in between.
 * Gives back what happened, never what was typed.
 */
export function typeLogin(origin, username, password) {
  if (location.origin !== origin) return { at: location.origin }
  const all = [...document.querySelectorAll('input')].filter(e => !e.disabled && !e.readOnly && e.checkVisibility({ visibilityProperty: true, opacityProperty: true }) && e.getBoundingClientRect().width > 8)
  const secrets = all.filter(e => e.type === 'password' && e.autocomplete !== 'one-time-code')
  if (secrets.length > 1 || secrets.some(e => e.autocomplete === 'new-password')) return { several: true }
  const [secret] = secrets
  const texts = all.filter(e => ['text', 'email', 'tel'].includes(e.type) && !/search|one-time-code/.test(`${e.autocomplete} ${e.name} ${e.role}`))
  const near = secret ? texts.filter(e => e.form === secret.form && e.compareDocumentPosition(secret) & Node.DOCUMENT_POSITION_FOLLOWING) : texts
  const user = near.find(e => /username|email/.test(e.autocomplete)) ?? near.findLast(e => e.type === 'email' || /user|login|mail|account|identifier/i.test(`${e.name} ${e.id}`))
    ?? (secret ? near.at(-1) : near.length === 1 ? near[0] : undefined)
  const put = (field, text) => {
    field.focus()
    field.value = text
    field.dataset.tLogin = '1' // "read" leaves it out, also when the page shows the password
    field.dispatchEvent(new InputEvent('input', { bubbles: true, composed: true, inputType: 'insertText' }))
    field.dispatchEvent(new Event('change', { bubbles: true }))
    return field.value === text
  }
  const done = { username: false, password: false }
  if (user && username && !(secret && user.value === username)) done.username = put(user, username)
  if (secret && password) done.password = put(secret, password)
  return done
}

/** What the page says and what can be clicked or filled in, each with a number. Nothing that was typed from a login. */
export function readPage() {
  const short = (text, max) => (text ?? '').trim().replace(/\s+/g, ' ').slice(0, max)
  document.querySelectorAll('[data-t-number]').forEach(e => e.removeAttribute('data-t-number'))
  const things = [...document.querySelectorAll('a, button, select, textarea, input:not([type=hidden]), [role=button], [role=link], [role=tab]')].filter(e => e.checkVisibility()).map((e, i) => {
    e.dataset.tNumber = i + 1
    const button = ['submit', 'button', 'image'].includes(e.type)
    if (e.tagName === 'SELECT') return `${i + 1} choice: ${[...e.options].map(o => (o.selected ? '*' : '') + short(o.text, 60)).join(' / ')}`
    if (e.tagName === 'TEXTAREA' || (e.tagName === 'INPUT' && !button)) {
      const secret = e.type === 'password' || e.dataset.tLogin
      const value = ['checkbox', 'radio'].includes(e.type) ? e.checked : secret ? (e.value ? '(filled in)' : '') : short(e.value, 60)
      return `${i + 1} ${e.type}: ${value} (${short(e.labels?.[0]?.innerText || e.placeholder || e.ariaLabel || e.name || e.id, 60)})`
    }
    return `${i + 1} click: ${short(e.innerText || e.value || e.ariaLabel || e.title, 80) || '(no text)'}`
  })
  return `${location.origin}${location.pathname}\n\n${document.body.innerText.replace(/[ \t]+/g, ' ').replace(/\n\s*\n+/g, '\n').trim()}\n\n${things.join('\n')}`
}

// ---- Chrome

const work = path.join(os.tmpdir(), 't-agent-browser')
const profile = path.join(work, 'profile')
const portFile = path.join(profile, 'DevToolsActivePort')

const alive = async () => fs.existsSync(portFile) && fetch(`http://127.0.0.1:${fs.readFileSync(portFile, 'utf8').split('\n')[0]}/json/version`).then(answer => answer.ok, () => false)

/** For a Chrome that hangs. Only the one with this folder, never the owner's own. */
const stopChrome = () => spawnSync('powershell.exe', ['-NoProfile', '-Command',
  `Get-CimInstance Win32_Process -Filter "name='chrome.exe'" | Where-Object { "$($_.CommandLine)".Contains($env:T_AGENT_PROFILE) } | ForEach-Object { Stop-Process -Force -Id $_.ProcessId -ErrorAction SilentlyContinue }`],
{ env: { ...process.env, T_AGENT_PROFILE: profile }, windowsHide: true })

/** With everything that is signed in. Only this program puts something there. */
async function forget() {
  for (let i = 0; i < 80 && fs.existsSync(work); i++) {
    if (i === 10) stopChrome()
    try { fs.rmSync(work, { recursive: true, force: true }) } catch { await sleep(500) } // Chrome still lets go of its files
  }
  if (fs.existsSync(work)) throw Error(`Could not delete ${work}. Delete it yourself: it can have what was signed in.`)
}

async function startChrome() {
  fs.mkdirSync(profile, { recursive: true })
  // T has the logins: Chrome must not offer to save one.
  fs.mkdirSync(path.join(profile, 'Default'))
  fs.writeFileSync(path.join(profile, 'Default/Preferences'), JSON.stringify({ credentials_enable_service: false, profile: { password_manager_enabled: false } }))
  const chrome = process.env.CHROME ?? 'C:/Program Files/Google/Chrome/Application/chrome.exe'
  spawn(chrome, ['--remote-debugging-port=0', `--user-data-dir=${profile}`, '--no-first-run', '--no-default-browser-check', '--window-size=1400,950',
    ...(process.env.T_AGENT_HEADLESS ? ['--headless=new'] : []), 'about:blank'], { detached: true, stdio: 'ignore' }).unref()
  for (let i = 0; i < 60 && !(fs.existsSync(portFile) && fs.readFileSync(portFile, 'utf8').includes('\n')); i++) await sleep(250)
  if (!fs.existsSync(portFile)) throw Error('Chrome did not start.')
  await sleep(500)
}

/** The page in front. */
async function connect() {
  const port = fs.readFileSync(portFile, 'utf8').split('\n')[0]
  const tabs = await (await fetch(`http://127.0.0.1:${port}/json`)).json()
  const tab = tabs.find(one => one.type === 'page' && !one.url.startsWith('chrome'))
    ?? await (await fetch(`http://127.0.0.1:${port}/json/new?about:blank`, { method: 'PUT' })).json()
  const socket = new WebSocket(tab.webSocketDebuggerUrl)
  await new Promise(done => (socket.onopen = done))
  let id = 0
  const waiting = new Map()
  socket.onmessage = ({ data }) => {
    const message = JSON.parse(data)
    waiting.get(message.id)?.(message)
    waiting.delete(message.id)
  }
  const send = (method, params = {}) => new Promise((done, fail) => {
    waiting.set(++id, ({ result, error }) => error ? fail(Error(`Chrome: ${error.message}`)) : done(result))
    socket.send(JSON.stringify({ id, method, params }))
  })
  await send('Page.enable')
  await send('Page.bringToFront')
  await send('Emulation.setFocusEmulationEnabled', { enabled: true })
  /** Runs [run] in the page as it is now, where the page's own scripts cannot get at it. An address that changes meanwhile ends it. */
  async function inPage(run, ...args) {
    const { frameTree } = await send('Page.getFrameTree')
    const { executionContextId } = await send('Page.createIsolatedWorld', { frameId: frameTree.frame.id, worldName: 'T' })
    const { result, exceptionDetails } = await send('Runtime.callFunctionOn', { functionDeclaration: String(run), executionContextId, returnByValue: true, arguments: args.map(value => ({ value })) })
    if (exceptionDetails) throw Error('The page gave an error.') // its text could quote what was typed
    return result.value
  }
  const loaded = async () => {
    await sleep(1000)
    for (const end = Date.now() + 30_000; Date.now() < end; await sleep(300)) if (await inPage(() => document.readyState === 'complete').catch(() => false)) break
    await sleep(700)
  }
  const key = async name => {
    const code = { Enter: 13, Tab: 9, Escape: 27 }[name]
    if (!code) throw Error('A key is Enter, Tab or Escape.')
    await send('Input.dispatchKeyEvent', { type: 'keyDown', key: name, code: name, windowsVirtualKeyCode: code, ...(name === 'Enter' && { text: '\r' }) })
    await send('Input.dispatchKeyEvent', { type: 'keyUp', key: name, code: name, windowsVirtualKeyCode: code })
  }
  return { send, inPage, loaded, key }
}

async function login({ inPage, loaded, key }, source) {
  const origin = await inPage(() => location.origin)
  if (!/^https:|^http:\/\/localhost(:|$)/.test(origin)) throw Error(`${origin} is not a safe address for a password.`)
  const before = await inPage(typeLogin, origin, '', '')
  if (before.several) throw Error('This page has more than one password field, or one for a new password. A login does not go in there.')
  const got = await ask({ site: origin }, source)
  let done = await inPage(typeLogin, origin, got.username, got.password)
  if (done.username && !done.password && got.password) { // the password is on the next page
    console.log('Typed the username. Going to the password…')
    await key('Enter')
    for (const end = Date.now() + 20_000; Date.now() < end && !done.password && !done.at && !done.several;) {
      await sleep(700)
      done = await inPage(typeLogin, origin, '', got.password).catch(() => done) // between two pages
    }
    done = { ...done, username: true }
  }
  await loaded()
  if (done.at) throw Error(`The page is now at ${done.at}, and the login was for ${origin}. The password was not typed. Run "login" again if this address is right.`)
  if (done.several) throw Error('The page now has more than one password field. The password was not typed.')
  if (!done.username && !done.password) throw Error('There is no field for a username or a password on this page. Nothing was typed.')
  console.log(`Typed: ${[done.username && 'username', done.password && 'password'].filter(Boolean).join(' and ')}. Nothing was sent yet: look with "read", then click the button.`)
}

// ---- a secret in a file, for a key of an API

const secrets = path.resolve(path.dirname(process.env.T_AGENT_KEY ?? path.join(os.homedir(), '.t-agent', 'x')), 'secrets')
const HOUR = 3_600_000

/** All of them, or only those that an agent forgot. */
function deleteSecrets(age = 0) {
  if (!fs.existsSync(secrets)) return
  for (const one of fs.readdirSync(secrets)) {
    const folder = path.join(secrets, one)
    if (Date.now() - fs.statSync(folder).mtimeMs >= age) fs.rmSync(folder, { recursive: true, force: true })
  }
}

/** Only says where it is: what a program prints ends up in the chat. */
async function secret(name, use) {
  const got = await ask({ secret: name, use }, 'Claude')
  if (!got.password) throw Error('That login has no password in T. Nothing was saved.')
  fs.mkdirSync(secrets, { recursive: true })
  const folder = fs.mkdtempSync(path.join(secrets, 's-'))
  // An agent can be stopped before it deletes this.
  const later = `const fs = require('fs'), end = Date.now() + ${HOUR}
    setInterval(() => { if (!fs.existsSync(process.argv[1])) process.exit(); if (Date.now() > end) fs.rmSync(process.argv[1], { recursive: true, force: true }) }, 5000)`
  spawn(process.execPath, ['-e', later, folder], { detached: true, stdio: 'ignore', windowsHide: true, cwd: os.homedir() }).unref()
  for (const part of ['username', 'password']) {
    if (!got[part]) continue
    const file = path.join(folder, part)
    fs.writeFileSync(file, got[part], { mode: 0o600 })
    console.log(`${part}: ${file}`)
  }
  console.log('Use it from the file and do not print it. Then run "delete". After an hour it is deleted anyway.')
}

async function pair({ send }) {
  const { default: qrcode } = await import(pathToFileURL(path.join(SHARE, 'node_modules/qrcode-generator/dist/qrcode.mjs')))
  const qr = qrcode(0, 'M')
  qr.addData(pairText(pcKey(true), os.hostname()), 'Byte')
  qr.make()
  const page = `<!DOCTYPE html><title>T</title><body style="font:20px system-ui;text-align:center"><p>In T: Passwords &gt; settings &gt; Logins for agents &gt; Set up. Scan this code.</p>${qr.createSvgTag({ cellSize: 8, margin: 32 })}`
  const { frameTree } = await send('Page.getFrameTree')
  await send('Page.setDocumentContent', { frameId: frameTree.frame.id, html: page })
  console.log('The code is in the Chrome window. The owner scans it in T: Passwords > settings > Logins for agents > Set up.')
}

async function main([command, ...args]) {
  if (!COMMANDS.split(' | ').some(one => one.split(' ')[0] === command)) throw Error(COMMANDS)
  if (command === 'delete') {
    deleteSecrets()
    return console.log('Every secret from T is deleted from this PC.')
  }
  deleteSecrets(HOUR)
  if (command === 'secret') {
    if (args.length !== 2 || !args[0].trim() || !args[1].trim()) throw Error('Give two texts: secret "<name>" "<what for>"')
    return secret(...args)
  }
  if (command === 'open' && !/^https?:\/\//.test(args[0] ?? '')) throw Error('Give the whole address, with https://')
  if (!await alive()) {
    await forget() // somebody closed the window, or the PC was off
    if (command === 'close') return console.log('Chrome was closed already. Its data is deleted.')
    if (!['open', 'pair'].includes(command)) throw Error('Chrome is not open. Run "open" first.')
    await startChrome()
  }
  if (command === 'close') {
    // To the browser itself: a page without a window cannot close it, and then its data, with what is signed in, would stay.
    const port = fs.readFileSync(portFile, 'utf8').split('\n')[0]
    const browser = new WebSocket((await (await fetch(`http://127.0.0.1:${port}/json/version`)).json()).webSocketDebuggerUrl)
    await new Promise(done => (browser.onopen = done))
    browser.send(JSON.stringify({ id: 1, method: 'Browser.close' }))
    await Promise.race([new Promise(done => (browser.onclose = done)), sleep(5000)])
    await forget()
    console.log('Chrome is closed, and its data is deleted.')
    return
  }
  const chrome = await connect()
  const { send, inPage, loaded, key } = chrome
  const numbered = number => inPage(n => {
    const e = document.querySelector(`[data-t-number="${n}"]`)
    if (!e) return null
    e.scrollIntoView({ block: 'center' })
    const box = e.getBoundingClientRect()
    return [box.x + box.width / 2, box.y + box.height / 2]
  }, Number(number))
  if (command === 'pair') await pair(chrome)
  if (command === 'open') {
    await send('Page.navigate', { url: args[0] })
    await loaded()
    console.log(await inPage(readPage))
  }
  if (command === 'login') await login(chrome, args.join(' ').trim() || 'Claude')
  if (command === 'read') console.log(await inPage(readPage))
  if (command === 'where') console.log(await inPage(() => location.origin + location.pathname))
  if (command === 'click') {
    const at = await numbered(args[0])
    if (!at) throw Error('That number is not on the page. Run "read" again.')
    for (const type of ['mouseMoved', 'mousePressed', 'mouseReleased']) await send('Input.dispatchMouseEvent', { type, x: at[0], y: at[1], button: type === 'mouseMoved' ? 'none' : 'left', clickCount: 1 })
    await loaded()
    console.log(await inPage(readPage))
  }
  if (command === 'fill') {
    const good = await inPage((n, text) => {
      const e = document.querySelector(`[data-t-number="${n}"]`)
      if (!e) return false
      if (e.tagName === 'SELECT') e.value = [...e.options].find(o => o.text.trim() === text)?.value ?? e.value
      else e.value = text
      for (const type of ['input', 'change']) e.dispatchEvent(new Event(type, { bubbles: true }))
      return true
    }, Number(args[0]), args.slice(1).join(' '))
    if (!good) throw Error('That number is not on the page. Run "read" again.')
    console.log(await inPage(readPage))
  }
  if (command === 'key') {
    await key(args[0])
    await loaded()
    console.log(await inPage(readPage))
  }
  if (command === 'shot') {
    // What came from T shows as dots, also when the page itself shows the password.
    await inPage(() => {
      const style = document.createElement('style')
      style.id = 't-dots'
      style.textContent = '[data-t-login] { -webkit-text-security: disc !important }'
      document.documentElement.append(style)
    })
    const file = path.join(work, 'shot.png')
    fs.writeFileSync(file, Buffer.from((await send('Page.captureScreenshot', { format: 'png' })).data, 'base64'))
    await inPage(() => document.getElementById('t-dots')?.remove())
    console.log(file)
  }
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  main(process.argv.slice(2)).then(() => process.exit(0), error => { console.error(error.message); process.exit(1) })
}
