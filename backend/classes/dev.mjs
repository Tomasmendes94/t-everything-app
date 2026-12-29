// One run on this PC: `npm run dev`. Reads the real site and writes to the Firestore emulator. Alerts go to `npm run dev` in ../agent, if that is on.
import { alerts } from './alerts.mjs';
import { firestore } from './firestore.mjs';
import { runJob } from './job.mjs';
import { refresh } from './refresh.mjs';
import { urbanSports } from './site.mjs';

const database = firestore({ project: 'demo-t', accessToken: async () => 'owner', host: 'http://localhost:8080' });
const send = alerts({ url: 'http://localhost:8788', key: 'alert', source: 'Classes' });
const alert = async (message) => {
  console.log('ALERT', message);
  await send(message);
};
console.log(await runJob({
  path: 'modules/diet/jobs/classes', title: 'The timetable of your classes', longest: 15 * 60_000, database, alert,
  work: () => refresh({ site: urbanSports(), database, alert }),
}));
