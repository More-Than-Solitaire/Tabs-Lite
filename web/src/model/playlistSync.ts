/**
 * The decision logic for syncing playlists with the account's Firestore copy
 * (`playlists/{syncId}`), ported from the app's `PlaylistSync.kt` so web and Android reconcile the
 * same way. Pure: `account/sync.ts` carries out the actions.
 *
 * Each playlist is compared three ways: the local copy, the remote copy, and the content both had
 * the last time they were in sync (its hash and a copy). Whichever side differs from that hash
 * changed since; if both did, they're merged against that last-synced copy (`merge`), so a removal
 * or reorder on either side isn't undone.
 */
import { isObject, str } from './parse';
import { FAVORITES_ID } from './playlists';
import { sha256Hex } from './sha256';

/** What `plan`'s `rejectedHashes` holds for a playlist whose deletion the account refused. */
export const DELETION = 'deleted';

export interface SyncEntry {
  tabId: string;
  transpose: number;
  dateAdded: number;
}

export interface Content {
  title: string;
  description: string;
  entries: SyncEntry[];
}

/** Hash of everything that's synced (not dateAdded). Same algorithm as the app, so hashes match. */
export function contentHash(content: Content): string {
  let canonical = content.title + '\u0000' + content.description;
  for (const e of content.entries) canonical += '\u0000' + e.tabId + '|' + e.transpose;
  return sha256Hex(canonical);
}

/** Favorites' title and description aren't synced (fixed text that differs between versions). */
export function contentOf(syncId: string, title: string, description: string, entries: SyncEntry[]): Content {
  return syncId === FAVORITES_ID ? { title: '', description: '', entries } : { title, description, entries };
}

export interface LocalPlaylist {
  syncId: string;
  dateCreated: number;
  content: Content;
}

export interface RemotePlaylist {
  syncId: string;
  dateCreated: number;
  deleted: boolean;
  content: Content;
}

export type Action =
  | { kind: 'upload'; syncId: string; playlist: LocalPlaylist }
  | { kind: 'applyRemote'; syncId: string; playlist: RemotePlaylist }
  | { kind: 'merge'; syncId: string; dateCreated: number; merged: Content }
  | { kind: 'deleteLocal'; syncId: string }
  // the sync state is kept until the account has the tombstone ('forget'), so a refused deletion
  // isn't mistaken for a playlist never downloaded
  | { kind: 'uploadDeletion'; syncId: string }
  | { kind: 'markSynced'; syncId: string; content: Content }
  | { kind: 'forget'; syncId: string };

/**
 * What to do for every playlist on either side.
 *
 * @param rejectedHashes The content the account last refused to save, as its hash by sync ID
 * (`DELETION` for a refused deletion), which isn't written again until the playlist changes
 * @param lastSyncedContents The content each playlist had when last in sync, the base of a merge
 */
export function plan(
  local: LocalPlaylist[],
  remote: RemotePlaylist[],
  lastSyncedHashes: Record<string, string>,
  rejectedHashes: Record<string, string> = {},
  lastSyncedContents: Record<string, Content> = {},
): Action[] {
  const localById = new Map(local.map((p) => [p.syncId, p]));
  const remoteById = new Map(remote.map((p) => [p.syncId, p]));
  const ids = [...new Set([...localById.keys(), ...remoteById.keys(), ...Object.keys(lastSyncedHashes)])].sort();
  return ids
    .map((id) => decide(id, localById.get(id), remoteById.get(id), lastSyncedHashes[id], lastSyncedContents[id]))
    .filter((a): a is Action => a !== null)
    .filter((a) => {
      const written = writtenHash(a);
      return written === null || written !== rejectedHashes[a.syncId];
    });
}

