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
  tip('Feira do vinil', [today], { time: '10:00', place: 'Mercado', price: 'free', kind: 'market', summary: 'Quarenta vendedores de discos em segunda mão, com um canto para os ouvir.' }),
  tip('Quarteto na casa do jardim', [sunday], { time: '17:00', place: 'Casa do Jardim', price: 'free', kind: 'music', summary: 'Uma hora de Beethoven numa sala para sessenta pessoas.', howToGetIn: 'Reserva um lugar gratuito na página' }),
  tip('Últimos dias: mapas de uma cidade que nunca se construiu', [today, addDays(today, 1), addDays(today, 2)].filter((day) => day <= sunday), { place: 'Museu', price: '5 €', kind: 'art', summary: 'Planos de pontes e bairros que ficaram no papel.' }),
  tip('Uma banda muito grande', [addDays(today, 80)], { time: '20:30', place: 'Coliseu', price: '39 €', kind: 'music', big: true, saleDay: addDays(today, 2), summary: 'O primeiro concerto cá em dez anos.', howToGetIn: 'Bilhetes na página' }),
  tip('Passeio noturno com um astrónomo', [addDays(sunday, 13)], { time: '20:00', area: 'Mafra', price: '12 €', kind: 'outdoors', summary: 'Doze lugares, longe das luzes.', howToGetIn: 'Reserva por e-mail' }),
  tip('Baile à meia-noite', [today], { time: '22:00', place: 'Coletividade', price: '10 €', kind: 'nightlife', special: 'dev', summary: 'Uma banda, passas e o fogo visto do terraço.' }),
  // Its tab goes away two hours from now.
  set('modules/lisbon/specials/dev', { title: 'Ano Novo', until: Date.now() + 2 * 3_600_000 }),
  set('modules/lisbon/jobs/events', { startedAt: Date.now() - 200_000, running: false, failures: 0, told: false, lastError: null, succeededAt: Date.now() }),
);
console.log('Six made-up tips, one of them in a tab of its own');
