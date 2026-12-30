import assert from 'node:assert/strict';
import { test } from 'node:test';
import { claude, claudeMeter, jsonSchema } from './claude.mjs';
import { isSame, namesOf, places, pointAt } from './places.mjs';

test('a schema of Gemini becomes a JSON Schema', () => {
  assert.deepEqual(jsonSchema({ type: 'OBJECT', properties: { a: { type: 'STRING', nullable: true, description: 'd' }, b: { type: 'ARRAY', items: { type: 'STRING', enum: ['x'] } } }, required: ['b'] }),
    { type: 'object', required: ['b'], properties: { a: { type: ['string', 'null'], description: 'd' }, b: { type: 'array', items: { type: 'string', enum: ['x'] } } } });
});

test('Claude keeps the conversation: each step sends only what is new, and no tools but search', async () => {
  const runs = [];
  const meter = claudeMeter();
  const ai = claude({ meter, run: async (args, input) => {
    runs.push({ args, input, after: (flag) => args[args.indexOf(flag) + 1] });
    return { structured_output: args.includes('WebSearch') ? { text: 't', pages: [] } : { calls: [{ name: 'finish', args: { notes: 'n' } }] }, total_cost_usd: runs.length === 2 ? 0.75 : 0.5 }; // the second one counts the first one too
  } });
  const tools = [{ name: 'finish', description: 'Ends.', parameters: { type: 'OBJECT', properties: { notes: { type: 'STRING' } } } }];
  const contents = [{ role: 'user', parts: [{ text: 'Begin.' }] }];
  const first = await ai.step({ model: 'm', system: 's', contents, tools });
  contents.push(first.content, { role: 'user', parts: [{ functionResponse: { name: 'finish', id: first.calls[0].id, response: { result: 'Not yet' } } }] });
  await ai.step({ model: 'm', system: 's', contents, tools });
  assert.equal(runs[0].input, 'Begin.');
  assert.match(runs[1].input, /^RESULT OF finish \(2\.1\):\n.*Not yet/);
  assert.equal(runs[1].after('--resume'), runs[0].after('--session-id'));
  await ai.search({ model: 'm', query: 'q', instruction: 'i' });
  assert.deepEqual(runs.map((run) => run.after('--tools')), ['', '', 'WebSearch']);
  assert.deepEqual([meter.total.dollars, meter.total.listPrice, meter.total.calls], [0, 1.25, 3]);
});

test('an answer that is an error stops the step', async () => {
  const ai = claude({ meter: claudeMeter(), run: async () => ({ is_error: true, result: 'usage limit reached' }) });
  await assert.rejects(ai.ask({ model: 'm', prompt: 'p', schema: { type: 'OBJECT' } }), /usage limit/);
});

test('only a point near Lisbon counts', () => {
  assert.deepEqual(pointAt('38.71', '-9.14'), { lat: 38.71, lng: -9.14 });
  for (const [lat, lng] of [[0, 0], [null, null], ['', ''], [41.1, -8.6], [undefined, -9.1]]) assert.equal(pointAt(lat, lng), null);
});

test('the names of a place, and whether the map knows the same one', () => {
  assert.deepEqual(namesOf('Sintra, Jardim da Correnteza (Alameda X)'), ['Sintra, Jardim da Correnteza', 'Sintra', 'Jardim da Correnteza']);
  assert.ok(namesOf('DAMAS - Bar • Sala de Concertos').includes('DAMAS'));
  assert.ok(isSame('B.Leza Clube', { name: "B'leza", display_name: "B'leza, Cais do Gás" }));
  assert.ok(namesOf('B.Leza Clube').includes('B.Leza'));
  assert.ok(!isSame('Escola do Largo', { name: 'Museu-Escola de Artes Decorativas', display_name: 'Museu-Escola, Largo das Portas do Sol' }));
});

const found = (name, lat, more) => ({ name, display_name: name, lat, lon: '-9.1', addresstype: 'amenity', ...more });
function locator(answers, search) {
  const asked = [];
  const locate = places({ wait: async () => {}, search, fetch: async (url) => {
    const query = new URL(url).searchParams.get('q');
    asked.push(query);
    return Response.json(answers[query] ?? []);
  } });
  return { asked, locate };
}

test('the page itself, then the address, the name, a search, and the town', async () => {
  const answers = {
    'Rua da Rosa 10, Lisboa': [found('Rua da Rosa', '38.71')], 'Cinema Nimas, Lisboa': [found('Cinema Nimas', '38.73')],
    Lisboa: [found('Lisboa', '38.70', { addresstype: 'city' })],
  };
  const { locate, asked } = locator(answers, async ({ query }) => ({ text: query.includes('Known') ? 'Rua da Rosa 10, Lisboa' : 'unknown', pages: [] }));
  const at = async (event) => { const point = await locate({ area: 'Lisboa', ...event }); return [point.lat, point.near]; };
  assert.deepEqual(await at({ geo: { lat: 38.9, lng: -9.2 }, place: 'Cinema Nimas' }), [38.9, false]);
  assert.equal(asked.length, 0);
  assert.deepEqual(await at({ address: 'Rua da Rosa 10, 1200-001 Lisboa', place: 'X' }), [38.71, false]);
  assert.deepEqual(await at({ place: 'Cinema Nimas' }), [38.73, false]);
  assert.deepEqual(await at({ place: 'Known only on the web' }), [38.71, false]);
  assert.deepEqual(await at({ place: 'Somewhere odd' }), [38.70, true]);
  assert.equal(await locate({ place: 'Somewhere odd', area: null }), null);
});
