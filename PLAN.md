# T: The Everything App - plan

Draft 7, 2026-12-24. Phases 0 and 1 are done: phone and tablet both updated from 0.3 to
0.4 without a PC. Phase 2, Birthdays, is out as 0.5; checking it on the phone and tablet is still to do.
Phases 3 to 5, the Health module, and birthdays in Google contacts are out as 0.6;
typed calories as 0.7; quicker screens as 0.8; the new look as 0.9; amounts in photo estimates as 0.9.1. What only the real devices can show is in the "Done when" column of section 7.

## 1. The shape of it

One native Android app, in Kotlin and Jetpack Compose like Birthday Boy, plus two small cloud functions.

```
 Phone (T)                          Tablet (T)
  - reads Health Connect             - same app, same data
  - sends reminders                  - reminders off
        |                                 |
        +---------------+-----------------+
                        |
        Your Google Cloud project (via Firebase)
          - Sign-in      only your Google account is accepted
          - Firestore    meals, weights, plans, daily activity; works offline
          - AI function  the only thing that talks to an AI provider
                        |
              Gemini Helium on Vertex AI   (OpenRouter later, by config)

 GitHub: tag a version -> build and sign -> release -> both devices update themselves
```

| Choice | Why |
|---|---|
| Native Kotlin, not web or Flutter | Birthday Boy's 4,180 lines are Kotlin and can be reused. Health Connect, exact alarms and self-updating are all native Android features. |
| Firebase for data | It runs in your Google Cloud project, syncs phone and tablet, and caches offline, so there is no sync code to write. |
| A new Google Cloud project | Keeps T's data, billing and permissions apart from the existing Email Digest project. |
| One function for AI | Keeps provider keys out of the APK and makes the provider a server setting. |

A second function, `backend/agent`, is how agents reach T: it sends alerts, can read T's data and can ask your phone
for a login code (section 11). `backend/classes` is a job that nobody can call; it is off since 2027-01-01 (section 4). A job that another module needs
is made the same way: its README says what to copy.

## 2. Modules

```
T/
  app/                 shell: navigation, Today screen, settings, updater
  core/module/         the module contract
  core/reminders/      one alarm engine for all modules
  core/data/           sign-in, Firestore
  core/push/           push messages from backend/agent, for the module they are for
  core/ai/             client for the AI function
  core/ui/             theme and shared components
  core/map/            the map with stops, for Lisboa and for classes
  core/vault/          the passwords: encryption and sync, section 13
  core/watch/          what the phone and the watch tell each other
  feature/birthdays/
  feature/diet/
  feature/audiobooks/  the player and the organiser, section 9
  feature/books/       the shelf and the reader, section 9
  feature/money/       spending, bills and investments, section 10
  feature/alerts/      what your agents want you to know, section 11
  feature/codes/       login codes for your agents, section 11
  feature/passwords/   the password manager, section 13
  feature/lisbon/      things to do in and around Lisbon, section 15
  wear/                the app on the watch, section 12
  backend/ai/          the cloud function: the AI, and the bank connection
  backend/agent/       the MCP server for agents, section 11
```

Every module implements one contract:

```kotlin
interface FeatureModule {
    val id: String                       // "diet"
    val title: String
    fun NavGraphBuilder.screens(nav: NavController)
    val place: Place?                    // its icon, colour and main screen: for the bar, All and the bubble
    @Composable fun TodayTop(nav: NavController, card: CardSettings)    // figures for the top of the home screen, if it has any
    @Composable fun TodayCard(nav: NavController, card: CardSettings)   // its part of the home screen, with its own heading
    @Composable fun TodayUrgent(nav: NavController)      // what cannot wait, also when the module is hidden
    @Composable fun line(card: CardSettings): Line?      // the module in one line, and whether it needs you
    val cardOptions: List<CardOption>                    // what you can choose about its card, section 14
    suspend fun reminders(from: LocalDate, to: LocalDate): List<Reminder>
    val remindersChanged: Flow<Unit>
    suspend fun answer(id: String, text: String): ReminderReply   // typed in the reminder itself
    suspend fun refresh()                                // fetch what changed outside T
    val actions: List<Action>                            // what the bubble does without opening T
    val shortcuts: List<Shortcut>                        // hold T's icon; drag one to the home screen
}

// app/Modules.kt - the only place that lists modules
fun createModules(...) = listOf(BirthdaysModule(...), DietModule(...))
```

**Adding a module** means a new `feature/` folder and one line in `Modules.kt`. Navigation, the Today screen
and reminders pick it up from there.

**The look** (2026-12-30) is "Linha T", after T's icon: a blue line and an orange stop. They mark the chosen place in the
bar and in the tabs, and the stop shows how far along a scale you are. The pages are white and flat: rows between thin lines, no cards,
shadows or grey tiles. The main screen of each module opens with a paper-cut picture of Lisbon (`Scene`), which folds away while you
scroll; forms, approvals and all of Passwords have a plain title. It is always light, also when the device is in dark mode.

- One palette (`Palette` and `Tone` in `core/ui`), and no screen makes its own colour. Blue is only for what you can tap, teal is health,
  listening and money that comes in, navy is money that goes out, books and passwords, amber is a warning, red an error. Orange is only
  the stop. A warning always has words and a symbol too.
- Titles and big figures are in Bricolage Grotesque, the rest in Google Sans Flex, both under the Open Font License.
- One blue button per screen (`PrimaryButton`). The name of a field is above it.
- Lisboa is in Portuguese, the rest in English. Money always shows its cents.

A new module gets the look from the parts in `core/ui`: `TScreen`, `Rows`, `Scale`, `Buttons`, `TIcons`.

Two rules keep this true:

- A feature may use `core`, never another feature.
- Each module owns its data: its own part of Firestore, `modules/<id>`.

Modules are compiled in. Loading them at run time would add complexity and gain nothing, since every
change ships as an app update anyway.

## 3. Birthdays

**Reused as is:** the date, template, phone-number and reminder-planning code with its unit tests, and the
screens.

**Changed:**

- `ReminderScheduler` became `core/reminders`. It keeps the hard parts: one exact alarm, catch-up after a
  reboot, never showing a reminder twice. It now asks every module for its reminders.
- The Room database is gone. Contacts are read from the device, and Firestore already keeps its own copy of
  the synced data on the device.
- `BirthdaysApp`, `MainActivity` and `AppNavHost` went away; the T shell took over their jobs.

