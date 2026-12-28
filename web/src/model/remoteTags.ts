/**
 * How a tag is stored in its `tags/{uid}/items/{id}` document, ported from the app's `RemoteTags`, so keep them in step:
 * { name, dateCreated, updatedAt, deleted, entries: [{ tabId, dateAdded }] }. To sync, a tag is a playlist without a description or
 * transposes, whose title is its name.
 */
import { isObject, str } from './parse';
import type { Content, RemotePlaylist, SyncEntry } from './playlistSync';

/** Most live tags read from an account; one with this many stops syncing */
export const MAX_SYNCED_TAGS = 1000;

/** A tombstone's name, as the rules don't allow an empty one */
const DELETED_NAME = '-';

/** The collection of `uid`'s tags */
export const tagsCollection = (uid: string) => `tags/${uid}/items`;

/** What's compared and synced of a tag called `name`. The songs are a set, so they're ordered by ID to be the same on every device. */
export function contentOf(name: string, entries: readonly SyncEntry[]): Content {
  const byId = new Map<string, SyncEntry>();
  for (const e of entries) if (!byId.has(e.tabId)) byId.set(e.tabId, { ...e, transpose: 0 });
  // by code unit, as Kotlin compares them
  return { title: name, description: '', entries: [...byId.values()].sort((a, b) => (a.tabId < b.tabId ? -1 : 1)) };
}

/** The fields to merge into the tag's document; the caller adds `updatedAt` */
export function tagDocument(dateCreated: number, content: Content): Record<string, unknown> {
  return { name: content.title, dateCreated, deleted: false, entries: content.entries.map(({ tabId, dateAdded }) => ({ tabId, dateAdded })) };
}

/** What's left of a deleted tag */
export const tagTombstone = (): Record<string, unknown> => ({ name: DELETED_NAME, deleted: true, entries: [] });

/** The tag `syncId` from its document's fields; songs without a tab ID are left out */
export function parseRemoteTag(syncId: string, data: Record<string, unknown>): RemotePlaylist {
  const entries = (Array.isArray(data.entries) ? data.entries : []).flatMap((e: unknown) =>
    isObject(e) && typeof e.tabId === 'string' ? [{ tabId: e.tabId, transpose: 0, dateAdded: Number(e.dateAdded) || 0 }] : [],
  );
  return { syncId, dateCreated: Number(data.dateCreated) || 0, deleted: data.deleted === true, content: contentOf(str(data.name), entries) };
}
