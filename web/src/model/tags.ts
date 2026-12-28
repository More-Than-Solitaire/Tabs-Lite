/**
 * The user's own tags for songs, like "Campfire" (not guitar tabs), with the rules of the app's `SongTag` and `TagRepository`; keep
 * them in step. Any song can have them, in Favorites or not. Pure: `store/tags.ts` keeps them.
 */
import { isObject } from './parse';
import { newPlaylistId } from './playlists';
import { changesLocal, contentHash, type Action, type Content, type LocalPlaylist } from './playlistSync';
import { colorOf, contentOf } from './remoteTags';
import { fold } from './searchText';
import { DEFAULT_TAG_COLOR, parseTagColor, suggestTagColor } from './tagColors';

/** The longest name, in characters */
export const MAX_TAG_NAME_LENGTH = 30;
/** The most tags one user can have */
export const MAX_TAGS = 200;
/** The most songs one tag can have, which the account's copy allows */
export const MAX_TAGGED_SONGS = 5000;

export interface SongTag {
  /** The same on every device, and the account's document of it: 32 hex characters */
  id: string;
  /** As `cleanTagName` leaves it; no two tags have the same `tagKey` */
  name: string;
  /** Any #RRGGBB in capitals, not only one of the palette's; `chipColors` has what to draw with it */
  color: string;
  dateCreated: number;
  entries: TaggedTab[];
}

/** That a tab has the tag, and since when */
interface TaggedTab {
  tabId: string;
  dateAdded: number;
}

/** `name` as it's stored: on one line, without spaces around it and not too long; empty if there's nothing left */
export function cleanTagName(name: string): string {
  const line = name.trim().replace(/\s+/g, ' ');
  if (line.length <= MAX_TAG_NAME_LENGTH) return line;
  // half of an emoji isn't text
  const end = /[\uD800-\uDBFF]/.test(line[MAX_TAG_NAME_LENGTH - 1]) ? MAX_TAG_NAME_LENGTH - 1 : MAX_TAG_NAME_LENGTH;
  return line.slice(0, end).trim();
}

/** What makes two names the same tag: case, accents and apostrophes don't matter */
export const tagKey = (name: string) => fold(cleanTagName(name)) || cleanTagName(name);

/** The tag `name` would be the same as, if any; the one with the ID `except` doesn't count */
export const findTag = (tags: readonly SongTag[], name: string, except?: string) => tags.find((t) => t.id !== except && tagKey(t.name) === tagKey(name));

/** The tags in the order they're listed */
export const byName = (tags: readonly SongTag[]) =>
  tags
    .map((tag) => ({ tag, key: tagKey(tag.name) }))
    .sort((a, b) => (a.key < b.key ? -1 : a.key > b.key ? 1 : 0))
    .map(({ tag }) => tag);

/** The tags on each tagged tab, by its ID, in the order they're listed */
export function tagsByTab(tags: readonly SongTag[]): Map<string, SongTag[]> {
  const byTab = new Map<string, SongTag[]>();
  for (const tag of byName(tags)) {
    for (const { tabId } of tag.entries) {
      const list = byTab.get(tabId);
      if (list) list.push(tag);
      else byTab.set(tabId, [tag]);
    }
  }
  return byTab;
}

/** A tag to make, with a color few of the other tags have unless it's given one */
export interface NewTag {
  name: string;
  color?: string;
}

/** What the user changed in the tags of some songs */
export interface TagChange {
  /** The IDs of tags to add to every song */
  add: readonly string[];
  /** The IDs of tags to remove from every song */
  remove: readonly string[];
  /** New tags to add to every song; if there's already a tag of that name, it adds that and leaves its color */
  create: readonly NewTag[];
}

/** `tag` with the tabs it doesn't have yet, as far as there's room */
function withTabs(tag: SongTag, tabs: readonly TaggedTab[]): SongTag {
  const known = new Set(tag.entries.map((e) => e.tabId));
  const added = tabs.filter((t) => !known.has(t.tabId) && known.add(t.tabId)).slice(0, Math.max(0, MAX_TAGGED_SONGS - tag.entries.length));
  return added.length ? { ...tag, entries: [...tag.entries, ...added] } : tag;
}