**Birthdays live in Google contacts.** Decided on 2026-12-23. A birthday you set in T is written to the Google
contact, so it exists outside T too, and Google brings it to the other device. T changes nothing else in the
contacts. For a contact that is not in Google, T keeps the birthday itself, and moves it once the contact is in
Google. Where several accounts have a birthday for the same person, Google's counts.

**Birthday Boy's data is moved once.** Decided on 2026-12-23, replacing "no data move": that assumed all
birthdays were in the contacts, but Birthday Boy kept the ones you typed, and the contacts you hid, to itself.
A one-off script on the PC reads its database over USB and writes to T's cloud; the app has no import.

**Synced through Google Cloud.** What you set in T (hidden contacts, chosen numbers,
templates, scheduled messages, sent/skipped marks, settings) goes to Firestore, so phone and tablet show the
same thing at the same time. Each device still reads its own contacts, and a contact you set nothing for never
reaches the cloud. For the others, the name is stored along with what you set.

- **Which contact is which.** Android's own contact keys differ between devices: they contain row numbers and
  change with every linked account, such as WhatsApp. T uses the ID that Google gave the contact, which is the
  same everywhere. A contact that is not in Google is recognised by its name and number. If a key disappears
  because contacts were merged, the data goes to the contact with that name, if there is exactly one.
- **Both devices change something.** Changes to different things about the same person are both kept. For the
  same thing, the change that reaches the cloud last wins.
- **T is closed on the other device.** It looks for changes when it opens, before it shows a reminder, and about
  once an hour. So a message you schedule on the tablet for ten minutes later can come late on the phone.

**Two devices.** A per-device switch, "This device sends reminders", starts on for a phone and off for a tablet.
Without it every reminder arrives twice. The switch and the list of reminders already shown are not synced.

**Who gets in.** The APK is public, so anyone can find the address of the database. `firebase/firestore.rules`
lets in one Google account, only when Google itself vouches for it, and refuses everyone else. That account is not
named in the repo: `firebase/deploy.mjs` fills it in when it publishes the rules. The key in the APK works only
for T's own signature and only for sign-in and Firestore. Debug builds use the Firebase emulators and never the
real data; `scripts/sync-test.sh` runs the two-device test on them.

## 4. Diet and activity

| Feature | How it works |
|---|---|
| Weekly planner | A 7-day grid with breakfast, lunch, dinner and snacks. Copy last week, reuse saved meals, tap a planned meal to log it as eaten. |
| Typed calories | Type a meal the short way ("200g frango, arroz, 1 ovo"), in Portuguese or English, and the AI returns the same list as for a photo. It assumes a normal portion where you give no amount, with a wider range. Works for planned meals too. The way through it is short on purpose: Log a meal (or its shortcut on the home screen), type, the keyboard's own button saves. |
| Calories afterwards | Save does not wait for the AI: the meal is there at once as "Estimating…", and its calories follow, also when T is closed (WorkManager, `feature/diet/.../Estimates.kt`). Without a connection it waits for one. The question is saved in the meal (`ask`); an answer only counts while the meal still has the same one, so deleting the meal, changing its text or entering calories drops it. After 8 tries, or when the AI finds no food, the meal says "Could not estimate". "Estimate first" waits, as before. |
| Photo calories | Take a photo, add an optional note ("fried in butter, I ate two"). The AI also gets what you typed as the name of the meal, and an amount in either counts over what the photo shows. It returns each food with grams, kcal and a low-high range, and shows what it counted: "Bread rolls (2 × 70 g)". You correct it, then save. |
| Activity | Plan an activity per day; actual steps, exercise and calories come from Health Connect. |
| Classes | "Find a class" under Fitness on Today, and in the activity of a day: classes of Urban Sports Club near your way home, and a reminder before cancelling one costs money. See below. |
| Balance | Calories eaten against calories burned, per day and as a 7-day average. |
| Weight | Reminder on Monday and Thursday morning, skipped if you logged in the last two days. Type the number in the notification itself. |
| Tips | At most one a week, from a summary of your last 14 days. Shown as a card on Today, with no notification. |

- **A photo estimate is a guess.** Hidden oil, sauces and portion depth do not show in a picture. That is why
  you confirm it, and why the range is shown.
- **The weight trend is the real check.** If the balance says you are losing and the scale disagrees over
  three weeks, the calorie figures are off.
- Photos stay on the device that took them. Only a reduced copy goes to the AI function, which does not store it.
- **Checking the estimates.** T keeps the AI's own total next to your corrected one. Weigh a meal, correct the
  grams and turn on "I weighed the food"; the Health settings then compare the two over your weighed meals. This is for
  photos only.

**In the app** the module is called Health, with four tabs: Day, Week, Balance and Weight.

**Quick and safe to use** (2026-12-24, from the advice of two AI models on the screens of 0.7). The total and Save
stay in sight while you enter a meal, and each food is one line until you tap it. "Estimate again" is only offered
after you changed the text, photo or note, because it replaces your corrections. A tap that logs or deletes a meal can be
undone for a few seconds. The week shows what you ate on the days that are over, and only offers to plan the others.

**Data.** Everything is under `modules/diet` in Firestore. What grows with time (meals, weights, days) is read by
date range, because Google charges per document read. Planned meals and the meal eaten from them share one ID, so
logging or copying twice, even on two devices that are offline, never gives a meal twice.

### Classes near your way (built on 2026-12-29)

- **Which ones.** You type home and work once. T shows the classes of Urban Sports Club for your membership up to 3 km from the way by car, and up to 4 km as
  "A bit further". On a working day those from 17:00, with those from 16:00 folded under "Earlier"; in the weekend and on national holidays (2027-01-01) at any hour, near home only.
- **Another search, for once** (2027-01-01). "Change" on that screen widens it: any time or a part of the day, up to 8 or 15 km or any distance, from home or from the way.
  It is forgotten when you leave the screen, and Today always keeps the usual search.
- **The map** (2027-01-01) has a stop for each studio with the number of its classes, and your home. A tap shows the classes. It is the map of Lisboa, now in `core/map`.
- **The reminder.** A class you add to the plan keeps the moment until which you can cancel for free. T reminds you two hours before it, or at 20:00 the evening
  before when that would be at night. For a class that is not in your calendar T does not know whether you booked, so it says "If you booked it".
