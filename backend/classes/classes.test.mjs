import { beforeEach, test } from 'node:test';
import assert from 'node:assert/strict';
import { alerts } from './alerts.mjs';
import { decode, firestore, set } from './firestore.mjs';
import { runJob } from './job.mjs';
import { lisbon, plus, refresh } from './refresh.mjs';
import { CITIES, classesFrom, detailsFrom, firstHour, urbanSports } from './site.mjs';

// A Monday, 07:00 in Lisbon. Everything on this timetable is made up.
const NOW = Date.parse('2027-01-04T07:00Z');
const WEDNESDAY = '2027-01-06';
const JOB = 'modules/diet/jobs/classes';

const card = ({ id, start = '18:35', end = '19:35', name = 'CrossFit' }) => `
  <div class="smm-class-snippet  row"
       data-appointment-id="${id}"
       data-address-id="22">
      <a href="#modal-class" data-datalayer="{&quot;name&quot;:&quot;Yoga&quot;,&quot;spots_left&quot;:&quot;4&quot;}" class="smm-class-link image"></a>
      <p class="smm-class-snippet__class-time">
          ${start}&nbsp;&mdash;
          ${end}                </p>
      <span class="smm-class-snippet__class-plan" data-type="2">
          Classic </span>
      <span class="smm-class-snippet__class-plan" data-type="6">
          Max </span>
      <a href="#modal-class" data-href="/en/class-details/111"
         class="smm-class-link title"
         tabindex="-1"
      >
          ${name}        </a>

      <p>Yoga, Relaxation</p>
      <a class="smm-studio-link hidden-lg"
         target="_self"
         href="/en/venues/the-box">
          <i class="fa fa-map-marker"></i>
          Caf&#233; Box            </a>
  </div>`;

const page = ({ day = 'Wednesday, 6 January', start = '18:35', by = '06/01/2027, 17:25' } = {}) => `
  <p class="smm-class-details__datetime">
      ${day}                    <span> | ${start} &mdash; 19:35</span>
  </p>
  ${by ? `cancel your booking by ${by}. If you cancel after that time, you will be charged a late cancellation fee of 5 Euros.` : ''}`;

/** The site: what is in [days] is in Lisbon, two classes a page. [answers] can put something else in the place of an address. */
let days, pages, answers, asked, sent, documents, lines, alertAnswer, beforeCommit;

function site(url) {
  const { pathname, searchParams: query } = new URL(url);
  asked.push(pathname + (query.get('date') ? `?${query.get('date')}` : ''));
  const special = answers(pathname, query);
  if (special) return special;
  if (pathname.startsWith('/en/class-details/')) {
    const found = pages[pathname.split('/').at(-1)];
    return found ? new Response(found) : new Response('Oops', { status: 404 });
  }
  const all = query.get('city_id') === '37' ? days[query.get('date')] ?? [] : [];
  const from = (Number(query.get('page')) - 1) * 2;
  return timetable(all.slice(from, from + 2).map(card).join(''), from + 2 < all.length, all.length);
}
const timetable = (content, showMore, results) => Response.json({ success: true, data: { content, showMore, searchExecutedEvent: JSON.stringify({ search: { results } }) } });

const database = {
  async get(path) { return documents.get(path) ? structuredClone(documents.get(path)) : null; },
  async commit(...writes) {
    beforeCommit?.();
    const made = writes.map((write) => write('r'));
    for (const { update, currentDocument: expected } of made) {
      if (!expected) continue;
      const now = documents.get(update.name.slice(2));
      if (expected.exists === false ? now : now?.updateTime !== expected.updateTime) throw Object.assign(new Error('conflict'), { conflict: true });
    }
    for (const { update, updateMask, delete: gone } of made) {
      if (gone) { documents.delete(gone.slice(2)); continue; }
      const path = update.name.slice(2);
      const fields = decode({ mapValue: { fields: update.fields } });
      const old = updateMask ? { ...documents.get(path)?.fields } : {};
      updateMask?.fieldPaths.forEach((name) => delete old[name]);
      put(path, { ...old, ...fields });
    }
  },
};
let version = 0;
const put = (path, fields) => documents.set(path, { fields, updateTime: String(++version) });

