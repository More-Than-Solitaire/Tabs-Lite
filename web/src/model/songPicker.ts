/*
 * Picking the song a new tab is for, as the app's song picker does (`SongPicker.kt`,
 * `CreateTabViewModel`): a song found by searching, or a new one the user describes. A new song,
 * and its artist if that's new too, are only written when the tab is submitted, so giving up adds
 * nothing.
 */

/** Song names shorter than this aren't searched for. */
export const MIN_SONG_QUERY_LENGTH = 2;
/** How long typing pauses before the picker searches. */
export const SONG_SEARCH_DELAY_MS = 400;
/** How long typing pauses before the new song's artist is looked up. */
export const ARTIST_LOOKUP_DELAY_MS = 600;

/**
 * What's known about the artist typed for a new song: nothing typed or it couldn't be looked up
 * (it's looked up again on submit), being looked up, an artist with exactly this name exists, or
 * none does, so one is added along with the song.
 */
export type ArtistMatch = 'unknown' | 'checking' | 'existing' | 'new';

/** A song that isn't on Tabs Lite yet. `artistId` is set once its artist is known to exist (found, or added on submit). */
export interface NewSong {
  songName: string;
  artistName: string;
  /** A `SONG_GENRES` value, or `''` in a draft from when it was optional */
  genre: string;
  artistId: string | null;
}

/** The song a new tab is for. */
export type PickedSong =
  | { kind: 'none' }
  | { kind: 'existing'; songId: string; songName: string; artistName: string }
  | { kind: 'new'; song: NewSong };

export const NO_SONG: PickedSong = { kind: 'none' };

/** Whether what's searched for is long enough to search for. */
export function isSearchable(query: string): boolean {
  return query.trim().length >= MIN_SONG_QUERY_LENGTH;
}

/** The picker's row that starts describing a new song, named after the search if there is one. */
export function addNewSongLabel(query: string): string {
  const name = query.trim();
  return name ? `Add “${name}” as a new song` : 'Add a new song';
}

/** Whether the new song has a name, an artist and a genre, so it can be picked. */
export function canPickNewSong(songName: string, artistName: string, genre: string): boolean {
  return songName.trim() !== '' && artistName.trim() !== '' && genre !== '';
}

/** The new song described in the picker, trimmed, keeping the artist's ID only if the artist was found. */
export function newSongPick(songName: string, artistName: string, genre: string, match: ArtistMatch, artistId: string | null): PickedSong {
  return {
    kind: 'new',
    song: {
      songName: songName.trim(),
      artistName: artistName.trim(),
      genre,
      artistId: match === 'existing' ? artistId : null,
    },
  };
}

/** The song's name and artist, and its genre if it's new, or null while none is picked. */
export function pickedSongNames(picked: PickedSong): { songName: string; artistName: string; genre?: string } | null {
  if (picked.kind === 'none') return null;
  return picked.kind === 'existing' ? picked : picked.song;
}

/** Whether a found song is the one picked. */
export function isPicked(picked: PickedSong, songId: string): boolean {
  return picked.kind === 'existing' && picked.songId === songId;
}

/**
 * The one found song that's the song an imported file names (the app's `pickImportedSong`): the same
 * name, and the same artist if the file names one, ignoring case. Null if none or several are.
 */
export function importedSongMatch<T extends { songName: string; artistName: string }>(
  song: { title: string; artist: string | null },
  found: T[],
): T | null {
  const same = (a: string, b: string) => a.trim().toLowerCase() === b.trim().toLowerCase();
  const matches = found.filter((f) => same(f.songName, song.title) && (song.artist === null || same(f.artistName, song.artist)));
  return matches.length === 1 ? matches[0] : null;
}

/** Writes for adding a new song (`data/create.ts`). */
export interface SongWriter {
  /** The ID of the artist with exactly this name, or null if there isn't one */
  findArtistId(artistName: string): Promise<string | null>;
  createArtist(artistName: string): Promise<string>;
  createSong(songName: string, artistId: string, artistName: string, songGenre: string): Promise<string>;
}

/**
 * The ID of the song to submit a tab for. A new song is added first, after its artist if they
 * don't exist yet: one write after the other, since the rules check each against the one before.
 * `onProgress` gets the picked song again as each is added, so trying again after a later step
 * failed reuses what was already added.
 */
export async function songIdToSubmit(picked: PickedSong, writer: SongWriter, onProgress: (next: PickedSong) => void): Promise<string> {
  if (picked.kind === 'none') throw new Error('Pick the song this is a tab of.');
  if (picked.kind === 'existing') return picked.songId;
  let song = picked.song;
  if (!song.artistId) {
    const artistId = (await writer.findArtistId(song.artistName)) ?? (await writer.createArtist(song.artistName));
    song = { ...song, artistId };
    onProgress({ kind: 'new', song });
  }
  const songId = await writer.createSong(song.songName, song.artistId as string, song.artistName, song.genre);
  onProgress({ kind: 'existing', songId, songName: song.songName, artistName: song.artistName });
  return songId;
}
