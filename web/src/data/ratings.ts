import { doc, getDoc } from 'firebase/firestore/lite';
import { callFunction } from '../account/account';
import { db } from '../firebase';
import { isValidStars } from '../model/rating';

/** A tab's shared rating after the user rated it, as returned by the backend's `rateTab`. */
export interface RatingResult {
  /** The tab's new average rating (0-5) */
  rating: number;
  /** How many users have rated the tab */
  votes: number;
  /** The stars saved for the user */
  stars: number;
}

/**
 * Rates the tab `stars` (1-5) as the signed in user, replacing their earlier rating of it. The
 * backend folds it into the tab's shared rating and returns the new one.
 */
export function rateTab(tabId: string, stars: number): Promise<RatingResult> {
  return callFunction<RatingResult>('rateTab', { tabId, stars });
}

/**
 * How many stars the user with `uid` rated the tab (`ratings/{uid}/tabs/{tabId}`, which only they
 * can read), or null if they haven't rated it.
 */
export async function fetchMyRating(uid: string, tabId: string): Promise<number | null> {
  const snapshot = await getDoc(doc(db, 'ratings', uid, 'tabs', tabId));
  const stars = snapshot.exists() ? snapshot.data().stars : null;
  return isValidStars(stars) ? stars : null;
}
