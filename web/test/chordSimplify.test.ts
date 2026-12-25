import { describe, expect, it } from 'vitest';
import {
  applyCustomization,
  customizes,
  effectiveProfile,
  NO_CUSTOMIZATION,
  ORIGINAL_LEVEL,
  parseChord,
  profileForLevel,
  simplifyChord,
  simplifyContent,
  withQuality,
  type ChordQuality,
} from '../src/model/chordSimplify';
import { parseTabContent, type TabLine } from '../src/model/tabContent';

// the same cases as the app's ChordSimplifierTest and TabContentSimplifyTest

const chords = ['D7/G', 'Am7', 'Bdim', 'Caug', 'Dsus4/F#', 'Dsus2', 'Cmaj7', 'Cmaj9', 'Em7b5', 'G9', 'G13', 'F#m11/C#', 'C5', 'Cadd9/G', 'Bb6', 'E7#9', 'Am/G'];
const atLevel = (level: number) => chords.map((c) => simplifyChord(c, profileForLevel(level)));

describe('simplify levels', () => {
  it('level 0 keeps only major chords', () => {
    expect(atLevel(0)).toEqual(['D', 'A', 'B', 'C', 'D', 'D', 'C', 'C', 'E', 'G', 'G', 'F#', 'C', 'C', 'Bb', 'E', 'A']);
  });

  it('level 1 keeps minors too', () => {
    expect(atLevel(1)).toEqual(['D', 'Am', 'Bm', 'C', 'D', 'D', 'C', 'C', 'Em', 'G', 'G', 'F#m', 'C', 'C', 'Bb', 'E', 'Am']);
  });

  it('level 2 keeps sevenths and sus', () => {
    expect(atLevel(2)).toEqual(['D7', 'Am7', 'Bm', 'C', 'Dsus4', 'D', 'C', 'C', 'Em7', 'G7', 'G7', 'F#m7', 'C', 'C', 'Bb', 'E7', 'Am']);
  });

  it('level 3 keeps bass notes', () => {
    expect(atLevel(3)).toEqual(['D7/G', 'Am7', 'Bm', 'C', 'Dsus4/F#', 'D', 'C', 'C', 'Em7', 'G7', 'G7', 'F#m7/C#', 'C', 'C/G', 'Bb', 'E7', 'Am/G']);
  });

  it('level 4 keeps every chord as written', () => {
    expect(atLevel(ORIGINAL_LEVEL)).toEqual(chords);
    expect(effectiveProfile(ORIGINAL_LEVEL, null)).toBeNull();
  });

  it('keeps the spelling of chords that are already simple enough', () => {
    const profile = profileForLevel(2);
    expect(simplifyChord('Amin', profile)).toBe('Amin');
    expect(simplifyChord('Dsus', profile)).toBe('Dsus');
    expect(simplifyChord('Ebm7', profile)).toBe('Ebm7');
  });

  it('leaves text that is not a chord alone', () => {
    for (const text of ['N.C.', 'Chorus', 'Bridge', 'x2', 'Easy', '']) {
      expect(simplifyChord(text, profileForLevel(0))).toBe(text);
    }
  });

  it('recognizes spellings of the same kind', () => {
    const kinds: Record<string, ChordQuality> = {
      'C-': 'MINOR',
      Cmi: 'MINOR',
      CM7: 'MAJ7',
      'CΔ': 'MAJ7',
      Cmaj: 'MAJOR',
      'C°7': 'DIM7',
      'Cø': 'HALF_DIM',
      'Cm7-5': 'HALF_DIM',
      'C+': 'AUG',
      'Cm(maj7)': 'MIN_MAJ7',
      CmM7: 'MIN_MAJ7',
      C7sus4: 'SEVEN_SUS4',
      'C(add9)': 'ADD9',
      'C6/9': 'SIX',
      Cm6: 'MINOR_SIX',
    };
    for (const [name, kind] of Object.entries(kinds)) {
      expect(parseChord(name)?.quality, name).toBe(kind);
    }
  });
});

