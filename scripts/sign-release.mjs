// The second signature on T's updates (PLAN.md section 13). Run it on the owner's PC, in PowerShell:
//
//   node scripts/sign-release.mjs new-key <file>                     once: makes the key pair
//   node scripts/sign-release.mjs sign <version> --key <file>        per release: checks the draft, asks the passphrase, signs, publishes
//        [--google-services <file>]   default app/src/release/google-services.json; only read
//        [--dry-run]                  only the checks; needs no key
//        With the passphrase in the environment variable SIGN_PASS it does not ask, so an agent can run it too.
//
// GitHub holds T's signing key, so the draft it made is not trusted: this builds the tag again here and signs only
// what is byte for byte the same. Otherwise a taken-over account could swap an APK just before you sign.
import { execFileSync } from 'node:child_process'
import { createHash, createPrivateKey, createPublicKey, generateKeyPairSync, sign, verify } from 'node:crypto'
import { copyFileSync, existsSync, mkdirSync, mkdtempSync, readdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { dirname, join, relative, isAbsolute, resolve, sep } from 'node:path'
import { fileURLToPath } from 'node:url'
import { inflateRawSync } from 'node:zlib'

const REPO = 'Tomasmendes94/t-everything-app'
const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const APKS = [
  { name: 'T.apk', built: 'app/build/outputs/apk/release/app-release-unsigned.apk' },
  { name: 'T-watch.apk', built: 'wear/build/outputs/apk/release/wear-release-unsigned.apk' },
]

class Stop extends Error {}
const stop = (message) => { throw new Stop(message) }
const sha256 = (data) => createHash('sha256').update(data).digest('hex')

// ---- the key

/** The line for app/second-key.txt. */
export const publicLine = (key) => createPublicKey(key).export({ type: 'spki', format: 'der' }).toString('base64')

/** Git for Windows brings an openssl, which PowerShell does not have on its path. */
function openssl() {
  try {
    execFileSync('openssl', ['version'], { stdio: 'ignore' })
    return 'openssl'
  } catch {
    const git = execFileSync('git', ['--exec-path'], { encoding: 'utf8' }).trim()
    return resolve(git, '../../../usr/bin/openssl.exe')
  }
}

/** Writes the private key to [file], encrypted with scrypt and [passphrase], and returns the public line. */
export function newKey(file, passphrase, root = ROOT) {
  const path = resolve(file)
  const inRepo = relative(root, path)
  if (inRepo !== '..' && !inRepo.startsWith('..' + sep) && !isAbsolute(inRepo)) stop('Keep the private key outside the repository: it is public')
  if (existsSync(path)) stop(`${path} is there already. A key that is overwritten is lost.`)
  if (passphrase.length < 12) stop('Take a passphrase of 12 characters or more: it is all that protects a copy of the file')
  const { privateKey } = generateKeyPairSync('ec', { namedCurve: 'P-256' })
  // Node can only encrypt a key with a weak key derivation; openssl has scrypt.
  const encrypted = execFileSync(
    openssl(),
    ['pkcs8', '-topk8', '-scrypt', '-scrypt_N', '16384', '-scrypt_r', '8', '-scrypt_p', '5', '-passout', 'env:T_SIGN_PASSPHRASE'],
    { input: privateKey.export({ type: 'pkcs8', format: 'pem' }), env: { ...process.env, T_SIGN_PASSPHRASE: passphrase } },
  )
  // Before it is trusted: a passphrase that openssl and Node read differently would lock the key for good.
  try {
    createPrivateKey({ key: encrypted, passphrase })
  } catch {
    stop('This passphrase does not open the key again. Use letters, digits and signs without accents.')
  }
  writeFileSync(path, encrypted, { flag: 'wx', mode: 0o600 })
  return publicLine(privateKey)
}

export function loadKey(file, passphrase) {
  const pem = readFileSync(file)
  try {
    return createPrivateKey({ key: pem, passphrase })
  } catch {
    stop('Wrong passphrase, or not a key made by new-key')
  }
}

// ---- APKs

/** Name and contents of every entry, only to say what differs and to look for the key. */
export function entries(apk) {
  const end = apk.lastIndexOf(Buffer.from([0x50, 0x4b, 5, 6]))
  if (end < 0) stop('Not an APK')
  let at = apk.readUInt32LE(end + 16)
  const found = new Map()
  for (let i = apk.readUInt16LE(end + 10); i > 0; i--) {
    const method = apk.readUInt16LE(at + 10)
    const size = apk.readUInt32LE(at + 20)
    const nameLength = apk.readUInt16LE(at + 28)
    const local = apk.readUInt32LE(at + 42)
    const name = apk.toString('utf8', at + 46, at + 46 + nameLength)
    const data = local + 30 + apk.readUInt16LE(local + 26) + apk.readUInt16LE(local + 28)
    const raw = apk.subarray(data, data + size)
    if (found.has(name)) stop(`${name} is in the APK twice`)
    found.set(name, method === 8 ? inflateRawSync(raw) : raw)
    at += 46 + nameLength + apk.readUInt16LE(at + 30) + apk.readUInt16LE(at + 32)
  }
  return found
}

/** The APK as it was before apksigner put the signing block in, between the entries and the list of them. */
export function withoutSignature(apk) {
  const end = apk.length - 22
  if (end < 0 || apk.readUInt32LE(end) !== 0x06054b50 || apk.readUInt16LE(end + 20) !== 0) stop('Not an APK that T publishes')
  const list = apk.readUInt32LE(end + 16)
  if (apk.toString('latin1', list - 16, list) !== 'APK Sig Block 42') stop('The APK has no signing block')
  const start = list - Number(apk.readBigUInt64LE(list - 24)) - 8
  const tail = Buffer.from(apk.subarray(end))
  tail.writeUInt32LE(start, 16)
  return Buffer.concat([apk.subarray(0, start), apk.subarray(list, end), tail])
}

/** Stops unless [released] is [built] plus a signing block, byte for byte. */
export function compareApks(name, released, built) {
  if (withoutSignature(released).equals(built)) return
  const theirs = entries(released)
  const ours = entries(built)
  const different = [...new Set([...theirs.keys(), ...ours.keys()])]
    .filter((entry) => !theirs.has(entry) || !ours.has(entry) || !theirs.get(entry).equals(ours.get(entry)))
    .map((entry) => `  ${entry}${!ours.has(entry) ? ' (only in the release)' : !theirs.has(entry) ? ' (only in the build here)' : ''}`)
  stop(`${name} of the release is not what this tag builds. ` + (different.length
    ? `Different:\n${different.slice(0, 30).join('\n')}`
    : 'The entries are the same, but the bytes around them are not.'))
}

// ---- the check and the signature

export function versionCode(version) {
  const parts = /^(\d+)\.(\d{1,2})(?:\.(\d{1,2}))?$/.exec(version) ?? stop(`Not a version: ${version}`)
  return Number(parts[1]) * 10000 + Number(parts[2]) * 100 + Number(parts[3] ?? 0)
}

const git = (cwd, ...args) => execFileSync('git', args, { cwd, encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'] }).trim()

/** The commit that the tag is, here and on GitHub. */
function taggedCommit(root, remote, tag) {
  let local
  try {
    local = git(root, 'rev-parse', '--verify', `refs/tags/${tag}^{commit}`)
  } catch {
    stop(`There is no tag ${tag} on this PC`)
  }
  const lines = git(root, 'ls-remote', remote, `refs/tags/${tag}`, `refs/tags/${tag}^{}`).split('\n').map((line) => line.split('\t'))
  // An annotated tag is listed twice; the line with ^{} is the commit.
  const theirs = (lines.find(([, ref]) => ref?.endsWith('^{}')) ?? lines[0])[0]
  if (theirs !== local) stop(`The tag ${tag} is commit ${local} here and ${theirs || 'missing'} on GitHub`)
  return local
}

/**
 * [github] reads and writes the draft release, [certificates] gives the SHA-256 of the certificates of an APK, and
 * [build] makes the two unsigned APKs of a commit and returns their paths. The tests replace all three.
 * [key] opens the private key. It is only called after the build: a build runs code from the repository and its libraries on this PC.
 */
export async function signRelease({ version, key, dryRun = false, root = ROOT, remote, github, certificates, build, log = console.log }) {
  const code = versionCode(version)
  const tag = `v${version}`
  const commit = taggedCommit(root, remote, tag)
  log(`${tag} is ${commit} here and on GitHub`)

  let keys
  try {
    keys = git(root, 'show', `${commit}:app/second-key.txt`).split('\n').map((it) => it.trim()).filter(Boolean)
  } catch {
    stop(`${tag} has no app/second-key.txt, so its T does not check a second signature`)
  }
  if (!keys.length) stop(`app/second-key.txt of ${tag} is empty`)
  const certificate = /T_CERT_SHA256:\s*([0-9a-f]{64})/.exec(git(root, 'show', `${commit}:.github/workflows/release.yml`))?.[1]
    ?? stop(`release.yml of ${tag} does not name T's certificate`)

  if (!github.isDraft(tag)) stop(`The release ${tag} is not a draft`)
  const work = mkdtempSync(join(tmpdir(), 't-sign-'))
  try {
    const draft = join(work, 'draft')
    mkdirSync(draft)
    github.download(tag, draft)
    const file = (name) => readFileSync(join(draft, name))
    const apks = APKS.map((apk) => ({ ...apk, released: file(apk.name) }))

    // Exactly the bytes that release.yml writes, so that nothing is signed that was not looked at.
    const json = file('version.json')
    const expected = JSON.stringify(
      { versionCode: code, versionName: version, sha256: sha256(apks[0].released), watchSha256: sha256(apks[1].released) },
      null, 2,
    ) + '\n'
    if (json.toString('utf8') !== expected) stop(`version.json does not match the files and the tag. It should be:\n${expected}`)

    for (const { name } of apks) {
      const found = certificates(join(draft, name))
      if (found.join() !== certificate) stop(`${name} is not signed with T's certificate: ${found.join() || 'no certificate'}`)
    }
    if (![...entries(apks[0].released)].some(([name, data]) => /^classes\d*\.dex$/.test(name) && data.includes(keys.join(',')))) {
      stop('The code of the released T.apk does not hold the keys of app/second-key.txt')
    }

    // They are in memory. The build must not find them, or a bad build script could pass them off as its own.
    rmSync(draft, { recursive: true, force: true, maxRetries: 5, retryDelay: 1000 })

    log(`Building ${tag} here to compare. This takes about 10 minutes.`)
    const built = await build(commit, version, work)
    apks.forEach((apk, i) => compareApks(apk.name, apk.released, readFileSync(built[i])))
    log('Both APKs are what the tag builds')

    if (dryRun) {
      log('Dry run: all checks passed. Nothing was signed, uploaded or published.')
      return
    }
    const opened = await key()
    const line = publicLine(opened)
    if (!keys.includes(line)) stop(`This key is not in app/second-key.txt of ${tag}: that T would refuse the signature`)
    const signature = sign('sha256', json, opened)
    const published = createPublicKey({ key: Buffer.from(line, 'base64'), format: 'der', type: 'spki' })
    if (!verify('sha256', json, published, signature)) stop('The signature does not verify')
    const sig = join(work, 'version.json.sig')
    writeFileSync(sig, signature.toString('base64') + '\n')
    github.upload(tag, sig)
    github.publish(tag)
    log(`${tag} is signed and published. T on your devices takes it from here.`)
  } finally {
    // A build tool can still hold a file for a moment.
    try {
      rmSync(work, { recursive: true, force: true, maxRetries: 5, retryDelay: 1000 })
    } catch {
      log(`Could not remove ${work}`)
    }
  }
}

// ---- the real GitHub, apksigner and Gradle

const sdk = () => process.env.ANDROID_HOME ?? join(process.env.LOCALAPPDATA, 'Android/Sdk')

function javaBinary() {
  // Before JAVA_HOME: on the owner's PC that is the system's Java, which is too old for the build.
  const own = join(process.env.LOCALAPPDATA ?? '', 'Android/jdk-17')
  const home = existsSync(own) ? own : process.env.JAVA_HOME ?? stop('Set JAVA_HOME to a JDK 17')
  return join(home, 'bin', process.platform === 'win32' ? 'java.exe' : 'java')
}

const gh = (...args) => execFileSync('gh', ['release', ...args, '-R', REPO], { encoding: 'utf8', stdio: ['ignore', 'pipe', 'inherit'] })

export const github = {
  isDraft: (tag) => JSON.parse(gh('view', tag, '--json', 'isDraft')).isDraft === true,
  download: (tag, dir) => gh('download', tag, '-D', dir, '-p', 'T.apk', '-p', 'T-watch.apk', '-p', 'version.json'),
  upload: (tag, file) => gh('upload', tag, file, '--clobber'),
  publish: (tag) => gh('edit', tag, '--draft=false', '--latest'),
}

export function certificates(apk) {
  const tools = join(sdk(), 'build-tools')
  const newest = readdirSync(tools).sort((a, b) => a.localeCompare(b, undefined, { numeric: true })).at(-1)
  // Fails, and so stops, when the signature does not verify.
  const out = execFileSync(javaBinary(), ['-jar', join(tools, newest, 'lib/apksigner.jar'), 'verify', '--print-certs', apk], { encoding: 'utf8' })
  return [...new Set([...out.matchAll(/certificate SHA-256 digest: ([0-9a-f]+)/g)].map((match) => match[1]))]
}

export function gradleBuild(googleServices, root = ROOT) {
  return async (commit, version, work) => {
    const source = join(work, 'source')
    // A clone, not a worktree: the APK records its commit, which the build only finds in a real .git folder.
    // Line endings as on GitHub's machine, or text files in the APK would differ.
    const unix = ['-c', 'core.autocrlf=false', '-c', 'core.eol=lf']
    git(root, ...unix, 'clone', '--quiet', '--no-hardlinks', '--no-checkout', root, source)
    git(source, ...unix, 'checkout', '--quiet', '--detach', commit)
    mkdirSync(join(source, 'app/src/release'), { recursive: true })
    copyFileSync(googleServices, join(source, 'app/src/release/google-services.json'))

    const env = { ...process.env, ANDROID_HOME: sdk(), JAVA_HOME: dirname(dirname(javaBinary())) }
    // Unsigned, as we have no key and need none. Windows does not care how the name is written.
    Object.keys(env).filter((name) => /^t_keystore_file$/i.test(name)).forEach((name) => delete env[name])
    execFileSync(
      javaBinary(),
      ['-classpath', 'gradle/wrapper/gradle-wrapper.jar', 'org.gradle.wrapper.GradleWrapperMain', 'assembleRelease',
        '--no-daemon', '--no-build-cache',
        // A list of its own: "gradlew --stop" in another window stops every build in the shared one.
        `-Dorg.gradle.daemon.registry.base=${join(work, 'daemon')}`,
        '-Dorg.gradle.jvmargs=-Xmx4g -Dfile.encoding=UTF-8', `-Pt.version=${version}`],
      { cwd: source, env, stdio: 'inherit' },
    )
    return APKS.map((apk) => join(source, apk.built))
  }
}

// ---- command line

function needConsole() {
  if (!process.stdin.isTTY) stop('Run this in PowerShell or a console: the passphrase is typed without being shown')
}

/** Typed without being shown. */
function ask(prompt) {
  needConsole()
  process.stdout.write(prompt)
  process.stdin.setRawMode(true)
  process.stdin.setEncoding('utf8')
  process.stdin.resume()
  return new Promise((done) => {
    let typed = ''
    const read = (data) => {
      for (const char of data) {
        if (char === '\r' || char === '\n') {
          process.stdin.off('data', read)
          process.stdin.setRawMode(false)
          process.stdin.pause()
          process.stdout.write('\n')
          return done(typed)
        }
        if (char === '\u0003') process.exit(130)
        typed = char === '\b' || char === '\u007f' ? typed.slice(0, -1) : typed + char
      }
    }
    process.stdin.on('data', read)
  })
}

/** Again after a typing mistake: the build before it took ten minutes. */
async function openKey(file, given) {
  if (given) return loadKey(file, given)
  for (;;) {
    const passphrase = await ask('Passphrase of the key (Ctrl+C to stop): ')
    try {
      return loadKey(file, passphrase)
    } catch (error) {
      if (!(error instanceof Stop)) throw error
      console.error(error.message)
    }
  }
}

const USAGE = `node scripts/sign-release.mjs new-key <file>
node scripts/sign-release.mjs sign <version> --key <file> [--google-services <file>]
node scripts/sign-release.mjs sign <version> --dry-run [--google-services <file>]`

async function main(args) {
  // Out of the environment at once: the build and the other programs started here must not get it.
  const given = process.env.SIGN_PASS
  delete process.env.SIGN_PASS
  const [command, target, ...rest] = args
  if (command === 'new-key' && target && !rest.length) {
    const passphrase = await ask('Passphrase for the new key: ')
    if (await ask('Once more: ') !== passphrase) stop('The two are not the same')
    const line = newKey(target, passphrase)
    console.log(`\nThe private key is in ${resolve(target)}. Keep a copy off this PC, and the passphrase apart from it.`)
    console.log(`\nAdd this line to app/second-key.txt and commit it:\n${line}`)
    return
  }
  const options = { 'google-services': join(ROOT, 'app/src/release/google-services.json') }
  for (let i = 0; i < rest.length; i++) {
    if (rest[i] === '--dry-run') options.dryRun = true
    else if (['--key', '--google-services'].includes(rest[i]) && rest[i + 1]) options[rest[i].slice(2)] = rest[++i]
    else stop(USAGE)
  }
  if (command !== 'sign' || !target || !(options.key || options.dryRun)) stop(USAGE)
  if (options.key && !existsSync(options.key)) stop(`${options.key} is not there`)
  if (!options.dryRun && !given) needConsole()
  const version = target.replace(/^v/, '')
  const googleServices = resolve(options['google-services'])
  if (!existsSync(googleServices)) stop(`${googleServices} is not there. Name your copy with --google-services <file>.`)
  await signRelease({
    version, key: () => openKey(options.key, given), dryRun: options.dryRun, remote: `https://github.com/${REPO}.git`,
    github, certificates, build: gradleBuild(googleServices),
  })
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  main(process.argv.slice(2)).catch((error) => {
    console.error(error instanceof Stop ? error.message : error)
    process.exitCode = 1
  })
}
