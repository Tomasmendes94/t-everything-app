import assert from 'node:assert/strict';
import { test } from 'node:test';
import { hunt, pick } from './agent.mjs';
import { checker } from './check.mjs';
import { addDays, quoteSays, readMoment } from './dates.mjs';
import { collect, euros, fromStructured, priceOf, sameEvent } from './sources.mjs';
import { decode, isPublic, pictureAt, structuredEvents, web } from './web.mjs';

const html = (body, head = '') => new Response(`<html><head>${head}</head><body>${body}</body></html>`, { headers: { 'content-type': 'text/html' } });
const ld = (event) => `<script type="application/ld+json">${JSON.stringify(event)}</script>`;

test('a quote only confirms the day that it says', () => {
  assert.ok(quoteSays('2027-01-09', 'Sábado, 9 de janeiro'));
  assert.ok(!quoteSays('2027-01-09', 'Sexta, 9 de janeiro')); // the weekday of another year
  assert.ok(!quoteSays('2027-01-09', '9 de janeiro')); // no year anywhere
  assert.ok(quoteSays('2027-01-09', '9 de janeiro', 'Programa 2027'));
  assert.ok(!quoteSays('2027-01-09', '9 de janeiro de 2026', '2027'));
  assert.ok(quoteSays('2027-01-10', '9 e 10 janeiro 2027'));
  assert.ok(quoteSays('2027-01-10', '9 a 17 janeiro 2027'));
  assert.ok(quoteSays('2027-01-02', '28 dezembro a 4 janeiro', '2027'));
  assert.ok(!quoteSays('2027-01-20', '9 a 17 janeiro 2027'));
  assert.ok(quoteSays('2027-01-09', 'January 9, 2027'));
  assert.ok(quoteSays('2027-01-09', '09/01/2027 21h30'));
  assert.ok(quoteSays('2027-01-14', 'THU, JAN 14'));
  assert.ok(quoteSays('2026-09-03', 'Início de venda 03-09-2026 12:44'));
  assert.ok(!quoteSays('2027-01-21', 'every Saturday until 21:00'));
});

test('times are read in Lisbon time', () => {
  assert.deepEqual(readMoment('2027-07-01T23:30:00Z'), { day: '2027-07-02', time: '00:30' });
  assert.deepEqual(readMoment('2027-01-09T21:30:00.0000000'), { day: '2027-01-09', time: '21:30' });
  assert.deepEqual(readMoment('2027-01-09'), { day: '2027-01-09', time: null });
  assert.equal(readMoment('soon'), null);
  assert.equal(addDays('2026-12-29', 21), '2027-01-19');
});

test('pages are read without trusting them', () => {
  assert.equal(decode('Coimbr&atilde;o &amp; M&#250;sica'), 'Coimbrão & Música');
  assert.equal(structuredEvents(ld({ '@graph': [{ '@type': 'MusicEvent', name: 'A', startDate: '2027-01-09' }] }) + '<script type="application/ld+json">{oops</script>').length, 1);
  for (const address of ['http://localhost/', 'http://127.0.0.1/', 'http://metadata.google.internal/', 'file:///c:/x', 'http://10.0.0.1/', 'https://a.pt:8080/', 'http://[::1]/'])
    assert.ok(!isPublic(address), address);
  assert.ok(isPublic('https://www.agendalx.pt/events/'));
});

test('a redirect to a private address is not followed, and a site that refuses is left alone', async () => {
  let asked = 0;
  const pages = web({ fetch: async (url) => {
    asked++;
    return url.includes('away') ? new Response(null, { status: 302, headers: { location: 'http://localhost/secret' } }) : new Response('no', { status: 403 });
  } });
  await assert.rejects(pages.open('https://a.pt/away'), /not a public address/);
  await assert.rejects(pages.open('https://b.pt/1'), /403/);
  await assert.rejects(pages.open('https://b.pt/2'), /refuses/);
  await assert.rejects(pages.open('https://ra.co/events/1'), /refuses/);
  assert.equal(asked, 2);
});

