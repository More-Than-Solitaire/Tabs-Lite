import { describe, expect, it } from 'vitest';
import { TUNINGS as CHORD_TUNINGS } from '../src/model/chordInstruments';
import {
  ALLOWED_TUNINGS,
  newArtistDocument,
  newSongDocument,
  newTabDocument,
  newTabEditDocument,
  ownTabUpdate,
  validateOwnTabEdit,
  STANDARD_TUNING,
  TUNINGS,
  tuningFromString,
  validateNewTab,
  validateTabFix,
  type NewTabFields,
} from '../src/model/newTab';

// The key sets and fixed values the backend's Firestore rules require on create.
const TAB_KEYS = [
  'artist_id', 'artist_name', 'capo', 'content', 'contributor', 'date', 'difficulty', 'id', 'is_tab_ml', 'part', 'rating',
  'song_genre', 'song_id', 'song_name', 'status', 'tab_access_type', 'tonality_name', 'tuning', 'type', 'ug_difficulty',
  'unique_chords', 'verified', 'version', 'version_description', 'versions_count', 'votes',
];

const song = { songId: 's1', songName: 'Even If', artistId: 'a1', artistName: 'MercyMe', songGenre: 'religious music' };
const fields: NewTabFields = { content: '[tab]{ch:C}hi[/tab]', versionDescription: '', difficulty: 'novice', tuning: STANDARD_TUNING, capo: 2 };

describe('newTabDocument', () => {
  it('has exactly the keys and fixed values the rules allow', () => {
    const tab = newTabDocument('t1', song, fields, 1_700_000_000_123.7, 'alice');
    expect(Object.keys(tab).sort()).toEqual([...TAB_KEYS].sort());
    expect(tab).toMatchObject({
      id: 't1',
      song_id: 's1',
      song_name: 'Even If',
      artist_id: 'a1',
      artist_name: 'MercyMe',
      song_genre: 'religious music',
      status: 'pending',
      contributor: { user_id: 'alice', username: '' },
      date: 1_700_000_000_123,
      type: 'Chords',
      rating: 0,
      votes: 0,
      version: 0,
      verified: 0,
      tab_access_type: 'public',
      ug_difficulty: '',
      unique_chords: '',
      is_tab_ml: false,
      capo: 2,
    });
    expect(Number.isInteger(tab.date)).toBe(true);
  });
});

describe('newSongDocument and newArtistDocument', () => {
  it('match the rules', () => {
    expect(newSongDocument('s1', 'Song', 'a1', 'Artist', 'rock', 'alice')).toEqual({
      song_id: 's1',
      song_name: 'Song',
      artist_name: 'Artist',
      artist_id: 'a1',
      song_genre: 'rock',
      total_votes: 0,
      versions_count: 0,
      status: 'pending',
      created_by: 'alice',
    });
    expect(newArtistDocument('a1', 'Artist', 'alice')).toEqual({ artist_id: 'a1', artist_name: 'Artist', status: 'pending', created_by: 'alice' });
  });
});

describe('validateNewTab', () => {
  it('accepts a complete tab', () => {
    expect(validateNewTab(fields, song)).toBeNull();
  });

  it('rejects missing or out-of-range fields', () => {
    expect(validateNewTab({ ...fields, content: '' }, song)).not.toBeNull();
    expect(validateNewTab({ ...fields, difficulty: '' }, song)).not.toBeNull();
    expect(validateNewTab({ ...fields, capo: 31 }, song)).not.toBeNull();
    expect(validateNewTab({ ...fields, capo: 1.5 }, song)).not.toBeNull();
    expect(validateNewTab({ ...fields, tuning: 'E A D G' }, song)).not.toBeNull();
    expect(validateNewTab({ ...fields, versionDescription: 'x'.repeat(10001) }, song)).not.toBeNull();
    expect(validateNewTab(fields, { songName: '', artistName: 'a' })).not.toBeNull();
    expect(validateNewTab(fields, null)).not.toBeNull();
  });
});

