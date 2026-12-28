// For debug builds of T on emulators: `npm run dev`. Listens on this PC only, and accepts the unsigned tokens of the Firebase Auth emulator.
import { decodeJwt } from 'jose';
import { pageFiles } from './files.mjs';
import { shareServer } from './server.mjs';

shareServer({
  isOwner: async (jwt) => decodeJwt(jwt).email === 'owner@example.com',
  files: pageFiles(),
}).listen(8789, '127.0.0.1', () => console.log('http://localhost:8789'));
