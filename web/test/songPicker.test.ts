import { describe, expect, it } from 'vitest';
import {
  addNewSongLabel,
  canPickNewSong,
  importedSongMatch,
  isPicked,
  isSearchable,
  NO_SONG,
  newSongPick,
  pickedSongNames,
  songIdToSubmit,
  type PickedSong,
  type SongWriter,
} from '../src/model/songPicker';
import { STANDARD_TUNING, submitProblems } from '../src/model/newTab';

/** A SongWriter that records each write, with artists by name, and fails the calls named in `failing` once. */
function fakeWriter(artists: Record<string, string> = {}, failing: string[] = []) {
  const writes: string[] = [];
  let next = 1;
  const failOnce = (call: string) => {
    const i = failing.indexOf(call);
    if (i >= 0) {
      failing.splice(i, 1);
      throw new Error(`${call} failed`);
    }
  };
  const writer: SongWriter = {
    async findArtistId(name) {
      failOnce('findArtistId');
      return artists[name] ?? null;
    },
    async createArtist(name) {
      failOnce('createArtist');
      const id = `artist${next++}`;
      artists[name] = id;
      writes.push(`artist ${name}`);
      return id;
    },
    async createSong(songName, artistId, artistName, genre) {
      failOnce('createSong');
      writes.push(`song ${songName} ${artistId} ${artistName} '${genre}'`);
      return `song${next++}`;
    },
  };
  return { writer, writes };
}

const newSong = (artistId: string | null = null): PickedSong => ({
  kind: 'new',
  song: { songName: 'My Song', artistName: 'Me', genre: 'rock', artistId },
});

describe('the song picker', () => {
  it('searches once two characters are typed', () => {
    expect(isSearchable('a')).toBe(false);
    expect(isSearchable(' a ')).toBe(false);
    expect(isSearchable('ab')).toBe(true);
  });

  it('offers to add what was searched for as a new song', () => {
    expect(addNewSongLabel('')).toBe('Add a new song');
    expect(addNewSongLabel('  Wonderwall ')).toBe('Add “Wonderwall” as a new song');
  });

  it('needs a name, an artist and a genre to pick a new song', () => {
    expect(canPickNewSong('Song', '', 'rock')).toBe(false);
    expect(canPickNewSong(' ', 'Artist', 'rock')).toBe(false);
    expect(canPickNewSong('Song', 'Artist', '')).toBe(false);
    expect(canPickNewSong('Song', 'Artist', 'rock')).toBe(true);
  });

  it('picks a new song trimmed, keeping the artist ID only if the artist was found', () => {
    expect(newSongPick(' Song ', ' Artist ', '', 'existing', 'a1')).toEqual({
      kind: 'new',
      song: { songName: 'Song', artistName: 'Artist', genre: '', artistId: 'a1' },
    });
    expect(newSongPick('Song', 'Artist', 'rock', 'checking', 'a1')).toMatchObject({ song: { artistId: null, genre: 'rock' } });
  });

  it('knows which song is picked', () => {
    const picked: PickedSong = { kind: 'existing', songId: 's1', songName: 'Wonderwall', artistName: 'Oasis' };
    expect(isPicked(picked, 's1')).toBe(true);
    expect(isPicked(picked, 's2')).toBe(false);
    expect(isPicked(newSong(), 's1')).toBe(false);
    expect(pickedSongNames(NO_SONG)).toBeNull();
    expect(pickedSongNames(newSong())).toMatchObject({ songName: 'My Song', artistName: 'Me' });
  });

  it("won't submit a new tab until a song is picked", () => {
    const fields = { content: 'hi', versionDescription: '', difficulty: 'novice' as const, tuning: STANDARD_TUNING, capo: 0 };
    expect(submitProblems({ fields, summary: '', song: pickedSongNames(NO_SONG) })).toEqual(['noSong']);
    expect(submitProblems({ fields, summary: '', song: pickedSongNames(newSong()) })).toEqual([]);
  });

  it("doesn't ask for a genre for a song that's there already, or for changes to a tab", () => {
    const fields = { content: 'hi', versionDescription: '', difficulty: 'novice' as const, tuning: STANDARD_TUNING, capo: 0 };
    const picked: PickedSong = { kind: 'existing', songId: 's1', songName: 'Wonderwall', artistName: 'Oasis' };
    expect(submitProblems({ fields, summary: '', song: pickedSongNames(picked) })).toEqual([]);
    // another version of a song, as `fetchSongInfo` loads it
    const song = { songId: 's1', songName: 'Wonderwall', artistId: 'a1', artistName: 'Oasis', songGenre: '' };
    expect(submitProblems({ fields, summary: '', song })).toEqual([]);
    expect(submitProblems({ fields: { ...fields, content: 'changed' }, summary: 'typo', original: fields })).toEqual([]);
  });

  it('asks for the genre of a new song in a draft from when it was optional', () => {
    const fields = { content: 'hi', versionDescription: '', difficulty: 'novice' as const, tuning: STANDARD_TUNING, capo: 0 };
    const draft = newSongPick('My Song', 'Me', '', 'new', null);
    expect(submitProblems({ fields, summary: '', song: pickedSongNames(draft) })).toEqual(['noGenre']);
  });
});