describe('suggested fixes', () => {
  const fix = { ...fields, content: '[tab]{ch:C}hello[/tab]', summary: 'Fixed a typo' };

  it('has exactly the keys the rules allow, apart from the server-set updated_at', () => {
    expect(newTabEditDocument('t1', fix)).toEqual({
      tab_id: 't1',
      content: '[tab]{ch:C}hello[/tab]',
      version_description: '',
      difficulty: 'novice',
      tuning: STANDARD_TUNING,
      capo: 2,
      summary: 'Fixed a typo',
      status: 'pending',
    });
  });

  it('needs a change', () => {
    expect(validateTabFix(fix, fields)).toBeNull();
    expect(validateTabFix({ ...fields, summary: '' }, fields)).not.toBeNull();
    expect(validateTabFix({ ...fields, summary: '', capo: 3 }, fields)).toBeNull();
    expect(validateTabFix({ ...fields, summary: '', versionDescription: 'Moved from the content' }, fields)).toBeNull();
  });

  it('rejects the same out-of-range fields as a new tab, and a long summary', () => {
    expect(validateTabFix({ ...fix, content: '' }, fields)).not.toBeNull();
    expect(validateTabFix({ ...fix, difficulty: '' }, fields)).not.toBeNull();
    expect(validateTabFix({ ...fix, capo: 31 }, fields)).not.toBeNull();
    expect(validateTabFix({ ...fix, tuning: 'E A D G' }, fields)).not.toBeNull();
    expect(validateTabFix({ ...fix, summary: 'x'.repeat(501) }, fields)).not.toBeNull();
  });
});

describe('tunings', () => {
  it('offers only tunings the rules allow', () => {
    for (const t of TUNINGS) expect(ALLOWED_TUNINGS).toContain(t.value);
  });

  // The list in `isTuning()` of the backend's firestore.rules, which refuses any other tuning: change both together.
  it('allows the tunings the Firestore rules do', () => {
    expect(ALLOWED_TUNINGS).toEqual([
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
    ]);
  });

  // Two lists typed out separately (here and in chordInstruments.ts, which must match the collections
  // under `chordVariations`): today they're the same tunings, so a typo in either shows up here.
  it('has chord shapes for every tuning a tab can have', () => {
    expect(CHORD_TUNINGS.guitar.map((t) => t.notes).sort()).toEqual([...ALLOWED_TUNINGS].sort());
  });

  it('reads tuning strings like TabTuning.fromString', () => {
    expect(tuningFromString('E A D G B E')).toBe('E A D G B E');
    expect(tuningFromString('DropD')).toBe('D A D G B E');
    expect(tuningFromString('HalfStepDown')).toBe('Eb Ab Db Gb Bb Eb');
    expect(tuningFromString('D# G# C# F# A# D#')).toBe('Eb Ab Db Gb Bb Eb');
    expect(tuningFromString('Eb Ab Db Gb Bb Eb')).toBe('Eb Ab Db Gb Bb Eb');
    expect(tuningFromString('C G C G C E')).toBeNull();
    expect(tuningFromString('nonsense')).toBeNull();
  });
});

describe('private tabs', () => {
  it('start private with only the author as a reader', () => {
    const tab = newTabDocument('t1', song, fields, 1, 'alice', true);
    expect(Object.keys(tab).sort()).toEqual([...TAB_KEYS, 'readers'].sort());
    expect(tab).toMatchObject({ status: 'private', readers: ['alice'], contributor: { user_id: 'alice', username: '' } });
    expect(tab).not.toHaveProperty('invites');
    expect(tab).not.toHaveProperty('shared_via');
  });

  it('are edited in place, changing only the content fields', () => {
    expect(ownTabUpdate({ ...fields, capo: 3 })).toEqual({
      content: fields.content,
      version_description: '',
      difficulty: 'novice',
      tuning: STANDARD_TUNING,
      capo: 3,
    });
    expect(validateOwnTabEdit(fields, fields)).toBe('Nothing has changed.');
    expect(validateOwnTabEdit({ ...fields, capo: 3 }, fields)).toBeNull();
    expect(validateOwnTabEdit({ ...fields, content: '' }, fields)).toBe('The tab is empty.');
  });
});
