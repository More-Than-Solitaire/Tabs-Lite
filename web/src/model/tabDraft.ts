/**
 * An unfinished tab (or fix, or change to the user's own tab), kept on this browser to carry on with
 * later, like the app's `TabDraft`. There's one for each thing the create tab page can be opened for.
 */
import { DIFFICULTIES, sameFields, toNewTabKind, type NewTabFields, type NewTabKind } from './newTab';
import type { PickedSong } from './songPicker';

/** A new tab that was sent without an answer. The server may have it, so it's sent again with the same ID rather than adding another. */
export interface UnansweredTab {
  id: string;
  songId: string;
  isPrivate: boolean;
}

/** The ID to send a new tab with: the one it was sent with before, unless it's for another song or privacy now, or else `newId()` */
export function tabToSend(unanswered: UnansweredTab | undefined, songId: string, isPrivate: boolean, newId: () => string): UnansweredTab {
  return unanswered?.songId === songId && unanswered.isPrivate === isPrivate ? unanswered : { id: newId(), songId, isPrivate };
}

export interface TabDraft {
  fields: NewTabFields;
  /** What a new tab is; a fix or an edit keeps the tab's type */
  kind: NewTabKind;
  /** What a fix says was changed */
  summary: string;
  /** A new tab's song, picked in the editor */
  picked: PickedSong;
  keepPrivate: boolean;
  /** For a fix or an edit: the tab as it was when this was written from it, to tell if it changed since. Missing in older drafts. */
  original?: NewTabFields;
  /** For a new tab: it was sent, but whether it arrived isn't known */
  unanswered?: UnansweredTab;
}

/** What the page is open for (the app's `draftEditor`), which a draft is kept under */
export function draftKey(page: { songId?: string; fromTabId?: string; fixTabId?: string; editTabId?: string }): string {
  if (page.fixTabId) return `fix:${page.fixTabId}`;
  if (page.editTabId) return `own:${page.editTabId}`;
  if (page.fromTabId) return `version:${page.fromTabId}`;
  return page.songId ? `new:${page.songId}` : 'new';
}

/**
 * Whether two drafts have the same fields (the app's `Snapshot`), so leaving with one when the other
 * is kept loses nothing. Where the private switch is set doesn't count, nor
 * what the tab was like before or whether it was sent.
 */
export function sameDraft(a: TabDraft, b: TabDraft): boolean {
  return sameFields(a.fields, b.fields) && a.kind === b.kind && a.summary === b.summary && JSON.stringify(a.picked) === JSON.stringify(b.picked);
}

/** Whether the tab a draft changes isn't as it was when the draft was written; false if the draft doesn't say how it was */
export function changedSinceDraft(draft: TabDraft | undefined, tab: NewTabFields): boolean {
  return !!draft?.original && !sameFields(draft.original, tab);
}

/** A draft read back from storage, or null if it isn't one (another version wrote it, or it was changed by hand) */
export function parseDraft(value: unknown): TabDraft | null {
  if (!isObject(value)) return null;
  const { kind, summary, picked, keepPrivate } = value;
  const fields = parseFields(value.fields);
  if (!fields) return null;
  return {
    fields,
    original: parseFields(value.original) ?? undefined,
    unanswered: parseUnanswered(value.unanswered),
    // drafts from before tabs had a kind were all Chords
    kind: toNewTabKind(kind),
    summary: typeof summary === 'string' ? summary : '',
    picked: parsePicked(picked),
    keepPrivate: keepPrivate !== false,
  };
}

/** A tab's fields read back from storage, or null if they aren't */
function parseFields(value: unknown): NewTabFields | null {
  if (!isObject(value)) return null;
  const { content, versionDescription, difficulty, tuning, capo } = value;
  if (typeof content !== 'string' || typeof versionDescription !== 'string' || typeof tuning !== 'string' || typeof capo !== 'number') return null;
  if (difficulty !== '' && !(DIFFICULTIES as readonly unknown[]).includes(difficulty)) return null;
  return { content, versionDescription, difficulty: difficulty as NewTabFields['difficulty'], tuning, capo };
}

/** A tab sent without an answer read back from storage, or undefined if there's none */
function parseUnanswered(value: unknown): UnansweredTab | undefined {
  if (!isObject(value)) return undefined;
  const { id, songId, isPrivate } = value;
  return typeof id === 'string' && id && typeof songId === 'string' && typeof isPrivate === 'boolean' ? { id, songId, isPrivate } : undefined;
}

function parsePicked(value: unknown): PickedSong {
  if (!isObject(value)) return { kind: 'none' };
  if (value.kind === 'existing' && typeof value.songId === 'string' && typeof value.songName === 'string' && typeof value.artistName === 'string') {
    return { kind: 'existing', songId: value.songId, songName: value.songName, artistName: value.artistName };
  }
  const song = value.song;
  if (value.kind === 'new' && isObject(song) && typeof song.songName === 'string' && typeof song.artistName === 'string') {
    return {
      kind: 'new',
      song: {
        songName: song.songName,
        artistName: song.artistName,
        genre: typeof song.genre === 'string' ? song.genre : '',
        artistId: typeof song.artistId === 'string' ? song.artistId : null,
      },
    };
  }
  return { kind: 'none' };
}

const isObject = (value: unknown): value is Record<string, unknown> => typeof value === 'object' && value !== null && !Array.isArray(value);
