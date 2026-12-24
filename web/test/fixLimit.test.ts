import { describe, expect, it } from 'vitest';
import { fixLimit, fixLimitOf } from '../src/model/fixLimit';

// The app's FixLimitTest has the same cases
describe('fixLimit', () => {
  const limit = (votes: number, rating: number, byAuthor = false) => fixLimit(votes, rating, byAuthor);

  it('allows less the more ratings a tab has', () => {
    expect(limit(0, 0)).toBe('anyMistake');
    expect(limit(9, 4.5)).toBe('anyMistake');
    expect(limit(10, 4.5)).toBe('textOnly');
    expect(limit(99, 4.5)).toBe('textOnly');
    expect(limit(100, 4.5)).toBe('obviousTypos');
    expect(limit(100, 4.7)).toBe('detailsOnly');
  });

  it('allows more with a low average, and less with a very high one', () => {
    expect(limit(50, 3.4)).toBe('anyMistake');
    expect(limit(500, 3.4)).toBe('textOnly');
    expect(limit(5, 4.9)).toBe('textOnly');
    expect(limit(50, 4.9)).toBe('obviousTypos');
    expect(limit(5000, 5)).toBe('detailsOnly');
  });

  it('allows the author more', () => {
    expect(limit(50, 4.5, true)).toBe('anyMistake');
    expect(limit(100, 4.7, true)).toBe('obviousTypos');
    const tab = { votes: 50, rating: 4.5, contributorUid: 'alice' };
    expect(fixLimitOf(tab, 'alice', false)).toBe('anyMistake');
    expect(fixLimitOf(tab, null, false)).toBe('textOnly');
  });

  it('has no limit for moderators', () => {
    expect(fixLimitOf({ votes: 5000, rating: 5, contributorUid: 'alice' }, 'mod', true)).toBe('noLimit');
  });
});