- **Free places** (corrected on 2027-01-01). What the timetable calls `spots_left` is how many places a class has in all. Only the page of the class itself says "Free spots: 0 of 5", so T reads
  that page for each class that it shows, and keeps it for five minutes. Until then the class has no number. Today leaves out the full ones.
- **What you booked** (2027-01-01) comes from the calendar of the device, where Urban Sports Club puts each booking with a link to the class (`data/Bookings.kt`). T shows it as "Booked" under Fitness, in
  Find a class, and in Day and Week of Health, and reminds you before cancelling costs money. Each device reads its own calendar, after you allow it once, and nothing of it is saved in Firestore. T asks the site
  once per class until when you can cancel. When you cancel a class but its event stays in the calendar, T still shows it.
- **T does not book.** The button opens the class in the app of Urban Sports Club (tried on the phone on 2026-12-29), or on the site without the app. You book and cancel there. Booking from T would need your login, and a booking or cancellation that fails unseen costs money.
- **The timetable is read from the public website** (`data/UrbanSports.kt`, `domain/ClassPages.kt`), without an account. There is
  no official interface, so it can stop; T then says so and the rest of Health goes on. The membership terms do not mention automatic reading, but say that a member
  may not "reproduce, process, share" the contents without consent.
- **Places.** The site gives only addresses. Android's geocoder turns each into a point once, which stays on the device. The route comes once from the public
  OSRM server, which only gets home and work rounded to about a kilometre. The addresses and the route are in Firestore, never in this repo.
- **Not built:** gyms, padel and other offers without a timetable.
- **On Today** (2026-12-30) the part under the figures is Fitness, in place of the meals of the day, which are in Health > Day: what you planned, and the next one, three or five classes
  of today or tomorrow. Since 2027-01-01 T asks the site for them when you open Today, at most every half hour. A tap opens the class.

#### Ideas for later (written down on 2027-01-01, not decided)

- **"Book when free".** A button on a full class saves a request in Firestore. A small script on the owner's computer, started every few minutes by Windows, looks for requests, checks the class, books when a place
  opens, and sends an alert whether it worked or failed. It gives up when cancelling starts to cost money. No new cloud service, and no thread of T3 Code: that would use AI only to wait. It needs the computer on,
  and the login of Urban Sports Club (section 13), which is now only for reading. Nobody has tried to make a booking this way yet. Try it first on a class that the owner wants.
- **When booking opens** is not on the site: none of 87 class pages had it, and a class without bookings can be closed or just not popular. Their help page says most classes open "up to 14 days in advance",
  which differs by studio. So T does not guess.

#### The job that kept them fresh (built on 2026-12-29, off since 2027-01-01)

**The owner stopped it on 2027-01-01** and its scheduled tasks are deleted. T no longer reads what it wrote, so nobody warns you when a planned class moves or is gone. The rest of this part is how it worked.

**Since 2026-12-30 it ran on the owner's own computer**, started by a scheduled thread of T3 Code (`backend/classes/local.mjs`). The Cloud Run job is still there, with its schedule
paused. The database, the alerts and the rest of the cloud stay as they were.

`backend/classes` was made as a Cloud Run job. At 07:00 and 15:00 Lisbon time it reads today and the next seven days: no AI, no browser, no login, about 75 to 100 requests one after
the other.

- **T shows the saved list at once**, with its time, and still asks the site for the day that is open, because the free places change all day. If the site does not
  answer, the saved list stays.
- **A planned class that moved or is gone gives an alert** (priority high). When it moved, the plan and its cancellation reminder go along. When it is gone, the plan says so and
  the reminder stops. This looks at most seven days ahead.
- **A failed reading never looks like a cancelled class.** The site says how many classes there are, and a day only counts when T read them all. A class is gone when two complete
  readings of the day do not have it.
- **After two failed runs in a row, one alert** that the job does not work. That does not cover a schedule that never starts: then only the time of the list shows it.
- **It has an identity of its own**, which can use the database, send alerts and start the job. Google cannot limit that to some documents, so the code does: it writes only the
  timetable, its own status, and the plan of a class that changed.
- **The login of Urban Sports Club is stored for it**, in Secret Manager, and only this identity can read it. That is for reading your bookings, later: signing in from Google's
  servers was tried on 2026-12-29 and works with plain HTTP. No code uses the login yet, because nobody has seen how a booked class looks there. It will only read. Section 13 says why this
  login is not in the vault.

### Google Fit, not Google Feed - and really Health Connect

Google Feed is a stream of articles and holds no activity data, so this plan assumes Google Fit. But T cannot
connect to Fit directly. Google says: "As of May 1, 2024, developers cannot sign up to use the Google Fit APIs
(including the REST API)." [1]

The replacement is **Health Connect**, Android's on-device store for health data:

- The Google Fit app can feed it, through its setting "Sync Fit with Health Connect" [2].
- On Android 14 and up it can also count steps by itself [3].
- Its data stays on the device. So the phone reads it and saves a daily summary to Firestore, and the tablet
  shows that.

Health Connect only totals steps and exercise from apps on its priority list. An app gets on it when you give it
access on Health Connect's own screen.

If no source supplies calories burned, T estimates them from your height, age, sex, weight and steps, and
labels the figure as an estimate.

## 5. AI

The app asks for a **task**, never a model:

```
POST /ai/meal-estimate   photo + name + note, or a typed meal -> foods, grams, kcal, range
POST /ai/weekly-tip      14-day summary                -> one tip
```

The function maps each task to a provider and model. The defaults are in `backend/ai/tasks.mjs`, and the setting
`T_MODELS` on the service replaces them:

```json
{"meal-estimate": {"provider": "vertex", "model": "gemini-helium", "thinking": "LOW"}}
```

There is one adapter per provider: Vertex now, OpenRouter when you want it. Switching changes that setting and
needs no app update. The function runs on Cloud Run in Madrid, one instance at most (`backend/ai/README.md`). The answer format is fixed and checked in the function, so the app sees the same thing
from any model. The function accepts calls only from your Google account; otherwise anyone who found the
address could spend your money.

### Cost

Assumes 5 photos a day. Measured on 2026-12-23 with one real meal photo, sent twice: about 1,560 input tokens, 350
output tokens and up to 500 thinking tokens, which are billed as output; the answer took 4 to 7 s. A weekly tip
took 1,264 input and 864 output tokens, so about $0.01 a week. A typed meal (ten tried on 2026-12-24) took about 620 input and
150 output tokens, so about $0.002, and 2 to 4 s.

