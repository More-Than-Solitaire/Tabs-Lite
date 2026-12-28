/**
 * How a tag is stored in its `tags/{uid}/items/{id}` document, ported from the app's `RemoteTags`, so keep them in step:
 * { name, color, dateCreated, updatedAt, deleted, entries: [{ tabId, dateAdded }] }. To sync, a tag is a playlist without
 * transposes, whose title is its name and whose description is its color, so a change of either is merged as a playlist's is.
 */
import { isObject, str } from './parse';
import type { Content, RemotePlaylist, SyncEntry } from './playlistSync';
import { DEFAULT_TAG_COLOR, parseTagColor } from './tagColors';

/** Most live tags read from an account; one with this many stops syncing */
export const MAX_SYNCED_TAGS = 1000;

/** A tombstone's name, as the rules don't allow an empty one */
const DELETED_NAME = '-';

/** The collection of `uid`'s tags */
export const tagsCollection = (uid: string) => `tags/${uid}/items`;

/** What's compared and synced of a tag called `name` with the color `color`. The songs are a set, so they're ordered by ID to be the same on every device. */
export function contentOf(name: string, color: string, entries: readonly SyncEntry[]): Content {
  const byId = new Map<string, SyncEntry>();
  for (const e of entries) if (!byId.has(e.tabId)) byId.set(e.tabId, { ...e, transpose: 0 });
  // by code unit, as Kotlin compares them
  return { title: name, description: color, entries: [...byId.values()].sort((a, b) => (a.tabId < b.tabId ? -1 : 1)) };
}

/** The color of the tag with `content`, or the default if what's there can't be read */
export const colorOf = (content: Content) => parseTagColor(content.description) ?? DEFAULT_TAG_COLOR;

/** The fields to merge into the tag's document; the caller adds `updatedAt` */
export function tagDocument(dateCreated: number, content: Content): Record<string, unknown> {
  return { name: content.title, color: colorOf(content), dateCreated, deleted: false, entries: content.entries.map(({ tabId, dateAdded }) => ({ tabId, dateAdded })) };
}

/** What's left of a deleted tag */
export const tagTombstone = (): Record<string, unknown> => ({ name: DELETED_NAME, deleted: true, entries: [] });

/** The tag `syncId` from its document's fields; songs without a tab ID are left out */
export function parseRemoteTag(syncId: string, data: Record<string, unknown>): RemotePlaylist {
  const entries = (Array.isArray(data.entries) ? data.entries : []).flatMap((e: unknown) =>
    isObject(e) && typeof e.tabId === 'string' ? [{ tabId: e.tabId, transpose: 0, dateAdded: Number(e.dateAdded) || 0 }] : [],
  );
  return { syncId, dateCreated: Number(data.dateCreated) || 0, deleted: data.deleted === true, content: contentOf(str(data.name), parseTagColor(data.color) ?? DEFAULT_TAG_COLOR, entries) };
}
