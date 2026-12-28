/**
 * How a saved search is stored in its `savedSearches/{uid}/items/{id}` document, ported from the app's `RemoteSavedSearches`, so keep them
 * in step: { name, dateCreated, updatedAt, deleted, query, kinds, tags, recent }. To sync, a saved search is a playlist without songs, whose
 * title is its name and whose description is all it looks for.
 */
import { str } from './parse';
import { RECENTS } from './playHistory';
import { changesLocal, type Action, type Content, type LocalPlaylist, type RemotePlaylist } from './playlistSync';
import type { SavedSearch } from './searchDefinition';

/** Most live saved searches read from an account; one with this many stops syncing */
export const MAX_SYNCED_SEARCHES = 1000;

/** The collection of `uid`'s saved searches */
export const savedSearchesCollection = (uid: string) => `savedSearches/${uid}/items`;

/** What a saved search looks for, as its content's description */
interface Filters {
  query: string;
  kinds: string[];
  tags: string[];
  /** `opened`, `played` or empty */
  recent: string;
}

/** The kinds and tags are sets, so they're ordered to be the same on every device */
function contentWith(name: string, { query, kinds, tags, recent }: Filters): Content {
  const ordered = (values: string[]) => [...new Set(values)].sort();
  return { title: name, description: JSON.stringify({ query, kinds: ordered(kinds), tags: ordered(tags), recent }), entries: [] };
}

/** What's compared and synced of `search` */
export const contentOf = ({ name, query, kinds, tags, recent }: Pick<SavedSearch, 'name' | 'query' | 'kinds' | 'tags' | 'recent'>): Content =>
  contentWith(name ?? '', { query, kinds, tags, recent: recent ?? '' });

/** What `content`'s search looks for. `contentWith` wrote it, so it can be read. */
const filtersOf = (content: Content) => JSON.parse(content.description) as Filters;

/** The name of `content`'s search and what it looks for */
export function searchOf(content: Content): Pick<SavedSearch, 'name' | 'query' | 'kinds' | 'tags' | 'recent'> {
  const { query, kinds, tags, recent } = filtersOf(content);
  return { name: content.title || null, query, kinds, tags, recent: RECENTS.find((r) => r === recent) ?? null };
}

/** The fields to merge into the search's document; the caller adds `updatedAt` */
export const searchDocument = (dateCreated: number, content: Content): Record<string, unknown> => ({ name: content.title, dateCreated, deleted: false, ...filtersOf(content) });

/** What's left of a deleted saved search, with every field the rules need */
export const searchTombstone = (): Record<string, unknown> => ({ name: '', deleted: true, query: '', kinds: [], tags: [], recent: '' });

/** The saved search `syncId` from its document's fields */
export function parseRemoteSearch(syncId: string, data: Record<string, unknown>): RemotePlaylist {
  const texts = (value: unknown) => (Array.isArray(value) ? value : []).filter((v): v is string => typeof v === 'string');
  const filters = { query: str(data.query), kinds: texts(data.kinds), tags: texts(data.tags), recent: str(data.recent) };
  return { syncId, dateCreated: Number(data.dateCreated) || 0, deleted: data.deleted === true, content: contentWith(str(data.name), filters) };
}

/** A saved search as the sync sees it */
export const toSynced = (search: SavedSearch): LocalPlaylist => ({ syncId: search.id, dateCreated: search.dateCreated, content: contentOf(search) });

/** Makes the changes of a sync's `actions` here */
export function applySyncedSearches(searches: SavedSearch[], actions: readonly Action[], now = Date.now()): SavedSearch[] {
  let all = searches;
  for (const action of actions) {
    if (!changesLocal(action)) continue;
    const id = action.syncId;
    if (action.kind === 'deleteLocal') {
      all = all.filter((s) => s.id !== id);
    } else if (action.kind === 'applyRemote' || action.kind === 'merge') {
      const [dateCreated, content] = action.kind === 'merge' ? [action.dateCreated, action.merged] : [action.playlist.dateCreated, action.playlist.content];
      const existing = all.find((s) => s.id === id);
      const synced: SavedSearch = { id, dateCreated: existing?.dateCreated ?? dateCreated, ...searchOf(content), dateModified: now };
      all = existing ? all.map((s) => (s === existing ? synced : s)) : [...all, synced];
    }
  }
  return all;
}
