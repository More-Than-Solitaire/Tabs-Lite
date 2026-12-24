import type { TabFixFields } from './newTab';
import { DIFFICULTIES } from './newTab';
import { isObject, str } from './parse';

/**
 * The moderators' latest answer to a tab the user submitted or a fix they suggested, from
 * `tabs/{tabId}/responses` (the app's `ReviewResponse`). There's at most one per tab.
 */
export interface ReviewResponse {
  tabId: string;
  /** Whether it's about a fix the user suggested, rather than their own tab */
  isFix: boolean;
  /** Whether the tab or fix was approved, rather than declined */
  isApproved: boolean;
  /** Whether nothing is decided yet and a person has to, which takes longer than normal; then it isn't approved, but not declined either */
  isEscalated: boolean;
  /** Why it was declined, in the moderators' words; empty for an approval */
  reason: string;
  /** When it was reviewed (epoch ms) */
  reviewedAt: number;
  /** Whether the user has seen it */
  isRead: boolean;
  songName: string;
  artistName: string;
  /** The declined fix as the user wrote it, to start from when they try again */
  fix: TabFixFields | null;
}

/** A suggested fix as Firestore stores it, in `edits/{uid}` or in a response */
export function parseFix(d: Record<string, unknown>): TabFixFields {
  const difficulty = str(d.difficulty);
  return {
    content: str(d.content),
    versionDescription: str(d.version_description),
    difficulty: DIFFICULTIES.find((known) => known === difficulty) ?? '',
    tuning: str(d.tuning),
    capo: typeof d.capo === 'number' ? d.capo : 0,
    summary: str(d.summary),
  };
}

/** The answer a document holds, whose time has been turned into epoch ms */
export function parseReviewResponse(d: Record<string, unknown>, reviewedAt: number): ReviewResponse {
  return {
    tabId: str(d.tab_id),
    isFix: d.kind === 'fix',
    isApproved: d.decision === 'approve',
    isEscalated: d.decision === 'escalate',
    reason: str(d.reason),
    reviewedAt,
    isRead: d.read === true,
    songName: str(d.song_name),
    artistName: str(d.artist_name),
    fix: isObject(d.fix) ? parseFix(d.fix) : null,
  };
}

/**
 * The answers with the latest first, and only the latest about each tab: an author can have one about their tab and one
 * about their own fix to it
 */
export const latestFirst = (responses: ReviewResponse[]): ReviewResponse[] =>
  [...responses].sort((a, b) => b.reviewedAt - a.reviewedAt).filter((r, i, all) => all.findIndex((other) => other.tabId === r.tabId) === i);

/** What was decided, e.g. "Your fix was approved" */
export function outcomeTitle({ isFix, isApproved }: Pick<ReviewResponse, 'isFix' | 'isApproved'>): string {
  if (isFix) return isApproved ? 'Your fix was approved' : 'Your fix wasn’t approved';
  return isApproved ? 'Your tab was approved' : 'Not approved';
}

/** What it means for the user: why it was declined, or what an approval changed */
export function outcomeMessage({ isFix, isApproved, reason }: Pick<ReviewResponse, 'isFix' | 'isApproved' | 'reason'>): string {
  if (!isApproved) return reason || 'You can change it and submit it again.';
  return isFix ? 'This tab has your changes now. Thanks!' : 'Everyone can find it in search now.';
}
