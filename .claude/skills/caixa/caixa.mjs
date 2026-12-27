// Drives a separate, temporary Chrome through Caixadirecta. SKILL.md says when to run what.
// It never prints a code. What "open" and "read" print is private.
import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import crypto from 'node:crypto'
import { execFileSync, spawn } from 'node:child_process'

const [, , command, ...args] = process.argv
const work = path.join(os.tmpdir(), 'caixa')
const profile = path.join(work, 'profile')
const downloads = path.join(work, 'downloads')
const portFile = path.join(profile, 'DevToolsActivePort')
const lastSms = path.join(work, 'last-sms') // a hash, to notice that an old code was entered again
const sleep = ms => new Promise(done => setTimeout(done, ms))

const commands = 'login [file] | sms [file] | new-sms | menu | open <page> | read | click <number> | fill <number> <value> | export [from] [to] | save | where | shot | test | close'
if (!commands.split(' | ').some(one => one.split(' ')[0] === command)) stop(commands)

if (!fs.existsSync(portFile)) {
  if (!['login', 'test'].includes(command)) stop('Chrome is not open. Run "login" first.')
  if (fs.existsSync(work)) stop(`${work} is still there, but its Chrome is not. Look at it and delete it.`)
  fs.mkdirSync(downloads, { recursive: true })
  const chrome = process.env.CHROME ?? 'C:/Program Files/Google/Chrome/Application/chrome.exe'
  spawn(chrome, ['--remote-debugging-port=0', `--user-data-dir=${profile}`, '--no-first-run', '--no-default-browser-check', '--window-size=1400,950', 'about:blank'],
    { detached: true, stdio: 'ignore' }).unref()
  for (let i = 0; i < 60 && !(fs.existsSync(portFile) && fs.readFileSync(portFile, 'utf8').includes('\n')); i++) await sleep(250)
  if (!fs.existsSync(portFile)) stop('Chrome did not start.')
  await sleep(1000)
}

const port = fs.readFileSync(portFile, 'utf8').split('\n')[0]
const tabs = (await (await fetch(`http://127.0.0.1:${port}/json`).catch(() => stop('Chrome is closed. Delete ' + work))).json())
  .filter(tab => tab.type === 'page' && !tab.url.startsWith('chrome'))
const socket = new WebSocket((tabs.find(tab => /cgd\.pt/.test(tab.url)) ?? tabs[0]).webSocketDebuggerUrl)
await new Promise(done => (socket.onopen = done))
let id = 0
const waiting = new Map()
socket.onmessage = message => {
  const data = JSON.parse(message.data)
  waiting.get(data.id)?.(data)
  waiting.delete(data.id)
}
const send = (method, params = {}) => new Promise(done => {
  waiting.set(++id, done)
  socket.send(JSON.stringify({ id, method, params }))
})
await send('Page.enable')
await send('Page.bringToFront')
await send('Emulation.setFocusEmulationEnabled', { enabled: true }) // without it the first key gets lost
await send('Browser.setDownloadBehavior', { behavior: 'allow', downloadPath: path.resolve(downloads) })

async function page(expression) {
  const { result } = await send('Runtime.evaluate', { expression, returnByValue: true, awaitPromise: true })
  if (result?.exceptionDetails) throw Error(result.exceptionDetails.exception?.description ?? 'The page gave an error')
  return result?.result?.value
}
async function until(expression, patience = 30_000) {
  for (const end = Date.now() + patience; Date.now() < end; await sleep(300)) {
    try { if (await page(expression)) return true } catch {} // between two pages
  }
  return false
}
async function click(element) {
  const at = await page(`(() => { const e = ${element}; if (!e) return null; e.scrollIntoView({ block: 'center' })
    const r = e.getBoundingClientRect(); return [r.x + r.width / 2, r.y + r.height / 2] })()`)
  if (!at) throw Error('Not on the page: ' + element)
  const mouse = { x: at[0], y: at[1], button: 'left', clickCount: 1 }
  await send('Input.dispatchMouseEvent', { ...mouse, type: 'mouseMoved', button: 'none' })
  await send('Input.dispatchMouseEvent', { ...mouse, type: 'mousePressed' })
  await send('Input.dispatchMouseEvent', { ...mouse, type: 'mouseReleased' })
  await sleep(150)
}
const loaded = async () => { await sleep(1500); await until(`document.readyState === 'complete'`); await sleep(1000) }
const shown = selector => `[...document.querySelectorAll('${selector}')].find(e => e.offsetParent)`
const SMS = `document.querySelector('input[id$=":smsTokenInputBox"]')` // after the login, and again for a long period
const button = `document.querySelector('a[title="Gravar em XLS"]')`
const POPUP = shown('input.botao_ok')
const content = `(document.querySelector('.innerbody') ?? document.querySelector('.mainbody') ?? document.body)`
const inside = `location.pathname.includes('/private/') && !document.getElementById('scaForm:smsTokenInputBox')`

