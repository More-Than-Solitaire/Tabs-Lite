import { readFileSync } from 'node:fs';
import { autoscrollPxPerSecond } from '../src/model/autoscroll';
import { describe, expect, it, vi } from 'vitest';
import { NO_CUSTOMIZATION, ORIGINAL_LEVEL } from '../src/model/chordSimplify';
import { DEFAULT_CALIBRATION } from '../src/model/chordTemplate';
import { PHONE_QUERIES } from '../src/model/tabLayout';
import { loadPreferences, parsePreferences, parseTabSettings, subscribePreferences, THEME_COLORS, updatePreferences, type Preferences } from '../src/store/settings';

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
      fontStyle: 'monospace',
      compactSpacing: true,
      songColumns: 'Auto',
      fitSongOnPage: true,
      tabViewMode: 'ChordMap',
      pageTurnerMode: 'pageDown',
      pinChords: true,
      pinChordsLandscape: false,
      pinnedChordColumns: 3,
      pinnedChordRows: 2,
      favoritesSort: 'songName',
      popularSort: 'newlyAdded',
      playlistsSort: 'dateModified',
      simplifyLevel: 1,
      simplifyCustom: true,
      chordCustomization: { added: ['DOM7'], removed: ['MINOR'], keepBass: true, keepRepeats: true },
      keepPlayHistory: false,
      autoscrollMode: 'FollowChords',
      chordFollowCalibration: { ...DEFAULT_CALIBRATION, sharpness: 7 },
      chordFollowTapTipShown: true,
    };
    expect(parsePreferences(JSON.parse(JSON.stringify(chosen)))).toEqual(chosen);
  });

  it('reads the old default font, stored without being chosen, as the default', () => {
    expect(parsePreferences({ fontStyle: 'mono', theme: 'dark' })).toMatchObject({ fontStyle: 'modern', theme: 'dark' });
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
      pinnedChordRows: 1.5,
      autoscrollMode: 'Warp',
      // a part of one is no use
      chordFollowCalibration: { minRms: 0.01 },
    });
    expect(parsed).toEqual({ ...defaults, pinChords: true, chordCustomization: { added: ['MIN7'], removed: [], keepBass: null, keepRepeats: null } });
  });
});

describe('parseTabSettings', () => {
  it('keeps the numbers stored for a tab, and no text size unless one was chosen', () => {
    expect(parseTabSettings(undefined)).toEqual({ transpose: 0, autoscrollSpeed: 0.5 });
    expect(parseTabSettings({ transpose: -2, fontSize: 18, autoscrollSpeed: 0 })).toEqual({ transpose: -2, fontSize: 18, autoscrollSpeed: 0 });
    expect(parseTabSettings({ transpose: '3', fontSize: null })).toEqual({ transpose: 0, autoscrollSpeed: 0.5 });
  });

  it("reads speeds stored before the slider had the app's, at the pace they had", () => {
    // what used to be the default
    expect(parseTabSettings({ scrollSpeed: 5 }).autoscrollSpeed).toBe(0.5);
    const faster = parseTabSettings({ scrollSpeed: 8 }).autoscrollSpeed;
    expect(autoscrollPxPerSecond(faster) / (4 * 1.4 ** 8)).toBeCloseTo(1, 1);
    expect(parseTabSettings({ scrollSpeed: 1 }).autoscrollSpeed).toBeGreaterThan(0);
  });
});

describe('THEME_COLORS', () => {
  const file = (path: string) => readFileSync(new URL(path, import.meta.url), 'utf8');

  it("matches the page background in style.css, and index.html's status bar colors", () => {
    const css = file('../src/style.css');
    expect(css.match(/^:root \{\s+--bg: (#\w+)/m)?.[1]).toBe(THEME_COLORS.light);
    expect(css.match(/^:root\[data-theme='dark'\] \{\s+--bg: (#\w+)/m)?.[1]).toBe(THEME_COLORS.dark);
    const html = file('../index.html');
    for (const [theme, color] of Object.entries(THEME_COLORS)) expect(html).toContain(`media="(prefers-color-scheme: ${theme})" content="${color}"`);
  });
});

describe('style.css', () => {
  const css = readFileSync(new URL('../src/style.css', import.meta.url), 'utf8').replaceAll('\r\n', '\n');
  /** The declarations of the rule that starts with `selector`, by property */
  const declarations = (selector: string) => {
    const start = css.indexOf(`${selector} {`);
    expect(start, selector).toBeGreaterThan(-1);
    const body = css.slice(css.indexOf('{', start) + 1, css.indexOf('}', start));
    return Object.fromEntries(body.split('\n').map((line) => line.trim()).filter(Boolean).map((line) => [line.slice(0, line.indexOf(':')), line.slice(line.indexOf(':') + 1).trim()]));
  };

  it("has the same dark colors for the system's dark mode and for Settings'", () => {
    const { 'color-scheme': scheme, ...chosen } = declarations(":root[data-theme='dark']");
    expect(scheme).toBe('dark;');
    expect(Object.keys(chosen).length).toBeGreaterThan(15);
    expect(declarations(":root:not([data-theme='light'])")).toEqual(chosen);
  });

  it("has the phone layouts' media queries", () => {
    for (const query of Object.values(PHONE_QUERIES)) expect(css).toContain(query);
  });

  it('has one width where phones end', () => {
    const widths = [...css.matchAll(/^@media.*$/gm)].flatMap(([rule]) => [...rule.matchAll(/(?:max|min)-width: ([\d.]+)(px|rem)/g)].map(([, size, unit]) => Number(size) * (unit === 'rem' ? 16 : 1)));
    expect(widths.filter((width) => width > 560 && width < 700 && width !== 600 && width !== 599.98)).toEqual([]);
  });
});

describe('updatePreferences', () => {
  it('keeps the other preferences, and applies the theme before anyone is told, even when storage refuses', () => {
    const dataset: Record<string, string> = {};
    vi.stubGlobal('document', { documentElement: { dataset }, querySelectorAll: () => [] });
    vi.stubGlobal('localStorage', {
      getItem: () => null,
      setItem: () => {
        throw new Error('storage disabled');
      },
    });
    const themes: (string | undefined)[] = [];
    const stop = subscribePreferences(() => themes.push(dataset.theme));
    updatePreferences({ theme: 'dark' });
    updatePreferences({ useFlats: true });
    stop();
    vi.unstubAllGlobals();

    expect(themes).toEqual(['dark', 'dark']);
    expect(loadPreferences()).toEqual({ ...defaults, theme: 'dark', useFlats: true });
  });
});