| Model on Vertex | Per 1M tokens, in / out | Per photo | Per month |
|---|---|---|---|
| Gemini Helium | $1.50 / $7.50 | about $0.009 | about $1.30 |
| Gemini 3.5 Flash-Lite | $0.30 / $2.50 | about $0.003, if it uses as many tokens | about $0.40 |

At this volume Firebase and the function should fit in their free allowances. The function requires the
pay-as-you-go plan (a billing account).

**OpenRouter would not make Helium cheaper.** It lists the same $1.50 / $7.50 with "no markup" [5], then charges
5.5% (minimum $0.80) on each card top-up [6]. It pays off only for a cheaper model from another company. For a
cheaper Gemini, change the model on Vertex.

### Two things to know about Helium

1. **Access works, tested on 2026-12-23.** Google's model page says: "Gemini Helium is available to verified
   enterprise customers in select regions." [4] Even so, `gemini-helium` answered from the existing Email Digest
   project: text on `global` and `us`, and an image with a structured answer on `global` (2.4 s, 1,304 input and
   137 output tokens). T's own project passed the same tests on the same day, and named the foods in a real meal photo. That
   photo took 13 s with default thinking, so the `LOW` setting above matters. If access is ever withdrawn, use
   Gemini 3.5 Flash-Lite, which passed the first image test.
2. **No EU processing.** Helium runs on the `global` and `us` endpoints only. Google keeps abuse-monitoring logs
   for up to 30 days, and staff may review them for customers on its standard online terms. Flash-Lite has an
   `eu` endpoint.

## 6. Updates without a PC

**The single location:** `https://github.com/Tomasmendes94/t-everything-app/releases/latest/download/T.apk`. That address
always serves the newest version.

1. You (or an agent) push a version tag.
2. GitHub Actions runs the tests, builds the APK, signs it and makes a draft of the release. You sign that on the PC with the second key
   (`scripts/sign-release.mjs`, section 13), and only then it is published.
3. T checks once a day and when opened. It downloads the new version, checks its checksum and installs it.
   Installing closes the app, so an update found while T is open goes in when you leave it, or when you tap
   "Update now".
4. The first install on each device is by hand: open the link and allow installs from the browser. T then asks
   once to be allowed to install its own updates. Without that, Android asks on every update.

After that, Android 12 and up lets an app update itself without a prompt if it targets a recent Android version
and declares the right permission [7]. Android can still ask, so T also handles a one-tap confirmation.

| Alternative | Why not first choice |
|---|---|
| Firebase App Distribution | Free and solid, and the best fallback. But builds expire after 150 days, updates arrive by email and a tester page, and its in-app SDK is still beta. |
| Play Store internal testing | Needs a paid developer account, and Play restricts the exact-alarm permission Birthday Boy uses. |
| Obtainium (an open-source updater app) | A second app to maintain. It can read the same GitHub releases, so it stays available as a backup at no extra work. |

### Signing key and app ID: decide once

- Birthday Boy is signed with this PC's debug key. T gets **its own release key**, stored in GitHub's secrets
  with a copy in your password manager. If the key is lost, no update will install over the old app.
- Google is starting to block apps from unregistered developers. The global rollout "will begin in January 2027"
  and expand over several months "to cover all installation sources" [8]. No date for Portugal is published.
- Register T under a free **limited distribution** account: up to 50 devices and no government ID. It needs a
  Google payments profile and 2-step verification. You authorise each device once with a QR code [9].
- That account accepts only app IDs "never seen before on Android" [9]. This is why T gets a new ID instead
  of keeping `com.personal.birthdays`.
- T's ID is `io.github.tomasmendes94.everything`, registered on 2026-12-23, with both devices authorised.
  The release workflow refuses to publish an APK signed with any key but T's.

## 7. Order of work

| Phase | Result | Done when |
|---|---|---|
| 0. Checks | Google Cloud login renewed (done), new project created, Helium tested there, signing key made, app ID registered | One real food photo gets an answer from Helium, or we know we need Flash-Lite |
| 1. Shell and updates | An almost empty T with the release pipeline | Both devices go from 0.1 to 0.2 without a PC |
| 2. Birthdays | Sign-in and Firestore set up, module moved in, synced | A change made on the phone appears on the tablet, and the other way round |
| 3. Diet basics | Planner, manual meal log, weight reminders | A meal logged on the phone appears on the tablet |
| 4. Photo calories | AI function and photo screen | 10 meals you weighed are compared with the estimates |
| 5. Activity and tips | Health Connect, balance, weekly tip | T's steps match the source app for a week |
| 6. Audiobooks | Player for a folder on the phone | You switch between three books for a week and each resumes in the right place |
| 7. Books | EPUB and PDF reader, files and page synced | A page read on the phone opens at the same passage on the tablet, and the other way round |
| 8. Money | Caixa and Trade Republic in one place | Four weeks in which T's balances agree with those in the two bank apps |

Updates come before features because every later phase ships through them.

## 8. Decisions and open points

Decided on 2026-12-23:

0. **Personal use only.** T is never published: no Play Store or other app store, no Google "full distribution"
   account, no listing or promotion. Only the owner's own devices run it.
1. **Repo:** public. Nothing personal goes in it: no keys, no exports, no Firebase admin credentials. The signing
   key lives only in GitHub's secrets.
2. **Activity source:** Health Connect.
3. **Photo processing:** any region is fine, so Gemini Helium stays the first choice.
4. **Where the data is:** Firestore in Madrid (`europe-southwest1`). A database cannot be moved afterwards.

Decided on 2026-12-24:

5. **The look** follows the Google Health app, always light, not the wallpaper's colours (section 2).
6. **The icon** is a T of three coloured pieces on a light background. The white T on black looked like another app's.
7. **Balance and Weight** stay two tabs.

Still open:

1. **Which app the watch records to.** That app has to share its data with Health Connect.
2. **How far "fitness" goes.** Built now: one planned activity per day, and steps, exercise minutes and calories
   from Health Connect. Workouts with exercises, sets and weights are not in the plan.

## 9. Books and audiobooks (released as 0.10 on 2026-12-24)

Two modules.

### Audiobooks

Local only for now: the files and the progress stay on the phone.

- **Finding the books.** You choose the audiobook folder once. A subfolder with audio files is one book, its files
  in name order (2 before 10); a loose file is one book. Titles, authors, chapters and covers come from the files' own
  tags and from pictures in the folder.
