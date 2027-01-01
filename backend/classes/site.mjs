// Reads the public timetable of Urban Sports Club, without an account: the same pages and rules as UrbanSports.kt and ClassPages.kt
// in T. They are made for people, so they can change at any time. Only GET, one request after the other.

const SITE = 'https://urbansportsclub.com/en';
/** Lisboa, Amadora, Odivelas, Oeiras, Loures and Sintra. */
export const CITIES = [37, 3979, 4247, 4237, 4485, 4113];
const MOST_PAGES = 30;

/** The site does not want this. Then nothing more is asked in this run. */
export class Refused extends Error { name = 'Refused'; }
export class Unreadable extends Error { name = 'Unreadable'; }

const HOLIDAYS = new Set(['01-01', '04-25', '05-01', '06-10', '08-15', '10-05', '11-01', '12-01', '12-08', '12-25']);

/** In the weekend or on a national holiday of Portugal: the same rule as isDayOff in Classes.kt of T. Good Friday and Corpus Christi move along with Easter. */
function isDayOff(date) {
  const noon = Date.parse(`${date}T12:00Z`);
  const fromEaster = Math.round((noon - easter(Number(date.slice(0, 4)))) / 86_400_000);
  return [0, 6].includes(new Date(noon).getUTCDay()) || HOLIDAYS.has(date.slice(5)) || fromEaster === -2 || fromEaster === 60;
}

/** https://en.wikipedia.org/wiki/Date_of_Easter#Anonymous_Gregorian_algorithm */
function easter(year) {
  const whole = (a, b) => Math.floor(a / b);
  const a = year % 19, b = whole(year, 100), c = year % 100;
  const h = (19 * a + b - whole(b, 4) - whole(b - whole(b + 8, 25) + 1, 3) + 15) % 30;
  const l = (32 + 2 * (b % 4) + 2 * whole(c, 4) - h - (c % 4)) % 7;
  const days = h + l - 7 * whole(a + 11 * h + 22 * l, 451) + 114;
  return Date.UTC(year, whole(days, 31) - 1, (days % 31) + 1, 12);
}

/** The first hour that T shows on that day. */
export const firstHour = (date) => (isDayOff(date) ? 5 : 16);

export function urbanSports({ fetch = globalThis.fetch, wait = (ms) => new Promise((done) => setTimeout(done, ms)), log = console.log } = {}) {
  let requests = 0;

  /** Null for a page that does not exist. */
  async function read(path) {
    for (let tries = 1; ; tries++) {
      if (requests++ > 0) await wait(tries === 1 ? 300 : tries * 5_000);
      let response, body;
      try {
        response = await fetch(SITE + path, {
          signal: AbortSignal.timeout(25_000),
          redirect: 'manual',
          headers: { 'user-agent': 'Mozilla/5.0', 'x-requested-with': 'XMLHttpRequest' },
        });
        body = await response.text();
      } catch (e) {
        if (tries < 3) continue;
        throw new Unreadable(`Urban Sports Club gave no answer (${e.cause?.code ?? e.name}).`);
      }
      if (response.status === 200) return body;
      if (response.status === 404) return null;
      if (response.status === 403 || response.status === 429) throw new Refused(`Urban Sports Club refused to answer (${response.status}).`);
      if (tries === 3 || response.status < 500) throw new Unreadable(`Urban Sports Club gave no answer (${response.status}).`);
    }
  }

  /** Every class of one city, or an error. The site says how many there are, so a part never looks like the whole. */
  async function city(number, date) {
    for (let tries = 1; ; tries++) {
      const found = new Map();
      let results;
      for (let page = 1; page <= MOST_PAGES; page++) {
        const data = answer(await read(`/activities?city_id=${number}&date=${date}&type%5B%5D=onsite&time-from=${firstHour(date)}&time-to=24&page=${page}`));
        results = data.results;
        data.cards.forEach((card) => found.set(card.id, card));
        if (!data.cards.length || !data.more) break;
      }
      if (found.size === results) return [...found.values()];
      // A class can come or go between two pages.
      if (tries === 2) throw new Unreadable(`Only ${found.size} of ${results} classes on ${date} could be read.`);
    }
  }

  return {
    get requests() { return requests; },

    /** { ids, classes }: every class that is on the timetable, and those that T can show. Without a class that has begun. Throws when any of it could not be read. */
    async day(date) {
      const cards = [];
      for (const number of CITIES) cards.push(...await city(number, date));
      const classes = [...new Map(cards.filter((card) => card.studio).map((card) => [card.id, card])).values()];
      const ids = new Set(cards.map((card) => card.id));
      if (classes.length < ids.size) log(`${date}: ${ids.size - classes.length} of ${ids.size} classes are written in a way that T cannot read`);
      if (classes.length < ids.size / 2) throw new Unreadable('The timetable of Urban Sports Club has changed.');
      return { ids, classes };
    },

    /** What the page of one class says, or null when there is no such page. [near]: about when it is, because the page gives no year. */
    async details(id, near) {
      const html = await read(`/class-details/${encodeURIComponent(id)}`);
      return html && detailsFrom(html, near);
    },
  };
}

