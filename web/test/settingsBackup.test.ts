import { beforeEach, describe, expect, it, vi } from 'vitest';
import { NO_CUSTOMIZATION, ORIGINAL_LEVEL } from '../src/model/chordSimplify';
import { exportSettings, fileTabSettings, hasSettings, PORTABLE_SETTINGS, restoreSettings, SIMPLIFY_LEVELS, type SharedSettings } from '../src/model/settingsBackup';
import type { StoredCustomTuning } from '../src/model/tuner';
import { parsePreferences } from '../src/store/settings';
import { getTunerSettings } from '../src/store/tuner';

/** Who restores a backup, with and without Pro */
const PRO = { isPlus: true, isSignedIn: true };
const FREE = { isPlus: false, isSignedIn: true };

/** What a browser nobody changed anything in has */
const defaults: SharedSettings = { preferences: parsePreferences(undefined), tuner: getTunerSettings() };

/** A tuning the user made */
const mine: StoredCustomTuning = { id: 'custom_1', instrument: 'Guitar', name: 'Mine', strings: [38, 45, 50, 55, 59, 62] };

/** Every setting that goes in backups, changed from its default */
const changed: SharedSettings = {
  preferences: {
    theme: 'dark',
    fontStyle: 'monospace',
    compactSpacing: true,
    songColumns: 'Three',
    fitSongOnPage: true,
    tabViewMode: 'ChordMap',
    favoritesSort: 'artistName',
    popularSort: 'newlyAdded',
    playlistsSort: 'dateCreated',
    instrument: 'tenorBanjo',
    chordTunings: { guitar: 'D A D G A D', bass: 'E A D G', ukulele: 'G C E A', banjo: 'G D G B D', tenorBanjo: 'C G D A' },
    chordNotation: 'german',
    useFlats: true,
    simplifyLevel: 2,
    simplifyCustom: true,
    chordCustomization: { added: ['HALF_DIM'], removed: ['SUS4'], keepBass: true, keepRepeats: true },
    pinChords: true,
    pinChordsLandscape: false,
    pinnedChordRows: 3,
    pinnedChordColumns: 2,
    pageTurnerMode: 'lineDown',
    keepPlayHistory: false,
    autoscrollMode: 'FollowChords',
    chordFollowCalibration: null,
    chordFollowTapTipShown: false,
  },
  tuner: { tuningId: mine.id, mode: 'Chromatic', a4Hz: 432, customTunings: [mine], favoriteTuningIds: [mine.id, 'guitar_standard'], haptics: false },
};

/** The `settings` section of a backup, as read back from a file */
const backup = (settings: SharedSettings): Record<string, unknown> => JSON.parse(JSON.stringify(exportSettings(settings, new Map(), 0.5)));

