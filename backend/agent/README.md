# T for agents

An MCP server, so that an agent can alert you through T and, if you allow it, read your data in T. It runs on Cloud
Run as `t-agent` in `europe-southwest1` (Madrid), only while somebody calls it.

| Tool | What | Key |
|---|---|---|
| `send_alert` | Shows an alert on the devices that send reminders. Priority `low`, `normal`, `high` or `alarm` | both |
| `list_data` | What there is to read, and what the fields mean | read key |
| `read_data` | One collection, by period, or the settings of a module. Nothing can be changed | read key |

| File | What |
|---|---|
| `server.mjs` | The keys, MCP at `/mcp`, and the same tools as plain `POST /<tool>`. Logs the tool and the time, never the content |
| `alerts.mjs` | Saves an alert, then pushes it |
| `data.mjs` | The list of what can be read. A new module or collection is one more entry in `catalogue` |
| `firestore.mjs`, `push.mjs`, `identity.mjs` | T's database, Firebase Cloud Messaging, and the service's own identity |
| `dev.mjs` | For debug builds of T on emulators, with the Firestore emulator |

- `npm test` runs the tests; `scripts/sync-test.sh alerts` tries everything on two emulators.
- The two keys are separate so that a key left in a script cannot give away your bank data. The service itself can reach the whole database.

## Publish it

1. `T_PROJECT=... T_OWNER_EMAIL=... ./deploy.sh`, with `T_READ=1` if agents may read. It makes the keys the first time.
2. Once: the Android key of the Firebase project has to allow `firebaseinstallations.googleapis.com` and
   `fcmregistrations.googleapis.com`, or T gets no address for push messages.

## Give it to an agent

The key is in Secret Manager: `gcloud secrets versions access latest --secret t-alert-key` (or `t-read-key`).

- Claude Code: `claude mcp add --scope user --transport http t https://t-agent-<project number>.europe-southwest1.run.app/mcp --header "Authorization: Bearer <key>"`
- claude.ai: add a custom connector with the same address and a bearer token.
- A script: `curl -X POST https://.../send_alert -H "Authorization: Bearer <key>" -d '{"title": "Backup failed", "priority": "high"}'`

A new key: `openssl rand -hex 32 | tr -d '\r\n' | gcloud secrets versions add t-alert-key --data-file -`, and deploy again.
