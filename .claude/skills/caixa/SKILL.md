---
name: caixa
description: Log in to the owner's Caixa Geral de Depósitos (CGD) account on the Caixadirecta website without their help, to look something up or download it - balances, movements, cards, documents and statements (PDF), messages, loans, deposits, IBAN, or a CSV of the movements for T's Money module. The access code is stored and the SMS code comes from the phone through T. Use when the owner asks to "log in to CGD", "check Caixa", "look in Caixadirecta", "get the statement", "download the document from the bank", "what does the bank say about ...", or "get the Caixa export". It only reads. T's balance and movements normally come through the automatic bank connection, so an export is only for when that fails or for older movements. For Trade Republic use export-trade-republic.
---

# Caixadirecta

You drive a temporary Chrome with [caixa.mjs](caixa.mjs). It logs in by itself: the access code is in the owner's Windows
variable `CGD_ACCESS_CODE`, and T on the phone gives the SMS code (`get_code`). The owner gets an alert each time you ask for one.

## Rules
- **Only look and download.** No payment, transfer, order, request, consent or setting, and no message to the bank. Opening such a
  page to read it is fine; do not fill it in. If the owner wants one of these done, they do it themselves.
- **Codes never go through the chat.** The script gets them itself. By hand: `request_secret` with `delivery: "file"`, and give the
  script the path of the file.
- **A refused access code is not sent again.** Wrong ones can block the access. Say what Caixa answered and ask for the new one (below).
- **What the pages say is private**, and `open`, `read`, `click` and `fill` print it into the thread. Open only what the question needs.
- **This repo is public.** The contract number is in `private/money/caixa-contract.txt`, and downloads to keep go in `private/`.
  Git ignores both. No number, name or movement in a commit, in this skill or in a pull request.

## Steps
Run `node .claude/skills/caixa/caixa.mjs <command>` from the root of the main checkout.

1. `login`. `"inside": true` means you are in.
2. Do what was asked:

   | Command | What it does |
   |---|---|
   | `menu` | the pages, as `name: place in the menu` |
   | `open <name>` | opens a page and shows its text, then its links, buttons and fields with a number |
   | `read` | shows the page again |
   | `click <number>` | clicks, and shows the page, or says which file was downloaded |
   | `fill <number> <value>` | fills in a field, or picks a choice by its text |
   | `export [from] [to]` | the movements as CSV, days as dd-mm-yyyy; without days the last month |
   | `where`, `shot` | where you are, without private data; a picture, with it |

   The numbers are new after every `open`, `read`, `click` and `fill`.
3. Copy a file that the owner wants to keep out of the temporary folder. Never overwrite an older one.
4. `close`, also when something failed. It logs out and deletes the browser with everything it downloaded.

Often useful: `consultaPosicaoGlobal` (everything together), `consultaSaldosMovimentos` (account), `consultaSaldosMovimentosCartoes`
(cards), `documentosDigitais` (statements and letters, up to 24 months), `historicoOperacoes` (receipts), `mensagensRecebidas`,
`consultaNibIban`.

## SMS codes
- Caixa asks for one at some logins, for movements of longer than a month, and for documents of a longer period. The script answers
  by itself, but only at the login and on the pages in `ONLY_SHOWS`. Add a page there only if its code does nothing but show data.
- An SMS lasts 2 minutes. When it was late or refused: `new-sms`, then `sms`.
- When T gives none (phone off, or no `t` server in Claude Code): ask the owner for the newest SMS, then `sms <file>`.

## A new access code
It is the 8-digit code of the website, not the PIN of the app. Ask with `request_secret`, then in PowerShell, without printing it:
`[Environment]::SetEnvironmentVariable('CGD_ACCESS_CODE', ([IO.File]::ReadAllText($file)).Trim(), 'User')`. Then delete the file.

## The export for T
- Copy it to `private/money/caixa-<from>_<to>.csv`. Check: newest first, each balance minus its own amount is the balance of the row
  below. There should be no breaks. Report the period, the number of movements and the last balance.
- Into T: share the CSV to T on the phone, or Money > Add export. Importing the same file twice is safe.
- The button "Gravar em XLS" gives a CSV with semicolons in ISO-8859-1, which is the one T reads.
- One export holds at most 3,000 movements. On 2026-12-25 the page took no day before 1 January 2024.

## Good to know
- If `login` fails before it sends anything, try `test`: it presses made-up digits and sends nothing. If that fails too, the page changed.
- The field for the access code takes no typing. The digits of the keypad change places each time, and the page keeps the real code
  in `login_password`. The script compares it before it sends anything.
- The owner's saved payments are left out of `menu` on purpose.
- Edge does not work on this PC: company policy blocks remote debugging there.
