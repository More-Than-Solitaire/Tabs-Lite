/**
 * Playlists as the web app stores them, and the app's playlist file format
 * (`PlaylistFileExportType` / `SelfContainedPlaylist` in the Android app). Pure functions only, so
 * they're unit tested directly.
 */
import { parseFileTags, type FileTag } from './tags';
import type { PlaylistsSortBy, SortBy } from '../store/settings';
import { isObject } from './parse';
import { hasSettings } from './settingsBackup';
import { sha256Hex } from './sha256';
import { UG_ID_PREFIX, type Tab } from './tab';

/** The sync ID the app uses for Favorites on every device (`PlaylistSync.FAVORITES_SYNC_ID`). */
export const FAVORITES_ID = 'favorites';

/** The longest a playlist's title and description can be typed */
export const MAX_PLAYLIST_TITLE_LENGTH = 200;
export const MAX_PLAYLIST_DESCRIPTION_LENGTH = 2000;

/** `Playlist.FAVORITES_PLAYLIST_ID` in the app's export files. */
const FILE_FAVORITES_PLAYLIST_ID = -1;
/** `Playlist.TOP_TABS_PLAYLIST_ID`: the app's Popular playlist, which isn't the user's to import. */
const FILE_TOP_TABS_PLAYLIST_ID = -2;

export interface PlaylistEntry {
  tabId: string;
  transpose: number;
  /** Epoch milliseconds */
  dateAdded: number;
}

export interface Playlist {
  /** Same on every device in an account (`Playlist.syncId` in the app). Favorites is `favorites`. */
  id: string;
  title: string;
  description: string;
  dateCreated: number;
  dateModified: number;
  entries: PlaylistEntry[];
}

export interface PlaylistLibrary {
  favorites: Playlist;
  playlists: Playlist[];
}

export function emptyFavorites(): Playlist {
  return { id: FAVORITES_ID, title: 'Favorites', description: '', dateCreated: 0, dateModified: 0, entries: [] };
}

export function emptyLibrary(): PlaylistLibrary {
  return { favorites: emptyFavorites(), playlists: [] };
}

/** 32 lowercase hex characters, like the app's `Playlist.newSyncId` and what the rules accept. */
export function newPlaylistId(): string {
  return crypto.randomUUID().replaceAll('-', '');
}

/**
 * The ID a stored playlist should have. Older versions used UUIDs with dashes, which lose them;
 * anything else that isn't 32 hex characters gets one derived from it, so it's the same on every
 * load until the library is next saved.
 */
export function upgradePlaylistId(id: string): string {
  if (/^[0-9a-f]{32}$/.test(id)) return id;
  const stripped = id.replaceAll('-', '').toLowerCase();
  return /^[0-9a-f]{32}$/.test(stripped) ? stripped : sha256Hex(id).slice(0, 32);
}

export function isFavorite(library: PlaylistLibrary, tabId: string): boolean {
  return library.favorites.entries.some((e) => e.tabId === tabId);
}

/**
 * The order a playlist's entries are shown and played in, as their indexes: Favorites are sorted like
 * the app's Favorites tab (by name with the names in `tabs`), and other playlists keep their own order.
 */
export function displayOrder(playlist: Playlist, sortBy: SortBy, tabs: Map<string, Pick<Tab, 'songName' | 'artistName'>> | null): number[] {
  const { entries } = playlist;
  const order = entries.map((_, i) => i);
  if (playlist.id !== FAVORITES_ID) return order;
  if (sortBy === 'dateAdded') return order.sort((a, b) => entries[b].dateAdded - entries[a].dateAdded);
  const name = (i: number) => tabs?.get(entries[i].tabId)?.[sortBy] ?? '';
  return order.sort((a, b) => name(a).localeCompare(name(b)));
}

/** The playlists in `sortBy`'s order, as the app sorts them: by name, or the newest or last changed first. */
export function sortPlaylists<T extends Pick<Playlist, 'title' | 'dateCreated' | 'dateModified'>>(playlists: readonly T[], sortBy: PlaylistsSortBy): T[] {
  return [...playlists].sort((a, b) => (sortBy === 'name' ? a.title.localeCompare(b.title) : b[sortBy] - a[sortBy]));
}

/** The playlists with every word of `query` in their title or description, ignoring case; all of them if it's blank. */
export function filterPlaylists<T extends Pick<Playlist, 'title' | 'description'>>(playlists: readonly T[], query: string): T[] {
  const words = query.toLowerCase().split(/\s+/).filter(Boolean);
  return playlists.filter(({ title, description }) => {
    const text = `${title} ${description}`.toLowerCase();
    return words.every((word) => text.includes(word));
  });
}

// ---- Library edits (return new objects; callers save them) ----

