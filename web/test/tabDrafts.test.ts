import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import type { TabDraft } from '../src/model/tabDraft';

const site = vi.hoisted(() => ({ isApp: false }));
vi.mock('../src/store/install', () => ({ runsAsApp: () => site.isApp }));

const { keepWorkingDraft, workingDraft } = await import('../src/store/tabDrafts');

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
afterEach(() => vi.unstubAllGlobals());

it('keeps what was being written when the phone closes the installed app, until it is forgotten', () => {
  site.isApp = true;
  keepWorkingDraft('new', { draft, isSavedDraft: false });
  closeAndOpen();
  expect(workingDraft('new')).toEqual({ draft, isSavedDraft: false });
  keepWorkingDraft('new', null);
  expect(workingDraft('new')).toBeNull();
});

it('keeps it to its own tab in a browser', () => {
  site.isApp = false;
  keepWorkingDraft('new', { draft, isSavedDraft: false });
  expect(workingDraft('new')?.draft).toEqual(draft);
  closeAndOpen();
  expect(workingDraft('new')).toBeNull();
});
