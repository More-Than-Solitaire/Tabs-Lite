import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { createPlaylist, emptyLibrary, appendEntry, updatePlaylist } from '../src/model/playlists';

type Docs = Map<string, Record<string, unknown>> | null;
const live = vi.hoisted(() => ({
  onDocs: (_: unknown) => {},
  onError: (_: unknown) => {},
  /** Called with each write the server gets */
  write: vi.fn(),
  /** The documents on the server */
  server: new Map<string, Record<string, unknown>>(),
  stop: vi.fn(),
  listen: vi.fn(),
  /** Called with the ID of each playlist read by itself */
  reads: vi.fn(),
}));
const account = vi.hoisted(() => ({ state: { user: { uid: 'me' } as { uid: string } | null, isPlus: true }, changed: (_: unknown) => {} }));

vi.mock('../src/firebase', () => ({ app: {}, db: {} }));
vi.mock('firebase/firestore/lite', () => ({
  doc: (_: unknown, collection: string, id: string) => `${collection}/${id}`,
  serverTimestamp: () => 'now',
  getDoc: async (path: string) => {
    const data = live.server.get(path.slice('playlists/'.length));
    live.reads(path.slice('playlists/'.length));
    return { exists: () => data !== undefined, data: () => data };
  },
  runTransaction: async (_: unknown, run: (t: unknown) => unknown) => {
    const writes: [string, Record<string, unknown>][] = [];
    const result = await run({
      get: async (path: string) => {
        const data = path.startsWith('users/') ? { favoritesPlaylistId: 'f'.repeat(32) } : live.server.get(path.slice('playlists/'.length));
        return { data: () => data, get: (field: string) => data?.[field] };
      },
      set: (path: string, data: Record<string, unknown>) => writes.push([path.slice('playlists/'.length), data]),
    });
    for (const [id, data] of writes) {
      await live.write(id, data);
      live.server.set(id, { ...live.server.get(id), ...data });
    }
    return result;
  },
}));
vi.mock('../src/account/sharing', () => ({ loadNames: async () => new Map(), updateShares: async () => {} }));
vi.mock('../src/account/account', () => ({ getAccount: () => account.state, subscribeAccount: (l: (s: unknown) => void) => (account.changed = l) }));
vi.mock('../src/data/livePlaylists', () => ({
  listenToPlaylists: (uid: string, onDocs: (d: unknown) => void, onError: (e: unknown) => void) => {
    live.listen(uid);
    Object.assign(live, { onDocs, onError });
    return live.stop;
  },
}));

const [local, playlist] = createPlaylist(emptyLibrary(), 'Set list');
const remoteDoc = (title: string) => ({ ownerUid: 'me', title, description: '', dateCreated: 1, deleted: false, entries: [{ tabId: 'a', transpose: 0, dateAdded: 1 }] });
const docs = (entries: [string, Record<string, unknown>][]): Docs => new Map(entries);
/** The listener showing what the server has: its live playlists, as the real query (`deleted == false`) */
const echo = () => live.onDocs(new Map([...live.server].filter(([, data]) => data.deleted === false)));
let storage: Map<string, string>;
let page: EventTarget;

async function start() {
  vi.resetModules();
  const library = await import('../src/store/library');
  const sync = await import('../src/account/sync');
  sync.startSync();
  await vi.waitFor(() => expect(live.listen).toHaveBeenCalled());
  return { ...library, ...sync, synced: () => vi.waitFor(() => expect(sync.getSyncStatus().kind).toBe('synced')) };
}

beforeEach(() => {
  storage = new Map([['tabslite:library', JSON.stringify(local)]]);
  page = new EventTarget();
  vi.stubGlobal('window', page);
  vi.stubGlobal('document', { visibilityState: 'visible' });
  vi.stubGlobal('localStorage', { getItem: (k: string) => storage.get(k) ?? null, setItem: (k: string, v: string) => storage.set(k, v) });
  account.state = { user: { uid: 'me' }, isPlus: true };
  live.write.mockReset().mockResolvedValue(undefined);
  live.stop.mockReset();
  live.listen.mockReset();
  live.reads.mockReset();
  live.server.clear();
  vi.spyOn(console, 'warn').mockImplementation(() => {});
});

// so its timers don't sync in the next test
afterEach(() => account.changed({ user: null, isPlus: false }));

