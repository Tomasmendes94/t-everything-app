import assert from 'node:assert/strict';
import { test } from 'node:test';
import { addDays } from './dates.mjs';
import { runJob } from './job.mjs';
import { dayName, findWeek, idOf, isDone, mondayOf, saleAlert, tasteWith } from './week.mjs';

/** The database as far as the job uses it. */
function memory(documents) {
  const store = new Map(Object.entries(documents));
  return {
    store,
    get: async (path) => (store.has(path) ? { fields: structuredClone(store.get(path)), updateTime: '1' } : null),
    since: async (collection, from) => [...store].filter(([path, fields]) => path.startsWith(`${collection}/`) && fields.date >= from).map(([path, fields]) => ({ id: path.split('/').at(-1), ...fields })),
    commit: async (...writes) => {
      for (const write of writes) {
        const { update, updateMask } = write('r');
        const path = update.name.slice(2);
        const fields = Object.fromEntries(Object.entries(update.fields).map(([name, value]) => [name, plain(value)]));
        store.set(path, updateMask ? { ...store.get(path), ...fields } : fields);
      }
    },
  };
}
const plain = (value) => ('arrayValue' in value ? value.arrayValue.values.map(plain) : 'integerValue' in value ? Number(value.integerValue) : Object.values(value)[0]);

const event = (name, day, more) => ({ url: `https://a.pt/${name}`, title: name, days: [day], place: 'Sala', price: '€10', kind: 'music', score: 8, big: false, ahead: false, saleDay: null, verdict: 'fits', via: 'BOL', ...more });
const settings = { taste: 'Likes markets.', area: 'Lisbon', areas: ['lisbo'], beats: ['markets in {month}'], most: 20 };
const quiet = () => {};

async function week({ documents = {}, accepted = [], ended = 'finished', today = '2027-01-04', alert = async () => {}, extra }) {
  const database = memory({ 'modules/lisbon/job/settings': settings, 'modules/lisbon/job/known': { urls: 'https://a.pt/old' }, ...documents });
  const asked = {};
  const run = findWeek({
    database, today, alert, extra, web: {}, vertex: {}, log: quiet, meter: { total: { dollars: 0.3, searches: 9 } },
    collect: async (about) => { asked.collect = about; return { events: accepted.map(({ url, title }) => ({ url, title })), report: { BOL: { read: 1 }, Dice: { read: 0, error: 'x' } }, urls: ['https://a.pt/old', 'https://a.pt/new'] }; },
    locate: async ({ title }) => (title === 'Nowhere' ? null : { lat: 38.7, lng: -9.1, near: false }),
    hunt: async (about) => { asked.hunt = about; return { accepted, refused: [], ended }; },
  });
  return { database, asked, run };
}

test('a week goes from today to Sunday', async () => {
  assert.equal(mondayOf('2027-01-04'), '2027-01-04');
  assert.equal(mondayOf('2027-01-10'), '2027-01-04');
  const { asked, run } = await week({ today: '2027-01-06' });
  await run;
  assert.deepEqual([asked.collect.from, asked.collect.to, asked.collect.known], ['2027-01-06', '2027-01-10', ['https://a.pt/old']]);
  assert.deepEqual(asked.hunt.beats, ['markets in janeiro de 2027']);
});

test('the tips are saved, and the week is done', async () => {
  const { database, run } = await week({ accepted: [event('Fair', '2027-01-09', { address: 'Rua A 1' }), event('Nowhere', '2027-01-09')] });
  await run;
  const saved = database.store.get(`modules/lisbon/events/${idOf(event('Fair', '2027-01-09'))}`);
  assert.deepEqual([saved.date, saved.foundOn, saved.why, saved.via], ['2027-01-09', '2027-01-04', 'fits', undefined]);
  assert.deepEqual([saved.lat, saved.lng, saved.near, saved.address], [38.7, -9.1, false, undefined]);
  assert.equal(database.store.get(`modules/lisbon/events/${idOf(event('Nowhere', '2027-01-09'))}`).lat, undefined);
  assert.deepEqual(database.store.get('modules/lisbon/runs/2027-01-04').unread, ['Dice: x']);
  assert.match(database.store.get('modules/lisbon/job/known').urls, /new$/);
  assert.ok(await isDone(database, '2027-01-08'));
  assert.ok(!await isDone(database, '2027-01-11'));
});