function code(value, digits) {
  value = value.replace(/\s/g, '')
  if (!new RegExp(`^\\d{${digits}}$`).test(value)) throw Error(`That is not ${digits} digits. Nothing was sent.`)
  return value
}
const codeIn = (file, digits) => code(fs.readFileSync(file, 'utf8'), digits)

function contract() {
  const file = 'private/money/caixa-contract.txt'
  if (!fs.existsSync(file)) throw Error(`${file} is not here. Run this from the root of the main checkout.`)
  return fs.readFileSync(file, 'utf8').trim()
}

/** From the owner's Windows variables, also when this program started before the variable was made. */
function accessCode() {
  const read = "[Console]::Write([Environment]::GetEnvironmentVariable('CGD_ACCESS_CODE','User'))"
  const value = execFileSync('powershell.exe', ['-NoProfile', '-Command', read], { encoding: 'utf8' })
  if (!value) throw Error('There is no CGD_ACCESS_CODE. SKILL.md says how to ask for it and save it.')
  return code(value, 8)
}

/** Asks T for the SMS that Caixa sent at the time `since`. */
async function codeFromT(since) {
  const home = os.homedir()
  const t = [process.env.CLAUDE_CONFIG_DIR, path.join(home, '.claude-personal'), home].filter(Boolean).map(folder => path.join(folder, '.claude.json'))
    .filter(file => fs.existsSync(file)).map(file => JSON.parse(fs.readFileSync(file, 'utf8')).mcpServers?.t).find(Boolean)
  if (!t) throw Error('The MCP server "t" is not set up in Claude Code. Ask the owner for the SMS code.')
  let answer
  for (let i = 0; i < 2 && !answer?.found; i++) { // each time it waits 25 seconds, and the SMS lasts 2 minutes
    const response = await fetch(t.url.replace(/\/mcp$/, '/get_code'), { method: 'POST', headers: { ...t.headers, 'content-type': 'application/json' },
      body: JSON.stringify({ service: 'Caixadirecta', source: 'Claude' }), signal: AbortSignal.timeout(55_000) })
    answer = await response.json()
    if (!response.ok) throw Error(`T refused: ${answer.error}. Ask the owner for the SMS code.`)
    if (answer.from && !answer.found) break // T keeps it, because it is about a payment
  }
  if (!answer.found) throw Error(`${answer.note} The page still waits for the SMS code.`)
  const age = (Date.now() - since) / 1000
  if (!(answer.named || /cgd|caixa/i.test(answer.from)) || answer.secondsAgo > age + 15) throw Error('T gave a code that is not clearly the one of now. Nothing was sent. Run "new-sms", then "sms".')
  console.log(`T gave the code of ${answer.from}, ${answer.secondsAgo} seconds old.`)
  return code(answer.code, 6)
}

/** Where a code only shows data. Anywhere else on the site it could confirm a payment or a change, so there the script gives none. */
const ONLY_SHOWS = /documentosDigitais|consultaSaldosMovimentos|historicoOperacoes/

/** Answers the question for an SMS code, when there is one. */
async function answerSms(since) {
  if (await page(`!!${POPUP}`)) await click(POPUP) // a warning about fraud, over the SMS field
  if (await page(`!!${SMS}`)) await enterSms(() => codeFromT(since))
}

