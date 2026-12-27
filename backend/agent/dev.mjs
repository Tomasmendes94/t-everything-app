// For debug builds of T on emulators: `npm run dev`. Listens on this PC only, with the keys "alert", "read" and "code", and uses
// the Firestore emulator. Google cannot reach a debug build, so the push message goes to it through adb, the way
// Google Play services hands over a real one.
import { execFile } from 'node:child_process';
import { join } from 'node:path';
import { promisify } from 'node:util';
import { firestore } from './firestore.mjs';
import { agentServer } from './server.mjs';

const adb = join(process.env.ANDROID_HOME ?? join(process.env.LOCALAPPDATA ?? '', 'Android/Sdk'), 'platform-tools/adb');
const quoted = (text) => `'${text.replaceAll("'", "'\\''")}'`;

/** A debug build gives the name of its emulator as its token, such as emulator-5554. */
async function push({ token, data }) {
  const extras = Object.entries({ ...data, 'google.message_id': data.id, from: '1' }).map(([name, value]) => `--es ${name} ${quoted(value)}`);
  await promisify(execFile)(adb, ['-s', token, 'shell',
    `am broadcast -a com.google.android.c2dm.intent.RECEIVE -n io.github.tomasmendes94.everything.debug/com.google.firebase.iid.FirebaseInstanceIdReceiver ${extras.join(' ')}`]);
  return true;
}

agentServer({
  database: firestore({ project: 'demo-t', accessToken: async () => 'owner', host: 'http://localhost:8080' }),
  push,
  alertKey: 'alert',
  readKey: 'read',
  codeKey: 'code',
}).listen(8788, '127.0.0.1', () => console.log('http://localhost:8788/mcp'));
