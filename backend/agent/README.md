# T for agents

An MCP server, so that an agent can alert you through T and, if you allow it, read your data in T or get a login code from your phone. It runs on Cloud
Run as `t-agent` in `europe-southwest1` (Madrid), only while somebody calls it.

| Tool | What | Key |
|---|---|---|
| `send_alert` | Shows an alert on the devices that send reminders. Priority `low`, `normal`, `high` or `alarm` | all |
| `list_data` | What there is to read, and what the fields mean | read key |
| `read_data` | One collection, by period, or the settings of a module. Nothing can be changed | read key |
| `get_code` | The code that just came by SMS or in a notification. Waits up to 25 seconds. One for a payment comes only after you approve it on the phone. Sends you an alert first | code key |

| File | What |
|---|---|
| `server.mjs` | The keys, MCP at `/mcp`, and the same tools as plain `POST /<tool>`. Logs the tool and the time, never the content |
| `alerts.mjs` | Saves an alert, then pushes it |
| `codes.mjs` | Asks the phone for a code and waits. The phone answers at `POST /code_answer`; a code is never saved or logged |
| `data.mjs` | The list of what can be read. A new module or collection is one more entry in `catalogue` |
| `firestore.mjs`, `push.mjs`, `identity.mjs` | T's database, Firebase Cloud Messaging, and the service's own identity |
| `dev.mjs` | For debug builds of T on emulators, with the Firestore emulator |

- `npm test` runs the tests; `scripts/sync-test.sh alerts` and `codes` try everything on emulators.
- `POST /ask_login`, with the code key, is for `.claude/skills/logins`: it passes a signed question, for a login or for a secret such as an API key, on to the phone (`logins.mjs`). It is no tool of the MCP server, and the login does not come here.
- The keys are separate so that a key left in a script cannot give away your bank data or your login codes. The service itself can reach the whole database.

## Publish it

1. `T_PROJECT=... T_OWNER_EMAIL=... ./deploy.sh`, with `T_READ=1` if agents may read, and
   `T_CODES=1` if they may ask for codes. It makes the keys the first time.
2. Once: the Android key of the Firebase project has to allow `firebaseinstallations.googleapis.com` and
   `fcmregistrations.googleapis.com`, or T gets no address for push messages.

## Give it to an agent

The key is in Secret Manager: `gcloud secrets versions access latest --secret t-alert-key` (or `t-read-key`, `t-code-key`).

- Claude Code: `claude mcp add --scope user --transport http t https://t-agent-<project number>.europe-southwest1.run.app/mcp --header "Authorization: Bearer <key>"`
- claude.ai: add a custom connector with the same address and a bearer token.
- A script: `curl -X POST https://.../send_alert -H "Authorization: Bearer <key>" -d '{"title": "Backup failed", "priority": "high"}'`
- A script that needs a code gets it the same way, so that it does not go through the chat: `POST /get_code` with `{"service": "Caixa", "source": "Caixa export"}`. Give curl `-m 60`.

A new key: `openssl rand -hex 32 | tr -d '\r\n' | gcloud secrets versions add t-alert-key --data-file -`, and deploy again.
