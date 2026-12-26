import { expect, it } from 'vitest';
import type { NewTabFields } from '../src/model/newTab';
import { changedSinceDraft, parseDraft, sameDraft, tabToSend, type TabDraft } from '../src/model/tabDraft';

const fields = (content: string): NewTabFields => ({ content, versionDescription: '', difficulty: 'novice', tuning: 'E A D G B E', capo: 0 });
const draft: TabDraft = { fields: fields('mine'), kind: 'chords', summary: '', picked: { kind: 'none' }, keepPrivate: true, original: fields('theirs') };

it('says when the tab changed after the draft was written, even once the draft has been stored', () => {
  const restored = parseDraft(JSON.parse(JSON.stringify(draft)))!;
  expect(restored).toEqual(draft);
  expect(changedSinceDraft(restored, fields('theirs'))).toBe(false);
  expect(changedSinceDraft(restored, fields('edited on a phone'))).toBe(true);
});

it('still opens drafts that don’t say what the tab was like', () => {
  const { original: _, ...older } = draft;
  const restored = parseDraft(JSON.parse(JSON.stringify(older)))!;
  expect(restored.fields).toEqual(draft.fields);
  expect(changedSinceDraft(restored, fields('anything'))).toBe(false);
  expect(changedSinceDraft(undefined, fields('anything'))).toBe(false);
  // what the tab was like isn't something the user wrote
  expect(sameDraft(draft, restored)).toBe(true);
  expect(parseDraft({ ...older, fields: null })).toBeNull();
});

it('sends a tab again with the ID it had, even from a stored draft, unless it’s for another song or privacy', () => {
  const sent = tabToSend(undefined, 'song', true, () => 'first');
  expect(sent).toEqual({ id: 'first', songId: 'song', isPrivate: true });
  const restored = parseDraft(JSON.parse(JSON.stringify({ ...draft, unanswered: sent })))!;
  expect(sameDraft(draft, restored)).toBe(true);
  expect(tabToSend(restored.unanswered, 'song', true, () => 'second').id).toBe('first');
  expect(tabToSend(restored.unanswered, 'other song', true, () => 'second').id).toBe('second');
  expect(tabToSend(restored.unanswered, 'song', false, () => 'second').id).toBe('second');
});
