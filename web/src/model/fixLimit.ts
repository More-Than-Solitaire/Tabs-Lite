/**
 * What moderators approve in a fix to a tab: less the more people rely on it. The backend decides (`strictness` in its
 * `moderation.ts`), and the app has the same rules in `FixLimit.kt`: change all three together.
 */
import { isAuthor } from './sharing';
import type { Tab } from './tab';

/**
 * - `anyMistake`: typos, misplaced or clearly wrong chords, and the tuning, capo or difficulty (strictness 1 and 2)
 * - `textOnly`: typos, spacing, and moving notes to the description (3)
 * - `obviousTypos`: obvious lyric typos, a tuning or capo that doesn't match the tab, and moving notes (4)
 * - `detailsOnly`: as `obviousTypos`, without the lyrics (5)
 * - `noLimit`: anything, since a moderator's fix isn't reviewed
 */
export type FixLimit = 'anyMistake' | 'textOnly' | 'obviousTypos' | 'detailsOnly' | 'noLimit';

/** What a fix to a tab with this many votes, averaging `rating` stars, may change; `byAuthor` if it's by who wrote the tab */
export function fixLimit(votes: number, rating: number, byAuthor: boolean): FixLimit {
  let strictness = votes <= 0 ? 1 : votes < 10 ? 2 : votes < 100 ? 3 : rating >= 4.7 ? 5 : 4;
  if (votes > 0 && rating < 3.5) strictness--;
  if (rating >= 4.9) strictness++;
  if (byAuthor) strictness--;
  if (strictness <= 2) return 'anyMistake';
  if (strictness === 3) return 'textOnly';
  return strictness === 4 ? 'obviousTypos' : 'detailsOnly';
}

/** What a fix to `tab` by the account `uid` (null when signed out) may change */
export function fixLimitOf(tab: Pick<Tab, 'votes' | 'rating' | 'contributorUid'>, uid: string | null | undefined, isModerator: boolean): FixLimit {
  return isModerator ? 'noLimit' : fixLimit(tab.votes, tab.rating, isAuthor(tab, uid));
}

/** What a fix may change, for the Edit tab dialog (the app's `description_fix_*`) */
export const FIX_LIMIT_TEXT: Record<FixLimit, string> = {
  anyMistake: 'Only what anyone would call a mistake: typos, misplaced or clearly wrong chords, tuning or capo. The author’s layout and style stay.',
  textOnly:
    'Only what anyone would call a mistake: typos, spacing, or notes that belong in the description. The author’s chords, layout and style stay.',
  obviousTypos:
    'Only what anyone would call a mistake: obvious lyric typos, a mismatched tuning or capo, or notes that belong in the description. The author’s chords, layout and style stay.',
  detailsOnly:
    'Only what anyone would call a mistake: a mismatched tuning or capo, or notes that belong in the description. The author’s chords, layout and style stay.',
  noLimit: 'Only what anyone would call a mistake. The author’s layout and style stay. Your fix is published right away.',
};

/** What a fix may change, above its editor (the app's `message_fix_reminder_*`) */
export const FIX_REMINDER_TEXT: Record<FixLimit, string> = {
  anyMistake: 'Only fix typos, misplaced or clearly wrong chords, tuning or capo. The author’s layout and style stay.',
  textOnly: 'Only fix typos, spacing, or notes that belong in the description. The author’s chords, layout and style stay.',
  obviousTypos:
    'Only fix obvious lyric typos, a mismatched tuning or capo, or notes that belong in the description. The author’s chords, layout and style stay.',
  detailsOnly: 'Only fix a mismatched tuning or capo, or notes that belong in the description. The author’s chords, layout and style stay.',
  noLimit: 'Only fix what anyone would call a mistake. The author’s layout and style stay.',
};
