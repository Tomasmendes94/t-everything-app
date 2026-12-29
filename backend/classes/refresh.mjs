// One run: the timetable of today and the next seven days goes to modules/diet/timetable/<day>, and the classes the owner planned are checked.
import { remove, set } from './firestore.mjs';
import { checkPlans } from './plans.mjs';
import { Refused, Unreadable } from './site.mjs';

const DAYS_AHEAD = 7;

/** [now] in Lisbon, such as "2027-01-04T18:35". */
export const lisbon = (now, timeZone = 'Europe/Lisbon') => new Date(now).toLocaleString('sv-SE', { timeZone }).slice(0, 16).replace(' ', 'T');

export const plus = (date, days) => new Date(Date.parse(`${date}T00:00Z`) + days * 86_400_000).toISOString().slice(0, 10);

export async function refresh({ site, database, alert, now = Date.now, log = console.log }) {
  const start = lisbon(now());
  // The site is in Berlin. Ask it for a day that is over there, and it gives the classes of the next one as if they were that day's.
  const today = lisbon(now(), 'Europe/Berlin').slice(0, 10);
  const dates = Array.from({ length: DAYS_AHEAD + 1 }, (_, i) => plus(today, i));
  const problems = [];
  const read = new Map();

  for (const date of dates) {
    try {
      const day = await site.day(date);
      const path = `modules/diet/timetable/${date}`;
      const before = ((await database.get(path))?.fields.classes ?? []).filter((one) => `${date}T${one.start}` > start).length;
      // Only today can be over. Even on a public holiday there are some.
      if (!day.ids.size && (date !== today || before)) throw new Unreadable(`The timetable of ${date} is empty.`);
      // So many fewer than before may be the site and not the studios. The next run compares with this one.
      read.set(date, { ...day, doubtful: day.classes.length < before / 2 });
      await database.commit(set(path, { date, at: now(), classes: day.classes }));
      log(`${date}: ${day.classes.length} classes`);
    } catch (e) {
      if (e instanceof Refused) throw e;
      if (!(e instanceof Unreadable)) throw e;
      problems.push(e.message);
      log(`${date}: not read. ${e.message}`);
      // It is not going to be better for the other days, so leave the site alone.
      if (problems.length === 2) break;
    }
  }
  await database.commit(...Array.from({ length: 14 }, (_, i) => remove(`modules/diet/timetable/${plus(today, -1 - i)}`)));

  problems.push(...await checkPlans({ dates, read, site, database, alert, now: start, log }));
  log(`${site.requests} requests`);
  if (problems.length) throw new Unreadable(problems[0]);
}
