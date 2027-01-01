# The classes job

**Off since 2027-01-01**: the owner deleted its scheduled tasks, the Cloud Run job is paused, and T reads the site itself. Before you use it again: its `spots` is how many places a class has in all,
not how many are free (see "Free places" in section 4 of `PLAN.md`).

Reads the timetable of Urban Sports Club for today and the next seven days, saves it for T, and compares it with the classes you planned. It runs on
the owner's own computer (`local.mjs`), started by scheduled tasks of T3 Code at 07:00 and 15:00. It needs gcloud and `private/jobs.env`, see `../local.mjs`. The Cloud Run job
`t-classes` in `europe-southwest1` (Madrid) does the same and is paused; on again with `gcloud scheduler jobs resume t-classes --location europe-west1`. No account, no AI, no browser; about 75 to 100 requests,
one after the other, in about a minute and a half.

| File | What |
|---|---|
| `job.mjs` | For any job: one run at a time, how it went, and one alert after two runs in a row that failed |
| `alerts.mjs` | Sends an alert through `../agent` |
| `firestore.mjs`, `identity.mjs` | T's database, and the job's own identity |
| `site.mjs` | Reads the site. The same rules as `UrbanSports.kt` and `ClassPages.kt` in T: change both |
| `refresh.mjs` | One run |
| `plans.mjs` | Compares your plans with the timetable |
| `main.mjs`, `dev.mjs` | The real thing, and one run on this PC with the Firestore emulator |

## What it writes

| Document | What |
|---|---|
| `modules/diet/timetable/<day>` | `at` (milliseconds) and `classes`. Days that are over go away |
| `modules/diet/days/<day>` | Only `plan` and `class`, and only when a planned class moved, is gone (`gone`), is back, or can be cancelled until another moment |
| `modules/diet/jobs/classes` | `succeededAt`, `failures`, `lastError`; see `job.mjs` |

## When a class is gone

- **The whole timetable, or nothing.** The site says how many classes there are. When T read fewer, that day is not saved and nothing is concluded from it.
- **Moved** is what the page of the class itself says. **Gone** is when two complete readings of the day do not have it.
- When there are fewer than half of the classes of the time before, it waits for the next run to say the same.
- When the site refuses (403 or 429), the run stops at once.

## Publish it

1. `npm test`, and `npm run dev` with the Firebase emulators.
2. `T_PROJECT=... ./deploy.sh`, then one run by hand: `gcloud run jobs execute t-classes --region europe-southwest1 --wait`.
3. `T_SCHEDULE=1 T_PROJECT=... ./deploy.sh` for the schedule. Off again: `gcloud scheduler jobs pause t-classes --location europe-west1`.

The login of Urban Sports Club, the secret `t-usc-login`, is for reading your bookings. Only this job's identity may read it. No code uses it yet.

## Another job

Copy `job.mjs`, `alerts.mjs`, `firestore.mjs`, `identity.mjs`, `main.mjs` and `deploy.sh`. Give it its own name, times, status document and work.
