import { randomBytes } from 'node:crypto';
import { z } from 'zod';
import { alertInput, problem } from './alerts.mjs';

export const CODE_DEVICES = 'modules/codes/devices';

/** A code that came longer ago than this may belong to an earlier login: then a newer one gets the rest of the time to arrive. */
const FRESH_SECONDS = 60;

const oneLine = (max) => z.string().trim().min(1).max(max).regex(/^[^\p{Cc}]*$/u, 'one line of text');

export const codeInput = z.object({
  service: oneLine(40).describe('Who sends the code, by the name that is likely in the message, such as "Trade Republic".'),
  source: oneLine(30).describe('Who you are, such as the name of the agent or job. The owner sees it.'),
});

/** What T sends back. It never sends the message itself. */
export const codeAnswer = z.object({
  id: z.string().max(64),
  /** Not there while T asks the owner, because the message is about a payment. */
  code: z.string().regex(/^[A-Z0-9]{4,10}$/).optional(),
  from: z.string().max(60),
  named: z.boolean(),
  age: z.int().min(0),
  /** The owner approved this one, so it is not from an earlier time. */
  approved: z.boolean().optional(),
});

/**
 * Asks T for a code and waits for it. Codes are only ever in the memory of this service, so the phone has to reach the
 * same instance that waits: there is only one (deploy.sh).
 */
export function codeBroker({ database, push, sendAlert, log, patience = 25_000 }) {
  /** The id of a question -> what to do with an answer. Only T gets the id, so it is also the proof that an answer is T's. */
  const waiting = new Map();

  async function ask({ service, source }) {
    const devices = await database.list(CODE_DEVICES, { limit: 20 });
    if (!devices.length) return { found: false, note: 'No device gives codes to agents. The owner can switch it on in T: Settings > Codes for agents.' };

    // First, so that the owner knows of every question, whatever comes of it.
    await sendAlert(alertInput.parse({ title: `${source} asks for the code from ${service}`, text: 'Not you? Change the password of that account.', source }));

    const id = randomBytes(24).toString('base64url');
    let best;
    let timer;
    const answered = new Promise((done) => {
      timer = setTimeout(done, patience);
      waiting.set(id, (answer) => {
        // The first one that T sends is the best it had. Later ones have only just come.
        best = answer;
        // Without a code the owner still has to approve it, and that can come in time.
        if (answer.code && (answer.approved || answer.age <= FRESH_SECONDS)) done();
      });
    });
    try {
      const results = await Promise.allSettled(devices.map(async (device) => {
        if (await push({ token: device.fields.token, data: { module: 'codes', id, service, source }, urgent: true, seconds: Math.ceil(patience / 1000) })) return true;
        await database.deleteUnchanged(CODE_DEVICES, device); // T was removed there
        return false;
      }));
      results.filter((result) => result.status === 'rejected').forEach(({ reason }) => log(problem('push', reason)));
      if (!results.some((result) => result.value === true)) return { found: false, note: 'The phone could not be reached. Try again later, or ask the owner.' };
      await answered;
    } finally {
      clearTimeout(timer);
      waiting.delete(id);
    }

    if (!best) return { found: false, note: 'No code came. Call again if it can still arrive, or ask the owner.' };
    const { code, from, named, age } = best;
    if (!code) return { found: false, from, note: 'The message is about a payment or a transfer, so T asks the owner on the phone to approve it. Not approved yet. Tell the owner, and call again, with the same source, while the code still works.' };
    return { found: true, code, from, named, secondsAgo: age };
  }

  /** False when nobody waits for it any more: then T keeps the code for the next question. */
  function answer({ id, ...rest }) {
    const take = waiting.get(id);
    take?.(rest);
    return Boolean(take);
  }

  return { ask, answer };
}