async function enterSms(get) {
  if (!await page(`!!document.getElementById('scaForm:smsTokenInputBox') || ${ONLY_SHOWS}.test(location.pathname)`)) throw Error('This page wants a code for something else than showing data. Nothing was sent.')
  const digits = await get()
  const hash = crypto.createHash('sha256').update(digits).digest('hex')
  if (fs.existsSync(lastSms) && fs.readFileSync(lastSms, 'utf8') === hash) throw Error('This is the code of the SMS before. Nothing was sent.')
  if (await page(`!!${POPUP}`)) await click(POPUP)
  await click(SMS)
  await page(`${SMS}.value = ''`)
  for (const key of digits) {
    const event = { key, code: 'Digit' + key, windowsVirtualKeyCode: 48 + Number(key) }
    await send('Input.dispatchKeyEvent', { ...event, type: 'keyDown', text: key })
    await send('Input.dispatchKeyEvent', { ...event, type: 'keyUp' })
  }
  if (await page(`${SMS}.value`) !== digits) throw Error('The field holds something else. Nothing was sent.')
  fs.writeFileSync(lastSms, hash)
  await click(`document.getElementById('scaForm:nextButton3') ?? [...${SMS}.closest('form').querySelectorAll('input, a, button')].find(e => e.offsetParent && (e.value || e.innerText).trim() === 'Continuar')`)
  await loaded()
}

/** The pages of the site: what the address ends with, and where it is in the menu. */
const pages = () => page(`(() => {
  const words = e => (e.innerText || e.textContent || e.title || '').trim().replace(/\\s+/g, ' ').replace(/ ?\\d+$/, '')
  const found = new Map()
  for (const a of document.querySelectorAll('#menu a, .welcomearea a')) {
    const name = /\\/cdo\\/private\\/.*?([^/]+)\\.(seam|cms)/.exec(a.href)?.[1]
    if (!name || a.closest('.suggestion') || found.has(name)) continue
    if (a.closest('.welcomearea') && a.search) continue // the owner's saved payments, and logging out
    a.dataset.caixaPage = name
    const at = []
    for (let li = a.closest('li'); li; li = li.parentElement.closest('li')) at.unshift(words(li.querySelector('a')))
    found.set(name, at.at(-1) === words(a) ? at : [...at, words(a)])
  }
  return [...found].map(([name, at]) => ({ name, at: at.filter(Boolean).join(' > ') }))
})()`)

/** The text of the page, and what can be clicked or filled in, with a number. */
async function read() {
  console.log(await page(`(() => {
    const root = ${content}, short = (text, max) => (text ?? '').trim().replace(/\\s+/g, ' ').slice(0, max)
    document.querySelectorAll('[data-caixa]').forEach(e => e.removeAttribute('data-caixa'))
    const things = [...root.querySelectorAll('a, button, select, textarea, input:not([type=hidden])')].filter(e => e.offsetParent).map((e, i) => {
      e.dataset.caixa = i + 1
      const own = short(['submit', 'button', 'image'].includes(e.type) ? e.value || e.title || e.alt : e.innerText || e.title || e.querySelector('img')?.alt, 80)
      const row = short(e.closest('tr')?.innerText, 100)
      if (e.tagName === 'SELECT') return (i + 1) + ' choice: ' + [...e.options].map(o => (o.selected ? '*' : '') + short(o.text, 60)).join(' / ')
      if (e.tagName === 'TEXTAREA' || e.tagName === 'INPUT' && !['submit', 'button', 'image'].includes(e.type)) return (i + 1) + ' ' + e.type + ': ' + (['checkbox', 'radio'].includes(e.type) ? e.checked : short(e.value, 60)) + ' (' + e.id + ')'
      return (i + 1) + ' click: ' + (own || '(no text)') + (row && row !== own ? ' [' + row + ']' : '')
    })
    return location.pathname + '\\n\\n' + root.innerText.replace(/[ \\t]+/g, ' ').replace(/\\n\\s*\\n+/g, '\\n').trim() + '\\n\\n' + things.join('\\n')
  })()`))
}

async function numbered(number) {
  const element = `document.querySelector('[data-caixa="${Number(number)}"]')`
  if (!await page(`!!${element}`)) throw Error('That number is not on the page. Run "read" again.')
  return element
}

