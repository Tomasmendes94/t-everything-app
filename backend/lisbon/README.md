# Finding things to do in Lisbon

A job that puts at most 20 tips a week in T (`feature/lisbon`). Mondays at 8:00 Lisbon time, from that day to Sunday;
at 11:00 it tries again if that failed. After two failed runs in a row it sends an alert, and one when big ticket sales open.

It runs on the owner's own computer (`local.mjs`), with Claude's subscription. The Cloud Run job `t-lisbon`, with Gemini, is the same work and is paused.

1. **Collect** (`sources.mjs`, no AI): reads the calendars into one list, each event once.
2. **Hunt** (`agent.mjs`): a model with five tools: `list_candidates`, `search`, `open_page`, `propose`, `finish`. Code keeps the
   limits, and sends the model on to the topics in `beats` when it wants to stop early.
3. **Check** (`check.mjs`): each proposal's own page is opened again. Another call, which does not know how the event was found, reads
   it, points at the words that give the date, and scores it. Code keeps a date only if it is in the page's event data, in the quoted
   words (with the right year or weekday) or in the calendar's own list of days. No date in the period: out. There is no minimum number.

A run covers one week and gives the best 20 at most, not all of one kind. It stops by itself at the budget (`--budget`, $0.42; calls
under way can add a few cents).

**Big shows** (concerts, comedy, festivals) are a tip in the week that their ticket sale opens, seven days either way, and not in the week
of the show. The day of the sale comes from Dice, from the pages of a hall that states it, or from quoted words. Without a day, being new
since the last run counts: `known.json` holds what earlier runs saw. For small things further away the model decides whether waiting is a risk.

| File | What |
|---|---|
| `web.mjs` | Opens pages: only public addresses, three at a time per site, and a site that refuses is left alone |
| `dates.mjs` | Lisbon days, and whether a quote really says a day |
| `vertex.mjs` | Gemini with tools, single questions and Google Search; counts the cost and stops at the budget |
| `week.mjs` | One week: reads the settings and opinions from the database, runs the loop, saves the tips. Its first lines list the documents |
| `places.mjs` | Where a tip is on the map: `lat`, `lng`, and `near` when only the town is known |
| `local.mjs`, `claude.mjs` | One run on the owner's computer, and Claude in the place of `vertex.mjs` |
| `job.mjs`, `main.mjs` | One run at a time, how it went, and the start in the cloud |
| `alerts.mjs`, `firestore.mjs`, `identity.mjs` | T's alerts and database, and the job's own identity |
| `dev.mjs` | `npm run dev`: made-up tips in the Firestore emulator, for a debug build of T |
| `run.mjs` | One run on this PC; its first lines say how |

The summary, how to get in and the alert are in Portuguese. `image` is the address of the picture that the event or its page gives; T loads it from that
site, and shows the icon of the kind (`kind`, the same list as `Kind` in `Tip.kt`) when there is none.

Page text is untrusted. The model can open only addresses that code, a search or an opened page gave it, so a page cannot make it send
the taste somewhere; and title, days, place, price and link are written by code where the page has them as data.

The taste, the area and the topics are not in this repo. The job reads them from `modules/lisbon/job/settings`; `{month}` in a topic becomes the month.
What you mark in T as interesting or not for you goes along with the taste. A tip comes back after four weeks at the earliest, and never when you marked it.

On a PC it is files: `run.mjs --settings <folder>` reads `taste.md` and `config.json`
(`area`, `areas`, `most`, `beats`, `viralAreas`, `linkLists`, `watchLists`, `startPages`) there and writes to `runs/`. With `--live` it also updates `known.json` and `seen.json`.

## An extra hunt

For some days or a special event, next to the run of the week: `node backend/lisbon/local.mjs --extra=<file>`. The file is JSON; `findWeek` in `week.mjs` says what is in it.
With `special` the tips get a tab of their own in T, with that title, which goes away at `until`, and the tips with it. That needs no new version of T. For a special event
the big shows of the day itself count too. The files are in `private/lisbon/`, because they say what the owner likes.

## On the owner's computer

Needs Node 22, `claude` signed in with the subscription, gcloud signed in with the owner's account, and `private/jobs.env` (see `../local.mjs`). Then `node backend/lisbon/local.mjs`;
`--dry` changes nothing. A run takes about 10 minutes and as much of the subscription as $1 to $2 would buy (`listPrice` in the run).
Scheduled tasks of T3 Code start it on Mondays at 8:00 and 11:00. To move them to another computer, set those four things up there, make the same tasks, and delete the ones here.

## In the cloud

On again: `gcloud scheduler jobs resume t-lisbon --location europe-west1`. When both are on, the second one finds the week done and stops.

Publish: `T_PROJECT=... ./deploy.sh`, with `T_SCHEDULE=1` for the schedule. A run by hand in a week that is done: `gcloud run jobs execute t-lisbon
--region europe-southwest1 --update-env-vars T_AGAIN=1`. What a run found and cost is in `modules/lisbon/runs/<monday>`.

`npm test` runs the tests, without network.
