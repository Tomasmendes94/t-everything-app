// Dates, always as yyyy-mm-dd in Lisbon time, so that they compare as text.

export const ZONE = 'Europe/Lisbon';
const dayOf = new Intl.DateTimeFormat('sv-SE', { timeZone: ZONE });
const timeOf = new Intl.DateTimeFormat('en-GB', { timeZone: ZONE, hour: '2-digit', minute: '2-digit' });

export const addDays = (day, days) => new Date(Date.parse(`${day}T12:00:00Z`) + days * 86_400_000).toISOString().slice(0, 10);
export const today = (now = new Date()) => dayOf.format(now);

/** Whether something on [day] starts before the moment [until], in ms. Without a time it counts as noon. */
export const isBefore = (day, time, until) => `${day} ${/^\d\d:\d\d$/.test(time ?? '') ? time : '12:00'}` < `${dayOf.format(until)} ${timeOf.format(until)}`;

/** What a site wrote as start or end: a day, a local time, or a time with a zone. */
export function readMoment(value) {
  const text = String(value ?? '').trim();
  const [, day, time] = text.match(/^(\d{4}-\d\d-\d\d)(?:[T ](\d\d:\d\d))?/) ?? [];
  if (!day) return null;
  if (time && /(Z|[+-]\d\d:?\d\d)$/.test(text)) {
    const moment = new Date(text.replace(' ', 'T'));
    if (!Number.isNaN(+moment)) return { day: dayOf.format(moment), time: timeOf.format(moment) };
  }
  return { day, time: time && time !== '00:00' ? time : null };
}

const months = ['jan', 'fev|feb', 'mar', 'abr|apr', 'mai|may', 'jun', 'jul', 'ago|aug', 'set|sep', 'out|oct', 'nov', 'dez|dec'];
const weekdays = ['domingo|dom|sunday|sun', 'segunda|seg|monday|mon', 'ter[cç]a|ter|tuesday|tue', 'quarta|qua|wednesday|wed',
  'quinta|qui|thursday|thu', 'sexta|sex|friday|fri', 's[aá]bado|s[aá]b|saturday|sat'];
const monthOf = (word) => months.findIndex((names) => new RegExp(`^(${names})`).test(word)) + 1;

/** The days and months written in a short text: "9 e 10 de janeiro", "Jan 9", "09/01/2027", "2027-01-09". */
function written(quote) {
  const text = quote.toLowerCase();
  const found = [];
  const rest = text
    .replace(/(\d{4})-(\d\d)-(\d\d)/g, (_, y, m, d) => (found.push([+m, +d]), ' '))
    .replace(/\b(\d{1,2})-(\d{1,2})-20\d\d\b/g, (_, d, m) => (found.push([+m, +d]), ' '))
    .replace(/\b(\d{1,2})[/.](\d{1,2})(?:[/.](\d{4}|\d\d))?\b/g, (_, d, m) => (found.push([+m, +d]), ' '))
    .replace(/\b\d{1,2}(?::|h)\d{0,2}\b/g, ' ').replace(/\b20\d\d\b/g, ' ');
  let days = [];
  let month = 0;
  let monthFirst = false;
  for (const [token] of rest.matchAll(/\d{1,2}|\p{L}+/gu)) {
    if (/^\d/.test(token)) {
      if (monthFirst) found.push([month, +token]);
      else days.push(+token);
    } else if (/^(jan|fev|feb|mar|abr|apr|mai|may|jun|jul|ago|aug|set|sep|out|oct|nov|dez|dec)(\p{L}*)$/u.test(token) && monthOf(token) && !/^(outr|mark|marc[ah]|nova|novo)/.test(token)) {
      month = monthOf(token);
      monthFirst = days.length === 0;
      days.forEach((day) => found.push([month, day]));
      days = [];
    }
  }
  return found;
}

/**
 * Whether the quote really says that day. Without a year or the right weekday it could be last year's page,
 * so one of the two must be in the quote, or the year in [around], the text next to it.
 */
export function quoteSays(day, quote, around = '') {
  const [year, month, date] = day.split('-').map(Number);
  const says = written(quote);
  const key = ([m, d]) => m * 100 + d;
  const wanted = month * 100 + date;
  let match = says.some((one) => key(one) === wanted);
  if (!match && says.length >= 2 && /\b(a|at[eé]|to|until|till)\b|[-–—>→]/i.test(quote)) {
    const [from, to] = [key(says[0]), key(says.at(-1))];
    match = from <= to ? wanted >= from && wanted <= to : wanted >= from || wanted <= to;
  }
  if (!match) return false;
  const years = [...quote.matchAll(/\b20\d\d\b/g)].map(([y]) => +y);
  if (years.length) return years.includes(year);
  const weekday = weekdays.findIndex((names) => new RegExp(`(?<!\\p{L})(${names})(?!\\p{L})`, 'iu').test(quote));
  if (weekday >= 0 && says.length === 1) return weekday === new Date(`${day}T12:00:00Z`).getUTCDay();
  return new RegExp(`\\b${year}\\b`).test(around);
}