/** The keypad has other places for the digits each time, and the field itself takes no typing. */
async function enterCode(contract, digits) {
  await send('Page.navigate', { url: 'https://www.cgd.pt/Particulares/Pages/Particulares_v2.aspx' })
  if (!await until(`!!document.querySelector('#input_cx1') && document.readyState === 'complete'`, 45_000)) throw Error('The home page changed or did not load.')
  await page(`document.querySelector('#input_cx1').value = '${contract}'; document.querySelector('#login_btn_1').click()`)
  if (!await until(`location.host === 'caixadirectaonline.cgd.pt' && document.readyState === 'complete' &&
    document.querySelectorAll('.VirtualKbd_Button').length === 10 && document.getElementById('userInput').value === '${contract}'`)) throw Error('The login page changed or did not load.')
  await sleep(3000) // the keypad is drawn before it works
  await click(`document.getElementById('passwordInput')`)
  for (const [i, digit] of [...digits].entries()) {
    await click(`[...document.querySelectorAll('.VirtualKbd_tecla > div')].find(e => e.textContent.trim() === '${digit}')`)
    if (!await until(`document.getElementById('passwordInput').value.length === ${i + 1} && login_password.length === ${i + 1}`, 3000)) throw Error(`Key ${i + 1} did not register. Nothing was sent.`)
  }
  // The field shows other characters. The page keeps the real code in login_password.
  if (await page('login_password') !== digits) throw Error('The page holds another code. Nothing was sent.')
}

/** Without private data: the page can show names, balances and movements. */
async function where() {
  const now = await page(`({ path: location.host + location.pathname, sms: !!${SMS}, popup: !!${POPUP}, inside: ${inside},
    error: [...document.querySelectorAll('.erroLoginMsg, #scaForm [class*=rro], #consultaMovimentos [class*=rro]')].filter(e => e.offsetParent).map(e => e.innerText.trim()).filter(Boolean).join(' | ') })`)
  console.log(JSON.stringify(now, null, 1))
  return now
}

async function save() {
  await click(button)
  const file = path.join(downloads, 'comprovativo.csv')
  for (let i = 0; i < 60 && !fs.existsSync(file); i++) await sleep(250)
  if (!fs.existsSync(file)) throw Error('No file came. Look at the page with "shot".')
  await sleep(500)
  const dates = fs.readFileSync(file, 'latin1').split(/\r?\n/).map(line => /^(\d\d)-(\d\d)-(\d{4});/.exec(line)).filter(Boolean).map(([, d, m, y]) => `${y}-${m}-${d}`).sort()
  if (!dates.length) throw Error(`${file} has no movements that this script knows.`)
  console.log(JSON.stringify({ file, movements: dates.length, from: dates[0], to: dates.at(-1) }, null, 1))
}

