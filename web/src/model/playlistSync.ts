/**
 * The decision logic for syncing playlists with the account's Firestore copy
 * (`users/{uid}/playlists/{syncId}`), ported from the app's `PlaylistSync.kt` so web and Android
 * reconcile the same way. Pure: `store/accountSync.ts` carries out the actions.
 *
 * Each playlist is compared three ways: the local copy, the remote copy, and the content hash both
 * had the last time they were in sync. Whichever side differs from that hash changed since; if both
 * did, they're merged rather than one overwriting the other.
 */
import { sha256Hex } from './sha256';

export const FAVORITES_SYNC_ID = 'favorites';
/** The app's Popular playlist; never synced. */
export const TOP_TABS_SYNC_ID = 'top-tabs';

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
  return syncId === FAVORITES_SYNC_ID ? { title: '', description: '', entries } : { title, description, entries };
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
  | { kind: 'uploadDeletion'; syncId: string }
  | { kind: 'markSynced'; syncId: string; hash: string }
  | { kind: 'forget'; syncId: string };

export function plan(local: LocalPlaylist[], remote: RemotePlaylist[], lastSyncedHashes: Record<string, string>): Action[] {
  const localById = new Map(local.map((p) => [p.syncId, p]));
  const remoteById = new Map(remote.map((p) => [p.syncId, p]));
  const ids = [...new Set([...localById.keys(), ...remoteById.keys(), ...Object.keys(lastSyncedHashes)])].sort();
  return ids.map((id) => decide(id, localById.get(id), remoteById.get(id), lastSyncedHashes[id])).filter((a): a is Action => a !== null);
}

export function decide(syncId: string, local: LocalPlaylist | undefined, remote: RemotePlaylist | undefined, lastSyncedHash: string | undefined): Action | null {
  const liveRemote = remote && !remote.deleted ? remote : undefined;

  // only here: new, or the account lost its copy. Uploading never loses anything.
  if (local && !remote) return { kind: 'upload', syncId, playlist: local };

  // only in the account
  if (!local && liveRemote) {
    if (lastSyncedHash === undefined) return { kind: 'applyRemote', syncId, playlist: liveRemote }; // new from another device
    if (contentHash(liveRemote.content) === lastSyncedHash) return { kind: 'uploadDeletion', syncId }; // deleted here
    return { kind: 'applyRemote', syncId, playlist: liveRemote }; // deleted here but edited elsewhere since
  }

  // deleted in the account
  if (remote && remote.deleted) {
    if (!local) return lastSyncedHash !== undefined ? { kind: 'forget', syncId } : null;
    if (syncId === FAVORITES_SYNC_ID) return { kind: 'upload', syncId, playlist: local };
    if (contentHash(local.content) === lastSyncedHash) return { kind: 'deleteLocal', syncId };
    return { kind: 'upload', syncId, playlist: local }; // edited here after the other device deleted it
  }

  if (!local || !liveRemote) return lastSyncedHash !== undefined ? { kind: 'forget', syncId } : null;

  const localHash = contentHash(local.content);
  const remoteHash = contentHash(liveRemote.content);
  if (localHash === remoteHash) return lastSyncedHash === localHash ? null : { kind: 'markSynced', syncId, hash: localHash };
  const localChanged = localHash !== lastSyncedHash;
  const remoteChanged = remoteHash !== lastSyncedHash;
  if (localChanged && !remoteChanged) return { kind: 'upload', syncId, playlist: local };
  if (!localChanged && remoteChanged) return { kind: 'applyRemote', syncId, playlist: liveRemote };
  return { kind: 'merge', syncId, dateCreated: Math.min(local.dateCreated, liveRemote.dateCreated), merged: merge(local.content, liveRemote.content) };
}

/** The account's order, then entries only this device has; this device's title and description win. */
export function merge(local: Content, remote: Content): Content {
  const remoteIds = new Set(remote.entries.map((e) => e.tabId));
  return { title: local.title, description: local.description, entries: [...remote.entries, ...local.entries.filter((e) => !remoteIds.has(e.tabId))] };
}
