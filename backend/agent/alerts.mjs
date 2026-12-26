import { randomBytes } from 'node:crypto';
import { z } from 'zod';

export const ALERTS = 'modules/alerts/alerts';
export const DEVICES = 'modules/alerts/devices';

const oneLine = (max) => z.string().trim().min(1).max(max);

/** The limits keep a push message below the 4,096 bytes that Google allows, whatever the letters are. */
export const alertInput = z.object({
  title: oneLine(100).describe('What it is about, in a few words. Shown in bold.'),
  text: z.string().trim().max(1000).default('').describe('The details, in plain text. The first lines show in the notification.'),
  priority: z.enum(['low', 'normal', 'high', 'alarm']).default('normal').describe(
    'low: silent, only in the list of notifications; for what can wait. '
    + 'normal: makes a sound. '
    + 'high: makes a sound and pops up over what is on screen; for what needs attention today. '
    + 'alarm: rings like an alarm clock for up to 5 minutes, also at night and on silent; '
    + 'only for what cannot wait until the owner next looks at the phone.',
  ),
  link: z.url({ protocol: /^https?$/ }).transform((url) => new URL(url).href).pipe(z.string().max(300)).optional()
    .describe('A web page to open from the alert.'),
  source: oneLine(40).optional().describe('Who sends it, such as the name of the agent or job.'),
});

/** Saves the alert, so that it is never lost, and then wakes the devices that show alerts. */
export function alertSender({ database, push, log, now = Date.now }) {
  return async ({ title, text, priority, link, source }) => {
    const at = now();
    const id = `${at}-${randomBytes(4).toString('hex')}`;
    const date = new Date(at).toISOString().slice(0, 10);
    await database.create(ALERTS, id, { title, text, priority, link, source, at, date });

    let reached = 0;
    try {
      const devices = await database.list(DEVICES, { limit: 20 });
      const data = Object.fromEntries(Object.entries({ id, title, text, priority, link, source, at: String(at) }).filter(([, value]) => value));
      const results = await Promise.allSettled(devices.map(async (device) => {
        if (await push({ token: device.fields.token, data, urgent: priority !== 'low' })) return true;
        await database.deleteUnchanged(DEVICES, device); // T was removed there
        return false;
      }));
      results.filter((result) => result.status === 'rejected').forEach(({ reason }) => log(problem('push', reason)));
      reached = results.filter((result) => result.value === true).length;
    } catch (e) {
      log(problem('push', e)); // the alert itself is saved
    }
    return {
      id,
      devices: reached,
      note: reached ? 'Saved and pushed.' : 'Saved, but not pushed to any device. T shows it the next time it looks, within about an hour, on a device that sends reminders.',
    };
  };
}

export const problem = (where, e) => JSON.stringify({ severity: 'ERROR', message: `${where}: ${e.name}: ${e.message}` });
