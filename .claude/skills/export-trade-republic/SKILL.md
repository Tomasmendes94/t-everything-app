---
name: export-trade-republic
description: Get the "Transaction export" CSV from the Trade Republic website for T's Money module, by logging in together with the owner through a link they tap on their phone. Use when the owner asks to "get the Trade Republic export", "get the CSV from TR", "update the investments" or "get the transactions by hand", when T says that purchases are missing, or when the owner only has the PDF statement, which T cannot read. Needs the owner there, with the phone that has the Trade Republic app. For Caixa use export-caixa.
---

# Export from Trade Republic

T has no automatic connection to Trade Republic: its terms do not allow unofficial tools. So use only its own website and its
own export button, in the browser, while the owner is there. Do not call its API yourself. Worked on 2026-12-25, for the whole history.

## Rules
- **Only read and download.** No order, transfer, savings plan or setting. The same menus have those, so click only what is below.
- **No PIN and no phone number.** The login goes by a link that the owner confirms in the app.
- **This repo is public.** Exports go in `private/money/`, which git ignores. No name, IBAN or transaction in a commit.

## Log in
The page shows a QR code with a link. **The link in it changes every 10 seconds** and the whole login ends after 60, so a link
from an earlier step is always too old.

1. Tell the owner first: "I am about to send a link. Tap it at once and confirm in the app." Go on when they are ready.
2. `preview_open` with `https://app.traderepublic.com/login`, `profileId: "incognito"` and `reuseExistingTab: false`. **Not the default
   profile:** once it knows the owner, the page asks for the PIN and does nothing with the approval in the app.
   Pass this tab's `tabId` to every call. If it is already open, load it again with `preview_navigate`.
3. Read the link with `preview_evaluate`, and send it with `send_to_user` as your very next call, as one short line with a Markdown link:

   ```js
   (async () => {
     const link = () => [...document.querySelectorAll('[aria-label*="QR code"], [alt*="QR code"], svg title')]
       .map(e => e.getAttribute('aria-label') || e.getAttribute('alt') || e.textContent)
       .map(t => t.replace('QR code containing: ', ''))
       .find(t => t.startsWith('https://traderepublic.com/') && t.includes('challengeId')) // the page first draws a made-up one
     for (let i = 0; i < 50 && !link(); i++) await new Promise(r => setTimeout(r, 200))
     return link()
   })()
   ```

4. In the same step, wait with `preview_wait_for` until the field for the phone number is gone:
   `body:not(:has(input[placeholder="1512 3456789"], input[type="password"], [aria-label*="QR code"]))`, 60 seconds.
   Do not load the page again while the owner may be confirming: that throws the approval away.
5. "Expired" on the phone: load the page again and send a new link. Do not send the old one again.

At the PC the owner can also scan the QR code in the browser panel.

## Export
1. The round button with the owner's initial at the top right > Services > **Statements** > **Transaction export**.
   Not "Account statements": that is the PDF.
2. **Set "Start of period" to before the first purchase ever**, unless the owner asked for a shorter time. The page starts with
   only a few months. T then does not know what older shares cost, and the value of the investments is wrong.
   Click the row: a calendar opens. Press "Switch to previous month" (with `preview_evaluate`, about 90 ms apart) until October 2018,
   click the 1st and then **Next**. The row then says "Oct 1, 2018". Everything since the start was one file of 0.4 MB, in a few seconds.
3. **Create**. After a few seconds the file is in `downloads` of `preview_status`, with its path.
4. Copy it to `private/money/trade-republic-<from>_<to>.csv`, and delete the download. Never overwrite an older export.
5. Log out: the round button > Services > Settings > **Log out**. Check that the login page is back, then close the tab.

## Check
- Count the rows and the period. If there is also a PDF statement, compare the money in and out for the same days, counting
  `amount` + `fee` + `tax` for each row. They should agree to the cent.
- `amount` + `fee` + `tax` of all rows is close to "Cash" on the site, and T's total value to "Wealth" (without cash).
- Look for sales of shares that the file never bought. Then the period is still too short.
- T's own reader is `readExport` in `feature/money`. Importing the same file twice is safe: T counts each transaction once.
- To get it into T: share the CSV to T on the phone, or Money > Add export.
