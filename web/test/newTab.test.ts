import { describe, expect, it } from 'vitest';
import { TUNINGS as CHORD_TUNINGS } from '../src/model/chordInstruments';
import {
  BASS_TUNINGS,
  kindOfType,
  kindType,
  NEW_TAB_KINDS,
  newArtistDocument,
  newSongDocument,
  newTabDocument,
  newTabEditDocument,
  ownTabUpdate,
  STANDARD_TUNING,
  submitProblems,
  TUNINGS,
  tuningFits,
  tuningFromString,
  toNewTabKind,
  tuningsForType,
  tuningStrings,
  type NewTabFields,
} from '../src/model/newTab';
import { fullTypeOf, typeOf } from '../src/model/versions';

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

  it('has the type of the kind the user picked, one the rules allow', () => {
    // creatableTabTypes() in the backend's firestore.rules: the instrument goes in its own field
    expect(NEW_TAB_KINDS.map((k) => k.type)).not.toContain('Ukulele Chords');
    for (const { value } of NEW_TAB_KINDS) {
      expect(['Chords', 'Tabs']).toContain(newTabDocument('t1', song, fields, 1, 'alice', false, kindType(value)).type);
    }
    const banjo = newTabDocument('t1', song, { ...fields, tuning: 'G D G B D' }, 1, 'alice', false, kindType('banjoTabs'));
    expect(banjo).toMatchObject({ type: 'Tabs', instrument: 'banjo', tuning: 'G D G B D' });
  });

  it('starts a new version as the kind of the tab it starts from', () => {
    expect(kindOfType('Tabs')).toBe('guitarTabs');
    expect(kindOfType('Bass Tabs')).toBe('bassTabs');
    expect(kindOfType('Drum Tabs')).toBe('drumTabs');
    expect(kindOfType(fullTypeOf({ type: 'Tabs', instrument: 'banjo' }))).toBe('banjoTabs');
    expect(kindOfType('Ukulele Chords')).toBe('chords');
    // piano has no tablature
    expect(kindOfType(fullTypeOf({ type: 'Tabs', instrument: 'piano' }))).toBe('guitarTabs');
    // drafts could be for another instrument, which was saved as guitar
    expect(toNewTabKind('otherTabs')).toBe('guitarTabs');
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

describe('submitProblems for a new tab', () => {
  const problems = (f: NewTabFields, s: { songName: string; artistName: string } | null = song) => submitProblems({ fields: f, summary: '', song: s });

  it('finds none in a complete tab', () => {
    expect(problems(fields)).toEqual([]);
  });

  it('asks what makes a new version different', () => {
    const version = (versionDescription: string) => submitProblems({ fields: { ...fields, versionDescription }, summary: '', song, isVersion: true });
    expect(version(' ')).toEqual(['noDescription']);
    expect(version('With the solo')).toEqual([]);
    expect(problems({ ...fields, versionDescription: '' })).toEqual([]);
  });

  it('lists missing or out-of-range fields in the order the review shows them', () => {
    expect(problems({ ...fields, content: ' \n ' })).toEqual(['noContent']);
    expect(problems({ ...fields, difficulty: '' })).toEqual(['noDifficulty']);
    expect(problems({ ...fields, capo: 31 })).toEqual(['capoOutOfRange']);
    expect(problems({ ...fields, capo: 1.5 })).toEqual(['capoOutOfRange']);
    expect(problems({ ...fields, tuning: 'E A D G' })).toEqual(['tuningDoesNotFitType']);
    expect(problems({ ...fields, tuning: 'X' })).toEqual(['noTuning']);
    expect(problems({ ...fields, tuning: '' })).toEqual(['noTuning']);
    expect(problems({ ...fields, versionDescription: 'x'.repeat(10001) })).toEqual(['descriptionTooLong']);
    expect(problems(fields, { songName: '', artistName: 'a' })).toEqual(['songNotLoaded']);
    expect(problems({ ...fields, content: '', difficulty: '', tuning: '' }, null)).toEqual(['noSong', 'noContent', 'noDifficulty', 'noTuning']);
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

  const problems = ({ summary, ...f }: typeof fix) => submitProblems({ fields: f, summary, original: fields });

  it('needs a change', () => {
    expect(problems(fix)).toEqual([]);
    expect(problems({ ...fields, summary: '' })).toEqual(['nothingChanged']);
    expect(problems({ ...fields, summary: 'Only a note' })).toEqual(['nothingChanged']);
    expect(problems({ ...fields, summary: '', capo: 3 })).toEqual([]);
    expect(problems({ ...fields, summary: '', versionDescription: 'Moved from the content' })).toEqual([]);
  });

  it('can’t be checked until the tab has loaded, and needs no song', () => {
    expect(submitProblems({ fields: fix, summary: '', original: null })).toEqual(['tabNotLoaded']);
  });

  it('rejects the same out-of-range fields as a new tab, and a long summary', () => {
    expect(problems({ ...fix, content: '' })).toEqual(['noContent']);
    expect(problems({ ...fix, difficulty: '' })).toEqual(['noDifficulty']);
    expect(problems({ ...fix, capo: 31 })).toEqual(['capoOutOfRange']);
    expect(problems({ ...fix, tuning: 'E A D G' })).toEqual(['tuningDoesNotFitType']);
    expect(problems({ ...fix, summary: 'x'.repeat(501) })).toEqual(['summaryTooLong']);
  });
});

describe('tunings', () => {
  // The list in `guitarTunings()` of the backend's firestore.rules, which refuses any other tuning: change both together.
  it('offers the tunings the Firestore rules allow', () => {
    expect(TUNINGS.map((t) => t.value).sort()).toEqual([
      'B E A D F# B',
      'B F# B E G# C#',
      'Bb F Bb Eb G C',
      'C F Bb Eb G C',
      'C G C F A D',
      'C G C G C E',
      'C# F# B E G# C#',
      'D A D F# A D',
      'D A D G A D',
      'D A D G B D',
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
    expect(CHORD_TUNINGS.guitar.map((t) => t.notes).sort()).toEqual(TUNINGS.map((t) => t.value).sort());
  });

  it('names each tuning’s strings, lowest first', () => {
    expect(tuningStrings(STANDARD_TUNING)).toEqual(['E', 'A', 'D', 'G', 'B', 'E']);
    expect(tuningStrings('D A D F# A D')).toEqual(['D', 'A', 'D', 'F#', 'A', 'D']);
  });

  it('reads tuning strings like TabTuning.fromString', () => {
    expect(tuningFromString('E A D G B E')).toBe('E A D G B E');
    expect(tuningFromString('DropD')).toBe('D A D G B E');
    expect(tuningFromString('HalfStepDown')).toBe('Eb Ab Db Gb Bb Eb');
    expect(tuningFromString('D# G# C# F# A# D#')).toBe('Eb Ab Db Gb Bb Eb');
    expect(tuningFromString('Eb Ab Db Gb Bb Eb')).toBe('Eb Ab Db Gb Bb Eb');
    expect(tuningFromString('C G C G C E')).toBe('C G C G C E');
    expect(tuningFromString('nonsense')).toBeNull();
  });
});

describe('tunings by tab type', () => {
  const problems = (tuning: string, type: string) => submitProblems({ fields: { ...fields, tuning }, summary: '', song, type });

  // The rules' `bassTunings()`, the bass tunings with chord shapes: change both together.
  it('offers each type its instrument’s tunings, and drums none', () => {
    expect(tuningsForType('Chords')).toEqual(TUNINGS);
    expect(tuningsForType('Tabs')).toEqual(TUNINGS);
    expect(BASS_TUNINGS.map((t) => t.value).sort()).toEqual(['C G C F', 'D A D G', 'E A D G', 'Eb Ab Db Gb']);
    expect(BASS_TUNINGS.map((t) => t.value).sort()).toEqual(CHORD_TUNINGS.bass.map((t) => t.notes).sort());
    expect(tuningsForType('Bass Tabs')).toEqual(BASS_TUNINGS);
    expect(tuningsForType('Drum Tabs')).toEqual([]);
  });

  it('only accepts a tuning for the type’s instrument, like tuningFitsType in firestore.rules', () => {
    expect(tuningFits('Bass Tabs', 'E A D G')).toBe(true);
    expect(tuningFits('Bass Tabs', STANDARD_TUNING)).toBe(false);
    expect(tuningFits('Drum Tabs', '')).toBe(true);
    expect(tuningFits('Drum Tabs', STANDARD_TUNING)).toBe(false);
    expect(tuningFits('Ukulele Chords', 'G C E A')).toBe(true);
    expect(problems('E A D G', 'Bass Tabs')).toEqual([]);
    expect(problems(STANDARD_TUNING, 'Bass Tabs')).toEqual(['tuningDoesNotFitType']);
    expect(problems('', 'Bass Tabs')).toEqual(['noTuning']);
    expect(problems('', 'Drum Tabs')).toEqual([]);
  });

  it('lets a stored bass, drum or ukulele tab be fixed, by the type its instrument gives it', () => {
    const stored: [string, string, string][] = [['Tabs', 'bass', 'E A D G'], ['Tabs', 'drums', ''], ['Chords', 'ukulele', 'G C E A']];
    for (const [type, instrument, tuning] of stored) {
      const original = { ...fields, tuning };
      const fixed = { ...original, capo: 3 };
      expect(submitProblems({ fields: fixed, summary: '', original, type: typeOf({ type, instrument }) })).toEqual([]);
    }
  });

  it('stores bass and drum tabs as Tabs with an instrument, which the rules require of new tabs', () => {
    const bass = newTabDocument('t1', song, { ...fields, tuning: 'E A D G' }, 1, 'u1', false, 'Bass Tabs');
    expect(bass.type).toBe('Tabs');
    expect((bass as { instrument?: string }).instrument).toBe('bass');
    const drums = newTabDocument('t1', song, { ...fields, tuning: '' }, 1, 'u1', false, 'Drum Tabs');
    expect([drums.type, (drums as { instrument?: string }).instrument]).toEqual(['Tabs', 'drums']);
    expect('instrument' in newTabDocument('t1', song, fields, 1, 'u1', false, 'Tabs')).toBe(false);
  });

  it('offers every instrument its tunings with chord shapes, and names a banjo’s short string', () => {
    expect(tuningsForType('Banjo Tabs').map((t) => t.label)).toEqual(['Open G', 'Double C', 'Drop C', 'Sawmill', 'Open D', 'Double D']);
    expect(tuningStrings('F# D F# A D')).toEqual(['f#', 'D', 'F#', 'A', 'D']);
    expect(tuningsForType('7-String Guitar Tabs')).toHaveLength(5);
    expect(tuningFits('Banjo Tabs', STANDARD_TUNING)).toBe(false);
    expect(tuningFits('Ukulele Tabs', STANDARD_TUNING)).toBe(false);
    expect(tuningStrings('G D G B D')).toEqual(['g', 'D', 'G', 'B', 'D']);
    for (const { type } of NEW_TAB_KINDS) for (const { value } of tuningsForType(type)) expect(tuningFits(type, value)).toBe(true);
  });

  it('sends no tuning for drums', () => {
    expect(newTabDocument('t1', song, { ...fields, tuning: STANDARD_TUNING }, 1, 'u1', false, 'Drum Tabs').tuning).toBe('');
    expect(newTabDocument('t1', song, { ...fields, tuning: 'E A D G' }, 1, 'u1', false, 'Bass Tabs').tuning).toBe('E A D G');
  });

  it('reads a stored tuning for the tab’s type', () => {
    expect(tuningFromString('E A D G', 'Bass Tabs')).toBe('E A D G');
    expect(tuningFromString('E A D G B E', 'Drum Tabs')).toBe('');
    expect(tuningFromString('G C E A', 'Ukulele Chords')).toBe('G C E A');
    expect(tuningFits('Chords', tuningFromString('G C E A', 'Chords') ?? '')).toBe(false);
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
    const problems = (f: NewTabFields) => submitProblems({ fields: f, summary: '', original: fields });
    expect(problems(fields)).toEqual(['nothingChanged']);
    expect(problems({ ...fields, capo: 3 })).toEqual([]);
    expect(problems({ ...fields, content: '' })).toEqual(['noContent']);
  });
});
