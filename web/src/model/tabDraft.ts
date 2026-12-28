/**
 * An unfinished tab (or fix, or change to the user's own tab), kept on this browser to carry on with
 * later, like the app's `TabDraft`. There can be several new tabs and versions, and one for each tab being fixed or edited.
 */
import { DIFFICULTIES, sameFields, toNewTabKind, type NewTabFields, type NewTabKind } from './newTab';
import type { PickedSong } from './songPicker';
import { isBlankLine } from './tabDocument';
import { parseMarkup } from './tabMarkup';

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

/** What the page is open for (the app's `draftEditor`), which a draft is kept under, with a number after it if there are more ([freeKey]) */
export function draftKey(page: { songId?: string; fromTabId?: string; fixTabId?: string; editTabId?: string }): string {
  if (page.fixTabId) return `fix:${page.fixTabId}`;
  if (page.editTabId) return `own:${page.editTabId}`;
  if (page.fromTabId) return `version:${page.fromTabId}`;
  return page.songId ? `new:${page.songId}` : 'new';
}

/** What a draft is, which the list of drafts says */
export type DraftKind = 'newTab' | 'newVersion' | 'fix' | 'ownTab';

/** The kind of the drafts whose keys start with each of these */
const KIND_OF_KEY: Record<string, DraftKind> = { new: 'newTab', version: 'newVersion', fix: 'fix', own: 'ownTab' };

const KIND_TEXT: Record<DraftKind, string> = { newTab: 'New tab', newVersion: 'New version', fix: 'Fix to a tab', ownTab: 'Change to your tab' };

/** What a draft of `kind` will be, as the lists of drafts say it */
export const draftKindText = (kind: DraftKind): string => KIND_TEXT[kind];

/** The song a draft is for, if it's known */
export interface DraftSong {
  songId: string;
  songName: string;
  artistName: string;
}

/** A saved draft as the lists of drafts show it */
export interface DraftSummary {
  /** What it's saved under, which opens it */
  key: string;
  kind: DraftKind;
  /** The tab a version, fix or edit was started from */
  tabId?: string;
  /** The song's ID, also when its name isn't known; missing for a song that's new or not picked */
  songId?: string;
  /** Empty if no song is picked, or an older draft doesn't say */
  songName: string;
  artistName: string;
  /** The first line with something in it, or empty */
  firstLine: string;
  /** When it was last saved, in epoch ms, or null for a draft from before that was kept */
  editedAt: number | null;
}

/** `key` without the number that tells drafts for the same thing apart (`new#2`) */
export const withoutNumber = (key: string): string => key.replace(/#\d+$/, '');

/** The first key for `base` that isn't one of `taken`: itself, or `base#2`, `base#3`… */
export function freeKey(base: string, taken: readonly string[]): string {
  let key = base;
  for (let n = 2; taken.includes(key); n++) key = `${base}#${n}`;
  return key;
}

/** Whether the draft saved under `key` is one of those a page for `base` can open */
export const isDraftFor = (key: string, base: string): boolean => withoutNumber(key) === base;

/** What a list shows of the draft stored as `value` under `key`, or null if it can't be read */
export function draftSummary(key: string, value: unknown): DraftSummary | null {
  const draft = parseDraft(value);
  const [, start, id] = /^(new|version|fix|own)(?::(.+))?$/.exec(withoutNumber(key)) ?? [];
  if (!draft || !start || (start !== 'new' && !id)) return null;
  const { song: storedSong, editedAt } = value as Record<string, unknown>;
  const song = parseSong(storedSong);
  const picked = draft.picked;
  const names = picked.kind === 'existing' ? picked : picked.kind === 'new' ? picked.song : song;
  return {
    key,
    kind: KIND_OF_KEY[start],
    tabId: start === 'new' ? undefined : id,
    songId: start === 'new' && id ? id : picked.kind === 'existing' ? picked.songId : song?.songId,
    songName: names?.songName ?? '',
    artistName: names?.artistName ?? '',
    firstLine: firstLineOf(draft.fields.content),
    editedAt: typeof editedAt === 'number' && Number.isFinite(editedAt) ? editedAt : null,
  };
}

/** The `drafts` of a song's versions menu: those of the song, and of `tabIds`, its tabs, for older drafts that don't say which song they're for */
export const draftsOfSong = (drafts: DraftSummary[], songId: string, tabIds: readonly string[]): DraftSummary[] =>
  drafts.filter((d) => (d.songId ? d.songId === songId : !!d.tabId && tabIds.includes(d.tabId)));

/** `drafts` last edited first, then those from before their date was kept */
export const lastEditedFirst = (drafts: DraftSummary[]): DraftSummary[] =>
  drafts.map((draft, i) => ({ draft, i })).sort((a, b) => (b.draft.editedAt ?? 0) - (a.draft.editedAt ?? 0) || b.i - a.i).map(({ draft }) => draft);

/** The longest [firstLineOf], in characters: more than fits on a line of any list */
const MAX_FIRST_LINE_LENGTH = 120;

/** The first line of `content` as plain text (the app's `firstLineOf`): its chords' names if it's only chords, and a section's name only if there's nothing else */
export function firstLineOf(content: string): string {
  const lines = parseMarkup(content)
    .blocks.flatMap((block) => block.lines)
    .filter((line) => !isBlankLine(line));
  const first = lines.find((line) => !/^\s*\[[^\]]*\]\s*$/.test(line.text)) ?? lines[0];
  if (!first) return '';
  const text = first.text.trim() || (first.kind === 'chord' ? first.chords.map((chord) => chord.name).join(' ') : '');
  return text.slice(0, MAX_FIRST_LINE_LENGTH);
}

/** Units of time in ms, largest first */
const UNITS: [Intl.RelativeTimeFormatUnit, number][] = [
  ['day', 86_400_000],
  ['hour', 3_600_000],
  ['minute', 60_000],
];

/** How long before `now` something at `at` (both in epoch ms) was, like `2 hours ago`, or its date after a week */
export function editedAgo(at: number, now = Date.now()): string {
  const ms = Math.max(0, now - at);
  if (ms >= 7 * 86_400_000) return new Date(at).toLocaleDateString(undefined, { dateStyle: 'medium' });
  const unit = UNITS.find(([, length]) => ms >= length);
  return unit ? new Intl.RelativeTimeFormat(undefined, { numeric: 'auto' }).format(-Math.floor(ms / unit[1]), unit[0]) : 'Just now';
}

/** A draft's song read back from storage, or undefined if it isn't there */
function parseSong(value: unknown): DraftSong | undefined {
  if (!isObject(value)) return undefined;
  const { songId, songName, artistName } = value;
  return typeof songId === 'string' && typeof songName === 'string' && typeof artistName === 'string' ? { songId, songName, artistName } : undefined;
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