/** Makes `change` to the tags of the tabs `tabIds`. `hadRoom` is false if some were left out, as there are too many tags or songs with one. */
export function changeTags(
  tags: readonly SongTag[],
  tabIds: readonly string[],
  change: TagChange,
  now = Date.now(),
  makeId = newPlaylistId,
): { tags: readonly SongTag[]; hadRoom: boolean } {
  const removed = new Set(tabIds);
  const next = tags.map((t) => (change.remove.includes(t.id) && t.entries.some((e) => removed.has(e.tabId)) ? { ...t, entries: t.entries.filter((e) => !removed.has(e.tabId)) } : t));
  const added = new Set(change.add);
  let hadRoom = true;
  for (const wanted of change.create) {
    const name = cleanTagName(wanted.name);
    if (!name) continue;
    const existing = findTag(next, name);
    if (existing) added.add(existing.id);
    else if (next.length >= MAX_TAGS) hadRoom = false;
    else {
      const id = makeId();
      next.push({ id, name, color: parseTagColor(wanted.color) ?? suggestTagColor(next.map((t) => t.color)), dateCreated: now, entries: [] });
      added.add(id);
    }
  }
  const tabs = [...removed].map((tabId) => ({ tabId, dateAdded: now }));
  const result = next.map((tag) => {
    if (!added.has(tag.id)) return tag;
    const full = withTabs(tag, tabs);
    const has = new Set(full.entries.map((e) => e.tabId));
    if (tabs.some((t) => !has.has(t.tabId))) hadRoom = false;
    return full;
  });
  const same = result.length === tags.length && result.every((t, i) => t === tags[i]);
  return { tags: same ? tags : result, hadRoom };
}

/**
 * Gives the tag `id` another name and color. If there's already one of that name, its songs get that one instead, which keeps its color,
 * and this one goes. An empty name changes nothing.
 */
export function updateTag(tags: readonly SongTag[], id: string, name: string, color: string): readonly SongTag[] {
  const clean = cleanTagName(name);
  const tag = tags.find((t) => t.id === id);
  if (!tag || !clean) return tags;
  const existing = findTag(tags, clean, id);
  if (!existing) return tags.map((t) => (t === tag ? { ...t, name: clean, color } : t));
  return tags.filter((t) => t !== tag).map((t) => (t === existing ? withTabs(t, tag.entries) : t));
}

/** Without the tag `id`; its songs stay */
export const deleteTag = (tags: readonly SongTag[], id: string) => tags.filter((t) => t.id !== id);

/** A tag in a backup file (`BACKUP_FORMAT.md`) */
export interface FileTag {
  name: string;
  /** Missing if the file has none that can be read */
  color?: string;
  tabIds: string[];
}

/** The tags for a backup file */
export const toFileTags = (tags: readonly SongTag[]): FileTag[] => byName(tags).map((t) => ({ name: t.name, color: t.color, tabIds: t.entries.map((e) => e.tabId) }));

/** The tags in the `tags` section of a backup file; those that can't be read are skipped */
export function parseFileTags(value: unknown): FileTag[] {
  if (!Array.isArray(value)) return [];
  return value.filter(isObject).flatMap((t) =>
    typeof t.name === 'string' && cleanTagName(t.name) && Array.isArray(t.tabIds)
      ? [{ name: cleanTagName(t.name), color: parseTagColor(t.color) ?? undefined, tabIds: t.tabIds.filter((id) => typeof id === 'string' && id !== '') as string[] }]
      : [],
  );
}

/** Adds the tags of a backup file and their songs to the ones there are */
export const importTags = (tags: readonly SongTag[], file: readonly FileTag[], now = Date.now(), makeId = newPlaylistId) =>
  file.reduce((all, t) => changeTags(all, t.tabIds, { add: [], remove: [], create: [t] }, now, makeId).tags, tags);

