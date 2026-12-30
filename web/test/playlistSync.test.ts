import { describe, expect, it } from 'vitest';
import { FAVORITES_ID } from '../src/model/playlists';
import {
  changedSince,
  contentHash,
  contentOf,
  decide,
  DELETION,
  merge,
  parseSyncState,
  plan,
  switchAccount,
  type Content,
  type SyncEntry,
  type SyncedState,
  type SyncState,
} from '../src/model/playlistSync';
import { sha256Hex } from '../src/model/sha256';

// Ported from the app's PlaylistSyncTest.kt
const entry = (tabId: string, transpose = 0, dateAdded = 1): SyncEntry => ({ tabId, transpose, dateAdded });
const content = (tabIds: string[], title = 'Title', description = ''): Content => ({ title, description, entries: tabIds.map((t) => entry(t)) });
const local = (c: Content, syncId = 'p1', dateCreated = 100) => ({ syncId, dateCreated, content: c });
const remote = (c: Content, syncId = 'p1', deleted = false, dateCreated = 100) => ({ syncId, dateCreated, deleted, content: c });
const empty: Content = { title: '', description: '', entries: [] };
const hash = contentHash;

describe('sha256', () => {
  it('matches known digests', () => {
    expect(sha256Hex('')).toBe('e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855');
    expect(sha256Hex('abc')).toBe('ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad');
    expect(sha256Hex('a'.repeat(1000))).toBe('41edece42d63e8d9bf515a9ba6932e1c20cbc9f5a5d134645adb5db1b9737ea3');
  });

  it('matches Web Crypto at block boundaries and for non-ASCII text', async () => {
    for (const text of ['x'.repeat(55), 'x'.repeat(56), 'x'.repeat(64), 'Été ♯ 7567-1\u0000Title|2', '🎸'.repeat(40)]) {
      const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(text));
      const expected = [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, '0')).join('');
      expect(sha256Hex(text)).toBe(expected);
    }
  });
});

describe('content hash', () => {
  it('is stable and ignores dateAdded', () => {
    expect(hash(content(['a', 'b']))).toBe(hash(content(['a', 'b'])));
    expect(hash({ title: 'T', description: '', entries: [entry('a', 0, 1)] })).toBe(hash({ title: 'T', description: '', entries: [entry('a', 0, 999)] }));
  });

  it('changes with order, transpose, title and description', () => {
    const base = hash(content(['a', 'b']));
    expect(hash(content(['b', 'a']))).not.toBe(base);
    expect(hash({ title: 'Title', description: '', entries: [entry('a', 2), entry('b')] })).not.toBe(base);
    expect(hash(content(['a', 'b'], 'Other'))).not.toBe(base);
    expect(hash(content(['a', 'b'], 'Title', 'desc'))).not.toBe(base);
  });

  it("can't be fooled by field boundaries", () => {
    expect(hash(content([], 'ab', 'c'))).not.toBe(hash(content([], 'a', 'bc')));
    expect(hash(content(['a|1']))).not.toBe(hash({ title: 'Title', description: '', entries: [entry('a', 1)] }));
  });

  it("doesn't sync Favorites' title and description", () => {
    const entries = [entry('a')];
    expect(hash(contentOf(FAVORITES_ID, 'Favorites', 'old', entries))).toBe(hash(contentOf(FAVORITES_ID, 'Favorites', 'new', entries)));
    expect(contentOf('p1', 'My list', 'd', entries).title).toBe('My list');
  });
});

