import { expect, it } from 'vitest';
import type { TabFixFields } from '../src/model/newTab';
import { applyFix, ownFixOf } from '../src/model/ownFix';
import { parseReviewResponse } from '../src/model/reviewResponse';
import { toTab } from '../src/model/tab';

const fix: TabFixFields = { content: '[ch]G[/ch] fixed', versionDescription: 'Strum', difficulty: 'novice', tuning: '', capo: 2, summary: 'Typo' };
const answer = (decision: string, kind = 'fix') =>
  parseReviewResponse({ tab_id: 't1', kind, decision, reason: 'No', fix: decision === 'reject' && kind === 'fix' ? { content: 'declined' } : undefined }, 1);

it('shows a fix while it waits for review, and after it was declined', () => {
  expect(ownFixOf(null, undefined)).toBeNull();
  expect(ownFixOf(fix, undefined)).toEqual({ fix, declined: false });
  expect(ownFixOf(null, answer('reject'))).toMatchObject({ declined: true, fix: { content: 'declined' } });
  // the answer is about the fix this browser still has as waiting
  expect(ownFixOf(fix, answer('reject'))?.declined).toBe(true);
});

it('shows the tab itself once the fix is approved, whatever the answer to the tab itself was', () => {
  expect(ownFixOf(fix, answer('approve'))).toBeNull();
  expect(ownFixOf(fix, answer('approve', 'tab'))).toEqual({ fix, declined: false });
});

it("changes only what a fix can, keeping the tab's tuning if the fix has none", () => {
  const tab = toTab({ id: 't1', song_name: 'Song', content: 'old', tuning: 'D A D G B E', difficulty: 'advanced', capo: 0, status: 'approved' });
  expect(applyFix(tab, fix)).toEqual({ ...tab, content: '[ch]G[/ch] fixed', versionDescription: 'Strum', difficulty: 'novice', capo: 2 });
});
