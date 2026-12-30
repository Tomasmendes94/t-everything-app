// The same as main.mjs, on the owner's own computer: node backend/classes/local.mjs. A scheduled task of T3 Code starts it. See ../local.mjs.
import { agentUrl, alertKey, ownerToken, project } from '../local.mjs';
import { alerts } from './alerts.mjs';
import { firestore } from './firestore.mjs';
import { runJob } from './job.mjs';
import { refresh } from './refresh.mjs';
import { urbanSports } from './site.mjs';

const database = firestore({ project, accessToken: ownerToken() });
const alert = alerts({ url: agentUrl, key: await alertKey(), source: 'Classes' });
const result = await runJob({
  path: 'modules/diet/jobs/classes', title: 'The timetable of your classes', longest: 15 * 60_000, database, alert,
  work: () => refresh({ site: urbanSports(), database, alert }),
});
console.log(`Result: ${result}`);
if (result === 'failed') process.exitCode = 1;
