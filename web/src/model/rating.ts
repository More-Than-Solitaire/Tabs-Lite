/** Rating text helpers shared by the song and tab pages. */

/** Five stars, the rating rounded to the nearest whole star, e.g. `★★★★☆`. */
export function stars(rating: number): string {
  const full = Math.round(Math.max(0, Math.min(5, rating)));
  return '★'.repeat(full) + '☆'.repeat(5 - full);
}

/** A tab's average rating and vote count, e.g. `★★★★☆ 4.3 · 12 votes`, or `No ratings`. */
export function ratingSummary(rating: number, votes: number): string {
  if (votes <= 0) return 'No ratings';
  return `${stars(rating)} ${rating.toFixed(1)} · ${votes} ${votes === 1 ? 'vote' : 'votes'}`;
}

/** Whether `stars` is a rating the server accepts: a whole number from 1 to 5. */
export function isValidStars(stars: unknown): stars is number {
  return typeof stars === 'number' && Number.isInteger(stars) && stars >= 1 && stars <= 5;
}