export function getPlaylist(library: PlaylistLibrary, id: string): Playlist | undefined {
  return id === FAVORITES_ID ? library.favorites : library.playlists.find((p) => p.id === id);
}

export function updatePlaylist(library: PlaylistLibrary, id: string, change: (p: Playlist) => Playlist): PlaylistLibrary {
  if (id === FAVORITES_ID) return { ...library, favorites: change(library.favorites) };
  return { ...library, playlists: library.playlists.map((p) => (p.id === id ? change(p) : p)) };
}

export function toggleFavorite(library: PlaylistLibrary, tabId: string, transpose: number, now = Date.now()): PlaylistLibrary {
  return updatePlaylist(library, FAVORITES_ID, (p) =>
    touch(
      {
        ...p,
        entries: isFavorite(library, tabId)
          ? p.entries.filter((e) => e.tabId !== tabId)
          : [...p.entries, { tabId, transpose, dateAdded: now }],
      },
      now,
    ),
  );
}

export function createPlaylist(library: PlaylistLibrary, title: string, description = '', now = Date.now(), id = newPlaylistId()): [PlaylistLibrary, Playlist] {
  const playlist: Playlist = { id, title: title.trim(), description: description.trim(), dateCreated: now, dateModified: now, entries: [] };
  return [{ ...library, playlists: [...library.playlists, playlist] }, playlist];
}

export function deletePlaylist(library: PlaylistLibrary, id: string): PlaylistLibrary {
  return { ...library, playlists: library.playlists.filter((p) => p.id !== id) };
}

export function appendEntry(playlist: Playlist, tabId: string, transpose: number, now = Date.now()): Playlist {
  return touch({ ...playlist, entries: [...playlist.entries, { tabId, transpose, dateAdded: now }] }, now);
}

export function removeEntry(playlist: Playlist, index: number, now = Date.now()): Playlist {
  return touch({ ...playlist, entries: playlist.entries.filter((_, i) => i !== index) }, now);
}

/** Puts `entry` back at `index`, or at the end if the playlist has become shorter: undoes `removeEntry`. */
export function insertEntry(playlist: Playlist, index: number, entry: PlaylistEntry, now = Date.now()): Playlist {
  const entries = [...playlist.entries];
  entries.splice(index, 0, entry);
  return touch({ ...playlist, entries }, now);
}

/** Adds the tabs of `songs` to the end, in their order. With `skipPresent`, leaves out the ones already there, as Favorites has each tab once. */
export function appendEntries(playlist: Playlist, songs: readonly Pick<PlaylistEntry, 'tabId' | 'transpose'>[], skipPresent = false, now = Date.now()): Playlist {
  const present = new Set(skipPresent ? playlist.entries.map((e) => e.tabId) : []);
  const added: PlaylistEntry[] = [];
  for (const { tabId, transpose } of songs) {
    if (skipPresent && present.has(tabId)) continue;
    present.add(tabId);
    added.push({ tabId, transpose, dateAdded: now });
  }
  return added.length ? touch({ ...playlist, entries: [...playlist.entries, ...added] }, now) : playlist;
}

/** Takes the entries of these tabs added at `dateAdded` back out: undoes `appendEntries`. */
export function removeAdded(playlist: Playlist, tabIds: readonly string[], dateAdded: number, now = Date.now()): Playlist {
  return touch({ ...playlist, entries: playlist.entries.filter((e) => e.dateAdded !== dateAdded || !tabIds.includes(e.tabId)) }, now);
}

/** Changes to which playlists have some songs, and how to undo them */
export interface PlaylistChanges {
  library: PlaylistLibrary;
  /** Undoes the changes in a later library, keeping what else changed in it */
  undo: (library: PlaylistLibrary) => PlaylistLibrary;
}

/**
 * Adds `songs`, in their order, to those of the playlists `add` they aren't in yet, and removes every copy of them from the
 * playlists `remove`. A playlist called `newTitle` is made for them unless it's blank.
 */
