# T's cloud function

The only thing that talks to an AI provider and to the bank. It runs on Cloud Run as `t-ai` in `europe-southwest1` (Madrid); the
app works out the address from those two names and the project number (`core/ai/src/release`).

| File | What |
|---|---|
| `tasks.mjs` | Each task: what goes to the model, what comes back, and which model does it |
| `vertex.mjs` | The adapter for Gemini on Vertex AI. Another provider is another file like this one, listed in `main.mjs` |
| `auth.mjs` | Lets in the owner's Google account and nobody else |
| `bank.mjs` | The bank connection: Caixa, and the balance of Trade Republic, through Enable Banking, at `/bank/...` |
| `server.mjs` | Puts them together. Logs the task, the time and the token counts, never what you sent or what the bank said |
| `dev.mjs` | For debug builds of T, on this PC, with made-up answers or the real AI, and a made-up bank |

- `npm test` runs the tests.
- `npm run dev` is what a debug build on an emulator talks to.
- `./deploy.sh` publishes it. It needs `T_PROJECT` and `T_OWNER_EMAIL`, because this repo is public and names neither.
- To change the model without publishing the code again, set `T_MODELS` on the service, for example
  `{"meal-estimate": {"provider": "vertex", "model": "gemini-3.5-flash-lite"}}`.

## The bank connection

Free for your own accounts. Without it the `/bank` routes answer 503 and the rest works as before.
You do this once:

1. Make a key and a self-signed certificate, outside this repo:
   `openssl req -x509 -newkey rsa:4096 -nodes -days 3650 -subj /CN=T -keyout bank.key -out bank.crt`
   (in Git Bash on Windows, put `MSYS_NO_PATHCONV=1` before it).
2. Sign in at https://enablebanking.com (a link by e-mail) and register an application in the **production**
   environment: upload `bank.crt`, and give as redirect URL
   `https://t-ai-<project number>.europe-southwest1.run.app/bank/return`.
   It also asks for a description, links to privacy and terms and a data protection e-mail; for your own use
   they are not checked. Note the application ID.
3. In the control panel, activate the application by linking your own accounts. Link every Caixa account you
   want in T, and Trade Republic: the others are not given to the application. This does not yet give T access.
4. Deploy: `T_PROJECT=... T_OWNER_EMAIL=... T_BANK_APP_ID=<application ID> T_BANK_KEY_FILE=<path to bank.key> ./deploy.sh`.
   It stores the key in Secret Manager (`t-bank-key`). After that you can delete `bank.key`.
5. In T, connect the bank in the settings of Money. You approve in Caixadirecta, which you may have to open
   yourself. The permission lasts 180 days at most, and 90 at Trade Republic; then T asks for it again.

Deploy with `T_BANK_APP_ID` set every time: without it the connection is switched off. A new key: add it with
`gcloud secrets versions add t-bank-key --data-file bank.key` and deploy again.
