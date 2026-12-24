/**
 * Keyboard shortcuts, with the same keys as the app (TabKeyboardShortcuts.kt): Ctrl on most keyboards, ⌘ on
 * Apple ones.
 */

/** The parts of a KeyboardEvent the shortcuts look at */
export interface KeyPress {
  key: string;
  ctrlKey: boolean;
  metaKey: boolean;
  altKey: boolean;
  shiftKey: boolean;
}

export type TabShortcut = 'textBigger' | 'textSmaller' | 'transposeUp' | 'transposeDown' | 'toggleAutoscroll' | 'nextSong' | 'previousSong';

/** Whether the keyboard is an Apple one, whose shortcuts use ⌘ rather than Ctrl */
export function isApplePlatform(platform: string): boolean {
  return /Mac|iPhone|iPad|iPod/.test(platform);
}

/** Only the platform's shortcut key (Ctrl, or ⌘ on Apple keyboards) is held, maybe with Shift */
function primaryOnly(press: KeyPress, apple: boolean): boolean {
  if (press.altKey) return false;
  return apple ? press.metaKey && !press.ctrlKey : press.ctrlKey && !press.metaKey;
}

/** Only Alt (⌥) is held */
function altOnly(press: KeyPress): boolean {
  return press.altKey && !press.ctrlKey && !press.metaKey && !press.shiftKey;
}

/**
 * The tab page shortcut a key press is, or null:
 * - Ctrl/⌘ + and Ctrl/⌘ −: bigger or smaller text
 * - Alt/⌥ ↑ and ↓: transpose up or down
 * - Ctrl/⌘ Enter: start or pause autoscroll
 * - Ctrl/⌘ → and ←: next or previous song in the playlist
 *
 * Every shortcut holds a modifier, so none of them is a page turner press.
 */
export function tabShortcut(press: KeyPress, apple: boolean): TabShortcut | null {
  if (primaryOnly(press, apple)) {
    switch (press.key) {
      case '+':
      case '=':
        return 'textBigger';
      case '-':
        return 'textSmaller';
    }
    if (press.shiftKey) return null;
    switch (press.key) {
      case 'Enter':
        return 'toggleAutoscroll';
      case 'ArrowRight':
        return 'nextSong';
      case 'ArrowLeft':
        return 'previousSong';
    }
    return null;
  }
  if (altOnly(press)) {
    if (press.key === 'ArrowUp') return 'transposeUp';
    if (press.key === 'ArrowDown') return 'transposeDown';
  }
  return null;
}

/** What a key press in the tab editor asks for */
export type EditorShortcut = 'undo' | 'redo';

/** The tab editor shortcut a key press is, or null: Ctrl/⌘ Z to undo, Ctrl/⌘ Shift Z or Ctrl Y to redo */
export function editorShortcut(press: KeyPress, apple: boolean): EditorShortcut | null {
  if (!primaryOnly(press, apple)) return null;
  const key = press.key.toLowerCase();
  if (key === 'z') return press.shiftKey ? 'redo' : 'undo';
  // ⌘ Y opens the history in Safari
  return key === 'y' && !press.shiftKey && !apple ? 'redo' : null;
}

export type SearchShortcut = 'find' | 'slash';

/**
 * Whether a key press asks for the search field: Ctrl/⌘ F (only where the page has one, so the browser's find
 * in page still works elsewhere), or / anywhere, as on many sites.
 */
export function searchShortcut(press: KeyPress, apple: boolean): SearchShortcut | null {
  if (primaryOnly(press, apple) && !press.shiftKey && press.key.toLowerCase() === 'f') return 'find';
  if (press.key === '/' && !press.ctrlKey && !press.metaKey && !press.altKey) return 'slash';
  return null;
}

/** Elements that take typing, where a shortcut's key is left to them. Sliders, checkboxes and radio buttons don't. */
export const TYPING_SELECTOR =
  'input:not([type="range"]):not([type="checkbox"]):not([type="radio"]), textarea, select, [contenteditable]:not([contenteditable="false"])';
