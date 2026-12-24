/**
 * The values and Firestore documents for creating songs, artists and tabs, as the app writes them
 * (`SongRequestType`, `ArtistRequestType`, `TabRequestType`). The backend's Firestore rules check
 * the exact key sets and values, so keep these in step with the app.
 */
import { TUNINGS as CHORD_TUNINGS, type ChordTuning } from './chordInstruments';
import { PENDING, PRIVATE } from './tab';
import { INSTRUMENT_TYPES } from './versions';

/** `SongGenre`: stored value (its `toString()`) and a label. A new song needs one; `''` ("Other") is none. */
export const SONG_GENRES: { value: string; label: string }[] = [
  { value: 'blues', label: 'Blues' },
  { value: 'classical', label: 'Classical' },
  { value: 'comedy', label: 'Comedy' },
  { value: 'country', label: 'Country' },
  { value: 'darkwave', label: 'Darkwave' },
  { value: 'disco', label: 'Disco' },
  { value: 'electronic', label: 'Electronic' },
  { value: 'experimental', label: 'Experimental' },
  { value: 'folk', label: 'Folk' },
  { value: 'hip hop', label: 'Hip Hop' },
  { value: 'jazz', label: 'Jazz' },
  { value: 'metal', label: 'Metal' },
  { value: 'new age', label: 'New Age' },
  { value: 'pop', label: 'Pop' },
  { value: 'r&b funk & soul', label: 'R&B, Funk & Soul' },
  { value: 'reggae & ska', label: 'Reggae & Ska' },
  { value: 'religious music', label: 'Religious Music' },
  { value: 'rock', label: 'Rock' },
  { value: 'soundtrack', label: 'Soundtrack' },
  { value: 'world music', label: 'World Music' },
];

/** A tuning of `TabTuning`: its stored value (its `toString()`) and the name it's shown with */
export interface TabTuning {
  value: string;
  label: string;
}

/** An instrument's tunings that have chord shapes, the only ones the rules accept (`instrumentTunings()`) */
const tuningsWithChords = (tunings: ChordTuning[]): TabTuning[] => tunings.map(({ notes, name }) => ({ value: notes, label: name ?? notes }));

/** The guitar tunings, the standard one first */
export const TUNINGS: TabTuning[] = tuningsWithChords(CHORD_TUNINGS.guitar);

/** The bass tunings, for Bass Tabs */
export const BASS_TUNINGS: TabTuning[] = tuningsWithChords(CHORD_TUNINGS.bass);

/** The tunings of the other instruments tablature can be for, by their ID (a tab's `instrument`) */
const OTHER_TUNINGS: Record<string, TabTuning[]> = {
  ukulele: tuningsWithChords(CHORD_TUNINGS.ukulele),
  banjo: tuningsWithChords(CHORD_TUNINGS.banjo),
  'tenor banjo': tuningsWithChords(CHORD_TUNINGS.tenorBanjo),
  // the website doesn't show its chords yet, but it can have tablature
  '7-string guitar': [
    { value: 'B E A D G B E', label: 'Standard' },
    { value: 'A E A D G B E', label: 'Drop A' },
    { value: 'A D G C F A D', label: 'Full step down' },
    { value: 'C E A D G B E', label: 'Low C' },
    { value: 'D G B D G B D', label: 'Russian open G' },
  ],
};

/** Every instrument's tunings */
const ALL_TUNINGS: TabTuning[] = [...TUNINGS, ...BASS_TUNINGS, ...Object.values(OTHER_TUNINGS).flat()];

/** `TabTuning.NO_TUNING`: the tuning of a drum tab, which has none */
export const NO_TUNING = '';

/** The lines of a new drum staff, lowest first like a tuning's strings: bass drum, snare, hi-hat, crash */
export const DRUM_LINES = ['B', 'S', 'HH', 'C'];

/** How older app versions wrote Half Step Down, which the rules refuse, and named DADGAD, mapped to how they're stored now. */
const TUNING_ALIASES: Record<string, string> = { Celtic: 'D A D G A D', 'D# G# C# F# A# D#': 'Eb Ab Db Gb Bb Eb' };

export const STANDARD_TUNING = TUNINGS[0].value;

/** Whether a tab of `type` has a tuning: drum tabs don't */
export const hasTunings = (type: string): boolean => type !== 'Drum Tabs';

/** The tunings offered for a tab of `type`, named as `fullTypeOf` does (`TabTuning.forInstrument`): none for drums */
export function tuningsForType(type: string): TabTuning[] {
  const [, instrument] = splitTabType(type);
  if (instrument === null) return TUNINGS;
  return instrument === 'bass' ? BASS_TUNINGS : (OTHER_TUNINGS[instrument] ?? []);
}