test('an extra hunt has its own days and tab, and leaves the week alone', async () => {
  const extra = { id: 'party', from: '2027-01-01', to: '2027-01-05', focus: 'The party.', beats: ['parties'], most: 1, special: { title: 'Festa', until: '2027-01-05T06:00:00Z' } };
  const { database, asked, run } = await week({ accepted: [event('Ball', '2027-01-04'), event('Fair', '2027-01-04', { score: 7 })], extra });
  await run;
  assert.deepEqual([asked.collect.from, asked.collect.to, asked.hunt.focus, asked.hunt.beats], ['2027-01-04', '2027-01-05', 'The party.', ['parties']]);
  assert.equal(database.store.get(`modules/lisbon/events/${idOf(event('Ball', '2027-01-04'))}`).special, 'party');
  assert.ok(!database.store.has(`modules/lisbon/events/${idOf(event('Fair', '2027-01-04'))}`));
  assert.deepEqual(database.store.get('modules/lisbon/specials/party'), { title: 'Festa', until: Date.UTC(2027, 0, 5, 6) });
  assert.equal(database.store.get('modules/lisbon/runs/party').found, 1);
  assert.equal(database.store.get('modules/lisbon/job/known').urls, 'https://a.pt/old');
  assert.ok(!await isDone(database, '2027-01-04'));
  await assert.rejects((await week({ extra, today: '2027-01-06' })).run, /it is over/);
  // Without a tab the tips go with those of the week.
  const plain = await week({ accepted: [event('Ball', '2027-01-04')], extra: { ...extra, special: undefined } });
  await plain.run;
  assert.equal(plain.database.store.get(`modules/lisbon/events/${idOf(event('Ball', '2027-01-04'))}`).special, undefined);
  assert.ok(![...plain.database.store.keys()].some((path) => path.includes('specials')));
});

test('what was shown lately or got an opinion does not come again, and an opinion stays', async () => {
  const shown = (name, day, more) => ({ [`modules/lisbon/events/${idOf(event(name, day))}`]: { ...event(name, day), date: day, foundOn: '2026-12-28', ...more } });
  const old = { foundOn: '2026-11-20' };
  const { database, asked, run } = await week({
    documents: { ...shown('Lately', '2027-01-03'), ...shown('Refused', '2026-12-01', { ...old, opinion: 'no', reason: 'too far' }), ...shown('Monthly', '2026-12-12', old) },
    accepted: [event('Lately', '2027-01-09'), event('Refused', '2027-01-09'), event('Monthly', '2027-01-09')],
  });
  await run;
  assert.deepEqual(asked.hunt.candidates.map(({ title }) => title), ['Monthly']);
  assert.match(asked.hunt.taste, /not for them:\n- Refused \(music\): too far/);
  assert.equal(database.store.get('modules/lisbon/runs/2027-01-04').found, 1);
  assert.equal(database.store.get(`modules/lisbon/events/${idOf(event('Refused', '2026-12-01'))}`).opinion, 'no');
});

test('one alert for the ticket sales, none for the rest', async () => {
  const big = event('Big band', '2027-03-11', { big: true, ahead: true, saleDay: '2027-01-07' });
  assert.equal(saleAlert([event('Fair', '2027-01-09')], '2027-01-04'), null);
  assert.deepEqual(saleAlert([big], '2027-01-04'), { title: 'Bilhetes: Big band', text: `Big band · ${dayName('2027-03-11')} · Sala · €10 · à venda a partir de ${dayName('2027-01-07')}`, priority: 'normal', link: 'https://a.pt/Big band' });
  assert.equal(saleAlert([big, { ...big, saleDay: null }], '2027-01-04').title, 'Bilhetes: 2 grandes espetáculos');
  // The tips stay when the alert does not go out.
  const { database, run } = await week({ accepted: [big], alert: async () => { throw new Error('no'); } });
  await run;
  assert.ok(await isDone(database, '2027-01-04'));
});

test('a run without events only counts as good when the agent looked to the end', async () => {
  await assert.rejects((await week({ ended: 'Vertex answered 403' })).run, /403/);
  await (await week({ ended: 'finished' })).run;
  await assert.rejects((await week({ documents: { 'modules/lisbon/job/settings': {} } })).run, /no taste/);
});

test('without opinions the taste stays as it is, and a title cannot add lines to it', () => {
  assert.equal(tasteWith('A', []), 'A');
  assert.equal(tasteWith('A', [{ ...event('x\n- y', '2027-01-09'), opinion: 'interested' }]).split('\n').length, 4);
});

test('one alert after two failed runs in a row', async () => {
  const database = memory({});
  const sent = [];
  const once = (work) => runJob({ path: 'modules/lisbon/jobs/events', title: 'Things', longest: 1000, database, alert: async (message) => sent.push(message.title), work, log: quiet });
  const fails = async () => { throw new Error('x'); };
  assert.deepEqual([await once(fails), await once(fails), await once(fails), await once(async () => {})], ['failed', 'failed', 'failed', 'done']);
  assert.equal(sent.length, 1);
  assert.equal(database.store.get('modules/lisbon/jobs/events').failures, 0);
  assert.equal(addDays('2027-01-04', 7), '2027-01-11');
});