export function changePlaylists(
  library: PlaylistLibrary,
  songs: readonly Pick<PlaylistEntry, 'tabId' | 'transpose'>[],
  { add, remove, newTitle = '' }: { add: readonly { id: string; songs: readonly Pick<PlaylistEntry, 'tabId' | 'transpose'>[] }[]; remove: readonly string[]; newTitle?: string },
  now = Date.now(),
): PlaylistChanges {
  const tabIds = songs.map((s) => s.tabId);
  let next = library;
  const removed = new Map<string, { index: number; entry: PlaylistEntry }[]>();
  for (const id of remove) {
    const taken = (getPlaylist(library, id)?.entries ?? []).map((entry, index) => ({ index, entry })).filter(({ entry }) => tabIds.includes(entry.tabId));
    removed.set(id, taken);
    next = updatePlaylist(next, id, (p) => removeEntries(p, taken.map((t) => t.index), now));
  }
  for (const { id, songs: allowed } of add) next = updatePlaylist(next, id, (p) => appendEntries(p, allowed, true, now));
  let created: Playlist | undefined;
  if (newTitle.trim()) {
    [next, created] = createPlaylist(next, newTitle, '', now);
    next = updatePlaylist(next, created.id, (p) => appendEntries(p, songs, true, now));
  }
  return {
    library: next,
    undo: (later) => {
      let undone = created ? deletePlaylist(later, created.id) : later;
      for (const { id } of add) undone = updatePlaylist(undone, id, (p) => removeAdded(p, tabIds, now));
      for (const [id, taken] of removed) undone = updatePlaylist(undone, id, (p) => insertEntries(p, taken));
      return undone;
    },
  };
}

/** Takes out the entries at `indexes` */
export function removeEntries(playlist: Playlist, indexes: readonly number[], now = Date.now()): Playlist {
  return touch({ ...playlist, entries: playlist.entries.filter((_, i) => !indexes.includes(i)) }, now);
}

/** Puts entries back at the indexes they had: undoes `removeEntries`. */
export function insertEntries(playlist: Playlist, removed: readonly { index: number; entry: PlaylistEntry }[], now = Date.now()): Playlist {
  // from the first on, so each index counts the ones put back before it
  return [...removed].sort((a, b) => a.index - b.index).reduce((p, { index, entry }) => insertEntry(p, index, entry, now), playlist);
}

export function moveEntry(playlist: Playlist, from: number, to: number, now = Date.now()): Playlist {
  if (to < 0 || to >= playlist.entries.length || from === to) return playlist;
  const entries = [...playlist.entries];
  const [moved] = entries.splice(from, 1);
  entries.splice(to, 0, moved);
  return touch({ ...playlist, entries }, now);
}

export function setEntryTranspose(playlist: Playlist, index: number, transpose: number, now = Date.now()): Playlist {
  return touch({ ...playlist, entries: playlist.entries.map((e, i) => (i === index ? { ...e, transpose } : e)) }, now);
}

function touch(playlist: Playlist, now: number): Playlist {
  return { ...playlist, dateModified: now };
}

// ---- App file format ----

interface FileEntry {
  tabId: string;
  transpose: number;
}

interface FilePlaylist {
  playlistId: number;
  title: string;
  description: string;
  userCreated: boolean;
  entries: FileEntry[];
}

/** `PlaylistFileExportType.FORMAT_VERSION`: the version of the file (`BACKUP_FORMAT.md`) this writes, and the newest it can read */
const FILE_FORMAT_VERSION = 1;

export interface PlaylistFile {
  formatVersion: number;
  playlists: FilePlaylist[];
  tags: FileTag[];
  /** The saved searches as they are in the file, which `importSearches` reads */
  savedSearches?: unknown;
  /** The settings as they are in the file, which `restoreSettings` reads; missing if it has none this version knows */
  settings?: Record<string, unknown>;
}

/** Exports in the app's format, so the file imports on Android and back. */
export function toPlaylistFile(library: PlaylistLibrary, tags: FileTag[]): PlaylistFile {
  const toFile = (p: Playlist, playlistId: number, userCreated: boolean): FilePlaylist => ({
    playlistId,
    title: p.title,
    description: p.description,
    userCreated,
    entries: p.entries.map((e) => ({ tabId: e.tabId, transpose: e.transpose })),
  });
  return {
    formatVersion: FILE_FORMAT_VERSION,
    playlists: [
      toFile(library.favorites, FILE_FAVORITES_PLAYLIST_ID, false),
      ...library.playlists.map((p, i) => toFile(p, i + 1, true)),
    ],
    tags,
  };
}

/**
 * Reads an app playlist file. Throws with a readable message if it isn't one. Numeric tab IDs from
 * old exports get the `7567-` prefix, like the app's import does.
 */
