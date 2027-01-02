import { beforeEach, expect, it, vi } from 'vitest';

const callFunction = vi.hoisted(() => vi.fn());
vi.mock('../src/account/account', () => ({ callFunction }));
vi.mock('../src/sentry', () => ({ countMetric: vi.fn(), failureOutcome: () => 'error', reportError: vi.fn() }));

import { decideReview, playlistUsersText, refusalText, ReviewRefusedError, type EscalatedFix } from '../src/data/reviews';

const fields = { content: 'a', description: '', difficulty: 'novice', tuning: '', capo: 0 };
const fix: EscalatedFix = {
  kind: 'fix', reviewId: 'fix-t1-x', tabId: 't1', version: 5, tabVersion: 3, note: '', current: fields, suggested: fields,
  summary: '', songName: 'Song', artistName: 'Artist', fromAuthor: false, outOfDate: false,
};

beforeEach(() => {
  callFunction.mockReset();
});

it('sends the versions the admin looked at', async () => {
  callFunction.mockResolvedValue({ decided: true });
  await decideReview(fix, 'reject', { reason: 'Say why.' });
  expect(callFunction).toHaveBeenCalledWith('decideReview', {
    reviewId: 'fix-t1-x', version: 5, tabVersion: 3, decision: 'reject', reason: 'Say why.', songCorrection: null,
  });
});

it('tells a decision that no longer applies from one that failed', async () => {
  callFunction.mockRejectedValue(Object.assign(new Error('Tab t1 changed since the fix was shown [400]'), { code: 'functions/failed-precondition' }));
  await expect(decideReview(fix, 'approve')).rejects.toBeInstanceOf(ReviewRefusedError);
  const offline = Object.assign(new Error('internal'), { code: 'functions/internal' });
  callFunction.mockRejectedValue(offline);
  expect(await decideReview(fix, 'approve').catch((e: unknown) => e)).toBe(offline);
});

it('says why a decision was refused', () => {
  expect(refusalText('Tab t1 changed since the fix was shown [400]')).toMatch(/changed while/);
  expect(refusalText('This was already decided. [400]')).toMatch(/already decided/);
  expect(refusalText("Artist a2 isn't new, so it can't be renamed here [400]")).toBe("That wasn’t saved. Artist a2 isn't new, so it can't be renamed here");
});

it('says how many people have the tab in a playlist', () => {
  const text = (playlistUsers: number, playlistUsersIsMinimum = false) => playlistUsersText({ votes: 0, rating: 0, playlistUsers, playlistUsersIsMinimum });
  expect(text(0)).toBe('Nobody with synced playlists');
  expect(text(1)).toBe('1 person with synced playlists');
  expect(text(1234)).toBe('1,234 people with synced playlists');
  expect(text(0, true)).toBe('At least 0 with synced playlists');
});