/** Whether `tuning` is one the rules accept for a tab of `type` (`tuningFits` in firestore.rules) */
export function tuningFits(type: string, tuning: string): boolean {
  if (!hasTunings(type)) return tuning === NO_TUNING;
  // older Ukulele Chords tabs were stored with guitar tunings too
  const tunings = type === 'Ukulele Chords' ? [...tuningsForType(type), ...TUNINGS] : tuningsForType(type);
  return tunings.some((t) => t.value === tuning);
}

/** How a tuning is shown: its name, if it has one */
export const tuningLabel = (tuning: string): string => ALL_TUNINGS.find((t) => t.value === tuning)?.label ?? tuning;

/**
 * Like `TabTuning.fromString` (which also accepts enum names), for prefilling from an existing tab
 * of `type`. Returns a tuning the rules allow for some type, which may not fit this one (the review
 * then says so), or null if there isn't one. Drum tabs have none, whatever they were stored with.
 */
export function tuningFromString(tuning: string, type: string = 'Chords'): string | null {
  if (!hasTunings(type)) return NO_TUNING;
  const normalized = TUNING_ALIASES[tuning.trim()] ?? tuning.trim();
  const byName = tuningsForType(type).find((t) => t.label.replace(/ /g, '').toLowerCase() === normalized.toLowerCase());
  if (byName) return byName.value;
  return ALL_TUNINGS.some((t) => t.value === normalized) ? normalized : null;
}

/** `TabDifficulty` without `NotSet`. */
export const DIFFICULTIES = ['novice', 'intermediate', 'advanced'] as const;
export type Difficulty = (typeof DIFFICULTIES)[number];

/** What each difficulty means, for choosing one (the app's `description_difficulty_…` strings) */
export const DIFFICULTY_TEXT: Record<Difficulty, string> = {
  novice: 'A few common open chords, such as G, C, D and Em, or a short riff or melody played one note at a time.',
  intermediate: 'More chords or faster changes, with some barre or seventh chords. Tablature with hammer-ons, slides or bends, or several notes at once.',
  advanced: 'Many different chords, with extended or slash chords all over the neck. Long or fast solos, and full fingerstyle arrangements.',
};

export const MAX_CAPO = 30;
export const MAX_DESCRIPTION_LENGTH = 10000;
/** The longest "What did you change?" note on a suggested fix (the rules' limit). */
export const MAX_SUMMARY_LENGTH = 500;

/**
 * What a new tab is (the app's `NewTabKind`): chords, or tablature for an instrument, with its type as `fullTypeOf`
 * names it. Ukulele Chords is being retired, so it isn't offered, and piano has no tablature.
 */
export const NEW_TAB_KINDS = [
  { value: 'chords', type: 'Chords', label: 'Chords', instrument: '' },
  { value: 'guitarTabs', type: 'Tabs', label: 'Guitar tabs', instrument: 'Guitar' },
  { value: 'sevenStringGuitarTabs', type: '7-String Guitar Tabs', label: '7-string guitar tabs', instrument: '7-string guitar' },
  { value: 'bassTabs', type: 'Bass Tabs', label: 'Bass tabs', instrument: 'Bass' },
  { value: 'ukuleleTabs', type: 'Ukulele Tabs', label: 'Ukulele tabs', instrument: 'Ukulele' },
  { value: 'banjoTabs', type: 'Banjo Tabs', label: 'Banjo tabs', instrument: 'Banjo' },
  { value: 'tenorBanjoTabs', type: 'Tenor Banjo Tabs', label: 'Tenor banjo tabs', instrument: 'Tenor banjo' },
  { value: 'drumTabs', type: 'Drum Tabs', label: 'Drum tabs', instrument: 'Drums' },
] as const;

/** One of `NEW_TAB_KINDS`' values */
export type NewTabKind = (typeof NEW_TAB_KINDS)[number]['value'];
/** The type of a new tab; `splitTabType` says how it's stored */
export type NewTabType = (typeof NEW_TAB_KINDS)[number]['type'];

/** What a new tab starts as */
export const DEFAULT_TAB_KIND: NewTabKind = 'chords';

/** The `NEW_TAB_KINDS` entry of `kind` */
const kindInfo = (kind: NewTabKind) => NEW_TAB_KINDS.find((k) => k.value === kind) ?? NEW_TAB_KINDS[0];

/** Whether `kind` is tablature, for which the picker also asks the instrument */
export const isTabsKind = (kind: NewTabKind): boolean => kind !== 'chords';

/** The type of a tab of this kind */
export const kindType = (kind: NewTabKind): NewTabType => kindInfo(kind).type;

/** How a kind is shown, on its chip and the review */
export const kindLabel = (kind: NewTabKind): string => kindInfo(kind).label;

