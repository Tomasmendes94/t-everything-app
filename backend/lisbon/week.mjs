// One Monday: reads what the owner likes and said of earlier tips, hunts, and puts the tips in T's database.
//   modules/lisbon/job/settings     taste, and the settings of README.md. Written by hand, never by the job.
//   modules/lisbon/job/known        every address that a calendar ever showed, one per line
//   modules/lisbon/events/<id>      a tip. T adds opinion (interested or no) and opinionAt, and older versions a reason; the job leaves those alone.
//   modules/lisbon/runs/<monday>    what the run of that week found, and what it cost. Of an extra hunt: runs/<its id>
//   modules/lisbon/specials/<id>    a tab of its own in T for a special event: title, and until, in ms, when it goes away. Its tips have the field special.
import { createHash } from 'node:crypto';
import { hunt as newHunt, pick } from './agent.mjs';
import { checker } from './check.mjs';
import { ZONE, addDays, today as dayNow } from './dates.mjs';
import { set } from './firestore.mjs';
import { places } from './places.mjs';
import { collect as readCalendars } from './sources.mjs';

const ROOT = 'modules/lisbon';
const MODELS = { agent: 'gemini-helium', check: 'gemini-helium', search: 'gemini-3.5-flash-lite' };
const SHOWN_AGAIN_AFTER = 28; // days: a monthly market comes back, a long exhibition does not come every week
const LIMITS = { searches: 30, pages: 25, proposals: 40, minutes: 10, score: 7 };

/** The Monday of [day]'s week. */
export const mondayOf = (day) => addDays(day, -((new Date(`${day}T12:00:00Z`).getUTCDay() + 6) % 7));

export const idOf = ({ url, days }) => createHash('sha256').update(`${url}|${days[0]}`).digest('hex').slice(0, 20);

const oneLine = (text, most) => String(text ?? '').replace(/\s+/g, ' ').trim().slice(0, most);

/** The taste, with what the owner said of earlier tips. */
export function tasteWith(taste, events) {
  const said = (opinion) => events.filter((event) => event.opinion === opinion).sort((a, b) => (b.opinionAt ?? 0) - (a.opinionAt ?? 0)).slice(0, 40)
    .map((event) => `- ${oneLine(event.title, 90)} (${event.kind}${event.price === 'free' ? ', free' : ''})${event.reason ? `: ${oneLine(event.reason, 150)}` : ''}`);
  const [liked, not] = [said('interested'), said('no')];
  return [taste.trim(), liked.length && `Earlier tips that they marked as interesting:\n${liked.join('\n')}`,
    not.length && `Earlier tips that were not for them:\n${not.join('\n')}`].filter(Boolean).join('\n\n');
}

export const dayName = (day) => new Date(`${day}T12:00:00Z`).toLocaleDateString('pt-PT', { timeZone: 'UTC', weekday: 'short', day: 'numeric', month: 'short' });

/** One alert for all ticket sales that open about now, or null. */
export function saleAlert(events, today) {
  const sales = events.filter((event) => event.big && event.ahead);
  if (!sales.length) return null;
  const lines = sales.map((event) => [oneLine(event.title, 80), dayName(event.days[0]), event.place && oneLine(event.place, 40), event.price && (event.price === 'free' ? 'grátis' : oneLine(event.price, 20)),
    event.saleDay ? `${event.saleDay > today ? 'à venda a partir de' : 'à venda desde'} ${dayName(event.saleDay)}` : 'acabado de anunciar'].filter(Boolean).join(' · '));
  return {
    title: sales.length === 1 ? `Bilhetes: ${oneLine(sales[0].title, 80)}` : `Bilhetes: ${sales.length} grandes espetáculos`,
    text: lines.join('\n'), priority: 'normal', link: sales.length === 1 && sales[0].url.length <= 300 ? sales[0].url : undefined,
  };
}

/** Whether this week's tips are there already. The schedule tries twice on a Monday, in case the first try fails. */
export const isDone = async (database, today = dayNow()) => Boolean(await database.get(`${ROOT}/runs/${mondayOf(today)}`));

/**
 * From today to Sunday. With [extra] a hunt of its own, next to the one of the week, which it leaves as it is:
 *   id, from, to    its name, and the days
 *   focus           what it is for, in words
 *   beats, most     instead of those in the settings
 *   special         { title, until }: the tips go in a tab with that title, until that moment
 * Throws when nothing came of it, so that job.mjs counts it as failed. */
