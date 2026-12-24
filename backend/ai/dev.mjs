// For debug builds of T and the tests on emulators: `npm run dev`. Listens on this PC only, accepts the
// unsigned tokens of the Firebase Auth emulator, and answers without an AI. With T_PROJECT and T_ACCESS_TOKEN
// (gcloud auth print-access-token) it asks the real one.
import { decodeJwt } from 'jose';
import { aiServer } from './server.mjs';
import { vertex } from './vertex.mjs';

const { T_PROJECT: project, T_ACCESS_TOKEN: token } = process.env;

const madeUp = {
  tip: { tip: 'You ate the most on days without a walk. Plan a 30-minute walk on two of them this week.' },
  foods: {
    name: 'Grilled chicken with rice',
    foods: [
      { name: 'Grilled chicken', grams: 150, kcal: 250, low: 210, high: 300 },
      { name: 'White rice', grams: 180, kcal: 234, low: 190, high: 290 },
      { name: 'Olive oil', grams: 10, kcal: 88, low: 40, high: 130 },
    ],
  },
};

aiServer({
  isOwner: async (jwt) => decodeJwt(jwt).email === 'owner@example.com',
  providers: {
    vertex: project && token
      ? vertex({ project, accessToken: async () => token })
      : async ({ schema }) => ({ answer: Object.entries(madeUp).find(([field]) => field in schema.properties)[1] }),
  },
}).listen(8787, '127.0.0.1', () => console.log(`http://localhost:8787, ${project && token ? 'with the real AI' : 'with made-up answers'}`));
