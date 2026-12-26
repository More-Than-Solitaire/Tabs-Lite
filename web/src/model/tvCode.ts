/**
 * The code a TV shows to be signed in, approved on tabslite.com/tv. The app's `TvSignIn` reads and
 * shows it the same way.
 */

const CODE_LENGTH = 8;

/** The code in what was typed or scanned: its letters, without the dash or spaces. */
export function normalizeTvCode(typed: string): string {
  return typed
    .toUpperCase()
    .replace(/[^A-Z]/g, '')
    .slice(0, CODE_LENGTH);
}

export function isCompleteTvCode(typed: string): boolean {
  return normalizeTvCode(typed).length === CODE_LENGTH;
}

/** In two halves, as the TV shows it. */
export function formatTvCode(code: string): string {
  return code.length === CODE_LENGTH ? `${code.slice(0, 4)}-${code.slice(4)}` : code;
}

/** What shows a code to approve: a TV, or the site installed on an iPhone's or iPad's Home Screen */
export type CodeDevice = 'tv' | 'app';

/** What to say when `approveTvSignIn` refuses a code, by its error code. */
export function codeApprovalError(errorCode: string | undefined, device: CodeDevice): string {
  const isTv = device === 'tv';
  switch (errorCode) {
    case 'functions/not-found':
    case 'functions/invalid-argument':
      return `No ${isTv ? 'TV' : 'app'} is waiting with this code. Check it against the ${isTv ? 'TV' : 'app'}; codes expire after 10 minutes.`;
    case 'functions/failed-precondition':
      return `This code was already approved. ${isTv ? 'Your TV' : 'The app'} should sign in within a few seconds.`;
    default:
      return `Couldn't sign in ${isTv ? 'on the TV' : 'to the app'}. Check your connection and try again.`;
  }
}