const alert = async (message) => { if (!alertAnswer()) throw new Error('not sent'); sent.push(message); };
const run = (now = NOW) => runJob({
  path: JOB, title: 'The timetable', longest: 900_000, database, alert, now: () => now, log: (line) => lines.push(line),
  work: () => refresh({ site: urbanSports({ fetch: async (url) => site(url), wait: async () => {}, log: (line) => lines.push(line) }), database, alert, now: () => now, log: (line) => lines.push(line) }),
});

const planned = { id: '7', name: 'CrossFit', studio: 'Café Box', start: '18:35', cancelBy: '2027-01-06T17:25', fee: '5 Euros' };
const dayOf = (date = WEDNESDAY) => documents.get(`modules/diet/days/${date}`)?.fields;

beforeEach(() => {
  documents = new Map();
  [asked, sent, lines] = [[], [], []];
  answers = () => undefined;
  alertAnswer = () => true;
  beforeCommit = undefined;
  days = Object.fromEntries(Array.from({ length: 8 }, (_, i) => [plus('2027-01-04', i), ['1', '2', '3', '4', '5'].map((id) => ({ id: `${i}${id}` }))]));
  days[WEDNESDAY].push({ id: '7' });
  pages = { 7: page() };
  put(`modules/diet/days/${WEDNESDAY}`, { date: WEDNESDAY, steps: 12, plan: 'CrossFit, Café Box, 18:35', class: planned });
});

test('reads a class like T does, and keeps the id of one that it cannot read', () => {
  const [one, two] = classesFrom(card({ id: '111', name: 'Yoga &amp; Tea' }) + card({ id: '112', start: 'soon' }));
  assert.deepEqual(one, {
    id: '111', placeId: '22', name: 'Yoga & Tea', kind: 'Yoga', studio: 'Café Box', start: '18:35', end: '19:35', plans: [2, 6], spots: 4,
  });
  assert.deepEqual(two, { id: '112' });
});

test('the page of a class: the year is the nearest', () => {
  assert.deepEqual(detailsFrom(page(), '2027-01-06'), { date: WEDNESDAY, start: '18:35', cancelBy: '2027-01-06T17:25', fee: '5 Euros' });
  assert.equal(detailsFrom(page({ day: 'Thursday, 31 December', by: null }), '2027-01-01').date, '2026-12-31');
  assert.equal(detailsFrom(page({ day: 'Friday, 1 January' }), '2026-12-31').date, '2027-01-01');
  assert.throws(() => detailsFrom('<p>Other</p>', WEDNESDAY));
});

test('days and hours are those of Lisbon', () => {
  assert.equal(lisbon(Date.parse('2027-07-01T23:30Z')), '2027-07-02T00:30');
  assert.equal(plus('2026-12-31', 1), '2027-01-01');
  assert.deepEqual([firstHour('2027-01-08'), firstHour('2027-01-09'), firstHour('2027-01-10')], [16, 5, 5]);
  const off = ['2027-01-01', '2027-03-26', '2027-05-27', '2038-04-23', '2038-06-24', '2028-04-14', '2028-06-15', '2027-06-10', '2027-12-08'];
  assert.deepEqual(off.filter((date) => firstHour(date) !== 5), []);
  assert.deepEqual(['2027-01-04', '2027-03-25', '2027-03-29', '2027-05-28', '2027-12-24'].filter((date) => firstHour(date) !== 16), []);
});

test('saves eight days, throws old ones away, and says nothing when all is as planned', async () => {
  put('modules/diet/timetable/2027-01-03', { date: '2027-01-03' });
  assert.equal(await run(), 'done');
  const saved = documents.get(`modules/diet/timetable/${WEDNESDAY}`).fields;
  assert.deepEqual([saved.date, saved.at, saved.classes.length, saved.classes[5].id], [WEDNESDAY, NOW, 6, '7']);
  assert.equal([...documents.keys()].filter((path) => path.includes('/timetable/')).length, 8);
  assert.ok(!documents.has('modules/diet/timetable/2027-01-03'));
  assert.deepEqual(documents.get(JOB).fields, { startedAt: NOW, running: false, failures: 0, told: false, lastError: null, succeededAt: NOW });
  assert.deepEqual(sent, []);
  assert.equal(dayOf().class.cancelBy, planned.cancelBy);
  // Three pages for Lisbon and one for each other city, and the page of the planned class.
  assert.equal(asked.length, 8 * (3 + CITIES.length - 1) + 1);
});

