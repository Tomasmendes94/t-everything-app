import { createHash, timingSafeEqual } from 'node:crypto';

const hash = (text) => createHash('sha256').update(text).digest();

/**
 * Lets in T, by a key that is good for this service only. T reads it from the owner's part of the database, where deploy.sh puts it. Without it, anyone who
 * finds the address could leave something for a page that waits. Not the Google sign-in: whoever took this service over could open T's data with that.
 */
export function keyCheck(key) {
  if (!/^[0-9a-f]{64}$/.test(key ?? '')) throw new Error('T_SHARE_KEY has to be 64 hexadecimal digits');
  const good = hash(key);
  return (given) => timingSafeEqual(hash(given), good);
}
