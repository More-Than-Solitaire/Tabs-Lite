import { callFunction } from '../account/account';
import { errorCode } from '../model/errors';
import { countMetric, failureOutcome, reportError } from '../sentry';

/** What a fix can change about a tab, as the backend's `TabFields` */
export interface ReviewedFields {
  content: string;
  description: string;
  difficulty: string;
  tuning: string;
  capo: number;
}

/** How much people rely on a tab, as the backend's `TabUsage` */
export interface TabUsage {
  votes: number;
  /** 0 to 5; 0 without votes */
  rating: number;
  /** How many accounts have it in a synced playlist, Favorites included */
  playlistUsers: number;
  /** Whether the backend left some playlists unread, so more accounts may have it */
  playlistUsersIsMinimum: boolean;
}

interface EscalatedBase {
  reviewId: string;
  tabId: string;
  /** Sent back with the decision, which is refused if the submission changed since */
  version: number;
  /** Why the automatic review couldn't decide; may be empty */
  note: string;
  /** Of the tab itself, or the one a fix is for. Missing from a backend older than this. */
  usage?: TabUsage;
}

export interface EscalatedTab extends EscalatedBase {
  kind: 'tab';
  tab: ReviewedFields & { type: string; instrument: string; song_name: string; artist_name: string };
  /** Whether the song was added with the tab, so its name can be corrected */
  newSong: boolean;
}

export interface EscalatedFix extends EscalatedBase {
  kind: 'fix';
  current: ReviewedFields;
  suggested: ReviewedFields;
  /** What the submitter says they changed; may be empty */
  summary: string;
  /** Sent back with the decision like `version` */
  tabVersion: number;
  songName: string;
  artistName: string;
  fromAuthor: boolean;
  /** Whether the tab changed after the fix was made, so approving it could undo that change */
  outOfDate: boolean;
}

/** A tab or fix the automatic review left to a person (the backend's `EscalatedReview`), without who submitted it */
export type EscalatedReview = EscalatedTab | EscalatedFix;

/** `new_version` is only for a fix, which becomes a tab beside the one it was for */
export type ReviewDecision = 'approve' | 'reject' | 'new_version';

/** Thrown when a decision doesn't apply: someone else decided first, or the tab or fix changed. The message says so, to show the admin. */
export class ReviewRefusedError extends Error {}

/** Why the backend refused a decision, for the admin. `message` names tabs by ID, and Firebase adds the HTTP status to it. */
export function refusalText(message: string): string {
  if (/changed since/.test(message)) return 'It changed while you were looking at it, so check it again.';
  if (/already decided|not pending|No pending fix|not approved/.test(message)) return 'It was already decided, or taken back.';
  return `That wasn’t saved. ${message.replace(/\s*\[\d+\]$/, '')}`;
}

/** How many accounts have a tab in a synced playlist, in words. Playlists that are only on a device aren't counted. */
export function playlistUsersText({ playlistUsers, playlistUsersIsMinimum }: TabUsage): string {
  const count = playlistUsers.toLocaleString('en-US');
  if (playlistUsersIsMinimum) return `At least ${count} with synced playlists`;
  return playlistUsers === 0 ? 'Nobody with synced playlists' : `${count} ${playlistUsers === 1 ? 'person' : 'people'} with synced playlists`;
}

/** The tabs and fixes that wait for an admin, the first submitted first: at most 50. Admins only. */
export async function fetchEscalatedReviews(): Promise<EscalatedReview[]> {
  return (await callFunction<{ reviews: EscalatedReview[] }>('listEscalatedReviews')).reviews;
}

/**
 * Decides a review for everyone. `reason` is shown to the submitter, and needed to reject.
 * Throws [ReviewRefusedError] if the decision doesn't apply any more.
 */
export async function decideReview(
  review: EscalatedReview,
  decision: ReviewDecision,
  { reason, songCorrection }: { reason?: string; songCorrection?: { title: string; artist: string } } = {},
): Promise<void> {
  const attributes = { kind: review.kind, decision };
  try {
    await callFunction('decideReview', {
      reviewId: review.reviewId,
      version: review.version,
      tabVersion: review.kind === 'fix' ? review.tabVersion : null,
      decision,
      reason: reason ?? null,
      songCorrection: songCorrection ?? null,
    });
    countMetric('review.decide', { ...attributes, outcome: 'success' });
  } catch (e) {
    if (errorCode(e) === 'functions/failed-precondition') {
      countMetric('review.decide', { ...attributes, outcome: 'unavailable' });
      throw new ReviewRefusedError(refusalText((e as Error).message));
    }
    reportError(e, 'review.decide');
    countMetric('review.decide', { ...attributes, outcome: failureOutcome(e) });
    throw e;
  }
}