describe('decide', () => {
  it('uploads new and missing local playlists', () => {
    const p = local(content(['a']));
    expect(decide('p1', p, undefined, undefined)).toEqual({ kind: 'upload', syncId: 'p1', playlist: p });
    expect(decide('p1', p, undefined, 'old-hash')).toEqual({ kind: 'upload', syncId: 'p1', playlist: p });
  });

  it('uploads a playlist missing from the account even if it was synced before and is unchanged', () => {
    // tombstones are kept, so missing means not uploaded (or lost), never deleted
    const p = local(content(['a']));
    expect(decide('p1', p, undefined, contentHash(p.content))).toEqual({ kind: 'upload', syncId: 'p1', playlist: p });
    const favorites = local(content(['a']), FAVORITES_ID);
    expect(decide(FAVORITES_ID, favorites, undefined, contentHash(favorites.content))).toEqual({ kind: 'upload', syncId: FAVORITES_ID, playlist: favorites });
  });

  it('downloads new remote playlists', () => {
    const p = remote(content(['a']));
    expect(decide('p1', undefined, p, undefined)).toEqual({ kind: 'applyRemote', syncId: 'p1', playlist: p });
  });

  it('handles deletions here', () => {
    const p = remote(content(['a']));
    expect(decide('p1', undefined, p, hash(p.content))).toEqual({ kind: 'uploadDeletion', syncId: 'p1' });
    const edited = remote(content(['a', 'b']));
    expect(decide('p1', undefined, edited, hash(content(['a'])))).toEqual({ kind: 'applyRemote', syncId: 'p1', playlist: edited });
  });

  it('handles deletions elsewhere', () => {
    const synced = content(['a']);
    expect(decide('p1', local(synced), remote(empty, 'p1', true), hash(synced))).toEqual({ kind: 'deleteLocal', syncId: 'p1' });
    const edited = local(content(['a', 'b']));
    expect(decide('p1', edited, remote(empty, 'p1', true), hash(content(['a'])))).toEqual({ kind: 'upload', syncId: 'p1', playlist: edited });
  });

  it('never deletes Favorites', () => {
    const fav = local(content(['a']), FAVORITES_ID);
    expect(decide(FAVORITES_ID, fav, remote(empty, FAVORITES_ID, true), hash(fav.content))).toEqual({
      kind: 'upload',
      syncId: FAVORITES_ID,
      playlist: fav,
    });
  });

  it('ignores and forgets tombstones', () => {
    expect(decide('p1', undefined, remote(empty, 'p1', true), undefined)).toBeNull();
    expect(decide('p1', undefined, remote(empty, 'p1', true), 'old-hash')).toEqual({ kind: 'forget', syncId: 'p1' });
    expect(decide('p1', undefined, undefined, 'old-hash')).toEqual({ kind: 'forget', syncId: 'p1' });
  });

  it('marks matching playlists synced', () => {
    const synced = content(['a']);
    expect(decide('p1', local(synced), remote(synced), hash(synced))).toBeNull();
    expect(decide('p1', local(synced), remote(synced), undefined)).toEqual({ kind: 'markSynced', syncId: 'p1', content: synced });
  });

  it('uploads local edits and downloads remote edits', () => {
    const editedLocal = local(content(['a', 'b']));
    expect(decide('p1', editedLocal, remote(content(['a'])), hash(content(['a'])))).toEqual({ kind: 'upload', syncId: 'p1', playlist: editedLocal });
    const editedRemote = remote(content(['a', 'b']));
    expect(decide('p1', local(content(['a'])), editedRemote, hash(content(['a'])))).toEqual({ kind: 'applyRemote', syncId: 'p1', playlist: editedRemote });
  });

  it('merges edits on both sides', () => {
    expect(decide('p1', local(content(['a', 'local']), 'p1', 50), remote(content(['a', 'remote'])), hash(content(['a'])))).toEqual({
      kind: 'merge',
      syncId: 'p1',
      dateCreated: 50,
      merged: content(['a', 'remote', 'local']),
    });
    expect(decide('p1', local(content(['a', 'b'])), remote(content(['b', 'c'])), undefined)).toEqual({
      kind: 'merge',
      syncId: 'p1',
      dateCreated: 100,
      merged: content(['b', 'c', 'a']),
    });
  });
});

describe('changedSince', () => {
  it('finds playlists edited, added or deleted since the sync was planned', () => {
    const planned = [local(content(['a']), 'same'), local(content(['a']), 'edited'), local(content(['a']), 'deleted')];
    const now = [local(content(['a']), 'same'), local(content(['a', 'b']), 'edited'), local(content([]), 'added')];
    expect([...changedSince(planned, now)].sort()).toEqual(['added', 'deleted', 'edited']);
  });
});

