import { describe, expect, it } from 'vitest';
import { contentHash, contentOf, decide, FAVORITES_SYNC_ID, merge, plan, type Content, type SyncEntry } from '../src/model/playlistSync';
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
    expect(hash(contentOf(FAVORITES_SYNC_ID, 'Favorites', 'old', entries))).toBe(hash(contentOf(FAVORITES_SYNC_ID, 'Favorites', 'new', entries)));
    expect(contentOf('p1', 'My list', 'd', entries).title).toBe('My list');
  });
});

describe('decide', () => {
  it('uploads new and missing local playlists', () => {
    const p = local(content(['a']));
    expect(decide('p1', p, undefined, undefined)).toEqual({ kind: 'upload', syncId: 'p1', playlist: p });
    expect(decide('p1', p, undefined, 'old-hash')).toEqual({ kind: 'upload', syncId: 'p1', playlist: p });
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
    const fav = local(content(['a']), FAVORITES_SYNC_ID);
    expect(decide(FAVORITES_SYNC_ID, fav, remote(empty, FAVORITES_SYNC_ID, true), hash(fav.content))).toEqual({
      kind: 'upload',
      syncId: FAVORITES_SYNC_ID,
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
    expect(decide('p1', local(synced), remote(synced), undefined)).toEqual({ kind: 'markSynced', syncId: 'p1', hash: hash(synced) });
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