/** The playlists whose content changed here between `planned` and `now`, e.g. while a sync was waiting for the network. */
export function changedSince(planned: LocalPlaylist[], now: LocalPlaylist[]): Set<string> {
  const before = new Map(planned.map((p) => [p.syncId, contentHash(p.content)]));
  const after = new Map(now.map((p) => [p.syncId, contentHash(p.content)]));
  return new Set([...before.keys(), ...after.keys()].filter((id) => before.get(id) !== after.get(id)));
}

/** Whether an action changes the playlist here. */
export function changesLocal(action: Action): boolean {
  return action.kind === 'applyRemote' || action.kind === 'merge' || action.kind === 'deleteLocal';
}

/** The content hash an action writes to the account (`DELETION` for a tombstone), or null. */
export function writtenHash(action: Action): string | null {
  switch (action.kind) {
    case 'upload':
      return contentHash(action.playlist.content);
    case 'merge':
      return contentHash(action.merged);
    case 'uploadDeletion':
      return DELETION;
    case 'applyRemote':
    case 'deleteLocal':
    case 'markSynced':
    case 'forget':
      return null;
  }
}

export function decide(
  syncId: string,
  local: LocalPlaylist | undefined,
  remote: RemotePlaylist | undefined,
  lastSyncedHash: string | undefined,
  lastSynced?: Content,
): Action | null {
  const liveRemote = remote && !remote.deleted ? remote : undefined;

  // only here
  if (local && !remote) {
    // Synced before and unchanged since: deleted elsewhere, and its tombstone has since been cleaned up (the backend
    // deletes them after 90 days), so it's deleted here too. New, or edited here since: uploading never loses anything.
    if (lastSyncedHash !== undefined && contentHash(local.content) === lastSyncedHash && syncId !== FAVORITES_ID) {
      return { kind: 'deleteLocal', syncId };
    }
    return { kind: 'upload', syncId, playlist: local };
  }

  // only in the account
  if (!local && liveRemote) {
    if (lastSyncedHash === undefined) return { kind: 'applyRemote', syncId, playlist: liveRemote }; // new from another device
    if (contentHash(liveRemote.content) === lastSyncedHash) return { kind: 'uploadDeletion', syncId }; // deleted here
    return { kind: 'applyRemote', syncId, playlist: liveRemote }; // deleted here but edited elsewhere since
  }

  // deleted in the account
  if (remote && remote.deleted) {
    if (!local) return lastSyncedHash !== undefined ? { kind: 'forget', syncId } : null;
    if (syncId === FAVORITES_ID) return { kind: 'upload', syncId, playlist: local };
    if (contentHash(local.content) === lastSyncedHash) return { kind: 'deleteLocal', syncId };
    return { kind: 'upload', syncId, playlist: local }; // edited here after the other device deleted it
  }

  if (!local || !liveRemote) return lastSyncedHash !== undefined ? { kind: 'forget', syncId } : null;

  const localHash = contentHash(local.content);
  const remoteHash = contentHash(liveRemote.content);
  if (localHash === remoteHash) return lastSyncedHash === localHash ? null : { kind: 'markSynced', syncId, content: local.content };
  const localChanged = localHash !== lastSyncedHash;
  const remoteChanged = remoteHash !== lastSyncedHash;
  if (localChanged && !remoteChanged) return { kind: 'upload', syncId, playlist: local };
  if (!localChanged && remoteChanged) return { kind: 'applyRemote', syncId, playlist: liveRemote };
  const base = lastSynced && contentHash(lastSynced) === lastSyncedHash ? lastSynced : undefined;
  return { kind: 'merge', syncId, dateCreated: Math.min(local.dateCreated, liveRemote.dateCreated), merged: merge(local.content, liveRemote.content, base) };
}

/**
 * Combine two edited copies of a playlist, `base` being what both had when last in sync, keeping
 * each side's changes since: an entry either side added is kept and one either side removed stays
 * removed (an entry is a tab's first, second, ... occurrence); a transpose, title or description
 * changed on one side takes that side's value (both: this device's); if only this device
 * reordered, its order is kept, otherwise the account's, with the other side's additions at the
 * end. Without a base nothing counts as removed: the account's order, then entries only this
 * device has, with this device's title and description.
 */
