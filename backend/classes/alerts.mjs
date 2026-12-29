// Alerts go through ../agent, which saves them and wakes the phone.

/** Throws when T did not take the alert. */
export function alerts({ url, key, source, fetch = globalThis.fetch, wait = (ms) => new Promise((done) => setTimeout(done, ms)) }) {
  return async ({ title, text, priority, link }) => {
    for (let tries = 1; ; tries++) {
      try {
        const response = await fetch(`${url}/send_alert`, {
          method: 'POST',
          signal: AbortSignal.timeout(30_000),
          headers: { authorization: `Bearer ${key}`, 'content-type': 'application/json' },
          body: JSON.stringify({ title: title.slice(0, 100), text: text.slice(0, 1000), priority, link, source }),
        });
        if (response.ok) return;
        throw new Error(`The alert was not sent: ${response.status}`);
      } catch (e) {
        if (tries === 3) throw e;
        await wait(tries * 3_000);
      }
    }
  };
}
