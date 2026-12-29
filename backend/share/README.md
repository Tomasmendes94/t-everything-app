# The QR page

Gets one login from T to a PC where T is not installed. You open the page on the PC, scan its QR code with T, choose a login and approve it. The login shows
on the page for 30 seconds. It runs on Cloud Run as `t-share` in `europe-southwest1` (Madrid); the app works out the address from those two names and the
project number (`feature/passwords/src/release`).

| File | What |
|---|---|
| `page/` | The page: makes the code, asks for the login, opens it, shows it and wipes it |
| `page/open.js` | The encryption of the page. The side of T is `core/vault`, `ToPc.kt` |
| `server.mjs` | Keeps an encrypted login for at most 60 seconds, in memory, and gives it out once |
| `auth.mjs` | Lets T leave a login, by a key that is only for this service |
| `files.mjs` | The files that a browser may get |
| `vector.json` | A login encrypted by each side, that the tests of the other side open. The key in it is the public example of RFC 9180 |
| `dev.mjs` | For debug builds of T, on this PC |

## What keeps it safe

- The page makes a random token and a key pair, and both stay in the page. The QR code has only the hash of the token (the ID) and the public key. Who sees
  the code cannot take the login, because taking it needs the token, and could not open it, because that needs the private key.
- T encrypts the login for that key (HPKE: P-256, HKDF-SHA256, AES-256-GCM), tied to the ID and always the same length. The service cannot read it.
- T proves who it is with a key that this service alone accepts. The Google sign-in never comes here, so whoever takes the service over cannot use it to reach
  T's data. The key is in Secret Manager (`t-share-key`) and in the document `modules/passwords/services/share`, which only the owner can read.
- The service writes no log of its requests, and `deploy.sh` tells Cloud Run not to either.

What it cannot do:

- The page comes from this service. Whoever can publish a changed page here could read the logins that you send after that. So protect the Google account
  that can publish it.
- Someone who puts their own code in front of you gets the login that you send to it. Scan only the code of a page that you opened yourself.
- The page cannot check in which site you paste the password, and it cannot clear the clipboard history of Windows, or a clipboard manager.

## Use

- `npm test` runs the tests. `scripts/pc-test.sh` tests the whole way with an emulator and real browsers.
- `npm run dev` is what a debug build on an emulator talks to. The page is then at http://localhost:8789.
- `./deploy.sh` publishes it. It needs `T_PROJECT` and `T_OWNER_EMAIL`, because this repo is public and names neither.
  The page is then at `https://t-share-<project number>.europe-southwest1.run.app`.