it('uploads what is only here, then downloads changes as they arrive', async () => {
  const { getLibrary, synced } = await start();
  expect(live.write).not.toHaveBeenCalled(); // not before the account's playlists are known
  live.onDocs(docs([]));
  await synced();
  expect(live.write.mock.calls.map(([id]) => id)).toContain(playlist.id);

  live.write.mockClear();
  echo();
  await synced();
  expect(live.write).not.toHaveBeenCalled(); // its own writes coming back change nothing

  live.server.set(playlist.id, remoteDoc('Renamed on the phone'));
  echo();
  await vi.waitFor(() => expect(getLibrary().playlists[0]).toMatchObject({ title: 'Renamed on the phone', entries: [{ tabId: 'a' }] }));
  expect(live.write).not.toHaveBeenCalled();
});

it('deletes here a playlist deleted on another device, reading only the playlists the listener leaves out', async () => {
  const { getLibrary, synced } = await start();
  live.onDocs(docs([]));
  await synced();
  echo();
  live.reads.mockClear();
  await synced();
  expect(live.reads).not.toHaveBeenCalledWith(playlist.id); // listed: not read again

  // deleted on the phone: the tombstone stays, but the listener only has live playlists
  live.server.set(playlist.id, { ownerUid: 'me', title: '', description: '', entries: [], deleted: true, visibility: 'private' });
  live.write.mockClear();
  echo();
  await vi.waitFor(() => expect(getLibrary().playlists.map((p) => p.id)).not.toContain(playlist.id));
  expect(live.reads).toHaveBeenCalledWith(playlist.id);
  expect(live.write.mock.calls.map(([id]) => id)).not.toContain(playlist.id); // not uploaded again
});

it('waits for the connection rather than treating playlists as missing', async () => {
  const { getSyncStatus, updateLibrary, requestSync } = await start();
  live.onDocs(null);
  expect(getSyncStatus().kind).toBe('error');
  updateLibrary((l) => updatePlaylist(l, playlist.id, (p) => appendEntry(p, 'b', 0)));
  await requestSync();
  expect(live.write).not.toHaveBeenCalled();
  live.onDocs(docs([]));
  await vi.waitFor(() => expect(live.write.mock.calls.find(([id]) => id === playlist.id)?.[1].entries).toHaveLength(1));
});

it("merges with a change it hasn't heard of yet, instead of overwriting it", async () => {
  const { getLibrary, synced, updateLibrary } = await start();
  live.onDocs(docs([]));
  await synced();
  echo();
  await synced();

  live.server.set(playlist.id, remoteDoc('Set list')); // another device adds tab a
  updateLibrary((l) => updatePlaylist(l, playlist.id, (p) => appendEntry(p, 'b', 0)));
  await new Promise((resolve) => setTimeout(resolve, 2000)); // the sync after the edit
  expect(live.server.get(playlist.id)).toEqual(remoteDoc('Set list'));
  echo();
  const tabs = (entries: unknown) => (entries as { tabId: string }[]).map((e) => e.tabId);
  await vi.waitFor(() => expect(tabs(live.server.get(playlist.id)!.entries)).toEqual(['a', 'b']));
  await vi.waitFor(() => expect(tabs(getLibrary().playlists[0].entries)).toEqual(['a', 'b']));
});

it("stops on signing out, and starts for the next account", async () => {
  const { getSyncStatus, synced } = await start();
  live.onDocs(docs([]));
  await synced();
  account.changed({ user: null, isPlus: false });
  expect(getSyncStatus().kind).toBe('off');
  await vi.waitFor(() => expect(live.stop).toHaveBeenCalled());

  account.changed({ user: { uid: 'you' }, isPlus: true });
  await vi.waitFor(() => expect(live.listen).toHaveBeenLastCalledWith('you'));
  live.onDocs(docs([]));
  await synced();
});

it('listens again after failing', async () => {
  const { getSyncStatus, synced } = await start();
  live.onError({ code: 'permission-denied' });
  expect(getSyncStatus()).toMatchObject({ kind: 'error', message: expect.stringContaining('Pro') });
  page.dispatchEvent(new Event('focus'));
  await vi.waitFor(() => expect(live.listen).toHaveBeenCalledTimes(2));
  live.onDocs(docs([]));
  await synced();
});
