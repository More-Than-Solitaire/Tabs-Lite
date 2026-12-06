import type { PageTurnerMode } from '../store/settings';

/** Ported from the app's PageTurnerKeys.kt. */
const PAGE_SCROLL_FRACTION = 0.9;
const AUTOSCROLL_BACK_LINES = 2;

export type PageTurnerDirection = 'forward' | 'back';

/** Page turners and foot pedals act as keyboards, and models send different keys, so accept the common ones. */
export function pageTurnerDirection(key: string): PageTurnerDirection | null {
  switch (key) {
    case 'PageDown':
    case 'ArrowDown':
    case 'ArrowRight':
    case ' ':
    case 'Enter':
    case 'MediaTrackNext':
    case 'MediaPlayPause':
      return 'forward';
    case 'PageUp':
    case 'ArrowUp':
    case 'ArrowLeft':
    case 'MediaTrackPrevious':
      return 'back';
    default:
      return null;
  }
}

export type PageTurnerAction = { kind: 'toggleAutoscroll' } | { kind: 'scroll'; by: number };

/**
 * What a key press does in the tab view, or null to leave it to the browser.
 *
 * @param repeat Whether this is auto-repeat from a held key
 */
export function pageTurnerAction(
  key: string,
  repeat: boolean,
  mode: PageTurnerMode,
  viewportHeight: number,
  lineHeight: number,
): PageTurnerAction | null {
  if (mode === 'off') return null;
  const direction = pageTurnerDirection(key);
  if (!direction) return null;
  const sign = direction === 'forward' ? 1 : -1;
  switch (mode) {
    case 'autoscroll':
      if (direction === 'forward') return repeat ? { kind: 'scroll', by: 0 } : { kind: 'toggleAutoscroll' };
      return { kind: 'scroll', by: -AUTOSCROLL_BACK_LINES * lineHeight };
    case 'pageDown':
      return { kind: 'scroll', by: sign * viewportHeight * PAGE_SCROLL_FRACTION };
    case 'lineDown':
      return { kind: 'scroll', by: sign * lineHeight };
  }
}

/** Lines that are tablature (e|---3---|) rather than lyrics; they stay monospace in the Modern font. */
export function isTablatureLine(text: string): boolean {
  return /[-|]{3,}/.test(text);
}
