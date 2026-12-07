import { describe, expect, it } from 'vitest';
import { isValidStars, ratingSummary, stars } from '../src/model/rating';

describe('rating', () => {
  it('rounds to the nearest whole star', () => {
    expect(stars(4.3)).toBe('★★★★☆');
    expect(stars(4.5)).toBe('★★★★★');
    expect(stars(0)).toBe('☆☆☆☆☆');
    expect(stars(7)).toBe('★★★★★');
  });

  it('summarizes the rating and votes', () => {
    expect(ratingSummary(4.25, 12)).toBe('★★★★☆ 4.3 · 12 votes');
    expect(ratingSummary(5, 1)).toBe('★★★★★ 5.0 · 1 vote');
    expect(ratingSummary(0, 0)).toBe('No ratings');
  });

  it('only accepts whole stars from 1 to 5', () => {
    expect(isValidStars(1)).toBe(true);
    expect(isValidStars(5)).toBe(true);
    expect(isValidStars(0)).toBe(false);
    expect(isValidStars(6)).toBe(false);
    expect(isValidStars(2.5)).toBe(false);
    expect(isValidStars('3')).toBe(false);
    expect(isValidStars(null)).toBe(false);
  });
});
