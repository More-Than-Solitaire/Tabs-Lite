/** Rating text helpers shared by the song and tab pages. */

/** Five stars, the rating rounded to the nearest whole star, e.g. `★★★★☆`. */
export function stars(rating: number): string {
  const full = Math.round(Math.max(0, Math.min(5, rating)));
  return '★'.repeat(full) + '☆'.repeat(5 - full);
}

/** A number of votes, e.g. `1 vote` or `56,609 votes`. */
function voteCount(votes: number): string {
  // the site is in English, so counts are too, whatever the browser's language
  return `${votes.toLocaleString('en-US')} ${votes === 1 ? 'vote' : 'votes'}`;
}

/** A tab's average rating in little room, e.g. `★ 4.3 (12 votes)`, or null without votes. */
export function shortRating(rating: number, votes: number): string | null {
  return votes > 0 ? `★ ${rating.toFixed(1)} (${voteCount(votes)})` : null;
}

/** A tab's average rating and vote count, e.g. `★★★★☆ 4.3 · 12 votes`, or `No ratings`. */
export function ratingSummary(rating: number, votes: number): string {
  if (votes <= 0) return 'No ratings';
  return `${stars(rating)} ${rating.toFixed(1)} · ${voteCount(votes)}`;
}

/** Whether `stars` is a rating the server accepts: a whole number from 1 to 5. */
export function isValidStars(stars: unknown): stars is number {
  return typeof stars === 'number' && Number.isInteger(stars) && stars >= 1 && stars <= 5;
}
