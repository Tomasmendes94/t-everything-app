// Firebase Cloud Messaging: wakes T on a device, also when it is closed.

/** Gives a function that answers false when the device no longer has T, and throws when Google does not take the message. */
export function pushMessages({ project, accessToken, fetch = globalThis.fetch }) {
  return async ({ token, data, urgent }) => {
    const response = await fetch(`https://fcm.googleapis.com/v1/projects/${project}/messages:send`, {
      method: 'POST',
      signal: AbortSignal.timeout(10_000),
      headers: { authorization: `Bearer ${await accessToken()}`, 'content-type': 'application/json' },
      // Only data: T makes the notification itself, because Android's own cannot ring like an alarm.
      // After a day T has long found the alert by itself.
      body: JSON.stringify({ message: { token, data, android: { priority: urgent ? 'HIGH' : 'NORMAL', ttl: '86400s' } } }),
    });
    if (response.ok) return true;
    const error = (await response.json().catch(() => ({}))).error;
    if (error?.details?.some((detail) => detail.errorCode === 'UNREGISTERED')) return false;
    throw new Error(`FCM answered ${response.status}`);
  };
}
