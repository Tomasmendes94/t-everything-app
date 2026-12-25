---
name: export-caixa
description: Get the movements of the Caixa Geral de Depósitos (CGD) account as a CSV from the Caixadirecta website, for T's Money module, by logging in together with the owner. Use when the owner asks to "get the Caixa export", "export from CGD", "log in to Caixa direta", "update the bank data" or "get the movements by hand", or when the automatic connection (Enable Banking) or the export in Caixa's own app does not work. Needs the owner there, with the phone that gets the SMS. For Trade Republic use export-trade-republic.
---

# Export from Caixa

The way by hand, for as long as the automatic connection does not work. You drive a temporary Chrome with
[caixa.mjs](caixa.mjs); the owner gives two or three codes. Worked on 2026-12-25, for one month and for
everything since 1 January 2024.

## Rules
- **Only read and download.** No payment, no setting, no answer to a question about consent or data on the way.
- **Codes never go through the chat.** Ask with `request_secret` and `delivery: "file"`, and give the script the path of the file.
- **At most two tries with the access code.** Wrong ones can block the access. After a refusal, say what Caixa answered and
  ask again; never send the same code twice.
- **This repo is public.** The contract number is in `private/money/caixa-contract.txt`, and exports go in `private/money/`.
  Git ignores both. No number, name or movement in a commit, in this skill or in a pull request.

## Steps
Run `node .claude/skills/export-caixa/caixa.mjs <command>` from the root of the repo.

1. `start`, then `test <contract>`. This presses made-up digits on the keypad and sends nothing. If it fails, the page changed:
   repair the script before you ask for a code.
2. Ask for the **8-digit access code of the website**, which is not the PIN of the app. Then `login <contract> <file>`.
   Say beforehand that an SMS follows at once and lasts 2 minutes.
3. The answer has `"sms": true`: ask for the 6 digits, then `sms <file>`. Say that it has to be the **newest** SMS.
   Too late or refused: `new-sms`, and ask again.
   Sometimes Caixa skips this SMS: then the login already answers `"inside": true`.
4. `"inside": true` means you are in. `export` gives the last month: the file, the number of movements and the period.
   For longer, `export 01-01-2024` (or `export <from> <to>`, as dd-mm-yyyy). Caixa then wants an SMS code for the period itself,
   and the answer has `"sms": true`. Ask for that code, then `sms <file>`, then `save`. Do not run `export` again: that starts over.
5. Copy the file to `private/money/caixa-<from>_<to>.csv`. Never overwrite an older one.
6. `logout`, `close`, and delete the files with the codes. Do this also when something failed on the way.
7. Check the file (below) and report the period, the number of movements and the last balance.

`where` says where you are, without private data. `shot` takes a picture, which can show balances.

## Good to know
- The field for the access code takes no typing. The digits of the keypad change places each time, and what the field shows
  is not the code: the page keeps that in `login_password`. The script compares it before it sends anything.
- After the login a warning about fraud lies over the SMS field. The script closes it with OK.
- The button "Gravar em XLS" gives a CSV with semicolons in ISO-8859-1. That is the one T reads. "Gravar em TSV" also works, the PDF does not.
- Without a choice you get the last month, and one export holds at most 3,000 movements. On 2026-12-25 the page took no day before
  1 January 2024. Everything since then fitted in one export. If it ever does not, export per year.
- Edge does not work on this PC: company policy blocks remote debugging there.

## Check
- Newest first, each balance minus its own amount is the balance of the row below. Count the breaks; there should be none.
- T's own reader is `readExport` in `feature/money`. Importing the same file twice is safe: T counts each movement once.
- To get it into T: share the CSV to T on the phone, or Money > Add export.
