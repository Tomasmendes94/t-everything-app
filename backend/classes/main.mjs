// The real thing, a Cloud Run job. Settings: T_PROJECT, T_AGENT_URL and T_ALERT_KEY. deploy.sh gives it the limit of LONGEST too.
import { alerts } from './alerts.mjs';
import { firestore } from './firestore.mjs';
import { serviceAccountToken } from './identity.mjs';
import { runJob } from './job.mjs';
import { refresh } from './refresh.mjs';
import { urbanSports } from './site.mjs';

const { T_PROJECT: project, T_AGENT_URL: url, T_ALERT_KEY: key } = process.env;
if (!project || !url || !key) throw new Error('T_PROJECT, T_AGENT_URL and T_ALERT_KEY have to be set');

const database = firestore({ project, accessToken: serviceAccountToken() });
const alert = alerts({ url, key, source: 'Classes' });
const result = await runJob({
  path: 'modules/diet/jobs/classes', title: 'The timetable of your classes', longest: 15 * 60_000, database, alert,
  work: () => refresh({ site: urbanSports(), database, alert }),
});
if (result === 'failed') process.exitCode = 1;