test('a class that moved: an alert, and the plan and its reminder go along', async () => {
  days[WEDNESDAY][5].start = '19:05';
  pages[7] = page({ start: '19:05', by: '06/01/2027, 17:55' });
  assert.equal(await run(), 'done');
  assert.equal(sent.length, 1);
  assert.equal(sent[0].title, 'CrossFit moved to 19:05');
  assert.equal(sent[0].text, 'Café Box. It was on Wed 6 Jan at 18:35. If you booked it, you can cancel for free until Wed 6 Jan, 17:55.');
  assert.deepEqual(dayOf(), {
    date: WEDNESDAY, steps: 12, plan: 'CrossFit, Café Box, 19:05', class: { ...planned, start: '19:05', cancelBy: '2027-01-06T17:55' },
  });
  await run();
  assert.equal(sent.length, 1);
});

test('a class that moved to before the first hour has moved, and is not gone in the next run', async () => {
  days[WEDNESDAY].pop();
  pages[7] = page({ start: '15:00', by: '06/01/2027, 13:50' });
  await run();
  await run();
  assert.deepEqual(sent.map((one) => one.title), ['CrossFit moved to 15:00']);
  assert.equal(dayOf().class.gone, undefined);
});

test('a class that moved to another day takes its plan along, unless that day has one', async () => {
  days[WEDNESDAY].pop();
  days['2027-01-07'].push({ id: '7' });
  pages[7] = page({ day: 'Thursday, 7 January', by: '07/01/2027, 17:25' });
  await run();
  assert.equal(sent[0].title, 'CrossFit moved to Thu 7 Jan, 18:35');
  assert.deepEqual(dayOf(), { date: WEDNESDAY, steps: 12 });
  assert.equal(dayOf('2027-01-07').class.cancelBy, '2027-01-07T17:25');

  documents.delete('modules/diet/days/2027-01-07');
  put(`modules/diet/days/${WEDNESDAY}`, { date: WEDNESDAY, plan: 'x', class: planned });
  put('modules/diet/days/2027-01-07', { date: '2027-01-07', plan: 'Run' });
  await run();
  assert.equal(dayOf().class.gone, true);
  assert.equal(dayOf('2027-01-07').plan, 'Run');
});

for (const [what, details] of [['without a page', undefined], ['with a page', page()]]) {
  test(`a class that is gone, ${what}: one alert, and back again`, async () => {
    const [last] = days[WEDNESDAY].splice(5);
    pages = { 7: details };
    assert.equal(await run(), 'done');
    assert.equal(await run(), 'done');
    assert.deepEqual(sent.map((one) => [one.title, one.priority]), [['CrossFit is no longer on the timetable', 'high']]);
    assert.equal(dayOf().class.gone, true);
    assert.equal(dayOf().plan, 'CrossFit, Café Box, 18:35');
    days[WEDNESDAY].push(last);
    pages = { 7: page() };
    await run();
    assert.equal(sent[1].title, 'CrossFit is back on the timetable');
    assert.equal(dayOf().class.gone, undefined);
  });
}

