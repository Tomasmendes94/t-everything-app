// The real thing, a Cloud Run job. Settings: T_PROJECT, T_AGENT_URL and T_ALERT_KEY. deploy.sh gives it the limit of LONGEST too.
// With T_AGAIN=1 it also runs when this week was done already.
import { alerts } from './alerts.mjs';
import { firestore } from './firestore.mjs';
import { serviceAccountToken } from './identity.mjs';
import { runJob } from './job.mjs';
import { meter as newMeter, vertex } from './vertex.mjs';
import { web } from './web.mjs';
import { findWeek, isDone } from './week.mjs';

const LONGEST = 20 * 60_000;
const { T_PROJECT: project, T_AGENT_URL: url, T_ALERT_KEY: key, T_AGAIN: again } = process.env;
if (!project || !url || !key) throw new Error('T_PROJECT, T_AGENT_URL and T_ALERT_KEY have to be set');

const accessToken = serviceAccountToken();
const database = firestore({ project, accessToken });
if (again !== '1' && await isDone(database)) {
  console.log('This week is done');
} else {
  const alert = alerts({ url, key, source: 'Lisbon' });
  const meter = newMeter({ budget: 0.42 }); // calls under way can add a few cents
  const result = await runJob({
    path: 'modules/lisbon/jobs/events', title: 'Things to do in Lisbon', longest: LONGEST, database, alert,
    work: () => findWeek({ database, web: web(), vertex: vertex({ project, accessToken, meter }), meter, alert }),
  });
  if (result === 'failed') process.exitCode = 1;
}
process.exit(); // a site that still holds a connection must not keep it running
