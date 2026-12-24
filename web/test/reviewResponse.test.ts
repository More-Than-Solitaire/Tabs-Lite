import { describe, expect, it } from 'vitest';
import { latestFirst, outcomeMessage, outcomeTitle, parseReviewResponse } from '../src/model/reviewResponse';

const declinedFix = {
  tab_id: 't1', kind: 'fix', decision: 'reject', reason: 'Say why.', read: true, song_name: 'Wonderwall', artist_name: 'Oasis',
  fix: { content: '[ch]G[/ch]', version_description: 'notes', difficulty: 'novice', tuning: 'E A D G B E', capo: 2, summary: 'typo' },
};

describe('parseReviewResponse', () => {
  it('reads a declined fix with what the user wrote', () => {
    expect(parseReviewResponse(declinedFix, 5)).toEqual({
      tabId: 't1', isFix: true, isApproved: false, isEscalated: false, reason: 'Say why.', reviewedAt: 5, isRead: true, songName: 'Wonderwall', artistName: 'Oasis',
      fix: { content: '[ch]G[/ch]', versionDescription: 'notes', difficulty: 'novice', tuning: 'E A D G B E', capo: 2, summary: 'typo' },
    });
  });

  it('reads an approved tab, which has no reason or fix', () => {
    const approved = parseReviewResponse({ tab_id: 't1', kind: 'tab', decision: 'approve', reason: '', read: false }, 0);
    expect(approved).toMatchObject({ isFix: false, isApproved: true, isRead: false, reason: '', fix: null });
  });

  it('reads one that a person still has to decide about, which is neither approved nor declined', () => {
    const escalated = parseReviewResponse({ tab_id: 't1', kind: 'fix', decision: 'escalate', reason: '', read: true }, 0);
    expect(escalated).toMatchObject({ isFix: true, isApproved: false, isEscalated: true, isRead: true, fix: null });
  });
});

it('lists the latest answer first', () => {
  const at = (tabId: string, time: number) => parseReviewResponse({ ...declinedFix, tab_id: tabId }, time);
  expect(latestFirst([at('old', 1), at('new', 3), at('middle', 2)]).map((r) => r.tabId)).toEqual(['new', 'middle', 'old']);
  expect(latestFirst([at('same', 1), at('same', 2)]).map((r) => r.reviewedAt)).toEqual([2]);
});

it('says what was decided, and why it was declined if moderators said', () => {
  const answer = (isFix: boolean, isApproved: boolean, reason = '') => ({ isFix, isApproved, reason });
  expect(outcomeTitle(answer(false, false))).toBe('Not approved');
  expect(outcomeTitle(answer(true, true))).toBe('Your fix was approved');
  expect(outcomeMessage(answer(true, false, 'Say why.'))).toBe('Say why.');
  expect(outcomeMessage(answer(false, false))).toContain('submit it again');
  expect(outcomeMessage(answer(false, true))).toContain('search');
});
