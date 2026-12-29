import { z } from 'zod';
import { problem } from './alerts.mjs';

/** The devices that a PC was set up on: T > Passwords > settings > Logins for agents. */
export const LOGIN_DEVICES = 'modules/logins/devices';

const SECONDS = 240;
const line = (longest) => z.string().min(1).max(longest).regex(/^[^\p{Cc}]*$/u, 'one line of text');

/** From .claude/skills/logins/logins.mjs. Nothing here may change a text: it is signed. T checks the signature, so this service cannot ask for a login by itself, and cannot change what is asked. */
const asked = z.object({
  source: line(40),
  at: z.int().min(0),
  /** What a QR code of backend/share says: who can open the answer. */
  code: z.string().regex(/^T1\.[\w-]{43}\.[\w-]{87}$/),
  signature: z.string().regex(/^[\w-]{80,110}$/),
});
export const loginQuestion = z.union([
  asked.extend({ site: z.url({ protocol: /^https?$/ }).max(300) }),
  /** A key for an API, for example: its name, and what it is for. It ends up in a file on the PC. */
  asked.extend({ secret: line(80), use: line(160) }),
]);

/** Only passes the question on. The answer goes, encrypted, through backend/share: nothing from the vault comes here. */
export function loginAsker({ database, push, log }) {
  return async ({ at, ...question }) => {
    const devices = await database.list(LOGIN_DEVICES, { limit: 20 });
    const data = { module: 'passwords', id: question.code.split('.')[1], at: String(at), ...question };
    const results = await Promise.allSettled(devices.map(async (device) => {
      if (await push({ token: device.fields.token, data, urgent: true, seconds: SECONDS })) return true;
      await database.deleteUnchanged(LOGIN_DEVICES, device); // T was removed there
      return false;
    }));
    results.filter((result) => result.status === 'rejected').forEach(({ reason }) => log(problem('push', reason)));
    return { devices: results.filter((result) => result.value === true).length };
  };
}