- **Organising the folder.** On request, the AI gets the names, lengths and tags of the files (never the audio) and proposes
  Author/Title folders. You check and change the proposal, and only then does T move files. It never deletes or replaces
  one, and "Undo" puts all of them back. Loose parts that become one book keep their places, and get them back on an undo.
- **Every book has its own position.** It is saved every few seconds while playing, and on every pause, jump and
  change of book.
- **A jump by mistake.** After any jump, "Back to 3:12:40" returns to where you were. An undone jump leaves no trace
  in the position.
- **What you really heard.** T records each uninterrupted stretch, from play to the next pause or jump, as a start
  and an end in the book's own time. So ten minutes of the book count as ten minutes at any speed. The book's
  bar shows the heard parts and the gaps, and a list of stretches lets you go back to the end of any of them.
- **The rest:** speed per book, sleep timer, chapters, and controls on the lock screen and headphones. Playback uses Media3.

### Books

- **Reader:** Readium (BSD licence) for EPUB, Android's own PdfRenderer for PDF, both without copy protection. Readium stays
  at 3.3.0: 3.4.0 needs a newer Android Gradle plugin, and its PDF part needs packages from outside Maven Central.
  No shop and no recommendations.
- **From other apps:** T can be the default app for EPUB, and takes EPUB and PDF that you share to it. T is not offered as the
  default for PDF, or it would keep and sync every invoice you look at.
- **Files** go to Cloud Storage in T's own project, closed to everyone but the owner like Firestore. Each device
  keeps a copy of the books you open, so they can be read offline.
- **Position** is a place in the text, not a page number, because the number of pages depends on the screen and the
  letter size. It is synced through Firestore. The newest place opens. T asks only when both
  devices read on without knowing about each other, such as offline.
- **Play Books** stays separate: T does not exchange its reading position with it. A book moves over once, as a file.

## 10. Money (0.11, 0.14 and 0.15 released on 2026-12-25, 0.17 on 2026-12-26)

What you can still spend this month, where the money went, and what you own at Trade Republic.

### How the data gets in

| Bank | Way | Your work |
|---|---|---|
| Caixa | Automatic, through Enable Banking, a licensed Finnish service that reads accounts through the interface European law makes banks offer. Free for your own accounts [10], and it lists Caixa, as a beta [11] | One set-up of about half an hour (`backend/ai/README.md`), then permission again every 180 days |
| Caixa, as a fallback and for older history | The file from Caixadirecta's website, shared to T | A few minutes per export |
| Trade Republic, the cash balance | Automatic, also through Enable Banking | Permission again every 90 days |
| Trade Republic, everything else | Its own transaction export: card payments, trades, dividends and interest in one file | About a minute each time; share the file to T |

- **From Trade Republic only the balance is automatic, on purpose.** For movements the bank interface gives only dates and amounts (seen on
  2026-12-26: 100 movements, none with a text), so T could not tell what they were. The
  tools that read everything use Trade Republic's private interface, need approval in its app about once a day, and its
  customer agreement forbids them and allows it to close the account [12].
- **Export as often as you like, with any period.** T recognises what it already has, also when the same payment comes from the file and from
  the connection. Two equal coffees on one day stay two.
- **The key for the bank connection** is only in the cloud function. T keeps the session in Firestore, which is useless without the key.
  Enable Banking and the function see the movements while they pass them on; neither the function nor its log keeps them.

### What it does with it

- **One monthly limit** for flexible spending, instead of a budget per category. Bills are apart, and there is an amount to keep. "Left to
  spend" is what is left of the limit, or of the money in the accounts after the bills, whichever is lower. If a balance is missing or older than
  10 days, only the limit counts and T says so. A balance can be newer than the movements: then it counts, and T still says that movements are missing.
- **Moving money is not spending.** Transfers between Caixa and Trade Republic, and investments, are recognised and left out. A refund lowers
  the spending on the same shop.
- **Categories** come from what you chose, then your rules ("always for this shop"), then what the bank says, then a list of well-known Portuguese
  names. What T does not recognise counts as spending and is listed under "To check".
- **Investments:** units and cost, first in first out, with the last price from LS Exchange, where Trade Republic trades. That site sees which
  securities T asks for, not how many you have. For the value of past months (0.14) it is also asked for those you sold. It has no official interface, so prices can stop; T then shows the last known ones with their date.
- **Past months** (0.12) are worked out by the same code as the Month tab, so the charts can never disagree with it. "Usually" is the median of the six
  full months before, and only of months in which T has every account that pays that category; with fewer than three it says nothing.
- **Over time** (0.15) shows the last 12 months until you choose another From and To, because one very big payment flattens every other month.
- **A shop** is what is left of the bank's text without numbers and towns. Branches with different names are different shops. An MB WAY transfer is known by
  the partly hidden phone number.
- **Sorting** what T does not recognise makes one rule per shop. A line that is imported again gets its better category from the shop code (MCC).
- **Bills that come back** (0.13) are suggestions, found from the payments alone: the same shop, a regular distance and mostly the same amount. In doubt T
  says nothing. You add one as a bill or say that it is not one. Monthly ones also show on the Month tab, quarterly and yearly ones only under Bills.
  When a bill is paid with another amount, T says since when and offers to change it. "Due soon" is what has to be paid in the next days.
- **Value over time** (0.14) uses the closing price at the end of each month, which LS Exchange gives back to before your first purchase, already
  corrected for splits. A month in which a holding has no usable price has no value, instead of a wrong one.
- **Return per year** is money-weighted (XIRR): when you put money in counts, and so do dividends and what you gained or lost on what you sold. T shows
  it only from a year after the first purchase, and only when no purchase or price is missing.
- **All sums are done in code**, in whole cents. No AI is used here.

- **The advice on investments** is not in T: scheduled tasks of T3 Code give it, three times each weekday. Since 2026-12-31 they read holdings, cash and trades from T with
  `backend/money/portfolio.mjs`, on the owner's computer, so an export only has to go to T.

Not built: notifications, credit cards, split payments, taxes, reminders.

### Roadmap

Agreed on 2026-12-25: everything up to 0.14, in this order.