/** Reads the stored tags, tolerating missing or malformed fields */
export function parseTags(value: unknown): readonly SongTag[] {
  if (!Array.isArray(value)) return [];
  return value.filter(isObject).flatMap((t): SongTag[] => {
    if (typeof t.id !== 'string' || typeof t.name !== 'string') return [];
    const entries = (Array.isArray(t.entries) ? t.entries : []).filter(isObject);
    return [
      {
        id: t.id,
        name: t.name,
        color: parseTagColor(t.color) ?? DEFAULT_TAG_COLOR,
        dateCreated: Number(t.dateCreated) || 0,
        entries: entries.flatMap((e) => (typeof e.tabId === 'string' ? [{ tabId: e.tabId, dateAdded: Number(e.dateAdded) || 0 }] : [])),
      },
    ];
  });
}

/** A tag as the sync sees it: a playlist without transposes */
export const toSynced = (tag: SongTag): LocalPlaylist => ({
  syncId: tag.id,
  dateCreated: tag.dateCreated,
  content: contentOf(tag.name, tag.color, tag.entries.map((e) => ({ ...e, transpose: 0 }))),
});

/**
 * Makes the changes of a sync's `actions` here, which were planned from `planned`. One for a tag that changed since is `skipped`, so
 * an edit isn't lost. If another tag has the same name as one from the account, the two become one with the songs of both: the one with the lower
 * ID, so every device keeps the same one, and `merged` says which became which. `syncAgain` says that left something for the next sync, such as deleting the other from the account.
 */
export function applySyncedTags(
  tags: readonly SongTag[],
  actions: readonly Action[],
  planned: readonly LocalPlaylist[],
): { tags: readonly SongTag[]; skipped: Set<Action>; syncAgain: boolean; merged: Record<string, string> } {
  const before = new Map(planned.map((t) => [t.syncId, contentHash(t.content)]));
  const skipped = new Set<Action>();
  let syncAgain = false;
  const merged: Record<string, string> = {};
  let all = tags;
  for (const action of actions) {
    if (!changesLocal(action)) continue;
    const here = all.find((t) => t.id === action.syncId);
    if ((here && contentHash(toSynced(here).content)) !== before.get(action.syncId)) {
      skipped.add(action);
      syncAgain = true;
    } else if (action.kind === 'deleteLocal') {
      all = deleteTag(all, action.syncId);
    } else if (action.kind === 'applyRemote' || action.kind === 'merge') {
      const [dateCreated, content] = action.kind === 'merge' ? [action.dateCreated, action.merged] : [action.playlist.dateCreated, action.playlist.content];
      const sameName = findTag(all, content.title, action.syncId);
      all = withSynced(all, { id: action.syncId, name: content.title, color: colorOf(content), dateCreated: here?.dateCreated ?? dateCreated, entries: entriesOf(content) }, sameName);
      if (!sameName) continue;
      const [kept, gone] = sameName.id < action.syncId ? [sameName.id, action.syncId] : [action.syncId, sameName.id];
      merged[gone] = kept;
      syncAgain = true;
    }
  }
  return { tags: all, skipped, syncAgain, merged };
}

/** `tags` with `synced` in place of the one with its ID, made one with `sameName` if there is one */
function withSynced(tags: readonly SongTag[], synced: SongTag, sameName: SongTag | undefined): readonly SongTag[] {
  if (sameName && sameName.id < synced.id) return tags.filter((t) => t.id !== synced.id).map((t) => (t === sameName ? withTabs(t, synced.entries) : t));
  const tag = sameName ? withTabs(synced, sameName.entries) : synced;
  const others = tags.filter((t) => t !== sameName);
  return others.some((t) => t.id === tag.id) ? others.map((t) => (t.id === tag.id ? tag : t)) : [...others, tag];
}

const entriesOf = (content: Content): TaggedTab[] => content.entries.map(({ tabId, dateAdded }) => ({ tabId, dateAdded }));