test('a timetable that was not read as a whole never says that a class is gone', async () => {
  const good = structuredClone(days);
  const wednesday = (path, query) => query.get('date') === WEDNESDAY;
  const bad = {
    'an error': (...all) => wednesday(...all) && new Response('', { status: 500 }),
    'no connection': (...all) => { if (wednesday(...all)) throw new TypeError('fetch failed'); },
    'a part': (path, query) => wednesday(path, query) && query.get('city_id') === '37' && timetable(card({ id: '1' }), false, 6),
    'an empty page': (path, query) => wednesday(path, query) && timetable('', false, 0),
    'another page': (...all) => wednesday(...all) && new Response('<html>Just a moment</html>'),
    'a new format': (path, query) => wednesday(path, query) && query.get('city_id') === '37' && timetable('data-appointment-id="1" data-appointment-id="2"', false, 2),
  };
  for (const [what, answer] of Object.entries(bad)) {
    days = structuredClone(good);
    days[WEDNESDAY].pop();
    pages = {};
    documents.delete(JOB);
    put(`modules/diet/timetable/${WEDNESDAY}`, { date: WEDNESDAY, at: 1, classes: [{ id: '7', start: '18:35' }] });
    answers = answer;
    assert.equal(await run(), 'failed', what);
    assert.deepEqual(sent, [], what);
    assert.deepEqual(dayOf().class, planned, what);
    assert.equal(documents.get(`modules/diet/timetable/${WEDNESDAY}`).fields.at, 1, what);
    // The other days are fresh.
    assert.equal(documents.get('modules/diet/timetable/2027-01-05').fields.at, NOW, what);
  }
});

test('one city that gives nothing is doubtful: the class only counts as gone when the next run agrees', async () => {
  put(`modules/diet/timetable/${WEDNESDAY}`, { date: WEDNESDAY, at: 1, classes: Array.from({ length: 20 }, () => ({ start: '18:00' })) });
  days[WEDNESDAY].pop();
  assert.equal(await run(), 'done');
  assert.deepEqual(sent, []);
  await run();
  assert.equal(sent.length, 1);
});

test('a class that comes back in the second reading was never gone', async () => {
  let reads = 0;
  answers = (path, query) => query.get('date') === WEDNESDAY && query.get('city_id') === '37' && query.get('page') === '1' && ++reads === 1
    && timetable(card({ id: '1' }), false, 1);
  assert.equal(await run(), 'done');
  assert.equal(reads, 2);
  assert.deepEqual(sent, []);
});

test('a page of the planned class that cannot be read says nothing about it, and the run did not go well', async () => {
  days[WEDNESDAY].pop();
  pages[7] = '<p>Other</p>';
  assert.equal(await run(), 'failed');
  assert.deepEqual(sent, []);
});

test('leaves the site alone when it refuses', async () => {
  answers = () => new Response('', { status: 403 });
  assert.equal(await run(), 'failed');
  assert.equal(asked.length, 1);
});

test('gives up after two days, and an answer that comes late is good', async () => {
  answers = (path) => path === '/en/activities' && new Response('', { status: 503 });
  assert.equal(await run(), 'failed');
  assert.equal(asked.filter((path) => path.includes('activities')).length, 2 * 3);
  let tries = 0;
  answers = () => (++tries < 3 ? new Response('', { status: 503 }) : undefined);
  assert.equal(await run(), 'done');
});

test('today is over in the evening, and a class that began is left alone', async () => {
  put('modules/diet/days/2027-01-04', { date: '2027-01-04', plan: 'x', class: { ...planned, id: '8' } });
  put('modules/diet/timetable/2027-01-04', { date: '2027-01-04', at: 1, classes: [{ start: '18:35' }] });
  days['2027-01-04'] = [];
  assert.equal(await run(Date.parse('2027-01-04T22:00Z')), 'done');
  assert.ok(!asked.includes('/en/class-details/8'));
  assert.deepEqual(sent, []);
});

test('after 23:00 it is tomorrow for the site', async () => {
  days['2027-01-12'] = [{ id: '91' }];
  assert.equal(await run(Date.parse('2027-01-04T23:30Z')), 'done');
  assert.ok(!asked.some((path) => path.endsWith('2027-01-04')));
  assert.ok(documents.has('modules/diet/timetable/2027-01-12'));
});

