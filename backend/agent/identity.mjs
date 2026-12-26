// The same as in ../ai/vertex.mjs: each service is published from its own folder.

/** The function's own identity, from Google's metadata server. Kept until shortly before it expires. */
export function serviceAccountToken() {
  let token;
  let expires = 0;
  return async () => {
    if (Date.now() < expires) return token;
    const response = await fetch('http://metadata.google.internal/computeMetadata/v1/instance/service-accounts/default/token', {
      headers: { 'metadata-flavor': 'Google' },
    });
    if (!response.ok) throw new Error(`metadata server answered ${response.status}`);
    const body = await response.json();
    token = body.access_token;
    expires = Date.now() + (body.expires_in - 120) * 1000;
    return token;
  };
}
