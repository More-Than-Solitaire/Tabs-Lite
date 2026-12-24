import { beforeEach, expect, it, vi } from 'vitest';
import { appendEntry, createPlaylist, emptyLibrary, updatePlaylist } from '../src/model/playlists';

type Doc = Record<string, unknown>;
const server = vi.hoisted(() => ({
  docs: new Map<string, Record<string, unknown>>(),
  /** Runs once the document has been read, as a sync here or on another device might */
  meanwhile: () => {},
}));
const [withPlaylist, { id }] = createPlaylist(emptyLibrary(), 'Set list');
const library = updatePlaylist(withPlaylist, id, (p) => appendEntry(p, 'a', 0));

vi.mock('../src/firebase', () => ({ app: {}, db: {} }));
vi.mock('firebase/firestore/lite', () => {
  const snapshot = (path: string) => {
    const data = server.docs.get(path);
    return { exists: () => data !== undefined, data: () => data };
  };
  const update = async (path: string, data: Doc) => void server.docs.set(path, { ...server.docs.get(path), ...data });
  return {
    updateDoc: update,
    setDoc: update,
    doc: (_: unknown, ...path: string[]) => path.join('/'),
    collection: vi.fn(),
    query: vi.fn(),
    where: vi.fn(),
    limit: vi.fn(),
    serverTimestamp: () => 'now',
    getDoc: async (path: string) => {
      const read = snapshot(path);
      server.meanwhile();
      return read;
    },
    getDocs: async () => ({ docs: [] }),
    runTransaction: async (_: unknown, run: (t: unknown) => Promise<unknown>) =>
      run({
        get: async (path: string) => snapshot(path),
        set: (path: string, data: Doc) => server.docs.set(path, data),
        update,
      }),
  };
});
vi.mock('../src/account/account', () => {
  const state = { user: { uid: 'me' }, isPlus: true };
  return { getAccount: () => state, subscribeAccount: vi.fn(), useAccount: () => state, loadAuth: vi.fn() };
});
vi.mock('../src/account/sponsorship', () => ({ onProFeatureUsed: vi.fn() }));
vi.mock('../src/store/library', () => ({ getLibrary: () => library }));
vi.mock('../src/store/offline', () => ({ findSavedTabs: vi.fn() }));
vi.mock('../src/data/tabs', () => ({
  normalizeTabId: (tabId: string) => tabId,
  fetchTabs: async (ids: string[]) =>
    new Map(ids.map((tabId) => [tabId, { id: tabId, status: 'approved', songName: `Song ${tabId}`, artistName: 'Artist' }])),
}));

const { sharePlaylist } = await import('../src/account/sharing');
const path = `playlists/${id}`;
const entry = (tabId: string) => ({ tabId, transpose: 0, dateAdded: 1 });
const shared = () => server.docs.get(path) as { visibility: string; entries: { tabId: string; songName?: string }[] };

beforeEach(() => {
  server.docs.clear();
  server.meanwhile = () => {};
});

it('keeps a song that syncs while the playlist is being shared', async () => {
  server.docs.set(path, { ownerUid: 'me', title: 'Set list', entries: [entry('a')] });
  server.meanwhile = () => server.docs.set(path, { ownerUid: 'me', title: 'Set list', entries: [entry('a'), entry('b')] });
  await sharePlaylist(id);
  expect(shared().visibility).toBe('link');
  expect(shared().entries.map((e) => e.tabId)).toEqual(['a', 'b']);
  expect(shared().entries[0].songName).toBe('Song a');
});

it('uploads a playlist that isn’t synced yet, with names, unless a sync gets there first', async () => {
  await sharePlaylist(id);
  expect(shared()).toMatchObject({ ownerUid: 'me', visibility: 'link', entries: [{ tabId: 'a', songName: 'Song a' }] });

  server.docs.clear();
  server.meanwhile = () => server.docs.set(path, { ownerUid: 'me', title: 'Set list', entries: [entry('a'), entry('b')] });
  await sharePlaylist(id);
  expect(shared().entries.map((e) => e.tabId)).toEqual(['a', 'b']);
});