describe('plan and merge', () => {
  it('covers playlists on either side and in sync state', () => {
    const actions = plan([local(content(['a']), 'local-only')], [remote(content(['b']), 'remote-only')], { gone: 'old-hash' });
    expect(actions.map((a) => [a.syncId, a.kind])).toEqual([
      ['gone', 'forget'],
      ['local-only', 'upload'],
      ['remote-only', 'applyRemote'],
    ]);
  });

  it('keeps remote order, then local additions and the local title', () => {
    expect(merge(content(['x', 'a', 'y'], 'Local', 'local desc'), content(['b', 'a'], 'Remote', 'remote desc'))).toEqual(
      content(['b', 'a', 'x', 'y'], 'Local', 'local desc'),
    );
    expect(merge(content(['a', 'b']), content(['c'])).entries.map((e) => e.tabId)).toEqual(['c', 'a', 'b']);
  });
});

const ids = (t: Content) => t.entries.map((e) => e.tabId);

describe('three-way merge', () => {
  it('keeps a song removed on either side removed', () => {
    expect(ids(merge(content(['a', 'c']), content(['a', 'b', 'c', 'd']), content(['a', 'b', 'c'])))).toEqual(['a', 'c', 'd']);
    expect(ids(merge(content(['a', 'b', 'c', 'd']), content(['a', 'c']), content(['a', 'b', 'c'])))).toEqual(['a', 'c', 'd']);
  });

  it('keeps a reorder made on either side', () => {
    expect(ids(merge(content(['c', 'a', 'b']), content(['a', 'b', 'c', 'd']), content(['a', 'b', 'c'])))).toEqual(['c', 'a', 'b', 'd']);
    expect(ids(merge(content(['a', 'b', 'c', 'd']), content(['c', 'b', 'a']), content(['a', 'b', 'c'])))).toEqual(['c', 'b', 'a', 'd']);
    // reordered on both: the account's order
    expect(ids(merge(content(['b', 'a', 'c']), content(['c', 'a', 'b']), content(['a', 'b', 'c'])))).toEqual(['c', 'a', 'b']);
  });

  it('keeps a transpose made on either side', () => {
    const t = (tabIds: [string, number][]): Content => ({ title: 'Title', description: '', entries: tabIds.map(([id, transpose]) => entry(id, transpose)) });
    expect(merge(t([['a', 2], ['b', 0]]), content(['a', 'b', 'c']), content(['a', 'b']))).toEqual(t([['a', 2], ['b', 0], ['c', 0]]));
    expect(merge(content(['a', 'b', 'c']), t([['a', -3], ['b', 0]]), content(['a', 'b']))).toEqual(t([['a', -3], ['b', 0], ['c', 0]]));
  });

  it('keeps a title changed only elsewhere', () => {
    expect(merge(content(['a', 'b']), content(['a'], 'Renamed', 'new'), content(['a']))).toEqual(content(['a', 'b'], 'Renamed', 'new'));
  });

  it('removes one of a song that is in a playlist twice', () => {
    expect(ids(merge(content(['a']), content(['a', 'a', 'b']), content(['a', 'a'])))).toEqual(['a', 'b']);
  });

  it('merges against what was last synced, when it matches the hash', () => {
    const synced = content(['a', 'b', 'c']);
    expect(decide('p1', local(content(['a', 'c'])), remote(content(['c', 'b', 'a', 'd'])), hash(synced), synced)).toEqual({
      kind: 'merge',
      syncId: 'p1',
      dateCreated: 100,
      merged: content(['c', 'a', 'd']),
    });
    expect(decide('p1', local(content(['a', 'c'])), remote(content(['a', 'b', 'c', 'd'])), hash(content(['x'])), synced)).toEqual({
      kind: 'merge',
      syncId: 'p1',
      dateCreated: 100,
      merged: content(['a', 'b', 'c', 'd']),
    });
  });

  it("doesn't undo a removal the account refused when it later merges", () => {
    const synced = content(['a', 'b']);
    const refused = { p1: hash(content(['a'])) };
    expect(plan([local(content(['a']))], [remote(synced)], { p1: hash(synced) }, refused, { p1: synced })).toEqual([]);
    expect(plan([local(content(['a']))], [remote(content(['a', 'b', 'c']))], { p1: hash(synced) }, refused, { p1: synced })).toEqual([
      { kind: 'merge', syncId: 'p1', dateCreated: 100, merged: content(['a', 'c']) },
    ]);
  });
});

