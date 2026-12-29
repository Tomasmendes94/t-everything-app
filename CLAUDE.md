# T: The Everything App

A personal Android app for one user, on their own phone and tablet. Read `PLAN.md` first: it holds the
architecture, the decisions and the order of work.

- **Never publish it.** No Play Store or other app store, no full distribution account, no listing or promotion.
- **The GitHub repo is public.** Commit no keys, credentials, personal data, exports or account identifiers.
  Local notes and exports go in `private/`, and session state in `HANDOVER.md`; git ignores both.
- **Commit with this repo's own git identity** (already set). The PC's global identity is a work address.
- A feature module may use `core`, never another feature.
- Update `PLAN.md` when a decision changes.

## Build

The system Java is version 8, which is too old. Set `JAVA_HOME` to `%LOCALAPPDATA%\Android\jdk-17`. The Android
SDK is in `%LOCALAPPDATA%\Android\Sdk`.

The security tests (`npm test` in `firebase/`) and the Firebase emulators need Java 21. For the two-device sync test, see
`scripts/sync-test.sh`; for the watch, `scripts/watch-test.sh`. After changing `firebase/firestore.rules`, publish it with `firebase/deploy.mjs`.

To release, push a tag: `git tag v0.3 && git push origin v0.3`. The tag is the version; no file holds it. GitHub then makes a draft, which no device sees.
Then sign and publish it: `node scripts/sign-release.mjs sign 0.3 --key <the key file>`. It builds the tag here, which takes about 10 minutes, and
checks that the draft is the same. The owner put the passphrase in the user environment variable `SIGN_PASS`, so that agents can do this when a
release was asked for. Never print it. `--dry-run` instead of `--key` only checks.
