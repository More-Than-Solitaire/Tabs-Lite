import { beforeEach, expect, it, vi } from 'vitest';
import { ORIGINAL_LEVEL } from '../src/model/chordSimplify';
import { emptyLibrary, toggleFavorite, type PlaylistLibrary } from '../src/model/playlists';

const site = vi.hoisted(() => ({
  prefs: {} as Record<string, unknown>,
  prefsChanged: () => {},
  accountChanged: (_: unknown) => {},
  uid: 'me' as string | null,
  /** The tabs the server returns, by ID */
  tabs: new Map<string, string>(),
  asked: [] as string[][],
  chords: [] as string[],
}));
let library: PlaylistLibrary;
vi.mock('../src/account/account', () => {
  const account = () => ({ user: site.uid ? { uid: site.uid } : null, isPlus: false, ready: true });
  return { getAccount: account, whenAccountReady: async () => account(), subscribeAccount: (l: () => void) => (site.accountChanged = l) };
});
vi.mock('../src/store/library', () => ({ getLibrary: () => library, subscribeLibrary: () => {} }));
vi.mock('../src/store/offline', () => ({ deleteSavedTabs: async () => {}, savedChordKeys: async () => new Set(), savedTabInfo: async () => [] }));
vi.mock('../src/store/settings', () => ({
  loadPreferences: () => site.prefs,
  loadTabSettings: () => ({ transpose: 0 }),
  subscribePreferences: (l: () => void) => (site.prefsChanged = l),
}));
vi.mock('../src/data/chords', () => ({ chordKey: (...parts: string[]) => parts.join(), fetchChordShapes: async (chord: string) => void site.chords.push(chord) }));
vi.mock('../src/data/tabs', () => ({
  normalizeTabId: (id: string) => id,
  fetchTabs: async (ids: string[]) => {
    site.asked.push(ids);
    return new Map(ids.filter((id) => site.tabs.has(id)).map((id) => [id, { content: site.tabs.get(id) }]));
  },
}));

const { startOfflineSync } = await import('../src/data/offlineSync');
const synced = () => vi.advanceTimersByTimeAsync(3000);

beforeEach(() => {
  vi.useFakeTimers();
  vi.stubGlobal('navigator', { onLine: true });
  vi.stubGlobal('window', { addEventListener: () => {} });
  library = toggleFavorite(toggleFavorite(emptyLibrary(), 'kept', 0), 'gone', 0);
  site.tabs = new Map([['kept', '[tab]{ch:Dm7}Hello[/tab]']]);
  site.prefs = { instrument: 'guitar', chordTunings: {}, useFlats: false, simplifyLevel: ORIGINAL_LEVEL, simplifyCustom: false, chordCustomization: null };
});

it('asks once for a tab that is gone, and downloads the chords as they are shown', async () => {
  startOfflineSync();
  await synced();
  expect(site.asked.flat().sort()).toEqual(['gone', 'kept']);
  expect(site.chords).toEqual(['Dm7']);

  site.asked = [];
  site.prefs = { ...site.prefs, simplifyLevel: 1 };
  site.prefsChanged();
  await synced();
  expect(site.asked.flat()).toEqual(['kept']);
  expect(site.chords).toEqual(['Dm7', 'Dm']);

  // another account may be able to read it
  site.asked = [];
  site.uid = 'someone else';
  site.accountChanged(null);
  await synced();
  expect(site.asked.flat()).toContain('gone');
});
