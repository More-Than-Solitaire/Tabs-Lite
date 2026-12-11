/**
 * The values and Firestore documents for creating songs, artists and tabs, as the app writes them
 * (`SongRequestType`, `ArtistRequestType`, `TabRequestType`). The backend's Firestore rules check
 * the exact key sets and values, so keep these in step with the app.
 */

/** `SongGenre`: stored value (its `toString()`) and a label. `''` ("Other") is no genre, which a new song may have. */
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

/**
 * `TabTuning`: stored value (its `toString()`) and the enum name the app shows.
 *
 * Three of the app's values aren't in the rules' allow-list, so the app can't save tabs with them:
 * Half Step Down (`D# G# C# F# A# D#`) is stored here as the allowed `Eb Ab Db Gb Bb Eb`, which is
 * the same tuning, and Double Drop D (`D A D G B D`) and Open C (`C G C G C E`) are left out.
 */
export const TUNINGS: { value: string; label: string }[] = [
  { value: 'E A D G B E', label: 'Standard' },
  { value: 'D A D G B E', label: 'Drop D' },
  { value: 'D A D G A D', label: 'Celtic' },
  { value: 'D G D G B D', label: 'Open G' },
  { value: 'D A D F# A D', label: 'Open D' },
  { value: 'Eb Ab Db Gb Bb Eb', label: 'Half Step Down' },
];

/** App tuning strings the rules reject, mapped to an allowed equivalent. */
const TUNING_ALIASES: Record<string, string> = { 'D# G# C# F# A# D#': 'Eb Ab Db Gb Bb Eb' };

export const STANDARD_TUNING = TUNINGS[0].value;

/** Tunings the Firestore rules accept on new tabs (a superset of `TUNINGS`). */
export const ALLOWED_TUNINGS = [
  'B E A D F# B',
  'B F# B E G# C#',
  'Bb F Bb Eb G C',
  'C F Bb Eb G C',
  'C G C F A D',
  'C# F# B E G# C#',
  'D A D F# A D',
  'D A D G A D',
  'D A D G B E',
  'D G D G B D',
  'E A D G B E',
  'E B E G# B E',
  'Eb Ab Db Gb Bb Eb',
];

/**
 * Like `TabTuning.fromString` (which also accepts enum names), for prefilling from an existing
 * tab. Returns a value the rules allow, or null if there isn't one.
 */
export function tuningFromString(tuning: string): string | null {
  const normalized = TUNING_ALIASES[tuning.trim()] ?? tuning.trim();
  const byName = TUNINGS.find((t) => t.label.replace(/ /g, '') === normalized);
  if (byName) return byName.value;
  return ALLOWED_TUNINGS.includes(normalized) ? normalized : null;
}

/** `TabDifficulty` without `NotSet`. */
export const DIFFICULTIES = ['novice', 'intermediate', 'advanced'] as const;
export type Difficulty = (typeof DIFFICULTIES)[number];

export const MAX_CAPO = 30;
export const MAX_DESCRIPTION_LENGTH = 10000;
/** The longest "What did you change?" note on a suggested fix (the rules' limit). */
export const MAX_SUMMARY_LENGTH = 500;

/** The tab type the app gives every new tab (`TabRequestType.type` default). */
export const NEW_TAB_TYPE = 'Chords';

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

/** Why a tab can't be submitted yet, or null if it can (`CreateTabViewModel.dataValidated`). */
export function validateNewTab(fields: NewTabFields, song: Pick<SongInfo, 'songName' | 'artistName'> | null): string | null {
  if (!song) return 'Pick the song this is a tab of.';
  if (!song.songName) return 'The song is missing.';
  if (!song.artistName) return 'The song has no artist.';
  if (!fields.difficulty) return 'Choose a difficulty.';
  if (!ALLOWED_TUNINGS.includes(fields.tuning)) return 'Choose a tuning.';
  if (!Number.isInteger(fields.capo) || fields.capo < 0 || fields.capo > MAX_CAPO) return `Capo must be between 0 and ${MAX_CAPO}.`;
  if (fields.versionDescription.length > MAX_DESCRIPTION_LENGTH) return `The version description is over ${MAX_DESCRIPTION_LENGTH} characters.`;
  if (!fields.content) return 'The tab is empty.';
  return null;
}

/**
 * The `tabs/{id}` document for a new tab, created by the signed-in user `uid`. Song fields are
 * copied from the song, as the rules require. Contributor names aren't shown, so only the uid is kept.
 * A private tab (`isPrivate`) is readable only by the uids in `readers`, which starts as just its
 * author; any other new tab is submitted for review (`pending`).
 */
export function newTabDocument(id: string, song: SongInfo, fields: NewTabFields, now: number, uid: string, isPrivate = false) {
  const tab = {
    id,
    song_id: song.songId,
    song_name: song.songName,
    artist_id: song.artistId,
    artist_name: song.artistName,
    type: NEW_TAB_TYPE,
    part: '',
    version: 0,
    votes: 0,
    rating: 0,
    date: Math.trunc(now),
    status: isPrivate ? 'private' : 'pending',
    tab_access_type: 'public',
    tonality_name: '',
    version_description: fields.versionDescription,
    verified: 0,
    unique_chords: '',
    difficulty: fields.difficulty,
    tuning: fields.tuning,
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

/** Why an edit to the author's own tab can't be saved yet, or null if it can. */
export function validateOwnTabEdit(fields: NewTabFields, original: NewTabFields): string | null {
  const problem = validateNewTab(fields, { songName: '-', artistName: '-' });
  if (problem) return problem;
  const unchanged =
    fields.content === original.content &&
    fields.versionDescription === original.versionDescription &&
    fields.difficulty === original.difficulty &&
    fields.tuning === original.tuning &&
    fields.capo === original.capo;
  return unchanged ? 'Nothing has changed.' : null;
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
    status: 'pending',
    created_by: uid,
  };
}

/** The `artists/{id}` document for a new artist, submitted by the signed-in user `uid`. */
export function newArtistDocument(id: string, artistName: string, uid: string) {
  return { artist_id: id, artist_name: artistName, status: 'pending', created_by: uid };
}

/** A suggested fix to a tab: the fields it can change, plus what the user says they changed. */
export interface TabFixFields extends NewTabFields {
  summary: string;
}

/**
 * Why a fix can't be submitted yet, or null if it can. `original` is the tab as it is; a fix has to
 * change something.
 */
export function validateTabFix(fields: TabFixFields, original: NewTabFields): string | null {
  if (!fields.difficulty) return 'Choose a difficulty.';
  if (!ALLOWED_TUNINGS.includes(fields.tuning)) return 'Choose a tuning.';
  if (!Number.isInteger(fields.capo) || fields.capo < 0 || fields.capo > MAX_CAPO) return `Capo must be between 0 and ${MAX_CAPO}.`;
  if (fields.versionDescription.length > MAX_DESCRIPTION_LENGTH) return `The version description is over ${MAX_DESCRIPTION_LENGTH} characters.`;
  if (fields.summary.length > MAX_SUMMARY_LENGTH) return `What you changed is over ${MAX_SUMMARY_LENGTH} characters.`;
  if (!fields.content) return 'The tab is empty.';
  const unchanged =
    fields.content === original.content &&
    fields.versionDescription === original.versionDescription &&
    fields.difficulty === original.difficulty &&
    fields.tuning === original.tuning &&
    fields.capo === original.capo;
  if (unchanged) return 'Change something to suggest a fix.';
  return null;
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
    status: 'pending',
  };
}