export async function findWeek({ database, web, vertex, meter, alert, today = dayNow(), log = console.log, collect = readCalendars, hunt = newHunt,
  locate = places({ search: vertex.search, model: MODELS.search, log }), models = MODELS, limits = {}, extra = null }) {
  const started = Date.now();
  const monday = mondayOf(today);
  const [from, to] = extra ? [extra.from < today ? today : extra.from, extra.to] : [today, addDays(monday, 6)];
  const until = extra?.special && Date.parse(extra.special.until);
  if (extra && (!extra.id || !extra.focus || !(from <= to) || Number.isNaN(until))) throw new Error('The extra hunt is not complete, or it is over');
  const settings = (await database.get(`${ROOT}/job/settings`))?.fields;
  if (!settings?.taste || !settings.areas) throw new Error('There is no taste and no area in the database');
  const known = (await database.get(`${ROOT}/job/known`))?.fields.urls.split('\n') ?? null;
  const earlier = await database.since(`${ROOT}/events`, addDays(today, -180));
  const recent = earlier.filter((event) => event.foundOn > addDays(today, -SHOWN_AGAIN_AFTER));
  const skip = new Set([...recent, ...earlier.filter((event) => event.opinion)].map((event) => event.url));

  const { taste, most = 20, beats = [], startPages, ...config } = { ...settings, ...(extra?.beats && { beats: extra.beats }), ...(extra?.most && { most: extra.most }) };
  const { events: candidates, report, urls } = await collect({ web, today, from, to, known, ...config });
  const about = { today, from, to, area: config.area, taste: tasteWith(taste, earlier), startPages, ...(extra && { focus: extra.focus }), ...(until && { until }) };
  const month = new Date(`${to}T12:00:00Z`).toLocaleDateString('pt-PT', { timeZone: ZONE, month: 'long', year: 'numeric' });
  const result = await hunt({
    model: models.agent, thinking: 'LOW', searchModel: models.search, vertex, web, log,
    check: checker({ web, ask: vertex.ask, model: models.check, thinking: 'MINIMAL', ...about }),
    candidates: candidates.filter((event) => !skip.has(event.url) && !(extra && ['new', 'ahead'].includes(event.when))), skip: [...skip], seen: recent.map((event) => oneLine(event.title, 90)),
    beats: beats.map((beat) => beat.replaceAll('{month}', month)), limits: { ...LIMITS, ...limits, most }, ...about,
  });
  const { picked } = pick(result.accepted.filter((event) => !skip.has(event.url)), most);
  const unread = Object.entries(report).filter(([, source]) => source.error).map(([name, source]) => `${name}: ${source.error}`);
  const run = {
    from, to, at: started, found: picked.length, refused: result.refused.length, ended: result.ended, unread, candidates: candidates.length,
    seconds: Math.round((Date.now() - started) / 1000), dollars: Number(meter.total.dollars.toFixed(3)), googleQueries: meter.total.searches, listPrice: meter.total.listPrice && Number(meter.total.listPrice.toFixed(3)),
  };
  log(JSON.stringify(run));
  if (!picked.length && result.ended !== 'finished') throw new Error(`No events: ${result.ended}`);

  // One after the other: the map service takes one question a second.
  const points = [];
  for (const event of picked) points.push(await locate(event));

  const writes = picked.map((event, index) => {
    const { via, verdict, routine, refused, dateFrom, geo, address, ...shown } = event;
    // date: the last day, so that T can ask for what is not over.
    const fields = { ...shown, date: event.days.at(-1), foundOn: today, why: verdict, ...points[index], ...(until && { special: extra.id }) };
    return set(`${ROOT}/events/${idOf(event)}`, fields, { only: Object.keys(fields) });
  });
  await database.commit(...writes, set(`${ROOT}/runs/${extra?.id ?? monday}`, run), ...(extra
    // What is new since the last Monday stays new for the next one.
    ? until ? [set(`${ROOT}/specials/${extra.id}`, { title: extra.special.title, until })] : []
    : [set(`${ROOT}/job/known`, { urls: [...urls].slice(-9000).join('\n') })]));

  // The tips are safe in T by now. An alert that does not go out must not make the whole week look failed.
  const sale = saleAlert(picked, today);
  if (sale) await alert(sale).catch((e) => log(JSON.stringify({ severity: 'ERROR', message: `alert: ${e.message}` })));
  return run;
}
