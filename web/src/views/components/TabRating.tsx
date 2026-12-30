import { useEffect, useRef, useState } from 'preact/hooks';
import { useAccount } from '../../account/account';
import { fetchMyRating, rateTab } from '../../data/ratings';
import { cacheTab, type Tab } from '../../data/tabs';
import { ratingSummary } from '../../model/rating';
import { isPrivate } from '../../model/sharing';
import { ratingChange, votesBucket } from '../../model/usage';
import { failureOutcome, recordMetric, type Outcome } from '../../sentry';
import { SignInLink } from './SignInLink';

/** A tab's average rating and how many people rated it */
export type Rating = Pick<Tab, 'rating' | 'votes'>;

/**
 * The user's own rating of the tab, and `rate` to change it, which reports the new shared rating to `onSummaryChange`.
 * Anyone signed in can rate (not just Pro), like in the app; the backend's `rateTab` does the math. Private tabs have none.
 */
export function useMyRating(tab: Tab, summary: Rating, onSummaryChange: (summary: Rating) => void) {
  const { ready, user } = useAccount();
  const uid = isPrivate(tab) ? null : (user?.uid ?? null);
  const [mine, setMine] = useState<number | null>(null);
  const [error, setError] = useState('');
  // Set once the user rates, so a slower load of their earlier rating doesn't overwrite it.
  const ratedRef = useRef(false);

  useEffect(() => {
    setMine(null);
    setError('');
    ratedRef.current = false;
    if (!uid) return;
    let cancelled = false;
    fetchMyRating(uid, tab.id)
      .then((stars) => {
        if (!cancelled && !ratedRef.current) setMine(stars);
      })
      .catch((e: unknown) => console.warn("Couldn't load your rating", e));
    return () => {
      cancelled = true;
    };
  }, [uid, tab.id]);

  const rate = async (stars: number) => {
    const previous = mine;
    ratedRef.current = true;
    setMine(stars);
    setError('');
    const rated = (outcome: Outcome) =>
      recordMetric('tab.rating.stars', stars, undefined, {
        outcome,
        change: ratingChange(stars, previous),
        previous_stars: previous ?? 0,
        tab_votes: votesBucket(summary.votes),
      });
    try {
      const result = await rateTab(tab.id, stars);
      onSummaryChange({ rating: result.rating, votes: result.votes });
      setMine(result.stars);
      // so reopening the tab shows the new rating rather than the cached one
      cacheTab({ ...tab, rating: result.rating, votes: result.votes });
      rated('success');
    } catch (e) {
      console.warn("Couldn't save the rating", e);
      rated(failureOutcome(e));
      setMine(previous);
      setError("Couldn't save your rating. Please try again.");
    }
  };

  return { ready, signedIn: uid !== null, stars: mine, error, rate };
}

/** The tab's shared rating, and stars to give it your own, or a link to sign in to. */
export function TabRating({ summary, mine: { ready, signedIn, stars, error, rate } }: { summary: Rating; mine: ReturnType<typeof useMyRating> }) {
  return (
    <div class="tab-rating">
      {signedIn ? (
        <span class="rating-picker" role="group" aria-label="Your rating">
          <span class="label">Your rating:</span>
          {[1, 2, 3, 4, 5].map((n) => (
            <button
              key={n}
              type="button"
              class={stars !== null && n <= stars ? 'star filled' : 'star'}
              aria-label={`Rate ${n} ${n === 1 ? 'star' : 'stars'}`}
              aria-pressed={stars === n}
              onClick={() => void rate(n)}
            >
              {stars !== null && n <= stars ? '★' : '☆'}
            </button>
          ))}
        </span>
      ) : (
        ready && <SignInLink>Sign in to rate</SignInLink>
      )}
      <span class="summary">{ratingSummary(summary.rating, summary.votes)}</span>
      {error && <span class="status error">{error}</span>}
    </div>
  );
}
