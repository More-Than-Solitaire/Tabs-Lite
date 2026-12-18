import { describe, expect, it } from 'vitest';
import { NO_CUSTOMIZATION, ORIGINAL_LEVEL } from '../src/model/chordSimplify';
import { parsePreferences, parseTabSettings, type Preferences } from '../src/store/settings';

const defaults = parsePreferences(undefined);

describe('parsePreferences', () => {
  it('gives the defaults when nothing is stored', () => {
    expect(defaults).toMatchObject({ theme: 'system', instrument: 'guitar', chordTunings: {}, simplifyLevel: ORIGINAL_LEVEL, pinChords: false, pinChordsLandscape: true });
    expect(defaults.chordCustomization).toEqual(NO_CUSTOMIZATION);
    expect(parsePreferences('dark')).toEqual(defaults);
  });

  it('reads back what was stored', () => {
    const chosen: Preferences = {
      useFlats: true,
      chordNotation: 'german',
      instrument: 'ukulele',
      chordTunings: { guitar: 'D A D G B E' },
      theme: 'dark',
      fontStyle: 'modern',
      pageTurnerMode: 'pageDown',
      pinChords: true,
      pinChordsLandscape: false,
      pinnedChordColumns: 3,
      favoritesSort: 'songName',
      simplifyLevel: 1,
      simplifyCustom: true,
      chordCustomization: { added: ['DOM7'], removed: ['MINOR'], keepBass: true, keepRepeats: true },
    };
    expect(parsePreferences(JSON.parse(JSON.stringify(chosen)))).toEqual(chosen);
  });

  it('takes the default for a value this version does not know', () => {
    const parsed = parsePreferences({
      theme: 'sepia',
      useFlats: 'yes',
      instrument: 'theremin',
      chordTunings: null,
      pageTurnerMode: 'removed',
      simplifyLevel: 99,
      chordCustomization: { added: ['MIN7', 'NOT_A_CHORD'], removed: 'all', keepBass: 'maybe' },
      pinChords: true,
      pinChordsLandscape: 'no',
      pinnedChordColumns: 0,
    });
    expect(parsed).toEqual({ ...defaults, pinChords: true, chordCustomization: { added: ['MIN7'], removed: [], keepBass: null, keepRepeats: null } });
  });
});

describe('parseTabSettings', () => {
  it('keeps the numbers stored for a tab, and no text size unless one was chosen', () => {
    expect(parseTabSettings(undefined)).toEqual({ transpose: 0, scrollSpeed: 5 });
    expect(parseTabSettings({ transpose: -2, fontSize: 18, scrollSpeed: 7 })).toEqual({ transpose: -2, fontSize: 18, scrollSpeed: 7 });
    expect(parseTabSettings({ transpose: '3', fontSize: null })).toEqual({ transpose: 0, scrollSpeed: 5 });
  });
});
