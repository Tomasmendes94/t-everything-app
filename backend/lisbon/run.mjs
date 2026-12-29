// One run on this PC: node run.mjs --from 2027-01-05 --to 2027-01-11 --settings <folder> [--model ...] [--name ...] [--reuse <name of a run>] [--live]
// The folder is outside the repo's history (private/): config.json, taste.md, seen.json, and the results in runs/.
// T_PROJECT and T_ACCESS_TOKEN (gcloud auth print-access-token) are needed. Nothing is written to the cloud.
import { mkdirSync, readFileSync, writeFileSync, existsSync, appendFileSync } from 'node:fs';
import { join } from 'node:path';
import { parseArgs } from 'node:util';
import { hunt, pick } from './agent.mjs';
import { checker } from './check.mjs';
import { today as dayNow } from './dates.mjs';
import { collect } from './sources.mjs';
import { meter as newMeter, vertex as newVertex } from './vertex.mjs';
import { web as newWeb } from './web.mjs';

const { values: options } = parseArgs({ options: {
  from: { type: 'string' }, to: { type: 'string' }, settings: { type: 'string' },
  model: { type: 'string', default: 'gemini-helium' }, thinking: { type: 'string', default: 'LOW' }, 'check-model': { type: 'string', default: 'gemini-helium' },
  live: { type: 'boolean', default: false }, budget: { type: 'string', default: '0.42' }, name: { type: 'string' }, minutes: { type: 'string', default: '10' }, reuse: { type: 'string' },
} });
const { T_PROJECT: project, T_ACCESS_TOKEN: token } = process.env;
if (!project || !token || !options.from || !options.to || !options.settings) throw new Error('see the first lines of this file');

const file = (name) => join(options.settings, name);
const config = JSON.parse(readFileSync(file('config.json')));
const taste = readFileSync(file('taste.md'), 'utf8').trim();
const seen = existsSync(file('seen.json')) ? JSON.parse(readFileSync(file('seen.json'))) : [];
const name = options.name ?? `${options.from}-${options.model}`;
mkdirSync(file('runs'), { recursive: true });
const { from, to } = options;
const today = dayNow();

const started = Date.now();
const log = (line) => appendFileSync(file(`runs/${name}.log`), `${((Date.now() - started) / 1000).toFixed(0).padStart(4)} ${line}\n`);
const web = newWeb();
const meter = newMeter({ budget: Number(options.budget) });
const vertex = newVertex({ project, accessToken: async () => token, meter });
// While trying things out, the candidates of an earlier run spare the sites.
const known = existsSync(file('known.json')) ? JSON.parse(readFileSync(file('known.json'))) : null;
const { events: candidates, report, urls } = options.reuse ? JSON.parse(readFileSync(file(`runs/${options.reuse}-candidates.json`))) : await collect({ web, today, from, to, known, ...config });
writeFileSync(file(`runs/${name}-candidates.json`), JSON.stringify({ events: candidates, report, urls }, null, 1));
const collected = (Date.now() - started) / 1000;
const about = { today, from, to, area: config.area, taste, startPages: config.startPages };
const check = checker({ web, ask: vertex.ask, model: options['check-model'], thinking: 'MINIMAL', ...about });
const { contents, ...result } = await hunt({
  model: options.model, thinking: options.thinking, searchModel: 'gemini-3.5-flash-lite', vertex, web, check, candidates, seen, log, beats: config.beats, ...about,
  limits: { searches: 30, pages: 25, proposals: 40, most: config.most ?? 20, minutes: Number(options.minutes), score: 7 },
});
const { picked, left } = pick(result.accepted, config.most ?? 20);
const run = {
  name, ...about, taste: undefined, models: { agent: options.model, check: options['check-model'] }, sources: report, candidates: candidates.length,
  seconds: { collect: collected, all: (Date.now() - started) / 1000 }, cost: { ...meter.total, searchDollarsIfPaid: meter.searchDollars }, ...result, accepted: picked, spare: left,
};
writeFileSync(file(`runs/${name}.json`), JSON.stringify(run, null, 1));
writeFileSync(file(`runs/${name}-talk.json`), JSON.stringify(contents, null, 1));
// A real run remembers what it saw and what it showed; a trial does not.
if (options.live) {
  writeFileSync(file('known.json'), JSON.stringify(urls));
  writeFileSync(file('seen.json'), JSON.stringify([...seen, ...picked.map((event) => event.title)]));
}
appendFileSync(file('spend.jsonl'), `${JSON.stringify({ at: new Date().toISOString(), name, dollars: meter.total.dollars, searches: meter.total.searches })}\n`);
console.log(name, `${run.accepted.length} accepted, ${run.refused.length} refused, ended: ${run.ended}, ${run.seconds.all.toFixed(0)} s, $${meter.total.dollars.toFixed(2)}`, meter.total.byUse, run.used, `${meter.total.searches} Google queries`);