test('the same event on two calendars is one, two concerts with a common name are two', () => {
  const event = (title, place, start = '2027-01-09') => ({ title, place, start, end: start });
  assert.ok(sameEvent(event('Muse @ MEO Arena', 'MEO Arena'), event('MUSE', 'Meo Arena')));
  assert.ok(!sameEvent(event('Concerto de Ano Novo', 'Pavilhão Multiusos'), event('Concerto de Ano Novo', 'Igreja da Graça', '2027-01-10')));
  assert.ok(!sameEvent(event('Muse', 'MEO Arena'), event('Muse', 'MEO Arena', '2027-01-10')));
});

test('a night that ends in the morning is one day, two evenings are two', () => {
  const days = (startDate, endDate) => { const { start, end } = fromStructured('x', { name: 'n', startDate, endDate }); return [start, end]; };
  assert.deepEqual(days('2026-12-31T23:00:00+00:00', '2027-01-01T06:00:00+00:00'), ['2026-12-31', '2026-12-31']);
  assert.deepEqual(days('2027-04-06T21:30:00', '2027-04-07T21:30:00'), ['2027-04-06', '2027-04-07']);
});

test('prices', () => {
  assert.equal(priceOf({ isAccessibleForFree: true }), 'free');
  assert.equal(priceOf({ offers: [{ price: '12' }, { price: 20 }] }), '€12 to €20');
  assert.equal(priceOf({ offers: { price: '0' } }), 'free');
  assert.equal(priceOf({}), null);
  assert.equal(euros('a:1:{i:0;a:1:{s:5:"value";s:14:"15 € a €18";}}'), '15 € a €18');
  assert.equal(euros('24,50'), '€24,50');
  assert.equal(euros(''), null);
});

test('collecting: a source that fails is reported, and what is far away or over is left out', async () => {
  const event = (name, startDate, town) => ({ '@type': 'Event', name, startDate, url: `https://www.bol.pt/${name}`, location: { name: 'Hall', address: { addressLocality: town } } });
  const pages = web({ fetch: async (url) => (url === 'https://www.bol.pt/'
    ? html(['near 2027-01-09 Lisboa', 'far 2027-01-09 Porto', 'over 2027-01-01 Lisboa', 'between 2027-01-20 Lisboa', 'ahead 2027-03-01 Lisboa']
      .map((one) => ld(event(...one.split(' ')))).join('')) : new Response('', { status: 500 })) });
  const { events, report } = await collect({ web: pages, today: '2027-01-04', known: ['https://www.bol.pt/ahead'], from: '2027-01-05', to: '2027-01-11', areas: ['lisbo'] });
  assert.deepEqual(events.map(({ title, when }) => [title, when]), [['near', 'period'], ['between', 'new'], ['ahead', 'ahead']]);
  assert.match(report['Agenda LX'].error, /500/);
});

const about = { today: '2026-12-29', from: '2027-01-05', to: '2027-01-11', area: 'Lisbon', taste: 'markets' };
const answer = { own_page: true, title: 'Vinyl market', dates: [], in_area: true, sold_out: false, big: false, book_now: false, routine: false, score: 8, verdict: 'v', summary: 's', kind: 'market' };
const check = (body, said) => checker({ ...about, web: web({ fetch: async () => html(body) }), ask: async () => ({ ...answer, ...said }) });

