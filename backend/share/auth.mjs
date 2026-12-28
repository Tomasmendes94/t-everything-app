import { createRemoteJWKSet, jwtVerify } from 'jose';

const KEYS = 'https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com';

/**
 * Lets in one Google account: the same check as firebase/firestore.rules. Without it, anyone who finds the
 * address could leave something for a page that waits. A copy of backend/ai/auth.mjs: each service is published by itself.
 */
export function ownerCheck({ project, owner, keys = createRemoteJWKSet(new URL(KEYS)) }) {
  if (!project || !owner) throw new Error('T_PROJECT and T_OWNER_EMAIL have to be set');
  return async (token) => {
    try {
      const { payload } = await jwtVerify(token, keys, {
        algorithms: ['RS256'],
        audience: project,
        issuer: `https://securetoken.google.com/${project}`,
        requiredClaims: ['exp', 'sub'],
      });
      return payload.email === owner && payload.email_verified === true && payload.firebase?.sign_in_provider === 'google.com';
    } catch (e) {
      if (e.code?.startsWith('ERR_J')) return false; // a bad token; anything else, such as no network, is our problem
      throw e;
    }
  };
}
