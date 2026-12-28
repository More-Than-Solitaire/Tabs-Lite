import { expect, it, vi } from 'vitest';
import type { NewTabFields } from '../src/model/newTab';
import { changedSinceDraft, draftsOfSong, draftSummary, editedAgo, firstLineOf, freeKey, parseDraft, sameDraft, tabToSend, type TabDraft } from '../src/model/tabDraft';
vi.mock('../src/router', () => ({ navigate: () => {} }));
const { draftUrl } = await import('../src/views/routes');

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

it('shows a draft by its first line of the tab', () => {
  expect(firstLineOf('\n[Verse 1]\n[tab]{ch:Em}Today is {ch:G}gonna be[/tab]')).toBe('Today is gonna be');
  expect(firstLineOf('[tab]{ch:Em}  {ch:G}[/tab]')).toBe('Em G');
  expect(firstLineOf('[Intro]')).toBe('[Intro]');
  expect(firstLineOf(' \n')).toBe('');
});

it('opens each draft with what it was started for', () => {
  const picked = { kind: 'existing', songId: 'song', songName: 'Song', artistName: 'Artist' } as const;
  const url = (key: string, more = {}) => draftUrl(draftSummary(key, { ...draft, ...more })!);
  expect(url('new#2', { picked })).toBe('/create?draft=new%232');
  expect(url('new:song')).toBe('/create/tab?song=song&draft=new%3Asong');
  const song = { songId: 'song', songName: 'Song', artistName: 'Artist' };
  expect(url('version:tab#3', { song })).toBe('/create/tab?song=song&from=tab&draft=version%3Atab%233');
  expect(url('fix:tab', { song })).toBe('/create/tab?song=song&fix=tab&draft=fix%3Atab');
  expect(url('own:tab')).toBe('/create/tab?edit=tab&draft=own%3Atab');
  expect(draftSummary('something else', draft)).toBeNull();
  expect(draftSummary('new', 'not a draft')).toBeNull();
});

it('numbers drafts for the same thing', () => {
  expect(freeKey('new', [])).toBe('new');
  expect(freeKey('new', ['new', 'new#3'])).toBe('new#2');
  expect(freeKey('new', ['new', 'new#2'])).toBe('new#3');
});

it('says how long ago a draft was edited', () => {
  expect(editedAgo(1_000, 2_000)).toBe('Just now');
  expect(editedAgo(0, 2 * 3_600_000)).toBe(new Intl.RelativeTimeFormat(undefined, { numeric: 'auto' }).format(-2, 'hour'));
  expect(editedAgo(0, 30 * 86_400_000)).toBe(new Date(0).toLocaleDateString(undefined, { dateStyle: 'medium' }));
});

it('lists a song’s drafts in its versions menu: versions, fixes and changes to the user’s own tabs, but none without a song', () => {
  const song = { songId: 'song', songName: 'Song', artistName: 'Artist' };
  const of = (key: string, more = {}) => draftSummary(key, { ...draft, ...more })!;
  const drafts = [of('new'), of('new:song'), of('version:a#2', { song }), of('fix:b'), of('own:other', { song: { ...song, songId: 'other' } }), of('own:c', { song })];
  expect(draftsOfSong(drafts, 'song', ['a', 'b']).map((d) => d.key)).toEqual(['new:song', 'version:a#2', 'fix:b', 'own:c']);
});