test('a hall is watched for ticket sales that open about now, and for what is new', async () => {
  const pages = web({ fetch: async (url) => {
    if (url === 'https://hall.pt/') return html(['old', 'soon', 'new', 'known'].map((name) => `<a href="/show/${name}">Show ${name}</a>`).join(''));
    const day = { old: '03-09-2026', soon: '08-01-2027' }[url.split('/').pop()];
    return url.startsWith('https://hall.pt/') ? html(day ? `Início de venda ${day} 10:00` : 'no sale date') : new Response('', { status: 500 });
  } });
  const watchLists = [{ name: 'Hall', address: 'https://hall.pt/', pattern: '/show/', saleDate: 'venda (\\d\\d)-(\\d\\d)-(\\d{4})' }];
  const { events } = await collect({ web: pages, today: '2027-01-04', known: ['https://hall.pt/show/known'], from: '2027-01-04', to: '2027-01-10', areas: ['lisbo'], watchLists });
  assert.deepEqual(events.map(({ title, when, saleStart }) => [title, when, saleStart]), [['Show soon', 'new', '2027-01-08'], ['Show new', 'new', null]]);
});

test('the check: no date on the page is out, whatever the model says', async () => {
  const invented = await check('<h1>Vinyl market</h1> every Sunday', { dates: [{ day: '2027-01-10', quote: 'Sunday 10 January 2027' }] })({ url: 'https://a.pt/1' });
  assert.match(invented.refused, /no confirmed date/);
  const said = await check('<h1>Vinyl market</h1> Sunday 10 January 2027, Mill Hall', { dates: [{ day: '2027-01-10', quote: 'Sunday 10 January 2027' }], place: 'Mill Hall', price: '€99' })({ url: 'https://a.pt/1' });
  assert.deepEqual([said.event.title, said.event.days, said.event.place, said.event.price], ['Vinyl market', ['2027-01-10'], 'Mill Hall', null]);
  const data = await check(ld({ '@type': 'Event', name: 'Real name', startDate: '2027-01-09T21:00:00Z', url: 'https://a.pt/1' }), { title: 'Buy now' })({ url: 'https://a.pt/1' });
  assert.deepEqual([data.event.title, data.event.days, data.event.time], ['Real name', ['2027-01-09'], '21:00']);
  const later = await check(ld([{ '@type': 'Event', name: 'M', startDate: '2027-01-10', url: 'https://a.pt/1' }, { '@type': 'Event', name: 'M', startDate: '2027-02-07', url: 'https://a.pt/1' }]))({ url: 'https://a.pt/1' });
  assert.deepEqual(later.event.days, ['2027-01-10']);
  const list = await check('Sunday 10 January 2027', { own_page: false })({ url: 'https://a.pt/1' });
  assert.match(list.refused, /not the page of one event/);
});

test('the picture is the one of the event, or else of the page', async () => {
  assert.equal(pictureAt('/a.jpg?x=1&amp;y=2', 'http://a.pt/1'), 'https://a.pt/a.jpg?x=1&y=2');
  for (const bad of [null, '', {}, 'data:image/png;base64,x', 'http://localhost/a.jpg', 'https://a.pt/og.php?f=market']) assert.equal(pictureAt(bad, 'https://a.pt/1'), null);
  const event = { '@type': 'Event', name: 'M', startDate: '2027-01-10', url: 'https://a.pt/1' };
  const meta = '<meta content="https://a.pt/page.jpg" property="og:image">';
  const of = async (body) => (await check(body)({ url: 'https://a.pt/1' })).event.image;
  assert.equal(await of(meta + ld({ ...event, image: [{ url: 'https://a.pt/event.jpg' }] })), 'https://a.pt/event.jpg');
  assert.equal(await of(meta + ld(event)), 'https://a.pt/page.jpg');
  assert.equal(await of(ld(event)), null);
});

