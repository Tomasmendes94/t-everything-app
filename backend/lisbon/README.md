# Finding things to do in Lisbon

Step 1: the loop, run on a PC. Not a cloud job yet, and T does not show it yet.

1. **Collect** (`sources.mjs`, no AI): reads the calendars into one list, each event once.
2. **Hunt** (`agent.mjs`): a Gemini model with five tools: `list_candidates`, `search`, `open_page`, `propose`, `finish`. Code keeps the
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
| `run.mjs` | One run on this PC; its first lines say how |

Page text is untrusted. The model can open only addresses that code, a search or an opened page gave it, so a page cannot make it send
the taste somewhere; and title, days, place, price and link are written by code where the page has them as data.

The taste, the area, the topics and the results are not in this repo: `run.mjs --settings <folder>` reads `taste.md` and `config.json`
(`area`, `areas`, `most`, `beats`, `viralAreas`, `linkLists`, `watchLists`, `startPages`) there and writes to `runs/`. With `--live` it also updates `known.json` and `seen.json`.

`npm test` runs the tests, without network.
