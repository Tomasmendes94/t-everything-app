// The calendars, read with plain code. Each source gives events in one shape:
// { source, title, start, end, days, time, place, area, price, kind, url }. A source that fails is reported and skipped.
import { addDays, readMoment } from './dates.mjs';
import { pointAt } from './places.mjs';
import { decode, nextData, plain, structuredEvents } from './web.mjs';

/** Pages worth opening that have no reader of their own. The agent may start from them. */
export const startPages = {
  'Time Out Lisboa, things to do': 'https://www.timeout.pt/lisboa/pt/coisas-para-fazer',
  'ZDB, concerts and art': 'https://zedosbois.org/programa/',
  'Casa Capitão': 'https://casacapitao.pt/',
  'Gulbenkian': 'https://gulbenkian.pt/agenda/',
  'CCB': 'https://www.ccb.pt/agenda/',
  'Culturgest': 'https://www.culturgest.pt/pt/programacao/por-evento/',
  'Hot Clube, jazz': 'https://hcp.pt/',
  'Cinemateca': 'https://www.cinemateca.pt/programacao.aspx',
  'MAAT': 'https://www.maat.pt/pt/agenda',
  'Time Out Lisboa, free this week': 'https://www.timeout.pt/lisboa/pt/coisas-para-fazer/eventos-gratis-lisboa-esta-semana',
  'GreenTrekker, themed walks': 'https://greentrekker.pt/',
  'SPEA, birds and nature': 'https://spea.pt/',
  'As Feiras, markets by town and date': 'https://asfeiras.pt/',
};

export function priceOf(event) {
  if (event.isAccessibleForFree === true || event.isAccessibleForFree === 'true') return 'free';
  const amounts = [event.offers].flat().flatMap((offer) => [offer?.lowPrice, offer?.highPrice, offer?.price])
    .filter((amount) => amount !== undefined && amount !== null && amount !== '').map(Number).filter((amount) => amount >= 0);
  if (!amounts.length) return null;
  const [low, high] = [Math.min(...amounts), Math.max(...amounts)];
  return high === 0 ? 'free' : low === high ? `€${low}` : `€${low} to €${high}`;
}