test('does not touch a plan that the owner changed in the meantime', async () => {
  pages[7] = page({ start: '19:05' });
  // The phone saves the steps of the day at the same moment, and then the owner chooses something else.
  let times = 0;
  const steps = () => { if (sent.length && ++times === 1) put(`modules/diet/days/${WEDNESDAY}`, { ...dayOf(), steps: 99 }); };
  beforeCommit = steps;
  await run();
  assert.deepEqual([dayOf().steps, dayOf().class.start], [99, '19:05']);

  pages[7] = page({ start: '20:00' });
  sent = []; times = 0;
  beforeCommit = () => { if (sent.length && ++times === 1) put(`modules/diet/days/${WEDNESDAY}`, { date: WEDNESDAY, plan: 'Run' }); };
  await run();
  assert.deepEqual(dayOf(), { date: WEDNESDAY, plan: 'Run' });
});

test('an alert that did not go out is tried again in the next run', async () => {
  pages[7] = page({ start: '19:05' });
  alertAnswer = () => false;
  assert.equal(await run(), 'failed');
  assert.equal(dayOf().class.start, '18:35');
  alertAnswer = () => true;
  assert.equal(await run(), 'done');
  assert.equal(dayOf().class.start, '19:05');
});

test('one alert after two failed runs, and again only after a good one', async () => {
  const bad = () => new Response('', { status: 403 });
  answers = bad;
  await run();
  assert.equal(sent.length, 0);
  await run();
  await run();
  assert.deepEqual(sent, [{
    title: 'The timetable is not being updated', text: 'The job failed 2 times in a row. It has not worked yet. Urban Sports Club refused to answer (403).', priority: 'normal',
  }]);
  answers = () => undefined;
  assert.equal(await run(), 'done');
  answers = bad;
  await run();
  await run();
  assert.equal(sent.length, 2);
  assert.match(sent[1].text, /The last good run was on 4 Jan, 07:00\./);
});

test('a run that was killed counts as failed, and two runs do not go together', async () => {
  put(JOB, { startedAt: NOW - 60_000, running: true, failures: 1 });
  assert.equal(await run(), 'busy');
  assert.equal(asked.length, 0);
  put(JOB, { startedAt: NOW - 3_600_000, running: true, failures: 2 });
  assert.equal(await run(), 'done');
  assert.equal(sent.length, 1);
  documents.delete(JOB);
  beforeCommit = () => { beforeCommit = undefined; put(JOB, { startedAt: NOW, running: true, failures: 1 }); };
  assert.equal(await run(), 'busy');
});

test('the alert goes to the agent service, and is tried again', async () => {
  const calls = [];
  const send = alerts({ url: 'http://agent', key: 'k', source: 'Classes', wait: async () => {}, fetch: async (url, options) => {
    calls.push([url, options.headers.authorization, JSON.parse(options.body)]);
    return new Response('', { status: calls.length === 1 ? 502 : 200 });
  } });
  await send({ title: 'a'.repeat(200), text: 'b', priority: 'high' });
  assert.equal(calls.length, 2);
  assert.deepEqual(calls[1], ['http://agent/send_alert', 'Bearer k', { title: 'a'.repeat(100), text: 'b', priority: 'high', source: 'Classes' }]);
});

test('what goes to Firestore', async () => {
  let body;
  const cloud = (status, answer) => firestore({ project: 'p', accessToken: async () => 't', fetch: async (url, options) => {
    body = options.body && JSON.parse(options.body);
    return Response.json(answer, { status });
  } });
  await cloud(200, {}).commit(set('modules/x', { a: 1 }, { only: ['a', 'b'], since: { updateTime: 'u' } }));
  assert.deepEqual(body.writes[0], {
    update: { name: 'projects/p/databases/(default)/documents/modules/x', fields: { a: { integerValue: '1' } } },
    updateMask: { fieldPaths: ['a', 'b'] }, currentDocument: { updateTime: 'u' },
  });
  assert.equal(await cloud(404, { error: { status: 'NOT_FOUND' } }).get('modules/x'), null);
  await assert.rejects(cloud(400, { error: { status: 'FAILED_PRECONDITION' } }).commit(), (e) => e.conflict === true);
  await assert.rejects(cloud(403, { error: { status: 'PERMISSION_DENIED', message: 'secret' } }).get('x'), (e) => !e.conflict && !e.message.includes('secret'));
});