| Version | What it adds |
|---|---|
| 0.12 See your money (released in 0.14) | Spending and income per month as charts, each category against its usual level, a page per shop, search by amount, better categories, and a quick way to sort what T does not recognise |
| 0.13 Bills find themselves (released in 0.14) | Suggested subscriptions and bills to confirm, price rises, what is due soon |
| 0.14 Investments (released in 0.14) | Invested amount over time, return per year, dividends and interest per month, how the money is spread |
| 0.15 Over time for a period (released) | From and To, starting with the last 12 months |
| 0.17 Trade Republic's balance (released) | The cash balance through Enable Banking; the Caixa connection is live since the same day |

Proposed for afterwards, not decided: less exporting (Trade Republic payments from the phone's notifications);
later a tax checklist per year, split payments, saving for yearly costs, credit cards.

## 11. Alerts and access for agents (released as 0.16 on 2026-12-26)

An agent or a script sends an alert, and the phone shows it within seconds, also when T is closed. `backend/agent` is an MCP
server on Cloud Run that only runs while somebody calls it, so it stays within the free allowance [13]. Push messages are free [14].

| Priority | What the phone does |
|---|---|
| low | Shows it in the list of notifications, silently |
| normal | Makes a sound |
| high | Makes a sound and pops up |
| alarm | Rings like an alarm clock until you stop it, for 5 minutes at most, and turns on the screen. Also on silent, and in Do Not Disturb as long as that lets alarms through |

- **The four priorities are for every module.** They are in `core/module` (`Priority`), and birthday and weight reminders use them too.
- **An alert is saved before it is pushed.** If the push message gets lost, T finds the alert when it looks for changes, about once an hour.
  An alarm that comes more than an hour late does not ring any more; it pops up.
- **Which device:** the ones with "This device sends reminders" on. Every device shows the list, and opening it on one takes the
  notifications down on the other.
- **A key for each kind of access.** One can only send alerts. The read key can also read, and only what `backend/agent/data.mjs` lists.
  Nothing can be changed through it. Reading is off unless the service is deployed with `T_READ=1`.
- **T plays the sound of an alarm itself** (`core/reminders/Ringer.kt`), at the volume of alarms. Up to 0.17 Android did, and it plays
  nothing when the phone has no alarm sound. T then takes the ringtone, or else beeps. A service keeps T running while it rings.
  Settings warns when the volume of alarms is at zero.
- **Each notification is its own group.** Android 16 otherwise bundles all of T's, and then only the first makes a sound. That was
  also so for two birthdays at the same moment.

### Login codes for agents (released as 0.19 on 2026-12-27)

When an agent logs in somewhere for you, it can ask T for the code that the service sends. `get_code` alerts you, wakes the phone and
waits up to 25 seconds. The phone answers with the code and who sent it, never with the message.

- **Off until you switch it on**, per device: Settings > Codes for agents. It has its own key, `t-code-key`.
- **A code is never saved.** The phone keeps the ones of the last 5 minutes in memory and sends one straight to the call that waits for it.
  Each is given once, as long as T keeps running. This needs the service to run as one instance, which it does.
- **You see every question, but do not have to approve it.** Decided on 2026-12-26: otherwise you still need the phone in your hand.
- **You approve each code for a payment** (2026-12-31; before, those stayed on the phone). A bank uses the same SMS for both, so when a message has an amount or
  a word such as payment, transfer or purchase (English, Portuguese, German), T shows a notification. It opens a screen with the message, and you give the code or refuse.
  Only the agent that asked gets it, then or when it asks again. That it is a payment is a guess from the words: a message that has none of them gets through.
- **SMS and notifications.** An SMS only needs the SMS permission. Android 15 and later hide a code in a notification from apps like T, until you
  run once `adb shell appops set io.github.tomasmendes94.everything RECEIVE_SENSITIVE_NOTIFICATIONS allow`. Being the companion app of a watch
  also gives that right; tried on an emulator, not built.
- **Do not raise `targetSdk` to 37 without a plan for this.** Android 17 then gives T an SMS with a code only after three hours [15]. A message in the WebOTP format
  comes late in any case.

Not covered, because no code is sent: authenticator apps, passkeys, and logins that you approve in an app.

## 12. The watch (step 1 released as 0.20 on 2026-12-27, step 2 built on 2026-12-29, in 0.22)

For a Pixel Watch 3 with Wear OS 7.1. A second, small app (`wear/`) with the same ID, key and version as T on the phone, because Google
Play services only connects two apps when ID and key are the same [16].

| Step | What it adds |
|---|---|
| 1. Calories (built) | A tile with what you ate today, three buttons that add calories, and Undo. The same in the app itself |
| 2. Saved meals and budget (built) | A tile to log a meal you saved, and one with what is left to spend: never the balances, because a wrist is easy to read |
| 3. The rest | A meal you speak, weight, figures on the watch face, alarms on the wrist |

- **The phone does the work.** The watch has no sign-in and no database. It gets a few figures and sends back what you tap, so all sums stay in
  one place. Without the phone it shows the last figures, and a tap waits on the watch.
- **Nothing is counted twice or lost.** Every tap has its own ID and is offered to the phone until its figures count it. The phone remembers which ones
  it has handled, so a meal that you delete there does not come back.
- **Tiles, not Wear Widgets.** The new widgets are still an alpha, need a newer build, and Google's own table says that a Pixel Watch shows
  them as a tile anyway [17].
- **Quick add** goes to the meal of that time of day. The amounts are in the Health settings.
- **Saved meals.** The tile has the two that fit the time of day best, the last used first; a list in the app has the others. A meal without calories
  is left out. The phone logs the saved meal with its foods, not only its calories.
- **Budget.** What is left to spend, of which limit, and the date of the oldest bank data in it. A tap opens the bills of the next two weeks. The
  figures of a month that is over are not shown.
- **Updates.** The phone sends the watch the app of its own version, about 3 MB, and the watch installs it. That needs one adb command at the first
  install (README of `wear/`). It works on the real watch: on 2026-12-29 it went from 0.20 to 0.21 by itself, in under a minute.
  Google says that its check of developers is only for phones and tablets, and not for adb [18].
- **Testing.** Two emulators cannot be paired here, so `scripts/watch-test.sh` tests each side by itself on a watch emulator.

## 13. Passwords (built on 2026-12-27 and 28, in 0.21)

T as the password manager on the phone, the tablet and a personal PC. The vault lives in T; a PC asks the phone for one login at a time.

### Where it fills in

| Where | How | Suggestion in the field? |
|---|---|---|
| Android apps | T is the autofill service. Some apps, often banks, may block it | Yes |
| Chrome on Android | The same, with Chrome's setting "Autofill using another service" [19] | Yes |
| Personal PC | T's browser extension. You choose the login in the field and approve it on the phone or tablet | Yes |
| A PC where nothing can be installed | A web page with a QR code: scan it with T, choose the login, approve, copy. The password shows for about 30 seconds | No |
| Passkeys | Android's Credential Manager, from Android 14 [20] | Yes, on Android |

No desktop app. In Windows programs you copy and paste.

### How it stays safe

- **Encrypted on the device**, site names included, with a random vault key and a well-known library, no cryptography of our own.
  Firestore and the service in between only see unreadable data, and T treats both as untrusted: researchers found attacks on four
  well-known password managers that a hacked server could use [21].
- **Unlocking** is by fingerprint, with the key in the phone's security chip, or by master password. Never by the phone's PIN: a thief may have seen it.
- **The vault is never on a PC.** A PC gets one login per approval, encrypted for that browser, and the approval shows the site's name.
  So a hacked PC exposes only the logins used on it.
- **Only on the right site or app.** The extension compares the exact address; on Android, T checks the browser or app that asks. Suggestions inside a
  page are a target for clickjacking [22], so the extension sends nothing without the approval. The QR page cannot check the site: you do.
- **On Android, exactly:** T believes what a browser says about the site only for nine browsers, each known by its signing certificate. A login fits only the same
  host (with or without "www."), and never a part of the page that is from another site. An app fits by its certificate, or when the login's own site says that the app is its own.
  Anywhere else T offers nothing by itself: you choose a login, and T first shows both names and asks.
- **The QR page, exactly:** the page makes a key pair and a random token that never go into the code; the code has the public key and the token's hash. T encrypts one
  login for that key (HPKE), after the fingerprint or the master password each time. A small service, `backend/share`, keeps it unreadable in memory for at most a minute
  and gives it once, to whoever has the token. T shows it a key that is good for nothing else, never the Google sign-in, so a hacked service reaches nothing of T. What remains: whoever can publish a changed page there could read later logins, and T cannot see whose code you scan.
- **Passkeys, exactly:** T makes or uses one only for the site that the browser names (the same nine browsers) or that names the app as its own, after the fingerprint or the master
  password each time. It is in the vault before the site hears of it. A site that shares passkeys with another domain ("related origins") gets nothing yet.
- **"Never send to a PC"** can be set per login, for the bank and the main Google account.
- **An agent gets a login only when you approve that one on the phone**, and never the vault or the master password: see "Logins for agents" below. Decided on 2026-12-29.
  Until then agents got nothing at all. With the login codes of section 11, an approved login can now be a whole login.
- **Updates need a second signature.** Today, whoever takes over the GitHub account could send T an update that reads the vault. T will only install
  an update that is also signed with a key kept off GitHub: on the PC, with a passphrase, and a copy on a USB stick next to the recovery sheet. The owner decided on
  2026-12-29 that agents sign releases with the passphrase from a variable on the PC. So it protects against a taken-over GitHub account, not against a taken-over PC.

### Logins for agents (built on 2026-12-29)

An agent on the PC that has to log in somewhere for you asks T. The phone shows who asks and for which site; you choose the login, and approve it with the
fingerprint or the master password, or refuse. Each time, one login.

- **The agent does not see the password.** A program (`.claude/skills/logins`, which is only on the PC of the owner and not in this repo) opens a Chrome of its own, asks T, and types the login into the page. It types only
  when the page is still at the address that you approved, and prints nothing of it. This keeps a password out of chats and logs. It is no wall against an agent
  that means harm: that one controls the same PC.
- **A secret without a website, such as an API key, goes to a file on the PC** (decided on 2026-12-29). The agent gives its name and what it is for, and you choose
  and approve it the same way. T says that it is saved in a file, and the signature tells the two kinds apart. The agent uses the file without printing it and
  deletes it, and after an hour it is deleted anyway. Until then the agent, and every program that runs as you, can read it: websites keep the way above.
- **Only the PC that you scanned can ask.** It signs each question, and T knows its key from a QR code that you scan once. So neither `backend/agent`, which only passes
  the question on, nor who takes it over, can ask for a login or change which site you read.
- **The answer goes the way of the QR page:** encrypted for that one program, through `backend/share`, once, for at most a minute. A refusal looks the same from outside.
- **A question is over after four minutes.** "Never send to a PC" also counts here.
- **Not the master password on the PC**, although that was the first idea: it opens everything, and what an agent has read cannot be made unread.
- Not possible: passkeys, logins inside a frame of another site.

**One login is kept outside the vault:** that of Urban Sports Club, for `backend/classes` (section 4, decided by the owner on 2026-12-29; that job is off since 2027-01-01, so nothing uses the login now). A job that runs by itself at 07:00 cannot wait for
an approval on the phone, and the vault gives nothing without one. So there is a copy in Secret Manager, which only that job can read. After changing the password, change the copy too.

### How it syncs

- **One encrypted document per saved version of a login**, through Firestore like the rest of T. A version is never changed, only followed by the next one, so
  one device cannot overwrite another. Every device has the full vault in a file of its own, so it also works offline, and what the cloud loses is put back.
- **T also looks for changes when autofill starts**, or a login changed on the other device could fill in an old password.
- **The same login changed on two devices** that did not know of each other: T keeps both versions and asks. The last one does not simply win.
- **Previous passwords are kept** with each login, for when a site did not take a change.
- **Versions are numbered**, and T warns when one goes backwards: a hacked server cannot read a record, but it could send an old one.

### If a device is lost

| What is lost | The way back |
|---|---|
| The phone | The tablet still has the vault and approves logins. "Take out the other devices" there makes a new vault key and recovery code, and the security rules then refuse older sign-ins. Your other devices sign in again. What the lost phone already had stays on it, locked |
| Every device | A new device, the Google account, and the master password or the recovery code |
| The Google account, or Firestore's copy | A device that still has the vault, or the backup file |
| Every device, the master password and the recovery sheet | None. The vault is gone |

- **A printed recovery sheet**, in two places: the vault's recovery code, the Google password and Google's backup codes. Without the last two, a new
  phone may not get to the vault at all.
- **A backup file outside Google**, encrypted, that KeePass apps can open (kotpass writes it, with Argon2id [23]). T reminds you to refresh it.
- **T's signing key** needs a copy outside T, because T is now the password manager that section 6 speaks of.

### Order of work

| Step | Result | Done when |
|---|---|---|
| 1. Safer updates | The second signature | T refuses an update that lacks it |
| 2. The vault | Module, sync, generator, recovery, backup, import | A wiped device gets the vault back with only the sheet |
| 3. Android | Autofill in apps and Chrome | A week of logins on the phone without the old manager |
| 4. Personal PC (later, not in the first phase) | The extension, with approval on the phone | The same week on the PC |
| 5. Other PCs | The QR page | A login on a PC with nothing installed |
| 6. Passkeys | T makes and uses them on Android | A passkey made on the phone works on the tablet |

Decided on 2026-12-28: the second signature is on before the first real password; the passwords come from Google Password Manager, through its CSV export; and
after Neon's reviews a second model reviews the whole before real passwords go in. After that, the old password manager stays for about a month.

### Still open

1. **Passkeys on a PC**, by scanning the site's code with the phone. No documentation found that
   settles whether T can be the app that answers, so it has to be tried on the real phone.
2. **What a hacked Firestore can still do:** hide a new change from the other device, show a freshly installed device an old state, and guess at the master password offline. So the
   master password has to be strong.

## 14. Arranging T (built on 2026-12-28, in 0.26)

You choose where each module is and how much of it you see. The bar was an open point since 0.9.

| Part | What you choose |
|---|---|
| Today | The order, and per card: full, one line, only when it needs you, or off |
| Bar | Today and All, and up to three modules or groups between them. On a tablet it is at the side |
| Groups | Your own, one level deep. A module is in one at most |
| Hidden | Only under All, folded away, and in its search. Its reminders still come, and so do alerts of priority high and alarm. It is not a lock |
| Bubble | Off, inside T, or over other apps, and what it opens |
| Card options | Each module offers its own, such as the number of bills or no amounts |

- **Each device has its own arrangement**, because what fits on one does not on the other. Both are in Firestore, `modules/home`, so that you can
  copy the other one, and a new device starts with that of its kind. The place of the bubble stays on the device.
- **A new module** comes last on Today, so an update never adds something that you do not see.
- **The bar is only on its own places.** A screen that you open from there has all the room, and an arrow back.
- **The bubble over other apps** needs the permission "Display over other apps" [24]. It has no service: Android keeps an app that shows such a window. T's password
  screens keep it away, and so can other apps [25]. The bubbles of Android 17 [26] are no replacement: only you can open one, and it holds the whole app.

## 15. Lisbon (released as 0.25 on 2026-12-29)

At most 20 tips a week for things to do in and around Lisbon. A job (`backend/lisbon`) finds them on Mondays, and `feature/lisbon` shows them:
this week, plan ahead, and what you saved. How the job works, and what it costs: `backend/lisbon/README.md`.

- **It runs on the owner's own computer** (decided on 2026-12-30), with the Claude subscription instead of Gemini on Vertex, started by a scheduled thread of T3 Code. The code keeps the
  limits and does what the model asks; Claude gets no tools but web search, because pages are untrusted. The thread only starts it and sees its last line. The Cloud Run job is paused.
- **The map** (2026-12-30): every tip of the tab as a stop, and a tap shows which ones. A broken line means that only the town is known. The job looks the places up in OpenStreetMap
  and saves them with the tip. The map is MapLibre with the tiles of OpenFreeMap: no key, no account, no cost. It adds about 19 MB to the app.
- **What you mark steers the next run**, with your taste, which is only in Firestore because this repo is public.
- **A big show gets an alert when its ticket sale opens**, not in the week of the show.
- **All in Portuguese** (2026-12-30), also the screen in T. Each tip has the picture of its page, or the icon of its kind, and an icon for when, where and how much. The device loads
  the picture from the site itself, with Coil.
- **Not for you is one tap**, without a reason; you can undo it for a few seconds.
- **A special event has a tab of its own** (2026-12-31), New Year's Eve for now. Its title and its end are in Firestore, next to the tips, so another one needs no new version of T. At the end
  (New Year's: 1 January, 6:00) the tab goes away with its tips. Until then they are not under "Esta semana", and on Today only when you marked them. An extra hunt fills it, or adds tips for some days.
- **On Today:** the next one, three or five tips, or one line. What you marked comes first, and the line counts as needed on the day itself.

## Sources

1 to 9 read on 2026-12-23, 10 to 12 on 2026-12-25, 13 to 15 on 2026-12-26, 16 to 23 on 2026-12-27, 24 to 26 on 2026-12-28.

1. https://developer.android.com/health-and-fitness/health-connect/migration/fit
2. https://support.google.com/fit/answer/12830119 (seen in search results, page not opened)
3. https://developer.android.com/health-and-fitness/health-connect/read-data
4. https://docs.cloud.google.com/gemini/platform/models/gemini/helium.md.txt ; prices:
   https://cloud.google.com/vertex-ai/generative-ai/pricing
5. https://openrouter.ai/google/gemini-helium
6. https://openrouter.ai/docs/faq
7. https://developer.android.com/reference/android/content/pm/PackageInstaller.SessionParams#setRequireUserAction(int)
8. https://developer.android.com/blog/posts/android-developer-verification-2027
9. https://support.google.com/android-developer-console/answer/17131204
10. https://enablebanking.com/terms/ ; https://enablebanking.com/docs/api/linked-accounts/
11. https://enablebanking.com/api/aspsps ; https://enablebanking.com/docs/markets/pt/
12. https://assets.traderepublic.com/assets/files/CA_PT-en.pdf , clause 1.3
13. https://cloud.google.com/run/pricing
14. https://firebase.google.com/pricing
15. https://developer.android.com/about/versions/17/behavior-changes-17
16. https://developer.android.com/training/wearables/data/overview
17. https://developer.android.com/training/wearables/widgets/migration
18. https://developer.android.com/developer-verification/guides/faq
19. https://developer.android.com/identity/autofill/autofill-services
20. https://developer.android.com/identity/sign-in/credential-provider
21. https://eprint.iacr.org/2026/058.pdf (seen in search results, paper not opened)
22. https://kb.cert.org/vuls/id/516608 (seen in search results, page not opened)
23. https://github.com/keemobile/kotpass
24. https://developer.android.com/reference/android/provider/Settings#canDrawOverlays(android.content.Context)
25. https://developer.android.com/reference/android/view/Window#setHideOverlayWindows(boolean)
26. https://developer.android.com/develop/adaptive-apps/guides/support-bubbles
