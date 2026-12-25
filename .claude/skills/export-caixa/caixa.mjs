// Drives a separate, temporary Chrome through Caixadirecta. SKILL.md says when to run what.
// It only reads and downloads, and never prints a code.
import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import crypto from 'node:crypto'
import { spawn } from 'node:child_process'

const [, , command, ...args] = process.argv
const work = path.join(os.tmpdir(), 'caixa-export')
const profile = path.join(work, 'profile')
const downloads = path.join(work, 'downloads')
const portFile = path.join(profile, 'DevToolsActivePort')
const lastSms = path.join(work, 'last-sms') // a hash, to notice that an old code was entered again
const sleep = ms => new Promise(done => setTimeout(done, ms))

if (command === 'start') {
  if (fs.existsSync(work)) stop(`${work} is still there. Run "close" first.`)
  fs.mkdirSync(downloads, { recursive: true })
  const chrome = process.env.CHROME ?? 'C:/Program Files/Google/Chrome/Application/chrome.exe'
  spawn(chrome, ['--remote-debugging-port=0', `--user-data-dir=${profile}`, '--no-first-run', '--no-default-browser-check', '--window-size=1400,950', 'about:blank'],
    { detached: true, stdio: 'ignore' }).unref()
  for (let i = 0; i < 60 && !fs.existsSync(portFile); i++) await sleep(250)
  if (!fs.existsSync(portFile)) stop('Chrome did not start.')
  console.log('Chrome is open.')
  process.exit()
}

if (!fs.existsSync(portFile)) stop('Chrome is not open. Run "start" first.')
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

function code(file, digits) {
  const value = fs.readFileSync(file, 'utf8').replace(/\s/g, '')
  if (!new RegExp(`^\\d{${digits}}$`).test(value)) throw Error(`That is not ${digits} digits. Nothing was sent.`)
  return value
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
  const now = await page(`({ path: location.host + location.pathname, sms: !!${SMS}, popup: !!${POPUP}, inside: location.pathname.includes('/private/') && !document.getElementById('scaForm:smsTokenInputBox'),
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

const contract = () => /^\d+$/.test(args[0] ?? '') ? args[0] : stop('Give the contract number.')

try {
  if (command === 'test') { // the keypad with made-up digits, not sent
    await enterCode(contract(), '11223300')
    await page(`addKeyLG('D')`)
    console.log('The keypad works. Nothing was sent.')
  } else if (command === 'login') {
    const digits = code(args[1], 8)
    await enterCode(contract(), digits)
    await click(`document.getElementById('loginForm:submit')`)
    await loaded()
    if (await page(`!!${POPUP}`)) await click(POPUP) // a warning about fraud, over the SMS field
    await where()
  } else if (command === 'sms') {
    const digits = code(args[0], 6)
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
    await click(`document.getElementById('scaForm:nextButton3') ?? document.getElementById('consultaMovimentos:nextButton')`)
    await loaded()
    await where()
  } else if (command === 'new-sms') {
    if (await page(`!!${POPUP}`)) await click(POPUP)
    await click(`[...document.querySelectorAll('#scaForm a, #consultaMovimentos a')].find(a => /solicite aqui/.test(a.innerText) && /jsfcljs/.test(a.getAttribute('onclick') ?? ''))`)
    await loaded()
    if (await page(`!!${POPUP}`)) await click(POPUP)
    await where()
  } else if (command === 'export') {
    // The menu link, not an address: the page belongs to a conversation with the server.
    await page(`[...document.querySelectorAll('a')].find(a => /contasaordem\\/consultaSaldosMovimentos/.test(a.href)).click()`)
    if (!await until(`location.pathname.includes('consultaSaldosMovimentos') && document.readyState === 'complete' && !!${button}`)) throw Error('The page with the movements changed or did not load.')
    await sleep(1000)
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
    if (await page(`!!${SMS}`)) await where() // a long period needs another SMS, then "save"
    else await save()
  } else if (command === 'save') { // what the page shows now
    await save()
  } else if (command === 'where') {
    await where()
  } else if (command === 'shot') { // can show private data
    const { result } = await send('Page.captureScreenshot', { format: 'png' })
    const file = path.join(work, 'shot.png')
    fs.writeFileSync(file, Buffer.from(result.data, 'base64'))
    console.log(file)
  } else if (command === 'logout') {
    await click(`[...document.querySelectorAll('a, button, input')].find(e => e.offsetParent && /^\\s*sair\\s*$/i.test(e.innerText || e.value || e.title || ''))`)
    await loaded()
    if (await page(`!!${POPUP}`)) { await click(POPUP); await loaded() }
    if ((await where()).inside) throw Error('Still logged in.')
  } else if (command === 'close') { // also deletes the profile and what is in downloads
    await Promise.race([send('Browser.close'), sleep(2000)])
    for (let i = 0; i < 20; i++) {
      await sleep(500)
      try { fs.rmSync(work, { recursive: true, force: true }); break } catch {} // Chrome still lets go of its files
    }
    console.log(fs.existsSync(work) ? `Delete ${work} yourself.` : 'Chrome is closed and its data is deleted.')
  } else {
    stop('start | test <contract> | login <contract> <file> | sms <file> | new-sms | export [from] [to] | save | where | shot | logout | close')
  }
} catch (error) {
  stop(error.message)
}
process.exit()

function stop(message) {
  console.error(message)
  process.exit(1)
}
