import { afterEach, expect, test, vi } from 'vitest';
import { applyTheme, loadPreferences, THEME_COLORS } from './settings';

afterEach(() => vi.unstubAllGlobals());

/** A theme-color meta element as Chrome before 93 has it: the `media` attribute, without a property for it */
function oldBrowserMeta(media: string) {
  return { content: '', getAttribute: (name: string) => (name === 'media' ? media : null) };
}

/** What applying `theme` makes the status bar colors for a light and a dark system theme */
function statusBarColors(theme: 'system' | 'light' | 'dark'): string[] {
  const metas = [oldBrowserMeta('(prefers-color-scheme: light)'), oldBrowserMeta('(prefers-color-scheme: dark)')];
  vi.stubGlobal('document', { documentElement: { dataset: {} }, querySelectorAll: () => metas });
  applyTheme({ ...loadPreferences(), theme });
  return metas.map((meta) => meta.content);
}

test('the status bar follows the theme in browsers without HTMLMetaElement.media', () => {
  expect(statusBarColors('system')).toEqual([THEME_COLORS.light, THEME_COLORS.dark]);
  expect(statusBarColors('light')).toEqual([THEME_COLORS.light, THEME_COLORS.light]);
  expect(statusBarColors('dark')).toEqual([THEME_COLORS.dark, THEME_COLORS.dark]);
});
