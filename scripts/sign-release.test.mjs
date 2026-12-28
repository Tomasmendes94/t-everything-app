// node --test scripts/sign-release.test.mjs
// Keys, repository, release and APKs are made here and thrown away.
import assert from 'node:assert/strict'
import { execFileSync } from 'node:child_process'
import { createHash, createPublicKey, verify } from 'node:crypto'
import { copyFileSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { after, before, test } from 'node:test'
import { crc32, deflateRawSync } from 'node:zlib'
import { compareApks, loadKey, newKey, publicLine, signRelease, versionCode, withoutSignature } from './sign-release.mjs'

const CERT = 'ab'.repeat(32)
const PASSPHRASE = 'only for this test 123'
const work = mkdtempSync(join(tmpdir(), 't-sign-test-'))
const repo = join(work, 'repo')
const remote = join(work, 'remote.git')
const git = (cwd, ...args) => execFileSync('git', args, { cwd, encoding: 'utf8' }).trim()
const sha256 = (data) => createHash('sha256').update(data).digest('hex')

/** A small ZIP, and with [signed] the same with a signing block in it, as apksigner leaves it. */
function apk(files, signed = false) {
  const locals = []
  const central = []
  let offset = 0
  for (const [name, text] of Object.entries(files)) {
    const data = Buffer.from(text)
    const packed = deflateRawSync(data)
    const head = (signature, length) => {
      const header = Buffer.alloc(length)
      header.writeUInt32LE(signature, 0)
      const at = length === 30 ? 8 : 10
      header.writeUInt16LE(8, at)
      header.writeUInt32LE(crc32(data), at + 6)
      header.writeUInt32LE(packed.length, at + 10)
      header.writeUInt32LE(data.length, at + 14)
      header.writeUInt16LE(Buffer.byteLength(name), at + 18)
      return header
    }
    const entry = head(0x02014b50, 46)
    entry.writeUInt32LE(offset, 42)
    central.push(entry, Buffer.from(name))
    const local = Buffer.concat([head(0x04034b50, 30), Buffer.from(name), packed])
    locals.push(local)
    offset += local.length
  }
  let block = Buffer.alloc(0)
  if (signed) {
    const size = Buffer.alloc(8)
    size.writeBigUInt64LE(100n + 24n)
    block = Buffer.concat([size, Buffer.alloc(100, 7), size, Buffer.from('APK Sig Block 42')])
  }
  const list = Buffer.concat(central)
  const end = Buffer.alloc(22)
  end.writeUInt32LE(0x06054b50, 0)
  end.writeUInt16LE(central.length / 2, 8)
  end.writeUInt16LE(central.length / 2, 10)
  end.writeUInt32LE(list.length, 12)
  end.writeUInt32LE(offset + block.length, 16)
  return Buffer.concat([...locals, block, list, end])
}

let key
let line

before(() => {
  line = newKey(join(work, 'owner.key'), PASSPHRASE)
  key = loadKey(join(work, 'owner.key'), PASSPHRASE)
  mkdirSync(join(repo, 'app'), { recursive: true })
  mkdirSync(join(repo, '.github/workflows'), { recursive: true })
  writeFileSync(join(repo, 'app/second-key.txt'), line + '\n')
  writeFileSync(join(repo, '.github/workflows/release.yml'), `env:\n  T_CERT_SHA256: ${CERT}\n`)
  git(work, 'init', '--quiet', '--bare', remote)
  git(work, 'init', '--quiet', repo)
  git(repo, 'config', 'user.name', 'Test')
  git(repo, 'config', 'user.email', 'test@example.com')
  git(repo, 'add', '.')
  git(repo, 'commit', '--quiet', '-m', 'first')
  git(repo, 'tag', 'v0.21')
  git(repo, 'tag', '-a', 'v0.22', '-m', 'annotated')
  git(repo, 'push', '--quiet', remote, 'v0.21', 'v0.22')
})
after(() => rmSync(work, { recursive: true, force: true }))

/** A release as the workflow leaves it, unless [change] says otherwise, and the run of the script on it. */
async function run(change = {}) {
  const version = change.version ?? '0.21'
  const files = { 'classes.dex': `code with ${line} in it`, 'res/a.xml': '<a/>' }
  const watch = { 'classes.dex': 'watch code' }
  const released = { 'T.apk': apk(change.files ?? files, true), 'T-watch.apk': apk(watch, true) }
  const json = JSON.stringify(
    { versionCode: versionCode(version), versionName: version, sha256: sha256(released['T.apk']), watchSha256: sha256(released['T-watch.apk']) },
    null, 2,
  ) + '\n'
  released['version.json'] = change.json?.(json) ?? json
  const done = { uploaded: null, published: false, built: false }
  const out = join(work, 'uploaded.sig')
  await signRelease({
    version, key: async () => { done.asked = true; assert.ok(done.built); return change.key ?? key }, dryRun: change.dryRun, root: repo, remote, log: () => {},
    github: {
      isDraft: () => change.draft ?? true,
      download: (tag, dir) => Object.entries(released).forEach(([name, data]) => writeFileSync(join(dir, name), data)),
      upload: (tag, file) => { copyFileSync(file, out); done.uploaded = readFileSync(out, 'utf8') },
      publish: () => { done.published = true },
    },
    certificates: () => [change.certificate ?? CERT],
    build: async (commit, built, dir) => {
      done.built = true
      return [files, watch].map((content, i) => {
        const path = join(dir, `${i}.apk`)
        writeFileSync(path, apk(content))
        return path
      })
    },
  }).catch((error) => { done.error = error.message })
  return { ...done, json: released['version.json'] }
}

function refused(result, message) {
  assert.match(result.error ?? 'not refused', message)
  assert.equal(result.uploaded, null)
  assert.equal(result.published, false)
}

test('signs and publishes what the tag builds, and the signature fits the public line', async () => {
  const done = await run()
  assert.equal(done.error, undefined)
  assert.ok(done.published)
  const published = createPublicKey({ key: Buffer.from(line, 'base64'), format: 'der', type: 'spki' })
  assert.ok(verify('sha256', Buffer.from(done.json), published, Buffer.from(done.uploaded, 'base64')))
})

test('takes an annotated tag', async () => {
  assert.equal((await run({ version: '0.22' })).error, undefined)
})

test('a dry run uploads nothing', async () => {
  const done = await run({ dryRun: true })
  assert.equal(done.error, undefined)
  assert.ok(done.built)
  assert.equal(done.asked, undefined)
  assert.equal(done.uploaded, null)
  assert.equal(done.published, false)
})

test('finds a swapped entry and names it', async () => {
  refused(await run({ files: { 'classes.dex': `evil code with ${line} in it`, 'res/a.xml': '<a/>' } }), /T\.apk[\s\S]*\n {2}classes\.dex$/)
})

test('finds an added entry', async () => {
  refused(await run({ files: { 'classes.dex': `code with ${line} in it`, 'res/a.xml': '<a/>', 'classes2.dex': 'more' } }),
    /classes2\.dex \(only in the release\)/)
})

test('finds bytes hidden outside the entries', () => {
  const files = { a: 'a' }
  const hidden = Buffer.concat([Buffer.from('hidden'), apk(files, true)])
  hidden.writeUInt32LE(hidden.readUInt32LE(hidden.length - 6) + 6, hidden.length - 6)
  assert.throws(() => compareApks('T.apk', hidden, apk(files)))
  assert.ok(withoutSignature(apk(files, true)).equals(apk(files)))
})

test('refuses a key that the released T does not have', async () => {
  newKey(join(work, 'other.key'), PASSPHRASE)
  refused(await run({ key: loadKey(join(work, 'other.key'), PASSPHRASE) }), /not in app\/second-key\.txt/)
})

test('refuses an APK whose code does not hold the key', async () => {
  refused(await run({ files: { 'classes.dex': 'code', 'res/a.xml': '<a/>' } }), /does not hold the keys/)
})

test('refuses a tag that GitHub has on another commit', async () => {
  git(repo, 'commit', '--quiet', '--allow-empty', '-m', 'other')
  git(repo, 'tag', 'v0.23')
  git(repo, 'push', '--quiet', remote, 'HEAD~1:refs/tags/v0.23')
  refused(await run({ version: '0.23' }), /commit .* here and .* on GitHub/)
  git(repo, 'tag', 'v0.24')
  refused(await run({ version: '0.24' }), /missing on GitHub/)
  refused(await run({ version: '0.25' }), /no tag v0\.25 on this PC/)
})

test('refuses a version.json that says something else', async () => {
  for (const json of [
    (it) => it.replace('2100', '9900'),
    (it) => it.replace('"0.21"', '"0.22"'),
    (it) => it.replace(/"sha256": "../, '"sha256": "00'),
    (it) => it.replace('{', '{\n  "more": 1,'),
  ]) refused(await run({ json }), /version\.json does not match/)
})

test('refuses another certificate and a published release', async () => {
  refused(await run({ certificate: 'cd'.repeat(32) }), /not signed with T's certificate/)
  refused(await run({ draft: false }), /not a draft/)
})

test('the key file is encrypted, stays, and needs its passphrase', () => {
  assert.match(readFileSync(join(work, 'owner.key'), 'utf8'), /BEGIN ENCRYPTED PRIVATE KEY/)
  assert.equal(publicLine(key), line)
  assert.throws(() => loadKey(join(work, 'owner.key'), 'a wrong passphrase'), /Wrong passphrase/)
  assert.throws(() => newKey(join(work, 'owner.key'), PASSPHRASE), /there already/)
  assert.throws(() => newKey(join(work, 'short.key'), 'short'), /12 characters/)
  for (const name of ['in.key', '..in.key']) assert.throws(() => newKey(join(repo, name), PASSPHRASE, repo), /outside the repository/)
})