export function merge(local: Content, remote: Content, base?: Content): Content {
  const baseEntries = base ? byKey(base) : new Map<string, SyncEntry>();
  const localEntries = byKey(local);
  const remoteEntries = byKey(remote);
  const kept = (key: string) => (localEntries.has(key) && remoteEntries.has(key)) || !baseEntries.has(key);

  const localReordered = base !== undefined && reordered(localEntries, baseEntries);
  const remoteReordered = base !== undefined && reordered(remoteEntries, baseEntries);
  const [first, second] = localReordered && !remoteReordered ? [localEntries, remoteEntries] : [remoteEntries, localEntries];
  const order = [...[...first.keys()].filter(kept), ...[...second.keys()].filter((key) => !first.has(key) && kept(key))];

  const entries = order.map((key) => {
    const here = localEntries.get(key);
    const there = remoteEntries.get(key);
    if (!here) return there!;
    if (!there) return here;
    return { ...here, transpose: pick(baseEntries.get(key)?.transpose, here.transpose, there.transpose) };
  });
  return { title: pick(base?.title, local.title, remote.title), description: pick(base?.description, local.description, remote.description), entries };
}

/** Entries by tab and occurrence (`tabId\u0000n`), in order */
function byKey(content: Content): Map<string, SyncEntry> {
  const seen = new Map<string, number>();
  const entries = new Map<string, SyncEntry>();
  for (const entry of content.entries) {
    const occurrence = seen.get(entry.tabId) ?? 0;
    seen.set(entry.tabId, occurrence + 1);
    entries.set(entry.tabId + '\u0000' + occurrence, entry);
  }
  return entries;
}

/** Whether the entries `side` kept from `base` are in a different order than in `base` */
function reordered(side: Map<string, SyncEntry>, base: Map<string, SyncEntry>): boolean {
  const inSide = [...side.keys()].filter((key) => base.has(key));
  const inBase = [...base.keys()].filter((key) => side.has(key));
  return inSide.some((key, i) => key !== inBase[i]);
}

/** This device's value, unless only the account changed it since `base` */
function pick<T>(base: T | undefined, local: T, remote: T): T {
  return base !== undefined && local === base ? remote : local;
}

/** A playlist's sync state with one account */
export interface SyncedState {
  syncId: string;
  hash: string;
  content?: Content;
}

/**
 * A playlist's sync state with an account this browser switched away from. `localSyncId` is the
 * ID the playlist has here now (kept up to date as it changes), or null if it had already been
 * deleted here when the browser left the account; `hash` is null if it hadn't been in sync yet.
 */
export interface SavedState {
  syncId: string;
  localSyncId: string | null;
  hash: string | null;
  content?: Content;
}

export interface AccountSwitch {
  /** The new ID of each local playlist, by its current one. Other accounts' saved localSyncIds must follow. */
  renames: Record<string, string>;
  /** The sync states to sync the new account from */
  syncStates: SyncedState[];
  /** The previous account's sync states, with the playlists' new IDs, to keep until it's back */
  saved: SavedState[];
}

/**
 * Switch syncing from one account to another, as the app's `PlaylistSync.switchAccount`: the
 * playlists here are one library, merged into whichever account is signed in. Each account has its
 * own IDs for them (document IDs belong to one account); leaving an account saves its sync states
 * and IDs, and returning restores them, so its copies match up with the playlists here again
 * instead of being downloaded as new ones. A playlist of the returning account deleted here while
 * another account was signed in is downloaded again rather than deleted from it; one deleted
 * before leaving keeps its sync state, so its deletion is still sent.
 */
