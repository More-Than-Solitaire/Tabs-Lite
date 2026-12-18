/**
 * An unfinished tab (or fix, or change to the user's own tab), kept on this browser to carry on with
 * later, like the app's `TabDraft`. There's one for each thing the create tab page can be opened for.
 */
import { DIFFICULTIES, sameFields, toNewTabKind, type NewTabFields, type NewTabKind } from './newTab';
import type { PickedSong } from './songPicker';
import type { EditorMode } from './tabDocument';

export interface TabDraft {
  fields: NewTabFields;
  /** What a new tab is; a fix or an edit keeps the tab's type */
  kind: NewTabKind;
  /** What a fix says was changed */
  summary: string;
  /** A new tab's song, picked in the editor */
  picked: PickedSong;
  keepPrivate: boolean;
  editorMode: EditorMode;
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
 * is kept loses nothing. Where the private switch or the editor are set doesn't count.
 */
export function sameDraft(a: TabDraft, b: TabDraft): boolean {
  return sameFields(a.fields, b.fields) && a.kind === b.kind && a.summary === b.summary && JSON.stringify(a.picked) === JSON.stringify(b.picked);
}

/** A draft read back from storage, or null if it isn't one (another version wrote it, or it was changed by hand) */
export function parseDraft(value: unknown): TabDraft | null {
  if (!isObject(value) || !isObject(value.fields)) return null;
  const { fields, kind, summary, picked, keepPrivate, editorMode } = value;
  const { content, versionDescription, difficulty, tuning, capo } = fields;
  if (typeof content !== 'string' || typeof versionDescription !== 'string' || typeof tuning !== 'string' || typeof capo !== 'number') return null;
  if (difficulty !== '' && !(DIFFICULTIES as readonly unknown[]).includes(difficulty)) return null;
  return {
    fields: { content, versionDescription, difficulty: difficulty as NewTabFields['difficulty'], tuning, capo },
    // drafts from before tabs had a kind were all Chords
    kind: toNewTabKind(kind),
    summary: typeof summary === 'string' ? summary : '',
    picked: parsePicked(picked),
    keepPrivate: keepPrivate !== false,
    editorMode: editorMode === 'markup' ? 'markup' : 'visual',
  };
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
