import { describe, expect, it } from 'vitest';
import { chordChoice, INSTRUMENTS, isAvailable, standardTuning, stringLabels, TUNINGS, tuningLabel } from '../src/model/chordInstruments';
import { chordKey } from '../src/data/chords';

// Same checks as the app's ChordTuningTest.
describe('chord instruments and tunings', () => {
  const strings = { guitar: 6, bass: 4, ukulele: 4, banjo: 5, tenorBanjo: 4 } as const;

  it('starts each instrument with its free standard tuning, and the rest need Pro', () => {
    expect(standardTuning('guitar').notes).toBe('E A D G B E');
    expect(standardTuning('bass').notes).toBe('E A D G');
    expect(standardTuning('ukulele').notes).toBe('G C E A');
    expect(standardTuning('banjo').notes).toBe('G D G B D');
    expect(standardTuning('tenorBanjo').notes).toBe('C G D A');
    for (const tunings of Object.values(TUNINGS)) {
      expect(tunings[0].pro).toBe(false);
      expect(tunings.slice(1).every((t) => t.pro)).toBe(true);
    }
  });

  it('has one note per string in every tuning, with none listed twice', () => {
    for (const [instrument, tunings] of Object.entries(TUNINGS)) {
      for (const t of tunings) expect(t.notes.split(' ')).toHaveLength(strings[instrument as keyof typeof strings]);
      expect(new Set(tunings.map((t) => t.notes)).size).toBe(tunings.length);
    }
  });

  it('only marks tenor banjo as a Pro instrument', () => {
    expect(INSTRUMENTS.filter((i) => i.pro).map((i) => i.id)).toEqual(['tenorBanjo']);
    expect(isAvailable('tenorBanjo', standardTuning('tenorBanjo'), false)).toBe(false);
    expect(isAvailable('banjo', standardTuning('banjo'), false)).toBe(true);
    expect(isAvailable('bass', standardTuning('bass'), false)).toBe(true);
    expect(isAvailable('bass', TUNINGS.bass[1], false)).toBe(false);
    expect(isAvailable('guitar', TUNINGS.guitar[3], false)).toBe(false);
    expect(isAvailable('guitar', TUNINGS.guitar[3], true)).toBe(true);
  });

  it('falls back to free choices without Pro', () => {
    const prefs = { instrument: 'guitar', chordTunings: { guitar: 'D A D G A D' } };
    expect(chordChoice(prefs, true).tuning?.name).toBe('DADGAD');
    expect(chordChoice(prefs, false).tuning?.notes).toBe('E A D G B E');
    expect(chordChoice({ instrument: 'tenorBanjo' }, false)).toEqual({ instrument: 'guitar', tuning: standardTuning('guitar') });
    expect(chordChoice({ instrument: 'tenorBanjo' }, true).tuning?.notes).toBe('C G D A');
  });

  it('ignores unknown instruments and tunings', () => {
    expect(chordChoice({ instrument: 'kazoo' }, true)).toEqual({ instrument: 'guitar', tuning: standardTuning('guitar') });
    expect(chordChoice({ instrument: 'ukulele', chordTunings: { ukulele: 'A D F# B' } }, true).tuning?.notes).toBe('G C E A');
    expect(chordChoice({ instrument: 'piano' }, false)).toEqual({ instrument: 'piano', tuning: null });
  });

  it('labels tunings by name and notes', () => {
    expect(tuningLabel(TUNINGS.guitar[1])).toBe('Drop D (D A D G B E)');
    expect(tuningLabel(TUNINGS.guitar[8])).toBe('C# Standard (C# F# B E G# C#)');
    expect(tuningLabel({ notes: 'C G C G C E', pro: true })).toBe('C G C G C E');
  });

  it('names the strings, with the highest in lower case when another has its note', () => {
    const standard = (i: keyof typeof strings) => stringLabels(i, standardTuning(i));
    expect(standard('guitar')).toEqual(['E', 'A', 'D', 'G', 'B', 'e']);
    expect(standard('banjo')).toEqual(['g', 'D', 'G', 'B', 'D']);
    expect(standard('tenorBanjo')).toEqual(['C', 'G', 'D', 'A']);
    expect(standard('bass')).toEqual(['E', 'A', 'D', 'G']);
    expect(standard('ukulele')).toEqual(['G', 'C', 'E', 'A']);
    expect(stringLabels('guitar', TUNINGS.guitar[3])).toEqual(['D', 'A', 'D', 'G', 'A', 'd']);
  });

  it('keeps the saved-shape key from before tunings for standard tuning', () => {
    expect(chordKey('G', 'guitar')).toBe('guitar:G');
    expect(chordKey('G', 'guitar', 'E A D G B E')).toBe('guitar:G');
    expect(chordKey('G', 'bass', 'D A D G')).toBe('bass:D A D G:G');
    expect(chordKey('G', 'guitar', 'D A D G A D')).toBe('guitar:D A D G A D:G');
  });
});