/** A kind read back from a draft, or the default if it isn't one */
export function toNewTabKind(value: unknown): NewTabKind {
  // tablature for another instrument, in older drafts, was saved as guitar's
  if (value === 'otherTabs') return 'guitarTabs';
  return NEW_TAB_KINDS.find((k) => k.value === value)?.value ?? DEFAULT_TAB_KIND;
}

/** The kind a new version starts as from a tab of type `type` (`NewTabKind.of`) */
export function kindOfType(type: string): NewTabKind {
  return NEW_TAB_KINDS.find((k) => k.type === type)?.value ?? DEFAULT_TAB_KIND;
}

export interface SongInfo {
  songId: string;
  songName: string;
  artistId: string;
  artistName: string;
  songGenre: string;
}

export interface NewTabFields {
  content: string;
  versionDescription: string;
  difficulty: Difficulty | '';
  tuning: string;
  capo: number;
}

/** The strings of a staff in a tab of `type`, lowest first: the kit's lines for drums, and none until there's a `tuning` */
export const staffStrings = (type: string, tuning: string): string[] => (hasTunings(type) ? tuningStrings(tuning) : DRUM_LINES);

/** Every tuning's strings, and a drum kit's, lowest first */
export const STAFF_KINDS: string[][] = [...ALL_TUNINGS.map((t) => tuningStrings(t.value)), DRUM_LINES];

/** Whether two tabs' fields are the same, to tell whether a fix or an edit changed anything */
export function sameFields(a: NewTabFields, b: NewTabFields): boolean {
  return a.content === b.content && a.versionDescription === b.versionDescription && a.difficulty === b.difficulty && a.tuning === b.tuning && a.capo === b.capo;
}

/** A tuning's strings, lowest first (`TabTuning.strings`); a 5-string banjo's short string, which is the first, is in lower case */
export function tuningStrings(tuning: string): string[] {
  const strings = tuning.trim().split(/\s+/).filter(Boolean);
  // only the banjo has five
  return strings.length === 5 ? [strings[0].toLowerCase(), ...strings.slice(1)] : strings;
}

/**
 * Something that stops a tab from being submitted, which the review lists (the app's `SubmitProblem`),
 * in the order it lists them
 */
export type SubmitProblem =
  /** A new tab, and no song has been picked for it yet */
  | 'noSong'
  /** The song's name and artist haven't loaded, or the song wasn't found */
  | 'songNotLoaded'
  /** The new song has no genre, in a draft from when it was optional */
  | 'noGenre'
  /** A fix or an edit, and the tab it's of hasn't loaded */
  | 'tabNotLoaded'
  | 'noContent'
  | 'noDifficulty'
  /** No tuning the rules allow has been chosen */
  | 'noTuning'
  /** The tuning is for another instrument than the tab's type, as a tab from elsewhere can have */
  | 'tuningDoesNotFitType'
  | 'capoOutOfRange'
  /** A new version has to say what makes it different */
  | 'noDescription'
  | 'descriptionTooLong'
  | 'summaryTooLong'
  /** Suggesting a fix or editing the user's own tab, but nothing differs from the tab */
  | 'nothingChanged';

export const PROBLEM_TEXT: Record<SubmitProblem, string> = {
  noSong: 'Pick the song this is a tab of',
  songNotLoaded: 'The song’s details haven’t loaded. Check your connection.',
  noGenre: 'Choose a genre for the new song',
  tabNotLoaded: 'The tab hasn’t loaded. Check your connection.',
  noContent: 'Write the tab’s chords and lyrics',
  noDifficulty: 'Choose a difficulty',
  noTuning: 'Choose a tuning',
  tuningDoesNotFitType: 'Choose a tuning for this type of tab',
  capoOutOfRange: `The capo must be between fret 0 and ${MAX_CAPO}`,
  noDescription: 'Describe what makes this version different',
  descriptionTooLong: 'Shorten the description',
  summaryTooLong: 'Shorten what you changed',
  nothingChanged: 'Change something in the tab to suggest a fix',
};

/** What a tab is checked against before it's submitted */
export interface SubmitCheck {
  fields: NewTabFields;
  /** What a fix says was changed; empty for anything else */
  summary: string;
  /**
   * The song a new tab is for: null while none is picked, its names empty while they haven't loaded,
   * its genre only given for a new song.
   * A fix or an edit is sent without the song, so leave this out for them.
   */
  song?: (Pick<SongInfo, 'songName' | 'artistName'> & { genre?: string }) | null;
  /** For a fix or an edit: the tab as it is, or null while it hasn't loaded */
  original?: NewTabFields | null;
  /** The tab's type, whose instrument the tuning must be for */
  type?: string;
  /** Whether this is a new version of a song, which needs a description */
  isVersion?: boolean;
}

