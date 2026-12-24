import { beforeEach, expect, it, vi } from 'vitest';
import { appendEntry, createPlaylist, emptyLibrary, updatePlaylist } from '../src/model/playlists';

type Doc = Record<string, unknown>;
const server = vi.hoisted(() => ({
  docs: new Map<string, Record<string, unknown>>(),
  /** Runs once, after the document is first read, as a sync here or on another device might */
  meanwhile: () => {},
  /** How many times a list of documents was asked for */
  lists: 0,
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
      const { meanwhile } = server;
      server.meanwhile = () => {};
      meanwhile();
      return read;
    },
    getDocs: async () => {
      server.lists++;
      return { docs: [] };
    },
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

const { playlistAccessList, sharePlaylist, stopSharing } = await import('../src/account/sharing');
const path = `playlists/${id}`;
const entry = (tabId: string) => ({ tabId, transpose: 0, dateAdded: 1 });
const shared = () => server.docs.get(path) as { visibility: string; entries: { tabId: string; songName?: string }[] };

beforeEach(async () => {
  if (server.docs.has(path)) await stopSharing(id);
  server.lists = 0;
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

  await stopSharing(id);
  server.docs.clear();
  server.meanwhile = () => server.docs.set(path, { ownerUid: 'me', title: 'Set list', entries: [entry('a'), entry('b')] });
  await sharePlaylist(id);
  expect(shared().entries.map((e) => e.tabId)).toEqual(['a', 'b']);
});

it('reads all the playlists once, not each time one is shared', async () => {
  await sharePlaylist(id);
  server.lists = 0;
  await stopSharing(id);
  expect(shared().visibility).toBe('private');
  // it's known not to be shared now, so it can be shared again
  await sharePlaylist(id);
  expect(shared().visibility).toBe('link');
  expect(server.lists).toBe(0);
});

it('lists nobody for a playlist that isn’t uploaded yet, rather than failing', async () => {
  expect(await playlistAccessList(id)).toEqual([]);
  expect(server.lists).toBe(0);
});
