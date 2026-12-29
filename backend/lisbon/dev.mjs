// `npm run dev`: made-up tips in the Firestore emulator, to look at in a debug build of T. Asks no site and no model.
import { addDays, today as dayNow } from './dates.mjs';
import { firestore, set } from './firestore.mjs';
import { idOf, mondayOf } from './week.mjs';

const database = firestore({ project: 'demo-t', accessToken: async () => 'owner', host: 'http://localhost:8080' });
const today = dayNow();
const sunday = addDays(mondayOf(today), 6);
const tip = (title, days, fields) => {
  const event = { title, days, url: `https://example.com/${title.toLowerCase().replace(/\W+/g, '-')}`, time: null, place: null, area: 'Lisboa', price: null, ahead: days[0] > sunday,
    big: false, saleDay: null, kind: 'other', score: 8, howToGetIn: null, date: days.at(-1), foundOn: today, ...fields };
  return set(`modules/lisbon/events/${idOf(event)}`, event);
};
await database.commit(
  tip('Vinyl fair', [today], { time: '10:00', place: 'Mercado', price: 'free', kind: 'market', summary: 'Forty sellers of second-hand records, with a listening corner.' }),
  tip('Quartet in the garden house', [sunday], { time: '17:00', place: 'Casa do Jardim', price: 'free', kind: 'music', summary: 'An hour of Beethoven in a room for sixty people.', howToGetIn: 'Book a free seat on the page' }),
  tip('Last days: maps of a city that was never built', [today, addDays(today, 1), addDays(today, 2)].filter((day) => day <= sunday), { place: 'Museu', price: '5 €', kind: 'art', summary: 'Plans for bridges and districts that stayed on paper.' }),
  tip('A very big band', [addDays(today, 80)], { time: '20:30', place: 'Coliseu', price: '39 €', kind: 'music', big: true, saleDay: addDays(today, 2), summary: 'Their first show here in ten years.', howToGetIn: 'Tickets on the page' }),
  tip('Night walk with an astronomer', [addDays(sunday, 13)], { time: '20:00', area: 'Mafra', price: '12 €', kind: 'outdoors', summary: 'Twelve places, away from the lights.', howToGetIn: 'Book by e-mail' }),
  set('modules/lisbon/jobs/events', { startedAt: Date.now() - 200_000, running: false, failures: 0, told: false, lastError: null, succeededAt: Date.now() }),
);
console.log('Five made-up tips');
