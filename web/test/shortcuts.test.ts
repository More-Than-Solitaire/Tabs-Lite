import { describe, expect, it } from 'vitest';
import { editorShortcut, isApplePlatform, searchShortcut, tabShortcut, type KeyPress } from '../src/model/shortcuts';

const press = (key: string, mods: Partial<Omit<KeyPress, 'key'>> = {}): KeyPress => ({
  key,
  ctrlKey: false,
  metaKey: false,
  altKey: false,
  shiftKey: false,
  ...mods,
});
const ctrl = { ctrlKey: true };
const cmd = { metaKey: true };

describe('editorShortcut', () => {
  it('undoes and redoes with the keys of the platform', () => {
    expect(editorShortcut(press('z', ctrl), false)).toBe('undo');
    expect(editorShortcut(press('Z', { ...ctrl, shiftKey: true }), false)).toBe('redo');
    expect(editorShortcut(press('y', ctrl), false)).toBe('redo');
    expect(editorShortcut(press('z', cmd), true)).toBe('undo');
    expect(editorShortcut(press('Z', { ...cmd, shiftKey: true }), true)).toBe('redo');
  });

  it('leaves other keys alone', () => {
    expect(editorShortcut(press('z'), false)).toBeNull();
    expect(editorShortcut(press('z', ctrl), true)).toBeNull();
    expect(editorShortcut(press('z', { ...ctrl, altKey: true }), false)).toBeNull();
    // ⌘ Y is Safari's
    expect(editorShortcut(press('y', cmd), true)).toBeNull();
  });
});

describe('tabShortcut', () => {
  it('changes the text size with Ctrl + and −, with or without Shift', () => {
    expect(tabShortcut(press('=', ctrl), false)).toBe('textBigger');
    expect(tabShortcut(press('+', { ...ctrl, shiftKey: true }), false)).toBe('textBigger');
    expect(tabShortcut(press('-', ctrl), false)).toBe('textSmaller');
  });

  it('uses ⌘ rather than Ctrl on Apple keyboards', () => {
    expect(tabShortcut(press('=', cmd), true)).toBe('textBigger');
    expect(tabShortcut(press('=', ctrl), true)).toBeNull();
    expect(tabShortcut(press('=', cmd), false)).toBeNull();
    expect(tabShortcut(press('ArrowRight', cmd), true)).toBe('nextSong');
  });

  it('transposes with Alt (⌥) and the up and down arrows', () => {
    expect(tabShortcut(press('ArrowUp', { altKey: true }), false)).toBe('transposeUp');
    expect(tabShortcut(press('ArrowDown', { altKey: true }), true)).toBe('transposeDown');
    expect(tabShortcut(press('ArrowUp', { altKey: true, shiftKey: true }), false)).toBeNull();
  });

  it('toggles autoscroll and moves through the playlist with Ctrl', () => {
    expect(tabShortcut(press('Enter', ctrl), false)).toBe('toggleAutoscroll');
    expect(tabShortcut(press('ArrowRight', ctrl), false)).toBe('nextSong');
    expect(tabShortcut(press('ArrowLeft', ctrl), false)).toBe('previousSong');
    expect(tabShortcut(press('ArrowLeft', { ...ctrl, shiftKey: true }), false)).toBeNull();
  });

  it('leaves plain keys to the page turner', () => {
    for (const key of ['ArrowUp', 'ArrowDown', 'ArrowLeft', 'ArrowRight', 'Enter', ' ', '=', '-']) {
      expect(tabShortcut(press(key), false)).toBeNull();
      expect(tabShortcut(press(key, { shiftKey: true }), false)).toBeNull();
    }
  });

  it('ignores other combinations', () => {
    expect(tabShortcut(press('ArrowLeft', { altKey: true }), false)).toBeNull(); // the browser's Back
    expect(tabShortcut(press('=', { ...ctrl, altKey: true }), false)).toBeNull();
    expect(tabShortcut(press('ArrowUp', ctrl), false)).toBeNull();
  });
});

describe('searchShortcut', () => {
  it('is Ctrl/⌘ F or /', () => {
    expect(searchShortcut(press('f', ctrl), false)).toBe('find');
    expect(searchShortcut(press('F', ctrl), false)).toBe('find');
    expect(searchShortcut(press('f', cmd), true)).toBe('find');
    expect(searchShortcut(press('/'), false)).toBe('slash');
    expect(searchShortcut(press('/', { shiftKey: true }), false)).toBe('slash');
  });

  it('is nothing else', () => {
    expect(searchShortcut(press('f'), false)).toBeNull();
    expect(searchShortcut(press('f', { ...ctrl, shiftKey: true }), false)).toBeNull();
    expect(searchShortcut(press('/', ctrl), false)).toBeNull();
  });
});

describe('isApplePlatform', () => {
  it('knows Macs, iPads and iPhones', () => {
    expect(isApplePlatform('MacIntel')).toBe(true);
    expect(isApplePlatform('iPad')).toBe(true);
    expect(isApplePlatform('Win32')).toBe(false);
    expect(isApplePlatform('Linux armv8l')).toBe(false);
  });
});