/** What stops a tab from being submitted (`CreateTabViewModel.problemsOf`), in the order the review lists it */
export function submitProblems({ fields, summary, song, original, type = 'Chords', isVersion = false }: SubmitCheck): SubmitProblem[] {
  const changesExistingTab = original !== undefined;
  const problems: SubmitProblem[] = [];
  if (changesExistingTab) {
    if (!original) problems.push('tabNotLoaded');
  } else if (!song) problems.push('noSong');
  else if (!song.songName || !song.artistName) problems.push('songNotLoaded');
  else if (song.genre === '') problems.push('noGenre');
  if (!/\S/.test(fields.content)) problems.push('noContent');
  if (!fields.difficulty) problems.push('noDifficulty');
  if (!tuningFits(type, fields.tuning)) problems.push(fields.tuning && tuningFromString(fields.tuning) ? 'tuningDoesNotFitType' : 'noTuning');
  if (!Number.isInteger(fields.capo) || fields.capo < 0 || fields.capo > MAX_CAPO) problems.push('capoOutOfRange');
  if (isVersion && !fields.versionDescription.trim()) problems.push('noDescription');
  if (fields.versionDescription.length > MAX_DESCRIPTION_LENGTH) problems.push('descriptionTooLong');
  if (summary.length > MAX_SUMMARY_LENGTH) problems.push('summaryTooLong');
  if (original && sameFields(fields, original)) problems.push('nothingChanged');
  return problems;
}

/**
 * A combined type as stored now (the app's `TabType.split`): the form ("Chords" or "Tabs") and the
 * instrument, null for guitar, which documents leave out. The rules refuse the combined names on new tabs.
 */
export function splitTabType(type: string): [string, string | null] {
  const known = INSTRUMENT_TYPES.find((t) => t.type === type);
  return known ? [known.form, known.instrument] : [type, null];
}

/**
 * The `tabs/{id}` document for a new tab, created by the signed-in user `uid`. Song fields are
 * copied from the song, as the rules require. Contributor names aren't shown, so only the uid is kept.
 * A private tab (`isPrivate`) is readable only by the uids in `readers`, which starts as just its
 * author; any other new tab is submitted for review (`pending`).
 */
export function newTabDocument(id: string, song: SongInfo, fields: NewTabFields, now: number, uid: string, isPrivate = false, type: NewTabType = 'Chords') {
  const [form, instrument] = splitTabType(type);
  const tab = {
    id,
    song_id: song.songId,
    song_name: song.songName,
    artist_id: song.artistId,
    artist_name: song.artistName,
    type: form,
    ...(instrument ? { instrument } : {}),
    part: '',
    version: 0,
    votes: 0,
    rating: 0,
    date: Math.trunc(now),
    status: isPrivate ? PRIVATE : PENDING,
    tab_access_type: 'public',
    tonality_name: '',
    version_description: fields.versionDescription,
    verified: 0,
    unique_chords: '',
    difficulty: fields.difficulty,
    tuning: hasTunings(type) ? fields.tuning : NO_TUNING,
    capo: fields.capo,
    is_tab_ml: false,
    song_genre: song.songGenre,
    ug_difficulty: '',
    versions_count: 0,
    contributor: { user_id: uid, username: '' },
    content: fields.content,
  };
  return isPrivate ? { ...tab, readers: [uid] } : tab;
}

/**
 * The fields an author changes when editing their own private or pending tab in place, without
 * `updated_at` (the server's time). Everything else, including the song fields, stays as it is.
 */
export function ownTabUpdate(fields: NewTabFields) {
  return {
    content: fields.content,
    version_description: fields.versionDescription,
    difficulty: fields.difficulty,
    tuning: fields.tuning,
    capo: fields.capo,
  };
}

/** The `songs/{id}` document for a new song, submitted by the signed-in user `uid`. */
export function newSongDocument(id: string, songName: string, artistId: string, artistName: string, songGenre: string, uid: string) {
  return {
    song_id: id,
    song_name: songName,
    artist_name: artistName,
    artist_id: artistId,
    song_genre: songGenre,
    total_votes: 0,
    versions_count: 0,
    status: PENDING,
    created_by: uid,
  };
}

/** The `artists/{id}` document for a new artist, submitted by the signed-in user `uid`. */
export function newArtistDocument(id: string, artistName: string, uid: string) {
  return { artist_id: id, artist_name: artistName, status: PENDING, created_by: uid };
}

/** A suggested fix to a tab: the fields it can change, plus what the user says they changed. */
export interface TabFixFields extends NewTabFields {
  summary: string;
}

/**
 * The `tabs/{tabId}/edits/{uid}` document for a suggested fix, without `updated_at`, which is
 * the server time.
 */
export function newTabEditDocument(tabId: string, fields: TabFixFields) {
  return {
    tab_id: tabId,
    content: fields.content,
    version_description: fields.versionDescription,
    difficulty: fields.difficulty,
    tuning: fields.tuning,
    capo: fields.capo,
    summary: fields.summary,
    status: PENDING,
  };
}
