import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import type { TabDraft } from '../src/model/tabDraft';

const site = vi.hoisted(() => ({ isApp: false }));
vi.mock('../src/store/install', () => ({ runsAsApp: () => site.isApp }));

const { deleteSavedDraft, keepWorkingDraft, listDrafts, noteDraftSong, saveAnotherDraft, savedDraft, saveDraft, updateDraftUnanswered, workingDraft } = await import('../src/store/tabDrafts');

const draft: TabDraft = {
  fields: { content: 'half an hour of work', versionDescription: '', difficulty: '', tuning: '', capo: 0 },
  kind: 'chords',
  summary: '',
  picked: { kind: 'none' },
  keepPrivate: true,
  original: undefined,
};

function storage() {
  const values = new Map<string, string>();
  return {
    getItem: (key: string) => values.get(key) ?? null,
    setItem: (key: string, value: string) => void values.set(key, value),
    removeItem: (key: string) => void values.delete(key),
  };
}

/** The app is closed and opened again, or the browser tab is */
const closeAndOpen = () => vi.stubGlobal('sessionStorage', storage());

beforeEach(() => {
  vi.stubGlobal('localStorage', storage());
  vi.stubGlobal('sessionStorage', storage());
});
afterEach(() => {
  vi.unstubAllGlobals();
  vi.useRealTimers();
});

const writing = (content: string): TabDraft => ({ ...draft, fields: { ...draft.fields, content } });
const song = { songId: 'wonderwall', songName: 'Wonderwall', artistName: 'Oasis' };

it('keeps what was being written when the phone closes the installed app, until it is forgotten', () => {
  site.isApp = true;
  keepWorkingDraft('new', { draft, savedAs: null });
  closeAndOpen();
  expect(workingDraft('new')).toEqual({ draft, savedAs: null });
  keepWorkingDraft('new', null);
  expect(workingDraft('new')).toBeNull();
});

it('keeps it to its own tab in a browser', () => {
  site.isApp = false;
  keepWorkingDraft('new', { draft, savedAs: null });
  expect(workingDraft('new')?.draft).toEqual(draft);
  closeAndOpen();
  expect(workingDraft('new')).toBeNull();
});

it('keeps several new tabs at once, last edited first, each opening as it was left', () => {
  vi.useFakeTimers({ now: 1_000 });
  const first = saveAnotherDraft('new', writing('first'));
  vi.setSystemTime(2_000);
  const second = saveAnotherDraft('new', writing('second'));
  expect(listDrafts().map((d) => [d.firstLine, d.editedAt])).toEqual([
    ['second', 2_000],
    ['first', 1_000],
  ]);
  vi.setSystemTime(3_000);
  saveDraft(first, writing('first, with more'));
  expect(listDrafts().map((d) => d.firstLine)).toEqual(['first, with more', 'second']);
  expect(savedDraft(second)?.fields.content).toBe('second');
});

it('puts a deleted draft back as it was, beside any other saved since', () => {
  vi.useFakeTimers({ now: 1_000 });
  const key = saveAnotherDraft('new', writing('mine'));
  const undo = deleteSavedDraft(key)!;
  expect(listDrafts()).toEqual([]);
  vi.setSystemTime(2_000);
  undo();
  expect(listDrafts()).toMatchObject([{ key, firstLine: 'mine', editedAt: 1_000 }]);

  const undoAgain = deleteSavedDraft(key)!;
  saveAnotherDraft('new', writing('another'));
  undoAgain();
  expect(listDrafts().map((d) => d.firstLine)).toEqual(['another', 'mine']);
  expect(deleteSavedDraft('new:gone')).toBeNull();
});

it('keeps one draft of a fix, which says what it’s for', () => {
  saveDraft('fix:tab', writing('once'), song);
  saveDraft('fix:tab', writing('twice'), song);
  expect(listDrafts()).toMatchObject([{ kind: 'fix', tabId: 'tab', firstLine: 'twice', ...song }]);
});

it('lists the drafts from before there could be several, and learns their song', () => {
  const { original: _, ...older } = draft;
  localStorage.setItem('tabslite:tab-drafts', JSON.stringify({ new: older, 'own:tab': older }));
  expect(listDrafts().map((d) => [d.key, d.songName, d.editedAt])).toEqual([
    ['own:tab', '', null],
    ['new', '', null],
  ]);
  noteDraftSong('own:tab', song);
  expect(listDrafts()[0]).toMatchObject({ key: 'own:tab', ...song, editedAt: null });
  expect(saveAnotherDraft('new', writing('newer'))).toBe('new#2');
  expect(listDrafts()).toHaveLength(3);
});

it('goes on from the saved draft what was being written before the update carried on from', () => {
  site.isApp = false;
  sessionStorage.setItem('tabslite:tab-draft:new', JSON.stringify({ draft, isSavedDraft: true }));
  expect(workingDraft('new')?.savedAs).toBe('new');
});

it('remembers a sent tab in its draft without counting that as an edit', () => {
  vi.useFakeTimers({ now: 1_000 });
  const key = saveAnotherDraft('new', draft);
  vi.setSystemTime(2_000);
  updateDraftUnanswered(key, { id: 'id', songId: 'song', isPrivate: true });
  expect(savedDraft(key)?.unanswered?.id).toBe('id');
  expect(listDrafts()[0].editedAt).toBe(1_000);
});
