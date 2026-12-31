// The same as main.mjs, on the owner's own computer and with Claude's subscription: node backend/lisbon/local.mjs
// A scheduled task of T3 Code starts it. See ../local.mjs. It takes 10 to 40 minutes.
//   --again    also when this week was done already
//   --dry      changes nothing in T and sends no alert: shows what it would do
//   --extra=<file>   an extra hunt for some days or a special event: a JSON file with what findWeek in week.mjs says
//   --places   only puts the tips on the map that have no place on it yet
import { readFileSync } from 'node:fs';
import { agentUrl, alertKey, ownerToken, project } from '../local.mjs';
import { alerts } from './alerts.mjs';
import { claude, claudeMeter } from './claude.mjs';
import { today } from './dates.mjs';
import { firestore, set } from './firestore.mjs';
import { runJob } from './job.mjs';
import { places } from './places.mjs';
import { web } from './web.mjs';
import { findWeek, isDone } from './week.mjs';

const options = new Set(process.argv.slice(2));
const models = { agent: 'claude-sonnet-5-6', check: 'claude-sonnet-5-6', search: 'claude-haiku-5-5' };
const isDry = options.has('--dry');
const file = [...options].find((option) => option.startsWith('--extra='))?.slice('--extra='.length);
const extra = file ? JSON.parse(readFileSync(file, 'utf8')) : null;
const real = firestore({ project, accessToken: ownerToken() });
const database = isDry ? { ...real, commit: async (...writes) => writes.forEach((write) => console.log('WOULD WRITE', JSON.stringify(write('')).slice(0, 700))) } : real;
const meter = claudeMeter();
const ai = claude({ meter });
const locate = places({ search: ai.search, model: models.search, log: console.log });

if (options.has('--places')) {
  for (const tip of (await database.since('modules/lisbon/events', today())).filter((one) => one.lat === undefined)) {
    const point = await locate(tip);
    console.log(tip.title, '|', tip.place, '|', JSON.stringify(point));
    if (point) await database.commit(set(`modules/lisbon/events/${tip.id}`, point, { only: Object.keys(point) }));
  }
} else if (!isDry && !options.has('--again') && !extra && await isDone(database)) {
  console.log('Result: this week is done');
} else {
  const alert = isDry ? async (message) => console.log('WOULD ALERT', message) : alerts({ url: agentUrl, key: await alertKey(), source: 'Lisbon' });
  // Claude gives the addresses of the pages themselves, so there is no redirect to follow.
  const pages = { ...web(), resolve: async (address) => address };
  const work = () => findWeek({ database, web: pages, vertex: ai, meter, alert, locate, models, limits: { minutes: 40, patience: 300 }, extra });
  const result = isDry ? (await work(), 'dry run') : await runJob({ path: 'modules/lisbon/jobs/events', title: 'Things to do in Lisbon', longest: 60 * 60_000, database, alert, work });
  console.log(`Result: ${result}`);
  if (result === 'failed') process.exitCode = 1;
}
process.exit(); // a site that still holds a connection must not keep it running