try {
  if (command === 'test') { // the keypad with made-up digits, not sent
    await enterCode(contract(), '11223300')
    await page(`addKeyLG('D')`)
    console.log('The keypad works. Nothing was sent.')
  } else if (command === 'login') {
    if (await page(inside)) throw Error('Already logged in.')
    const digits = args[0] ? codeIn(args[0], 8) : accessCode()
    await enterCode(contract(), digits)
    const since = Date.now()
    await click(`document.getElementById('loginForm:submit')`)
    await loaded()
    await answerSms(since)
    await where()
  } else if (command === 'sms') {
    await enterSms(() => args[0] ? codeIn(args[0], 6) : codeFromT(Date.now() - 60_000))
    await where()
  } else if (command === 'new-sms') {
    if (await page(`!!${POPUP}`)) await click(POPUP)
    await click(`[...${SMS}.closest('form').querySelectorAll('a')].find(a => /solicite aqui/.test(a.innerText) && /jsfcljs/.test(a.getAttribute('onclick') ?? ''))`)
    await loaded()
    if (await page(`!!${POPUP}`)) await click(POPUP)
    await where()
  } else if (command === 'menu') {
    console.log((await pages()).map(({ name, at }) => `${name}: ${at}`).join('\n'))
  } else if (command === 'open') {
    const all = await pages()
    const fits = all.filter(({ name }) => name === args[0])
    if (fits.length !== 1) throw Error(`"${args[0]}" is not a page. "menu" shows them.`)
    // The menu link, not an address: the page belongs to a conversation with the server.
    await page(`window.beforeOpen = true; document.querySelector('[data-caixa-page="${fits[0].name}"]').click()`)
    if (!await until(`!window.beforeOpen && document.readyState === 'complete'`)) throw Error('The page did not load.')
    await sleep(1000)
    await read()
  } else if (command === 'read') {
    await read()
  } else if (command === 'click') {
    const before = fs.readdirSync(downloads)
    const since = Date.now()
    await click(await numbered(args[0]))
    await loaded()
    await answerSms(since)
    const files = fs.readdirSync(downloads).filter(file => !before.includes(file)).map(file => path.join(downloads, file))
    if (files.length) console.log('Downloaded: ' + files.join(', '))
    else await read()
  } else if (command === 'fill') {
    const element = await numbered(args[0])
    const since = Date.now()
    const kept = await page(`(() => { const e = ${element}, value = ${JSON.stringify(args.slice(1).join(' '))}
      if (e.tagName === 'SELECT') e.value = [...e.options].find(o => o.text.trim() === value)?.value ?? e.value
      else e.value = value
      e.dispatchEvent(new Event('input', { bubbles: true })); e.dispatchEvent(new Event('change', { bubbles: true }))
      return e.tagName === 'SELECT' ? e.selectedOptions[0]?.text.trim() : e.value })()`)
    await loaded() // some choices load the page again
    await answerSms(since)
    await read()
    console.log('\nThe field took: ' + kept)
  } else if (command === 'export') {
    // The menu link, not an address: the page belongs to a conversation with the server.
    await page(`[...document.querySelectorAll('a')].find(a => /contasaordem\\/consultaSaldosMovimentos/.test(a.href)).click()`)
    if (!await until(`location.pathname.includes('consultaSaldosMovimentos') && document.readyState === 'complete' && !!${button}`)) throw Error('The page with the movements changed or did not load.')
    await sleep(1000)
    const searched = Date.now()
    if (args[0]) { // a period, as the page writes it: 01-01-2024
      const to = args[1] ?? new Date().toLocaleDateString('pt-PT', { day: '2-digit', month: '2-digit', year: 'numeric' }).replaceAll('/', '-')
      if (![args[0], to].every(day => /^\d\d-\d\d-\d{4}$/.test(day))) throw Error('Write the days as dd-mm-yyyy.')
      const days = `[...document.querySelectorAll('input[id^="consultaMovimentos:"][id$="_inputField"]')].filter(e => e.offsetParent)`
      if (await page(`${days}.length`) !== 2) throw Error('The date range on the page changed.')
      await page(`document.getElementById('consultaMovimentos:periodo').value = 'SELECT'; ${days}[0].value = '${args[0]}'; ${days}[1].value = '${to}'; window.beforeSearch = true`)
      await click(`[...document.querySelectorAll('input[type=submit]')].find(e => e.offsetParent && e.value === 'Pesquisar')`)
      if (!await until(`!window.beforeSearch && document.readyState === 'complete' && !!${button}`, 60_000)) throw Error('The search gave no page with movements. Look at it with "shot".')
      await sleep(1000)
      const kept = await page(`${days}.map(e => e.value).join(' ')`)
      if (kept !== `${args[0]} ${to}`) throw Error(`The page did not keep the period, it says: ${kept}`)
    }
    await answerSms(searched) // for a long period
    await save()
  } else if (command === 'save') { // what the page shows now
    await save()
  } else if (command === 'where') {
    await where()
  } else if (command === 'shot') { // can show private data
    const { result } = await send('Page.captureScreenshot', { format: 'png' })
    const file = path.join(work, 'shot.png')
    fs.writeFileSync(file, Buffer.from(result.data, 'base64'))
    console.log(file)
  } else if (command === 'close') { // logs out, and deletes the profile and what is in downloads
    if (await page(inside)) {
      try {
        await click(`[...document.querySelectorAll('a, button, input')].find(e => e.offsetParent && /^\\s*sair\\s*$/i.test(e.innerText || e.value || e.title || ''))`)
        await loaded()
        if (await page(`!!${POPUP}`)) { await click(POPUP); await loaded() }
      } catch {} // Caixa ends the session by itself
      console.log(await page(inside) ? 'Logging out did not work.' : 'Logged out.')
    }
    await Promise.race([send('Browser.close'), sleep(2000)])
    for (let i = 0; i < 20; i++) {
      await sleep(500)
      try { fs.rmSync(work, { recursive: true, force: true }); break } catch {} // Chrome still lets go of its files
    }
    console.log(fs.existsSync(work) ? `Delete ${work} yourself.` : 'Chrome is closed and its data is deleted.')
  }
} catch (error) {
  stop(error.message)
}
process.exit()

function stop(message) {
  console.error(message)
  process.exit(1)
}
