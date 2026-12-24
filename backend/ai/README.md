# T's AI function

The only thing that talks to an AI provider. It runs on Cloud Run as `t-ai` in `europe-southwest1` (Madrid); the
app works out the address from those two names and the project number (`core/ai/src/release`).

| File | What |
|---|---|
| `tasks.mjs` | Each task: what goes to the model, what comes back, and which model does it |
| `vertex.mjs` | The adapter for Gemini on Vertex AI. Another provider is another file like this one, listed in `main.mjs` |
| `auth.mjs` | Lets in the owner's Google account and nobody else |
| `server.mjs` | Puts them together. Logs the task, the time and the token counts, never what you sent |
| `dev.mjs` | For debug builds of T, on this PC, with made-up answers or the real AI |

- `npm test` runs the tests.
- `npm run dev` is what a debug build on an emulator talks to.
- `./deploy.sh` publishes it. It needs `T_PROJECT` and `T_OWNER_EMAIL`, because this repo is public and names neither.
- To change the model without publishing the code again, set `T_MODELS` on the service, for example
  `{"meal-estimate": {"provider": "vertex", "model": "gemini-3.5-flash-lite"}}`.