export function fromStructured(source, event, kind = null) {
  const start = readMoment(event.startDate);
  const end = readMoment(event.endDate);
  const location = [event.location].flat()[0];
  const address = location?.address;
  if (!start || !event.name) return null;
  // A night that ends in the morning is one day.
  const night = end && start.time >= '17:00' && end.time < '12:00' && end.time && end.day === addDays(start.day, 1);
  return {
    source, title: plain(event.name), start: start.day, time: start.time, end: end && !night && end.day >= start.day ? end.day : start.day,
    place: plain(location?.name ?? (typeof address === 'string' ? address : address?.streetAddress)) || null,
    area: plain(address?.addressLocality) || null,
    address: plain(typeof address === 'string' ? address : address?.streetAddress) || null,
    geo: pointAt(location?.geo?.latitude, location?.geo?.longitude),
    online: /Online/.test(event.eventAttendanceMode ?? '') || location?.['@type'] === 'VirtualLocation',
    image: [event.image].flat().map((image) => image?.url ?? image?.contentUrl ?? image).find((image) => typeof image === 'string') ?? null,
    price: priceOf(event), kind, url: decode([event.url].flat()[0] ?? '').replace(/[?&]utm_[^#]*/, ''),
  };
}

const structured = (source, addresses, kind) => async ({ web }) => {
  const pages = await Promise.allSettled(addresses.map((address) => web.get(address)));
  if (pages.every((page) => page.status === 'rejected')) throw pages[0].reason;
  return pages.filter((page) => page.value).flatMap((page) =>
    structuredEvents(page.value.body).map((event) => fromStructured(source, event, kind)).filter(Boolean));
};

/** Its price is free text, wrapped in the way PHP stores a list. */
export function euros(value) {
  const text = plain([...String(value ?? '').matchAll(/s:\d+:"([^"]*)"/g)].map(([, part]) => part).filter((part) => !/^(value|description)$/.test(part)).join(', ') || value);
  return /^\d+([.,]\d+)?$/.test(text) ? `€${text}` : text || null;
}

async function agendaLx({ web }) {
  const events = [];
  for (let page = 1; page <= 24; page += 4) {
    const batch = await Promise.all([0, 1, 2, 3].map(async (offset) => {
      try {
        const { body } = await web.get(`https://www.agendalx.pt/wp-json/agendalx/v1/events?per_page=50&page=${page + offset}`);
        return Object.values(JSON.parse(body));
      } catch (error) {
        if (page + offset === 1) throw error;
        return [];
      }
    }));
    events.push(...batch.flat());
    if (batch.at(-1).length < 50) break;
  }
  return events.filter((event) => event?.occurences?.length).map((event) => ({
    source: 'Agenda LX', title: plain(event.title?.rendered), start: event.occurences[0], end: event.occurences.at(-1), days: event.occurences,
    time: null, place: Object.values(event.venue ?? {}).map((venue) => plain(venue.name)).join(', ') || null, area: 'Lisboa',
    price: event.price_cat === 'free' ? 'free' : euros(event.price_val),
    kind: [...Object.values(event.categories_name_list ?? {}).map((one) => plain(one.name)), plain(event.subject)].filter(Boolean).join(', '),
    children: /crian|infantil|famíl|bebé/i.test(JSON.stringify([event.categories_name_list, event.tags_name_list, event.target_audience])),
    url: event.link,
  }));
}

const viralKinds = ['concerts', 'performing-arts', 'exhibitions', 'cinema-video', 'conferences', 'tradition', 'celebrations', 'tourism',
  'science-technology', 'dance', 'meetings', 'gastronomy', 'sports', 'festivals', 'education'];

function readViral(html, kind) {
  return html.split(/<li id="c\d+"/).slice(1).map((item) => {
    const attribute = (name) => item.match(new RegExp(`${name}="([^"]*)"`))?.[1];
    const start = readMoment(attribute('data-date-start'));
    if (!start) return null;
    return {
      source: 'Viral Agenda', title: plain(item.match(/viral-event-title[\s\S]*?<span>([\s\S]*?)<\/span>/)?.[1]),
      start: start.day, time: start.time === '00:59' ? null : start.time, end: readMoment(attribute('data-date-end'))?.day ?? start.day,
      place: plain(item.match(/class="viral-event-place"[\s\S]*?<span>([\s\S]*?)<\/span>/)?.[1]) || null,
      area: plain(item.match(/class="node-name"[^>]*>([\s\S]*?)<\/a>/)?.[1]) || null, price: null, kind,
      url: `https://www.viralagenda.com${attribute('data-url')}`,
    };
  }).filter((event) => event?.title);
}

/**
 * Each list holds the next 20 events, so breadth comes from many lists. The site shuts out programs that ask much or
 * fast (it did on 2026-12-29), so: one list at a time, with a pause, and at the first refusal no more.
 */
async function viralAgenda({ web, viralAreas = [], pause = 1500 }) {
  const events = [];
  for (const list of [...viralKinds, ...viralAreas]) {
    try {
      const { body } = await web.get(`https://www.viralagenda.com/pt/lisboa/${list}`);
      events.push(...readViral(body, viralKinds.includes(list) ? list : null));
    } catch (error) {
      if (!events.length) throw error;
      break;
    }
    await new Promise((done) => setTimeout(done, pause));
  }
  return events;
}

async function dice({ web }) {
  const { body } = await web.get('https://dice.fm/browse/lisbon');
  return (nextData(body)?.props?.pageProps?.events ?? []).map((event) => {
    const start = readMoment(event.dates?.event_start_date);
    const cents = event.price?.amount_from ?? event.price?.amount;
    return start && {
      source: 'Dice', title: plain(event.name), start: start.day, time: start.time, end: start.day, place: event.venues?.[0]?.name ?? null,
      area: event.venues?.[0]?.city?.name ?? null, price: cents === 0 ? 'free' : cents ? `from €${cents / 100}` : null, kind: 'music, nightlife',
      saleStart: readMoment(event.dates.sale_start_date)?.day ?? null, soldOut: event.status === 'sold-out', url: `https://dice.fm/event/${event.id}`,
    };
  }).filter(Boolean);
}

/**
 * What a promoter or a big hall has on its page. What counts is which of them are new since the last run or, if their own
 * pages say when the ticket sale starts ([saleDate], with the day, month and year as groups), which go on sale about now.
 */
const watchList = ({ name, address, pattern, saleDate }) => async ({ web }) => {
  const page = await web.open(address);
  return Promise.all(page.allLinks.filter((link) => new RegExp(pattern).test(link.href)).slice(0, 60).map(async (link) => {
    const [, day, month, year] = (saleDate && (await web.open(link.href).catch(() => null))?.text.match(new RegExp(saleDate, 'i'))) || [];
    return {
      source: name, title: link.text, start: null, end: null, time: null, place: null, area: null, price: null, kind: null, url: link.href, watched: true,
      saleStart: year ? `${year}-${month}-${day}` : null,
    };
  }));
};

/** A page of links to events, such as a town's own site. Each is opened for its days: those of its "add to calendar", if it has that. */
const linkList = ({ name, address, pattern, area }) => async ({ web }) => {
  const page = await web.open(address);
  return Promise.all(page.links.filter((link) => new RegExp(pattern).test(link.href)).slice(0, 30).map(async (link) => {
    const own = await web.open(link.href).catch(() => null);
    const [start, end] = (own?.text.match(/\b20\d\d-\d\d-\d\d(?: \d\d:\d\d)?/g) ?? []).map(readMoment);
    return {
      source: name, title: link.text, start: start?.day ?? null, end: end && end.day >= start.day ? end.day : start?.day ?? null, time: start?.time ?? null,
      place: null, area, price: null, kind: null, url: link.href,
    };
  }));
};

export function sources({ from, to, linkLists = [], watchLists = [] }) {
  const pages = (count, address) => Array.from({ length: count }, (_, index) => address(index + 1));
  return {
    'Agenda LX': agendaLx,
    'Eventbrite': structured('Eventbrite', pages(7, (page) => `https://www.eventbrite.pt/d/portugal--lisboa/events/?start_date=${from}&end_date=${to}&page=${page}`)),
    'Viral Agenda': viralAgenda,
    'Dice': dice,
    'Songkick': structured('Songkick', pages(8, (page) => `https://www.songkick.com/metro-areas/31802-portugal-lisbon?page=${page}`), 'concert'),
    'BOL': structured('BOL', ['https://www.bol.pt/']),
    'Luma': structured('Luma', ['https://luma.com/lisbon']),
    'Meetup': structured('Meetup', ['https://www.meetup.com/find/pt--lisbon/', 'https://www.meetup.com/find/?location=pt--Lisbon&source=EVENTS&categoryId=546']),
    'Hot Clube': structured('Hot Clube', ['https://hcp.pt/'], 'jazz'),
    ...Object.fromEntries(linkLists.map((list) => [list.name, linkList(list)])),
    ...Object.fromEntries(watchLists.map((list) => [list.name, watchList(list)])),
  };
}

const childish = /\b(crian[cç]as?|infantil|beb[eé]s?|kids|para fam[ií]lias|children|toddlers?)\b/i;
const words = (text) => new Set(text.toLowerCase().normalize('NFD').replace(/\p{M}/gu, '').match(/[a-z0-9]{3,}/g) ?? []);

/** The same event on two calendars: overlapping days, nearly the same title, and no other place. */
export function sameEvent(a, b) {
  if (!a.start || !b.start || a.start > b.end || b.start > a.end) return false;
  const shared = (one, two) => [...one].filter((word) => two.has(word)).length;
  const [one, two] = [a, b].map((event) => words(event.title.replace(/ @ .*/, '')));
  const both = shared(one, two);
  const least = Math.min(one.size, two.size);
  if (!both || both / least < 0.75) return false;
  const places = [a, b].map((event) => words(event.place ?? ''));
  const samePlace = !places[0].size || !places[1].size || shared(...places) > 0;
  return samePlace ? both >= 2 || least === 1 : both >= 3 && a.start === b.start;
}

// These show all they have. The others show only the next so many events, so what is first seen there may be old news.
const whole = new Set(['Agenda LX', 'Songkick', 'BOL']);

/** Tickets are news in the week around the day that the sale opens. */
export const isSaleNews = (saleStart, today) => saleStart >= addDays(today, -7) && saleStart <= addDays(today, 7);

/**
 * All sources together: in the period or later, near the city, each event once, with a short id. [known] holds the
 * addresses of earlier runs. What is not in it was announced since, or its ticket sale opens about now: "new".
 */
export async function collect({ web, today, from, to, areas, linkLists, watchLists, viralAreas, known = null }) {
  const report = {};
  const near = new RegExp(areas.join('|'), 'i');
  const lists = await Promise.all(Object.entries(sources({ from, to, linkLists, watchLists })).map(async ([name, read]) => {
    try {
      const events = await read({ web, from, to, viralAreas });
      report[name] = { read: events.length };
      return events;
    } catch (error) {
      report[name] = { read: 0, error: error.message };
      return [];
    }
  }));
  const kept = [];
  const before = new Set(known ?? []);
  for (const event of lists.flat()) {
    const days = event.days?.filter((day) => day >= from && day <= to);
    if (event.watched) {
      // Without an earlier run there is nothing to compare with, and the whole list would be "new".
      if (event.saleStart ? isSaleNews(event.saleStart, today) : known && !before.has(event.url)) kept.push({ ...event, when: 'new' });
      continue;
    }
    const inPeriod = event.start === null || (days ? days.length > 0 : event.start <= to && event.end >= from);
    const ahead = event.start > to;
    if ((!inPeriod && !ahead) || event.online || event.children || childish.test(event.title) || !event.url) continue;
    if (event.area && !near.test(event.area)) continue;
    const long = event.start && addDays(event.start, 21) < event.end;
    const twin = kept.find((other) => other.url === event.url || sameEvent(other, event));
    if (twin) {
      twin.also = [...new Set([...(twin.also ?? []), event.source])].filter((source) => source !== twin.source);
      twin.price ??= event.price;
      twin.time ??= event.time;
      continue;
    }
    const { days: _, children, online, ...rest } = event;
    kept.push({ ...rest, days, when: ahead && !inPeriod ? (event.saleStart ? isSaleNews(event.saleStart, today) : whole.has(event.source) && known && !before.has(event.url)) ? 'new' : 'ahead' : !event.start ? 'unknown' : long ? (event.end <= to ? 'last days' : 'long-running') : 'period' });
  }
  kept.sort((a, b) => (a.start ?? '').localeCompare(b.start ?? ''));
  kept.forEach((event, index) => { event.id = `c${index + 1}`; report[event.source].kept = (report[event.source].kept ?? 0) + 1; });
  return { events: kept, report, urls: [...new Set([...before, ...lists.flat().map((event) => event.url).filter(Boolean)])] };
}
