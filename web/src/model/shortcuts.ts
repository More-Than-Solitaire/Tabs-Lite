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

export type TabShortcut =
  | 'textBigger'
  | 'textSmaller'
  | 'textReset'
  | 'transposeUp'
  | 'transposeDown'
  | 'toggleAutoscroll'
  | 'autoscrollFaster'
  | 'autoscrollSlower'
  | 'nextSong'
  | 'previousSong';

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
 * - Ctrl/⌘ + and Ctrl/⌘ −: bigger or smaller text, and Ctrl/⌘ 0: the normal size
 * - Alt/⌥ ↑ and ↓: transpose up or down
 * - Ctrl/⌘ Enter: start or pause autoscroll
 * - Ctrl/⌘ ↑ and ↓: faster or slower autoscroll
 * - Ctrl/⌘ → and ←: next or previous song in the playlist
 *
 * Every shortcut holds a modifier, so none of them is a page turner press. The app's Ctrl+D (favorite) is left out, as
 * browsers bookmark the page with it.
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
      case '0':
        return 'textReset';
      case 'Enter':
        return 'toggleAutoscroll';
      case 'ArrowUp':
        return 'autoscrollFaster';
      case 'ArrowDown':
        return 'autoscrollSlower';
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
export type EditorShortcut = 'undo' | 'redo' | 'save';

/** The tab editor shortcut a key press is, or null: Ctrl/⌘ Z to undo, Ctrl/⌘ Shift Z or Ctrl Y to redo, Ctrl/⌘ S to save the draft */
export function editorShortcut(press: KeyPress, apple: boolean): EditorShortcut | null {
  if (!primaryOnly(press, apple)) return null;
  const key = press.key.toLowerCase();
  if (key === 'z') return press.shiftKey ? 'redo' : 'undo';
  if (key === 's' && !press.shiftKey) return 'save';
  // ⌘ Y opens the history in Safari
  return key === 'y' && !press.shiftKey && !apple ? 'redo' : null;
}

/** 'find' is only for a search field on the page; 'search' goes to one from anywhere */
export type SearchShortcut = 'find' | 'search';

/**
 * Whether a key press asks for the search field: Ctrl/⌘ F (only where the page has one, so the browser's find
 * in page still works elsewhere), or Ctrl/⌘ K or / anywhere, as on many sites.
 */
export function searchShortcut(press: KeyPress, apple: boolean): SearchShortcut | null {
  if (primaryOnly(press, apple) && !press.shiftKey) {
    const key = press.key.toLowerCase();
    if (key === 'f') return 'find';
    if (key === 'k') return 'search';
  }
  if (press.key === '/' && !press.ctrlKey && !press.metaKey && !press.altKey) return 'search';
  return null;
}

/** Whether a key press asks for the list of keyboard shortcuts: Ctrl/⌘ / */
export function isShortcutListKey(press: KeyPress, apple: boolean): boolean {
  return press.key === '/' && primaryOnly(press, apple) && !press.shiftKey;
}

export type SelectionShortcut = 'selectAll' | 'remove' | 'clear';

/** What a key press does in a list with songs selected, or null: Ctrl/⌘ A selects all, Delete removes them, Esc clears */
export function selectionShortcut(press: KeyPress, apple: boolean): SelectionShortcut | null {
  if (primaryOnly(press, apple)) return press.key.toLowerCase() === 'a' && !press.shiftKey ? 'selectAll' : null;
  if (press.ctrlKey || press.metaKey || press.altKey || press.shiftKey) return null;
  if (press.key === 'Delete') return 'remove';
  return press.key === 'Escape' ? 'clear' : null;
}

/** Elements that take typing, where a shortcut's key is left to them. Sliders, checkboxes and radio buttons don't. */
export const TYPING_SELECTOR =
  'input:not([type="range"]):not([type="checkbox"]):not([type="radio"]), textarea, select, [contenteditable]:not([contenteditable="false"])';
