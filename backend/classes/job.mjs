// What every job of T has: one run at a time, a note in the database of how it went, and one alert when it keeps failing.
// Nothing in here is about classes, so another job can copy it as it is.
import { set } from './firestore.mjs';

const FAILURES = 2;

/**
 * Runs [work] and gives 'done', 'failed' or 'busy'. [path] is the job's own document:
 *   startedAt, running     when the last run began, and whether it still goes on
 *   succeededAt            when the last good one ended
 *   failures, lastError    how many runs in a row did not end well. A run counts from its start, so one that is killed counts too.
 *   told                   the owner knows that it does not work
 * [longest] is the time limit of a run in ms: after that a run that never ended is no longer in the way.
 */
export async function runJob({ path, title, longest, work, database, alert, now = Date.now, log = console.log }) {
  const before = await database.get(path);
  const last = before?.fields ?? {};
  const startedAt = now();
  if (last.running && startedAt - last.startedAt < longest) {
    log('Another run is still going on');
    return 'busy';
  }
  const failures = last.failures ?? 0;
  const status = { ...last, startedAt, running: true, failures: failures + 1 };
  try {
    await database.commit(set(path, status, { since: before }));
  } catch (e) {
    if (!e.conflict) throw e;
    log('Another run has just started');
    return 'busy';
  }

  /** Once, until it works again. An alert that did not go out is tried again in the next run. */
  async function tell(count, reason) {
    if (count < FAILURES || status.told) return;
    try {
      const good = last.succeededAt ? `The last good run was on ${when(last.succeededAt)}.` : 'It has not worked yet.';
      await alert({ title: `${title} is not being updated`, text: `The job failed ${count} times in a row. ${good} ${reason ?? ''}`.trim(), priority: 'normal' });
      status.told = true;
    } catch (e) {
      log(problem('alert', e));
    }
  }

  // The runs before were killed before they could tell.
  await tell(failures, last.lastError);
  let error;
  try {
    await work();
  } catch (e) {
    error = e;
    log(problem('run', e));
    status.lastError = e.message;
    await tell(status.failures, e.message);
  }
  Object.assign(status, { running: false }, error ? {} : { failures: 0, told: false, lastError: null, succeededAt: now() });
  await database.commit(set(path, status));
  return error ? 'failed' : 'done';
}

export const problem = (where, e) => JSON.stringify({ severity: 'ERROR', message: `${where}: ${e.name}: ${e.message}` });

const when = (at) => new Date(at).toLocaleString('en-GB', { timeZone: 'Europe/Lisbon', day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' });