describe('songIdToSubmit', () => {
  it('writes nothing for a song that exists', async () => {
    const { writer, writes } = fakeWriter();
    const picked: PickedSong = { kind: 'existing', songId: 's1', songName: 'Wonderwall', artistName: 'Oasis' };
    expect(await songIdToSubmit(picked, writer, () => {})).toBe('s1');
    expect(writes).toEqual([]);
  });

  it('refuses when no song is picked', async () => {
    const { writer, writes } = fakeWriter();
    await expect(songIdToSubmit(NO_SONG, writer, () => {})).rejects.toThrow('Pick the song');
    expect(writes).toEqual([]);
  });

  it('adds a new artist, then the song', async () => {
    const { writer, writes } = fakeWriter();
    const progress: PickedSong[] = [];
    const songId = await songIdToSubmit(newSong(), writer, (p) => progress.push(p));
    expect(writes).toEqual(["artist Me", "song My Song artist1 Me 'rock'"]);
    expect(progress.at(-1)).toEqual({ kind: 'existing', songId, songName: 'My Song', artistName: 'Me' });
  });

  it('adds the song to an artist who exists, found when submitting', async () => {
    const { writer, writes } = fakeWriter({ Me: 'a9' });
    await songIdToSubmit(newSong(), writer, () => {});
    expect(writes).toEqual(["song My Song a9 Me 'rock'"]);
  });

  it('uses the artist the picker found without looking them up again', async () => {
    const { writer, writes } = fakeWriter({}, ['findArtistId']);
    await songIdToSubmit(newSong('a5'), writer, () => {});
    expect(writes).toEqual(["song My Song a5 Me 'rock'"]);
  });

  it('reuses the artist it added when the song failed, on trying again', async () => {
    const { writer, writes } = fakeWriter({}, ['createSong']);
    let picked = newSong();
    await expect(songIdToSubmit(picked, writer, (p) => (picked = p))).rejects.toThrow('createSong failed');
    expect(picked).toMatchObject({ kind: 'new', song: { artistId: 'artist1' } });
    await songIdToSubmit(picked, writer, (p) => (picked = p));
    expect(writes).toEqual(["artist Me", "song My Song artist1 Me 'rock'"]);
  });

  it('reuses the song it added when the tab failed, on trying again', async () => {
    const { writer, writes } = fakeWriter();
    let picked = newSong();
    const first = await songIdToSubmit(picked, writer, (p) => (picked = p));
    // the tab failed here; trying again
    expect(await songIdToSubmit(picked, writer, (p) => (picked = p))).toBe(first);
    expect(writes).toHaveLength(2);
  });
});

describe('importedSongMatch', () => {
  const found = [
    { id: '1', songName: 'Wonderwall', artistName: 'Oasis' },
    { id: '2', songName: 'Wonderwall', artistName: 'Ryan Adams' },
    { id: '3', songName: 'Wonderwall (Live)', artistName: 'Oasis' },
  ];

  it('picks the one song with the same name and artist, ignoring case', () => {
    expect(importedSongMatch({ title: 'wonderwall ', artist: 'OASIS' }, found)?.id).toBe('1');
  });

  it('picks nothing when several songs have the name and the file names no artist', () => {
    expect(importedSongMatch({ title: 'Wonderwall', artist: null }, found)).toBeNull();
  });

  it('picks the only song with the name when the file names no artist', () => {
    expect(importedSongMatch({ title: 'Wonderwall (Live)', artist: null }, found)?.id).toBe('3');
  });

  it('picks nothing when no song matches', () => {
    expect(importedSongMatch({ title: 'Wonderwall', artist: 'Someone' }, found)).toBeNull();
  });
});
