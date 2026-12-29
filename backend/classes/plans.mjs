// Compares the classes that the owner planned with what the site says now. The plan is in modules/diet/days/<day>: `class` and its text in
// `plan`, written by T as in Synced.kt. A class only counts as gone when the whole timetable was read, twice, without it.
import { set } from './firestore.mjs';
import { Refused, Unreadable, firstHour } from './site.mjs';

const pathOf = (date) => `modules/diet/days/${date}`;

/** [read] has the days whose timetable was read as a whole. Gives what could not be checked. */
export async function checkPlans({ dates, read, site, database, alert, now, log }) {
  const problems = [];
  for (const date of dates) {
    const planned = (await database.get(pathOf(date)))?.fields.class;
    if (!planned?.id || `${date}T${planned.start}` <= now) continue;
    try {
      const change = await changeOf({ date, planned, day: read.get(date), site, log });
      if (change) await apply({ date, planned, change, database, alert });
    } catch (e) {
      if (e instanceof Refused || !(e instanceof Unreadable)) throw e;
      problems.push(e.message);
    }
  }
  return problems;
}

/** Null when all is as planned, or when nobody can tell. */
async function changeOf({ date, planned, day, site, log }) {
  const page = await site.details(planned.id, date);
  if (page && (page.date !== date || page.start !== planned.start)) return { kind: 'moved', page };

  if (day?.ids.has(planned.id)) {
    const { cancelBy = planned.cancelBy, fee = planned.fee } = page ?? {};
    if (planned.gone) return { kind: 'back', page: { cancelBy, fee } };
    return cancelBy === planned.cancelBy && fee === planned.fee ? null : { kind: 'details', page: { cancelBy, fee } };
  }
  if (planned.gone || !day) return null;
  if (day.doubtful) {
    log('A planned class is missing, but so are many others: waiting for the next run');
    return null;
  }
  // The timetable is read from that hour on, so it cannot say anything about an earlier class.
  if (page && Number(planned.start.slice(0, 2)) < firstHour(date)) return null;
  const again = await site.day(date);
  if (!again.ids.size) throw new Unreadable(`The timetable of ${date} is empty.`);
  return again.ids.has(planned.id) ? null : { kind: 'gone' };
}

/** The alert goes first: if the database then fails, the next run tells it again, which is better than not at all. */
async function apply({ date, planned, change: { kind, page }, database, alert }) {
  const { gone, ...kept } = planned;
  const { name, studio, start } = planned;
  const link = `https://urbansportsclub.com/en/activities?class=${encodeURIComponent(planned.id)}`;
  const short = name.slice(0, 60);
  let to = date;
  let sport;
  if (kind === 'gone') {
    sport = { ...kept, gone: true };
    await alert({
      title: `${short} is no longer on the timetable`,
      text: `${studio}, ${day(date)} at ${start}. If you booked it, look in Urban Sports Club whether it was cancelled.`,
      priority: 'high', link,
    });
  } else if (kind === 'moved') {
    to = page.date;
    sport = { ...kept, start: page.start, cancelBy: page.cancelBy, fee: page.fee };
    await alert({
      title: `${short} moved to ${to === date ? page.start : `${day(to)}, ${page.start}`}`,
      text: `${studio}. It was on ${day(date)} at ${start}. ${page.cancelBy
        ? `If you booked it, you can cancel for free until ${day(page.cancelBy.slice(0, 10))}, ${page.cancelBy.slice(11)}.`
        : 'The site does not say until when you can cancel for free.'}`,
      priority: 'high', link,
    });
  } else {
    sport = { ...kept, ...page };
    if (kind === 'back') await alert({ title: `${short} is back on the timetable`, text: `${studio}, ${day(date)} at ${start}.`, priority: 'normal', link });
  }
  await save({ from: date, to, planned, sport, database });
}

/** Leaves the plan alone when the owner changed it in the meantime. T also writes the steps of the day there, so it tries more than once. */
async function save({ from, to, planned, sport, database }) {
  const only = ['date', 'plan', 'class'];
  const fields = (date, value) => ({ date, plan: `${value.name}, ${value.studio}, ${value.start}`, class: value });
  for (let tries = 1; ; tries++) {
    const old = await database.get(pathOf(from));
    const now = old?.fields.class;
    if (now?.id !== planned.id || now.start !== planned.start) return;
    const writes = [];
    if (to === from) {
      writes.push(set(pathOf(from), fields(from, sport), { only, since: old }));
    } else {
      const other = await database.get(pathOf(to));
      if (other?.fields.plan) {
        // That day has a plan already, which stays.
        writes.push(set(pathOf(from), fields(from, { ...planned, gone: true }), { only, since: old }));
      } else {
        writes.push(set(pathOf(from), { date: from }, { only, since: old }), set(pathOf(to), fields(to, sport), { only, since: other }));
      }
    }
    try {
      return await database.commit(...writes);
    } catch (e) {
      if (!e.conflict || tries === 5) throw e;
    }
  }
}

const day = (date) => new Date(`${date}T12:00Z`).toLocaleDateString('en-GB', { timeZone: 'UTC', weekday: 'short', day: 'numeric', month: 'short' }).replace(',', '');
