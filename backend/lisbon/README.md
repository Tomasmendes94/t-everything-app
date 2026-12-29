# Finding things to do in Lisbon

Step 1: the loop, run on a PC. Not a cloud job yet, and T does not show it yet.

1. **Collect** (`sources.mjs`, no AI): reads the calendars into one list, each event once.
2. **Hunt** (`agent.mjs`): a Gemini model with five tools: `list_candidates`, `search`, `open_page`, `propose`, `finish`. Code keeps the
   limits, and sends the model on to the topics in `beats` when it wants to stop early.
3. **Check** (`check.mjs`): each proposal's own page is opened again. Another call, which does not know how the event was found, reads
   it, points at the words that give the date, and scores it. Code keeps a date only if it is in the page's event data, in the quoted
   words (with the right year or weekday) or in the calendar's own list of days. No date in the period: out. There is no minimum number.

| File | What |
|---|---|
| `web.mjs` | Opens pages: only public addresses, three at a time per site, and a site that refuses is left alone |
| `dates.mjs` | Lisbon days, and whether a quote really says a day |
| `vertex.mjs` | Gemini with tools, single questions and Google Search; counts the cost and stops at the budget |
| `run.mjs` | One run on this PC; its first lines say how |

Page text is untrusted. The model can open only addresses that code, a search or an opened page gave it, so a page cannot make it send
the taste somewhere; and title, days, place, price and link are written by code where the page has them as data.

The taste, the area, the topics and the results are not in this repo: `run.mjs --settings <folder>` reads `taste.md` and `config.json`
(`area`, `areas`, `beats`, `aheadBeats`, `viralAreas`, `linkLists`, `startPages`) there and writes to `runs/`.

`npm test` runs the tests, without network.