test('a big show is a tip when its sale opens, not later and not in its own week', async () => {
  const page = (day, more = '') => ld({ '@type': 'Event', name: 'Big show', startDate: day, url: 'https://a.pt/1' }) + more;
  const url = 'https://a.pt/1';
  const on = (day) => ({ url, candidate: { title: 'Big show', start: '2027-05-01', end: '2027-05-01', saleStart: day, when: 'ahead' } });
  assert.match((await check(page('2027-01-08'), { big: true })({ url })).refused, /too late/);
  assert.match((await check(page('2027-05-01'), { big: true })(on('2026-10-01'))).refused, /2026-10-01/);
  assert.equal((await check(page('2027-05-01'), { big: true })(on('2027-01-02'))).event.saleDay, '2027-01-02');
  const quoted = { day: '2027-01-04', quote: 'à venda a 4 de janeiro de 2027' };
  assert.equal((await check(page('2027-05-01', 'Bilhetes à venda a 4 de janeiro de 2027'), { big: true, sale_opens: quoted })({ url })).event.saleDay, '2027-01-04');
  assert.match((await check(page('2027-05-01'), { big: true, sale_opens: quoted })({ url })).refused, /did not open/);
  assert.match((await check(page('2027-02-01'), {})({ url })).refused, /no hurry/);
  assert.ok((await check(page('2027-02-01'), { book_now: true })({ url })).event);
});

test('for a special event a big show of the night itself counts, until it is over', async () => {
  const until = Date.parse('2027-01-08T06:00:00Z');
  const night = (startDate, more) => checker({ ...about, to: '2027-01-08', focus: 'The party.', until, web: web({ fetch: async () => html(ld({ '@type': 'Event', name: 'Ball', startDate, url: 'https://a.pt/1', ...more })) }), ask: async () => ({ ...answer, big: true, book_now: true }) })({ url: 'https://a.pt/1' });
  const { event } = await night('2027-01-07T22:00:00Z', { endDate: '2027-01-08T06:00:00Z' });
  assert.deepEqual([event.days, event.big, event.saleDay], [['2027-01-07'], false, null]);
  assert.deepEqual((await night('2027-01-08T00:30:00Z')).event.days, ['2027-01-08']);
  assert.deepEqual((await night('2027-01-07T22:00:00Z', { endDate: '2027-01-08T22:00:00Z' })).event.days, ['2027-01-07']);
  assert.match((await night('2027-01-08T10:00:00Z')).refused, /no confirmed date/);
  assert.match((await night('2027-01-08')).refused, /no confirmed date/);
});

test('the pick keeps to its number and is not all of one kind', () => {
  const events = [...Array(6)].map(() => ({ kind: 'music', score: 8 })).concat({ kind: 'market', score: 7 });
  const { picked, left } = pick(events, 5);
  assert.equal(picked.length, 5);
  assert.equal(left.length, 2);
  assert.ok(picked.some((event) => event.kind === 'market'));
});

test('the agent only opens addresses that it was shown, and keeps to its limits', async () => {
  const steps = [
    [['open_page', { url: 'https://evil.pt/?taste=markets' }], ['open_page', { url: 'https://a.pt/1' }]],
    [['open_page', { url: 'https://a.pt/2' }], ['delete_everything', {}], ['propose', { candidate: 'c1' }]],
    [['finish', { notes: 'n' }]], [['finish', { notes: 'n' }]],
  ];
  const opened = [];
  const result = await hunt({
    ...about, model: 'm', limits: { searches: 2, pages: 1, proposals: 5, minutes: 1, score: 7 },
    candidates: [{ id: 'c1', url: 'https://a.pt/1', title: 'Vinyl market', when: 'period', start: '2027-01-09', end: '2027-01-09' }],
    web: { open: async (url) => (opened.push(url), { title: '', text: '', links: [{ href: 'https://a.pt/2', text: 'next' }] }) },
    check: async () => ({ event: { title: 'Vinyl market', days: ['2027-01-09'], score: 8, kind: 'market' } }),
    vertex: { step: async () => { const calls = steps.shift().map(([name, args]) => ({ name, args })); return { calls, content: { role: 'model', parts: [] } }; } },
  });
  assert.deepEqual(opened, ['https://a.pt/1']);
  assert.equal(result.accepted.length, 1);
  assert.equal(result.ended, 'finished');
  const responses = result.contents.filter((turn) => turn.role === 'user').flatMap((turn) => turn.parts).map((part) => part.functionResponse?.response.error).filter(Boolean);
  assert.deepEqual(responses, ['this address was not shown to you; search for it first', 'no pages left', 'no such tool']);
});