describe('content the account refuses', () => {
  it("isn't uploaded again when the account's copy is rolled back", () => {
    // the account refused to save "a"; rolling the write back left it without the playlist
    const refused = content(['a']);
    expect(plan([local(refused)], [], {}, { p1: hash(refused) })).toEqual([]);
  });

  it('is uploaded again once the playlist changes', () => {
    const changed = local(content(['a', 'b']));
    expect(plan([changed], [], {}, { p1: hash(content(['a'])) })).toEqual([{ kind: 'upload', syncId: 'p1', playlist: changed }]);
  });

  it("isn't merged again", () => {
    const merged = content(['b', 'a']);
    expect(plan([local(content(['a']))], [remote(content(['b']))], { p1: hash(content([])) }, { p1: hash(merged) })).toEqual([]);
  });

  it("doesn't hold back other playlists", () => {
    const refused = content(['a']);
    const actions = plan([local(refused, 'p1'), local(refused, 'p2')], [remote(content(['b']), 'p3')], {}, { p1: hash(refused) });
    expect(actions.map((a) => a.syncId)).toEqual(['p2', 'p3']);
  });
});

describe('deletions the account refuses', () => {
  it("don't bring the playlist back, and are sent again later", () => {
    const synced = content(['a']);
    expect(plan([], [remote(synced)], { p1: hash(synced) }, { p1: DELETION })).toEqual([]);
    expect(plan([], [remote(synced)], { p1: hash(synced) })).toEqual([{ kind: 'uploadDeletion', syncId: 'p1' }]);
    expect(plan([], [remote(empty, 'p1', true)], { p1: hash(synced) })).toEqual([{ kind: 'forget', syncId: 'p1' }]);
  });
});

describe('switching accounts', () => {
  const state = (syncId: string, c: Content): SyncedState => ({ syncId, hash: hash(c), content: c });
  const newIds = (...list: string[]) => () => {
    const next = list.shift();
    if (next === undefined) throw new Error('no more IDs');
    return next;
  };

  it("doesn't duplicate playlists when switching to another account and back", () => {
    const roadTrip = content(['a', 'b'], 'Road trip');
    const gig = content(['c'], 'Gig');
    const favorites = content(['f'], '');

    const toB = switchAccount(['a1'], [state('a1', roadTrip), state(FAVORITES_ID, favorites)], [], newIds('b1'));
    expect(toB.renames).toEqual({ a1: 'b1' });
    expect(toB.syncStates).toEqual([]);
    expect(plan([local(roadTrip, 'b1')], [remote(gig, 'b2')], {}).map((a) => [a.syncId, a.kind])).toEqual([
      ['b1', 'upload'],
      ['b2', 'applyRemote'],
    ]);

    const toA = switchAccount(['b1', 'b2'], [state('b1', roadTrip), state('b2', gig)], toB.saved, newIds('c2'));
    expect(toA.renames).toEqual({ b1: 'a1', b2: 'c2' });
    expect(new Set(toA.syncStates)).toEqual(new Set([state('a1', roadTrip), state(FAVORITES_ID, favorites)]));
    const hashes = Object.fromEntries(toA.syncStates.map((s) => [s.syncId, s.hash]));
    const actions = plan(
      [local(roadTrip, 'a1'), local(gig, 'c2'), local(favorites, FAVORITES_ID)],
      [remote(roadTrip, 'a1'), remote(favorites, FAVORITES_ID)],
      hashes,
    );
    expect(actions).toEqual([{ kind: 'upload', syncId: 'c2', playlist: local(gig, 'c2') }]);

    expect(switchAccount(['a1', 'c2'], toA.syncStates, toA.saved, newIds()).renames).toEqual({ a1: 'b1', c2: 'b2' });
  });

  it("finds an account's IDs after switching through several", () => {
    const toB = switchAccount(['a1'], [], [], newIds('b1'));
    const toC = switchAccount(['b1'], [], [], newIds('c1'));
    const savedForA = toB.saved.map((s) => ({ ...s, localSyncId: s.localSyncId && (toC.renames[s.localSyncId] ?? s.localSyncId) }));
    expect(switchAccount(['c1'], [], savedForA, newIds()).renames).toEqual({ c1: 'a1' });
  });

  it('downloads again a playlist deleted while another account was signed in', () => {
    const roadTrip = content(['a'], 'Road trip');
    const toB = switchAccount(['a1'], [state('a1', roadTrip)], [], newIds('b1'));
    expect(switchAccount([], [], toB.saved, newIds()).syncStates).toEqual([]);
  });

  it('still sends a deletion not yet sent before switching', () => {
    const roadTrip = content(['a'], 'Road trip');
    const toB = switchAccount([], [state('a1', roadTrip)], [], newIds());
    const toA = switchAccount([], [], toB.saved, newIds());
    expect(toA.syncStates).toEqual([state('a1', roadTrip)]);
    expect(plan([], [remote(roadTrip, 'a1')], { a1: hash(roadTrip) })).toEqual([{ kind: 'uploadDeletion', syncId: 'a1' }]);
  });
});