// the scenarios of the app's SettingsBackupTest
describe('restoring settings', () => {
  it('restores every setting in another browser', () => {
    expect(restoreSettings(defaults, backup(changed), PRO)).toEqual({ settings: changed, needPro: false });
  });

  it("writes the app's names", () => {
    expect(backup(changed)).toEqual({
      theme: 'dark',
      fontStyle: 'monospace',
      compactSpacing: true,
      songColumns: 'three',
      fitSongOnPage: true,
      tabViewMode: 'chordMap',
      favoritesSort: 'artist',
      popularSort: 'newlyAdded',
      playlistSort: 'dateAdded',
      instrument: 'tenorBanjo',
      chordTunings: { guitar: 'D A D G A D', bass: 'E A D G', ukulele: 'G C E A', banjo: 'G D G B D', tenorBanjo: 'C G D A' },
      chordNotation: 'german',
      useFlats: true,
      chordSimplify: { level: 'sevenths', customize: true, keep: ['m7b5'], simplify: ['sus4'], keepBassNotes: true, keepRepeats: true },
      pinChords: true,
      pinChordsInLandscape: false,
      pinnedChordRows: 3,
      pinnedChordColumns: 2,
      autoscrollMode: 'followChords',
      pageTurner: 'line',
      keepPlayHistory: false,
      customTunings: [{ id: 'custom_1', instrument: 'guitar', name: 'Mine', strings: [38, 45, 50, 55, 59, 62] }],
      tunerTuning: 'custom_1',
      tunerMode: 'chromatic',
      tunerA4: 432,
      favoriteTunings: ['custom_1', 'guitar_standard'],
      tunerHaptics: false,
    });
  });

  it('restores defaults over what the browser has, except what is only added or left out', () => {
    const { settings } = restoreSettings(changed, backup(defaults), PRO);
    expect(settings.tuner).toEqual({ ...defaults.tuner, customTunings: [mine], favoriteTuningIds: [mine.id, 'guitar_standard'] });
    expect(settings.preferences).toEqual({
      ...defaults.preferences,
      chordTunings: { guitar: 'E A D G B E', bass: 'E A D G', ukulele: 'G C E A', banjo: 'G D G B D', tenorBanjo: 'C G D A' },
      pinnedChordRows: 3,
      pinnedChordColumns: 2,
    });
  });

  it('skips invalid and unknown values, and restores the rest', () => {
    const before: SharedSettings = { ...defaults, tuner: { ...defaults.tuner, mode: 'Manual' } };
    const file = {
      theme: 'hologram',
      fontStyle: 3,
      favoritesSort: null,
      playlistSort: 'toString',
      tunerA4: 20,
      pinnedChordRows: 0,
      useFlats: [true],
      instrument: { name: 'guitar' },
      tunerTuning: 'nope',
      chordSimplify: { level: 'none' },
      chordTunings: { guitar: 'A A A A A A', ukulele: 'D G B E', kazoo: 'C' },
      customTunings: [
        { id: 'custom_2', instrument: 'kazoo', name: 'K', strings: [60] },
        { id: 'guitar_standard', instrument: 'guitar', name: 'Hides', strings: [60] },
        { id: 'custom_3', instrument: 'guitar', name: 'Low', strings: [1] },
        { id: 'custom_4', instrument: 'ukulele', name: 'Good', strings: [60, 64] },
      ],
      fromTheFuture: { a: 1 },
      chordNotation: 'solfege',
    };
    expect(restoreSettings(before, file, PRO).settings).toEqual({
      preferences: { ...defaults.preferences, chordTunings: { ukulele: 'D G B E' }, chordNotation: 'solfege' },
      tuner: { ...before.tuner, customTunings: [{ id: 'custom_4', instrument: 'Ukulele', name: 'Good', strings: [60, 64] }] },
    });
  });

  it('ignores what only the app has', () => {
    const file = {
      instrument: 'guitar7',
      // orders those lists can't have
      favoritesSort: 'newlyAdded',
      popularSort: 'dateAdded',
      autoscrollSpeed: 0.7,
      autoscrollMode: 'followChords',
      immersiveMode: 'whileAutoscrolling',
      chordSimplify: { level: 'majors', customize: false, keep: [], simplify: [], keepExtensions: true },
    };
    expect(restoreSettings(defaults, file, PRO)).toEqual({ settings: { ...defaults, preferences: { ...defaults.preferences, simplifyLevel: 0, autoscrollMode: 'FollowChords' } }, needPro: false });
  });

  it('leaves out the settings that need Pro without it, and says so', () => {
    expect(restoreSettings(defaults, backup(changed), FREE)).toEqual({
      settings: {
        preferences: {
          ...changed.preferences,
          instrument: 'guitar',
          chordTunings: { bass: 'E A D G', ukulele: 'G C E A', banjo: 'G D G B D', tenorBanjo: 'C G D A' },
          simplifyCustom: false,
          chordCustomization: NO_CUSTOMIZATION,
          pageTurnerMode: 'autoscroll',
        },
        tuner: { ...defaults.tuner, mode: 'Chromatic', favoriteTuningIds: ['guitar_standard'], haptics: false },
      },
      needPro: true,
    });
  });

  it('only follows chords for someone signed in, without mentioning Pro', () => {
    const file = { autoscrollMode: 'followChords' };
    expect(restoreSettings(defaults, file, { isPlus: false, isSignedIn: false })).toEqual({ settings: defaults, needPro: false });
    expect(restoreSettings(defaults, file, FREE).settings.preferences.autoscrollMode).toBe('FollowChords');
  });

  it("doesn't mention Pro for a free user's own backup", () => {
    expect(restoreSettings(defaults, backup(defaults), FREE)).toEqual({ settings: defaults, needPro: false });
  });

  it("adds custom tunings to the browser's own", () => {
    const own = { ...mine, id: 'custom_own', name: 'Own' };
    const before = { ...defaults, tuner: { ...defaults.tuner, customTunings: [own, { ...mine, name: 'Old name' }] } };
    const file = { customTunings: [{ id: 'custom_1', instrument: 'guitar', name: 'Mine', strings: mine.strings }] };
    expect(restoreSettings(before, file, PRO).settings.tuner.customTunings).toEqual([own, mine]);
  });
});

it("adds stars to the browser's own, without tunings that don't exist", () => {
  const before = { ...defaults, tuner: { ...defaults.tuner, favoriteTuningIds: ['guitar_drop_d'] } };
  const file = { favoriteTunings: ['guitar_standard', 'nope', 3, 'guitar_standard'] };
  expect(restoreSettings(before, file, PRO).settings.tuner.favoriteTuningIds).toEqual(['guitar_drop_d', 'guitar_standard']);
});