export function parsePlaylistFile(text: string): PlaylistFile {
  let root: unknown;
  try {
    root = JSON.parse(text);
  } catch {
    throw new Error("This file isn't a Tabs Lite playlist file (it isn't valid JSON).");
  }
  if (isObject(root) && typeof root.formatVersion === 'number' && root.formatVersion > FILE_FORMAT_VERSION) {
    throw new Error('This file was made by a newer version of Tabs Lite. Reload the page, then import it again.');
  }
  // only a file with a version can leave the playlists out: other JSON files could have settings too
  const mayHaveNone = isObject(root) && root.playlists === undefined && typeof root.formatVersion === 'number';
  if (!isObject(root) || (!Array.isArray(root.playlists) && !mayHaveNone)) {
    throw new Error("This file isn't a Tabs Lite playlist file (no playlists found).");
  }
  const playlists = (Array.isArray(root.playlists) ? root.playlists : []).filter(isObject).map((p): FilePlaylist => {
    const entries = (Array.isArray(p.entries) ? p.entries : []).filter(isObject).flatMap((e): FileEntry[] => {
      const id = typeof e.tabId === 'number' ? String(e.tabId) : typeof e.tabId === 'string' ? e.tabId : '';
      return id ? [{ tabId: id, transpose: typeof e.transpose === 'number' ? e.transpose : 0 }] : [];
    });
    // Same rule as the app: if no ID in the playlist looks new-style, they're all old UG IDs.
    const compatibilityMode = !entries.some((e) => /[A-Za-z-]/.test(e.tabId));
    return {
      playlistId: typeof p.playlistId === 'number' ? p.playlistId : 0,
      title: typeof p.title === 'string' ? p.title : '',
      description: typeof p.description === 'string' ? p.description : '',
      userCreated: p.userCreated !== false,
      entries: compatibilityMode ? entries.map((e) => ({ ...e, tabId: UG_ID_PREFIX + e.tabId })) : entries,
    };
  });
  return {
    formatVersion: FILE_FORMAT_VERSION,
    playlists,
    tags: parseFileTags(root.tags),
    savedSearches: root.savedSearches,
    ...(hasSettings(root.settings) && { settings: root.settings }),
  };
}

/** Whether a file has playlists, tags or saved searches to import. Every export has Favorites, so empty ones don't count. */
export function hasSongs({ playlists, tags, savedSearches }: PlaylistFile): boolean {
  return (
    tags.length > 0 ||
    (Array.isArray(savedSearches) && savedSearches.length > 0) ||
    playlists.some((p) => p.playlistId !== FILE_TOP_TABS_PLAYLIST_ID && (p.playlistId !== FILE_FAVORITES_PLAYLIST_ID || p.entries.length > 0))
  );
}

/**
 * Adds a file's playlists to the library, like the app's import: Favorites entries are added
 * unless already favorited, and every other playlist is added as a new playlist.
 */
export function importPlaylistFile(library: PlaylistLibrary, file: PlaylistFile, now = Date.now(), makeId = newPlaylistId): PlaylistLibrary {
  let result = library;
  for (const p of file.playlists) {
    if (p.playlistId === FILE_FAVORITES_PLAYLIST_ID) {
      result = updatePlaylist(result, FAVORITES_ID, (fav) => {
        const existing = new Set(fav.entries.map((e) => e.tabId));
        const added = p.entries.filter((e) => !existing.has(e.tabId)).map((e) => ({ ...e, dateAdded: now }));
        return added.length ? { ...fav, entries: [...fav.entries, ...added], dateModified: now } : fav;
      });
    } else if (p.playlistId !== FILE_TOP_TABS_PLAYLIST_ID) {
      const playlist: Playlist = {
        id: makeId(),
        title: p.title || 'Imported playlist',
        description: p.description,
        dateCreated: now,
        dateModified: now,
        entries: p.entries.map((e) => ({ ...e, dateAdded: now })),
      };
      result = { ...result, playlists: [...result.playlists, playlist] };
    }
  }
  return result;
}

/** Reads a stored library, tolerating missing or malformed fields. */
export function parseLibrary(value: unknown): PlaylistLibrary {
  if (!isObject(value)) return emptyLibrary();
  const favorites = parsePlaylist(value.favorites) ?? emptyFavorites();
  const playlists = Array.isArray(value.playlists) ? value.playlists.map(parsePlaylist).filter((p): p is Playlist => !!p) : [];
  return {
    favorites: { ...favorites, id: FAVORITES_ID },
    playlists: playlists.filter((p) => p.id !== FAVORITES_ID).map((p) => ({ ...p, id: upgradePlaylistId(p.id) })),
  };
}

function parsePlaylist(value: unknown): Playlist | null {
  if (!isObject(value) || typeof value.id !== 'string') return null;
  const entries = (Array.isArray(value.entries) ? value.entries : []).filter(isObject).flatMap((e): PlaylistEntry[] =>
    typeof e.tabId === 'string'
      ? [{ tabId: e.tabId, transpose: Number(e.transpose) || 0, dateAdded: Number(e.dateAdded) || 0 }]
      : [],
  );
  return {
    id: value.id,
    title: typeof value.title === 'string' ? value.title : '',
    description: typeof value.description === 'string' ? value.description : '',
    dateCreated: Number(value.dateCreated) || 0,
    dateModified: Number(value.dateModified) || 0,
    entries,
  };
}
