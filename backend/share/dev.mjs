// For debug builds of T on emulators: `npm run dev`. Listens on this PC only. The key is the one that scripts/sync-test.sh puts in the Firestore emulator.
import { keyCheck } from './auth.mjs';
import { pageFiles } from './files.mjs';
import { shareServer } from './server.mjs';

shareServer({ mayGive: keyCheck('0'.repeat(64)), files: pageFiles() }).listen(8789, '127.0.0.1', () => console.log('http://localhost:8789'));