export function switchAccount(localSyncIds: string[], current: SyncedState[], returning: SavedState[], newId: () => string): AccountSwitch {
  const here = new Set([...localSyncIds, FAVORITES_ID]);

  // every new ID differs from every current one, so the playlists can be renamed one at a time
  const returningIds = new Map(returning.filter((s) => s.localSyncId !== null).map((s) => [s.localSyncId!, s.syncId]));
  const taken = new Set(here);
  const renames: Record<string, string> = {};
  for (const id of localSyncIds) {
    const restored = returningIds.get(id);
    let next = restored !== undefined && (!taken.has(restored) || restored === id) ? restored : newId();
    while (next !== restored && taken.has(next)) next = newId();
    taken.add(next);
    renames[id] = next;
  }
  const renamed = (id: string) => renames[id] ?? id;

  const synced = new Set(current.map((s) => s.syncId));
  const saved: SavedState[] = [
    ...current.map((s) => ({ syncId: s.syncId, localSyncId: here.has(s.syncId) ? renamed(s.syncId) : null, hash: s.hash, content: s.content })),
    ...localSyncIds.filter((id) => !synced.has(id)).map((id) => ({ syncId: id, localSyncId: renamed(id), hash: null })),
  ];

  const syncStates = returning
    .filter((s) => s.hash !== null && (s.localSyncId === null || here.has(s.localSyncId)))
    .map((s) => ({ syncId: s.syncId, hash: s.hash!, content: s.content }));
  return { renames, syncStates, saved };
}

/** What a browser remembers between syncs. */
export interface SyncState {
  /** The account these belong to */
  uid: string;
  /** Content hash each playlist had when it was last in sync, by sync ID */
  hashes: Record<string, string>;
  /** The content each playlist had when it was last in sync, by sync ID: the base of a merge */
  contents?: Record<string, Content>;
  lastSynced?: number;
  /** The sync states of accounts this browser switched away from, by uid (see `switchAccount`) */
  saved?: Record<string, SavedState[]>;
}

/**
 * Reads a stored sync state, dropping whatever doesn't have the expected shape. Null if it names no
 * account, which makes the next sync a first sync.
 */
export function parseSyncState(value: unknown): SyncState | null {
  if (!isObject(value) || typeof value.uid !== 'string' || !value.uid) return null;
  const state: SyncState = { uid: value.uid, hashes: {} };
  for (const [syncId, hash] of entriesOf(value.hashes)) if (typeof hash === 'string') state.hashes[syncId] = hash;
  const contents = entriesOf(value.contents).flatMap(([syncId, content]) => (isObject(content) ? [[syncId, parseContent(content)] as const] : []));
  if (contents.length) state.contents = Object.fromEntries(contents);
  if (typeof value.lastSynced === 'number') state.lastSynced = value.lastSynced;
  if (isObject(value.saved)) {
    state.saved = Object.fromEntries(
      entriesOf(value.saved).map(([uid, states]) => [uid, (Array.isArray(states) ? states : []).flatMap((s: unknown) => parseSavedState(s) ?? [])]),
    );
  }
  return state;
}

const entriesOf = (value: unknown): [string, unknown][] => (isObject(value) ? Object.entries(value) : []);

function parseContent(value: Record<string, unknown>): Content {
  const entries: unknown[] = Array.isArray(value.entries) ? value.entries : [];
  return {
    title: str(value.title),
    description: str(value.description),
    entries: entries.flatMap((e) =>
      isObject(e) && typeof e.tabId === 'string' ? [{ tabId: e.tabId, transpose: Number(e.transpose) || 0, dateAdded: Number(e.dateAdded) || 0 }] : [],
    ),
  };
}

function parseSavedState(value: unknown): SavedState | null {
  if (!isObject(value) || typeof value.syncId !== 'string') return null;
  return {
    syncId: value.syncId,
    localSyncId: typeof value.localSyncId === 'string' ? value.localSyncId : null,
    hash: typeof value.hash === 'string' ? value.hash : null,
    ...(isObject(value.content) ? { content: parseContent(value.content) } : {}),
  };
}