describe('customizing', () => {
  it('can turn minors into majors', () => {
    const profile = applyCustomization(withQuality(NO_CUSTOMIZATION, 'MINOR', false), profileForLevel(1));
    expect(simplifyChord('Am', profile)).toBe('A');
    expect(simplifyChord('Bdim', profile)).toBe('B');
  });

  it('can keep the chords one instrument plays', () => {
    // an instrument with major, minor, dim, aug, 7, maj7 and m7 chords for each root (issue #150)
    const customization = (['DIM', 'AUG', 'DOM7', 'MAJ7', 'MIN7'] as ChordQuality[]).reduce((c, q) => withQuality(c, q, true), NO_CUSTOMIZATION);
    const profile = applyCustomization(customization, profileForLevel(1));
    expect(['Cadd9', 'Em7b5', 'Bdim7', 'Caug', 'Cmaj9', 'G13', 'Dsus4/F#', 'Am/G'].map((c) => simplifyChord(c, profile))).toEqual([
      'C',
      'Em7',
      'Bdim',
      'Caug',
      'Cmaj7',
      'G7',
      'D',
      'Am',
    ]);
  });

  it('keeps changes when the slider moves', () => {
    const customization = withQuality(NO_CUSTOMIZATION, 'MAJ7', true);
    expect(simplifyChord('Cmaj9', applyCustomization(customization, profileForLevel(0)))).toBe('Cmaj7');
    expect(simplifyChord('Am7', applyCustomization(customization, profileForLevel(1)))).toBe('Am');
    expect(simplifyChord('Am7', applyCustomization(customization, profileForLevel(2)))).toBe('Am7');
  });

  it("can't remove major chords", () => {
    const profile = applyCustomization(withQuality(NO_CUSTOMIZATION, 'MAJOR', false), profileForLevel(0));
    expect(simplifyChord('C7', profile)).toBe('C');
  });

  it('only changes what was changed at the top level', () => {
    expect(effectiveProfile(ORIGINAL_LEVEL, NO_CUSTOMIZATION)).toBeNull();
    const profile = effectiveProfile(ORIGINAL_LEVEL, { ...NO_CUSTOMIZATION, keepBass: false })!;
    expect(simplifyChord('G9/B', profile)).toBe('G9');
  });
});

describe('simplifyContent', () => {
  it('remembers the chord the tab has', () => {
    const { content, originals } = simplifyContent('{ch:C} {ch:Am7}\n[tab]{ch:A}   {ch:Am}Hello {ch:D/F#}world[/tab]', profileForLevel(0));
    const [inline, tab] = parseTabContent(content, originals).blocks;
    expect(inline.lines[0]).toEqual([{ kind: 'chord', chord: 'C' }, { kind: 'text', text: ' ' }, { kind: 'chord', chord: 'A', original: 'Am7' }]);
    // the Am is gone, so the chord after it isn't given its original
    expect((tab.lines[0] as TabLine).chords.map(({ chord, original }) => [chord, original])).toEqual([['A', undefined], ['D', 'D/F#']]);
  });

  const majorsOnly = profileForLevel(0);

  it('makes chords simpler', () => {
    expect(simplifyContent('{ch:D7/G}Today is {ch:Am7}gonna be', profileForLevel(1)).content).toBe('{ch:D}Today is {ch:Am}gonna be');
  });

  it('removes a chord that repeats the one before it', () => {
    expect(simplifyContent('[tab]{ch:A}   {ch:Am}Hello world[/tab]', majorsOnly).content).toBe('[tab]{ch:A}   Hello world[/tab]');
  });

  it('only removes repeats next to each other', () => {
    expect(simplifyContent('{ch:A} {ch:D} {ch:Am}', majorsOnly).content).toBe('{ch:A} {ch:D} {ch:A}');
  });

  it('keeps repeats on different lines', () => {
    expect(simplifyContent('{ch:A}one\n{ch:Am}two', majorsOnly).content).toBe('{ch:A}one\n{ch:A}two');
  });

  it('can keep repeats', () => {
    const profile = applyCustomization({ ...NO_CUSTOMIZATION, keepRepeats: true }, majorsOnly);
    expect(simplifyContent('{ch:A} {ch:Am}', profile).content).toBe('{ch:A} {ch:A}');
  });

  it('keeps repeats at every chord unless the user removes them', () => {
    const every = profileForLevel(ORIGINAL_LEVEL);
    expect(applyCustomization(NO_CUSTOMIZATION, every).removeRepeats).toBe(false);
    expect(applyCustomization({ ...NO_CUSTOMIZATION, removed: ['MAJ7'] }, every).removeRepeats).toBe(false);
    expect(applyCustomization({ ...NO_CUSTOMIZATION, keepRepeats: false }, every).removeRepeats).toBe(true);
  });

  it('knows when changes match the level', () => {
    expect(customizes(NO_CUSTOMIZATION, 1)).toBe(false);
    expect(customizes({ ...NO_CUSTOMIZATION, added: ['MINOR'] }, 1)).toBe(false);
    expect(customizes({ ...NO_CUSTOMIZATION, keepRepeats: true }, 1)).toBe(true);
  });
});
