import { describe, expect, it } from 'vitest';
import { afterTyping, isKeyboardTyping, showsPad } from './fretPadDisplay';

describe('the fret pad with a keyboard', () => {
  it('gives way to a message on the first key', () => {
    expect(showsPad('shown')).toBe(true);
    expect(afterTyping('shown')).toBe('replaced');
    expect(showsPad('replaced')).toBe(false);
  });

  it('stays closed or shown once the user chose', () => {
    expect(afterTyping('hidden')).toBe('hidden');
    expect(showsPad('hidden')).toBe(false);
    expect(afterTyping('kept')).toBe('kept');
    expect(showsPad('kept')).toBe(true);
  });

  it('ignores the keyboard on the screen, and modifier keys', () => {
    expect(isKeyboardTyping('a', true, true)).toBe(false);
    expect(isKeyboardTyping('7', false, true)).toBe(true);
    expect(isKeyboardTyping('a', true, false)).toBe(true);
    expect(isKeyboardTyping('Shift', false, false)).toBe(false);
  });
});