function answer(text) {
  try {
    const { data } = JSON.parse(text);
    const { results } = JSON.parse(data.searchExecutedEvent).search;
    if (typeof data.content !== 'string' || !Number.isInteger(results)) throw new Error();
    return { cards: classesFrom(data.content), more: data.showMore === true, results };
  } catch {
    throw new Unreadable('The timetable of Urban Sports Club has changed.');
  }
}

/** One for each class, with only its id when the rest cannot be read. */
export const classesFrom = (html) => html.split('data-appointment-id="').slice(1).map((card) => {
  const id = card.slice(0, card.indexOf('"'));
  const times = part(card, /class-snippet__class-time">([^<]*)</)?.match(/\d\d:\d\d/g);
  const [, name, kind] = /class="smm-class-link title"[^>]*>([^<]*)<\/a>\s*<p>([^<]*)<\/p>/.exec(card) ?? [];
  const studio = part(card, /class="smm-studio-link[^>]*href="\/[^"]*"[^>]*>(.*?)<\/a>/s);
  const placeId = part(card, /data-address-id="(\d+)"/);
  if (times?.length !== 2 || !name || !studio || !placeId) return { id };
  const spots = part(card, /&quot;spots_left&quot;:&quot;(\d+)&quot;/);
  return {
    id,
    placeId,
    name: seen(name),
    kind: seen(kind).split(',')[0],
    studio: seen(studio),
    start: times[0],
    end: times[1],
    plans: [...new Set([...card.matchAll(/class-snippet__class-plan"\s+data-type="(\d+)"/g)].map((match) => Number(match[1])))],
    ...(spots === undefined ? {} : { spots: Number(spots) }),
  };
});

export function detailsFrom(html, near) {
  const [, day, start] = /class="smm-class-details__datetime">\s*(?:\w+, )?(\d{1,2} \w+)\s*<span>[^<]*?(\d\d:\d\d)/.exec(html) ?? [];
  const date = day && nearest(day, near);
  if (!date) throw new Unreadable('The page of a class has changed.');
  const by = /cancel your booking by (\d\d)\/(\d\d)\/(\d{4}), (\d\d:\d\d)/.exec(html);
  return {
    date,
    start,
    cancelBy: by ? `${by[3]}-${by[2]}-${by[1]}T${by[4]}` : undefined,
    fee: part(html, /cancellation fee of ([\d.,]+ \w+)/),
  };
}

/** "3 January" in the year that puts it closest to [near]. */
function nearest(day, near) {
  const year = Number(near.slice(0, 4));
  const wanted = Date.parse(`${near}T00:00Z`);
  const days = [year - 1, year, year + 1].map((y) => Date.parse(`${day} ${y} UTC`)).filter((at) => !Number.isNaN(at));
  return days.length ? new Date(days.reduce((a, b) => (Math.abs(b - wanted) < Math.abs(a - wanted) ? b : a))).toISOString().slice(0, 10) : null;
}

const part = (text, pattern) => pattern.exec(text)?.[1];

const NAMED = { nbsp: ' ', quot: '"', apos: "'", lt: '<', gt: '>', amp: '&' };

/** What a reader sees of some HTML. */
const seen = (html) => html.replace(/<[^>]*>/g, ' ')
  .replace(/&(?:#(\d+)|(\w+));/g, (all, code, name) => (code ? (code <= 0x10ffff ? String.fromCodePoint(code) : ' ') : NAMED[name] ?? all))
  .replace(/\s+/g, ' ').trim();