describe('the settings of single tabs', () => {
  it("have the text size and speed, but not a speed that wasn't chosen", () => {
    const tabs = new Map([
      ['7567-1', { transpose: 2, fontSize: 20, autoscrollSpeed: 0.5 }],
      ['7567-2', { transpose: 0, autoscrollSpeed: 0.3 }],
      ['7567-3', { transpose: 2, autoscrollSpeed: 0.5 }],
    ]);
    expect(exportSettings(defaults, tabs, 0.5).tabs).toEqual({ '7567-1': { textSize: 20 }, '7567-2': { autoscrollSpeed: 0.3 } });
    expect(exportSettings(defaults, new Map(), 0.5)).not.toHaveProperty('tabs');
  });

  it('are read without invalid ones, and sizes the website lacks become the nearest', () => {
    const file = { tabs: { a: { textSize: 900, autoscrollSpeed: 0.4 }, b: 5, c: { textSize: 42 }, d: { textSize: 6, autoscrollSpeed: 7 }, e: { textSize: 18.5 }, f: {} } };
    expect(Object.fromEntries(fileTabSettings(file, 10, 28))).toEqual({ a: { autoscrollSpeed: 0.4 }, c: { fontSize: 28 }, d: { fontSize: 10 }, e: { fontSize: 18.5 } });
    expect(fileTabSettings({ tabs: [1] }, 10, 28).size).toBe(0);
  });
});

it('only asks about settings this version knows', () => {
  expect(hasSettings({ theme: 'dark' })).toBe(true);
  expect(hasSettings({ tabs: {} })).toBe(true);
  expect(hasSettings({ fromTheFuture: 1 })).toBe(false);
  expect(hasSettings(['theme'])).toBe(false);
  expect(hasSettings(undefined)).toBe(false);
});

it('every simplify level has a name', () => {
  expect(SIMPLIFY_LEVELS).toHaveLength(ORIGINAL_LEVEL + 1);
});

// like the app's PortableSettingsTest: fails when a setting is added, until it's decided whether backups have it
it('every setting is in backups or left out on purpose', () => {
  const portable: Record<string, string> = {
    theme: 'theme',
    fontStyle: 'fontStyle',
    compactSpacing: 'compactSpacing',
    songColumns: 'songColumns',
    fitSongOnPage: 'fitSongOnPage',
    tabViewMode: 'tabViewMode',
    favoritesSort: 'favoritesSort',
    popularSort: 'popularSort',
    playlistsSort: 'playlistSort',
    instrument: 'instrument',
    chordTunings: 'chordTunings',
    chordNotation: 'chordNotation',
    useFlats: 'useFlats',
    simplifyLevel: 'chordSimplify',
    simplifyCustom: 'chordSimplify',
    chordCustomization: 'chordSimplify',
    pinChords: 'pinChords',
    pinChordsLandscape: 'pinChordsInLandscape',
    pinnedChordRows: 'pinnedChordRows',
    pinnedChordColumns: 'pinnedChordColumns',
    pageTurnerMode: 'pageTurner',
    keepPlayHistory: 'keepPlayHistory',
    autoscrollMode: 'autoscrollMode',
    customTunings: 'customTunings',
    tuningId: 'tunerTuning',
    mode: 'tunerMode',
    a4Hz: 'tunerA4',
    favoriteTuningIds: 'favoriteTunings',
    haptics: 'tunerHaptics',
  };
  /** Settings of this browser only, or hints already shown (`BACKUP_FORMAT.md`) */
  const leftOut = ['chordFollowCalibration', 'chordFollowTapTipShown'];
  expect([...Object.keys(defaults.preferences), ...Object.keys(defaults.tuner)].sort()).toEqual([...Object.keys(portable), ...leftOut].sort());
  expect(new Set(PORTABLE_SETTINGS.map((s) => s.name))).toEqual(new Set(Object.values(portable)));
});

describe('this browser’s settings', () => {
  let storage: Map<string, string>;
  beforeEach(() => {
    storage = new Map();
    vi.resetModules();
    vi.stubGlobal('document', { documentElement: { dataset: {} }, querySelectorAll: () => [] });
    vi.stubGlobal('localStorage', {
      getItem: (key: string) => storage.get(key) ?? null,
      setItem: (key: string, value: string) => void storage.set(key, value),
      key: (i: number) => [...storage.keys()][i] ?? null,
      get length() {
        return storage.size;
      },
    });
    return () => vi.unstubAllGlobals();
  });

  it('are exported and restored, keeping the key and the settings of a tab that the file lacks', async () => {
    storage.set('tabslite:tab:7567-1', JSON.stringify({ transpose: 2, autoscrollSpeed: 0.3 }));
    storage.set('tabslite:tabDrafts', '{}');
    const { restoreSettingsFrom, settingsForBackup } = await import('../src/store/settingsBackup');
    expect(settingsForBackup().tabs).toEqual({ '7567-1': { autoscrollSpeed: 0.3 } });

    expect(restoreSettingsFrom({ compactSpacing: true, tunerMode: 'manual', tabs: { '7567-1': { textSize: 20 }, '7567-2': { autoscrollSpeed: 1 } } }, FREE)).toBe(false);

    expect(JSON.parse(storage.get('tabslite:preferences')!).compactSpacing).toBe(true);
    expect(JSON.parse(storage.get('tabslite:tuner')!).mode).toBe('Manual');
    expect(JSON.parse(storage.get('tabslite:tab:7567-1')!)).toEqual({ transpose: 2, autoscrollSpeed: 0.3, fontSize: 20 });
    expect(JSON.parse(storage.get('tabslite:tab:7567-2')!)).toEqual({ transpose: 0, autoscrollSpeed: 1 });
  });
});