describe('contentHash across platforms', () => {
  // Hashes are stored on each device and compared with the account's copy, so this must stay
  // byte-identical to the app's `PlaylistSync.Content.hash` (shared Kotlin). The expected value is
  // the SHA-256 of `title \0 description (\0 tabId|transpose)*`; a change here needs the same change there.
  it('hashes a known playlist to a known value', () => {
    const playlist: Content = {
      title: 'Road trip',
      description: 'For the drive',
      entries: [
        { tabId: '7567-1234', transpose: -2, dateAdded: 1 },
        { tabId: 'abc', transpose: 0, dateAdded: 2 },
      ],
    };
    expect(contentHash(playlist)).toBe('55177c1505e10ede6edd85bfc90697ec0e4ad621d1bfdb8537b7cf95d924a3e4');
  });
});

describe('parseSyncState', () => {
  const roadTrip: Content = { title: 'Road trip', description: '', entries: [{ tabId: 'a', transpose: 1, dateAdded: 5 }] };

  it('reads back what was stored', () => {
    const state: SyncState = {
      uid: 'u1',
      hashes: { p1: 'h1' },
      contents: { p1: roadTrip },
      lastSynced: 123,
      saved: { u2: [{ syncId: 'p2', localSyncId: 'p1', hash: null }, { syncId: 'p3', localSyncId: null, hash: 'h3', content: roadTrip }] },
    };
    expect(parseSyncState(JSON.parse(JSON.stringify(state)))).toEqual(state);
  });

  it('is a first sync when no account is named', () => {
    expect(parseSyncState(null)).toBeNull();
    expect(parseSyncState('u1')).toBeNull();
    expect(parseSyncState({ hashes: { p1: 'h1' } })).toBeNull();
  });

  it('drops whatever has the wrong shape', () => {
    expect(
      parseSyncState({
        uid: 'u1',
        hashes: { p1: 'h1', p2: 7 },
        contents: { p1: { title: 'T', entries: [{ tabId: 'a' }, { transpose: 2 }, null] }, p2: 'gone' },
        lastSynced: 'yesterday',
        saved: { u2: [{ localSyncId: 'x' }, { syncId: 'p9', hash: 4 }], u3: 'nothing' },
      }),
    ).toEqual({
      uid: 'u1',
      hashes: { p1: 'h1' },
      contents: { p1: { title: 'T', description: '', entries: [{ tabId: 'a', transpose: 0, dateAdded: 0 }] } },
      saved: { u2: [{ syncId: 'p9', localSyncId: null, hash: null }], u3: [] },
    });
    expect(parseSyncState({ uid: 'u1' })).toEqual({ uid: 'u1', hashes: {} });
  });
});
