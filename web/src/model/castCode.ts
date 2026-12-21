/**
 * The code the TV page (`/tv/cast`) shows for a phone to connect with, and how long it lasts. The app's
 * `WebRtcCastTransport` reads the same `castPairings/{code}` document, so keep the two in step.
 */

/** The letters and digits a code is made of: none that look alike (0/O, 1/I/L) */
export const CAST_CODE_ALPHABET = '23456789ABCDEFGHJKMNPQRSTUVWXYZ';
/** How many characters a code has */
export const CAST_CODE_LENGTH = 6;
/** How long a pairing document lasts, in ms; the rules refuse a longer `expiresAt` */
export const PAIRING_LIFETIME_MS = 10 * 60_000;
/** How long before a code expires the page shows a new one, in ms, so a phone never types one about to lapse */
export const RENEW_BEFORE_MS = 60_000;

/** A new random code, from `random` (bytes; `crypto.getRandomValues` in the browser) */
export function newCastCode(random: (bytes: Uint8Array<ArrayBuffer>) => Uint8Array = (b) => crypto.getRandomValues(b)): string {
  let code = '';
  // rejecting bytes past the last whole multiple of the alphabet keeps every character equally likely
  const limit = 256 - (256 % CAST_CODE_ALPHABET.length);
  while (code.length < CAST_CODE_LENGTH) {
    for (const byte of random(new Uint8Array(CAST_CODE_LENGTH * 2))) {
      if (byte < limit && code.length < CAST_CODE_LENGTH) code += CAST_CODE_ALPHABET[byte % CAST_CODE_ALPHABET.length];
    }
  }
  return code;
}

/** `code` as the TV shows it, in two halves so it's easier to read across a room */
export function formatCastCode(code: string): string {
  return `${code.slice(0, 3)} ${code.slice(3)}`;
}

/** How long from `now` until the page should show a new code for one that expires at `expiresAt` (ms), never negative */
export function msUntilRenew(expiresAt: number, now: number): number {
  return Math.max(0, expiresAt - RENEW_BEFORE_MS - now);
}
