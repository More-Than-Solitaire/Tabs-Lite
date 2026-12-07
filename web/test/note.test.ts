import { describe, expect, it } from 'vitest';
import { MAX_NOTE_LENGTH, normalizeNote } from '../src/model/note';

describe('note', () => {
  it('trims the note', () => {
    expect(normalizeNote('  Capo 2 \n')).toBe('Capo 2');
    expect(normalizeNote('Line one\nLine two')).toBe('Line one\nLine two');
  });

  it('treats a blank note as no note', () => {
    expect(normalizeNote('')).toBeNull();
    expect(normalizeNote('  \n\t')).toBeNull();
  });

  it('cuts a long note to what the server accepts', () => {
    expect(normalizeNote('x'.repeat(2500))).toHaveLength(MAX_NOTE_LENGTH);
    expect(normalizeNote('x'.repeat(MAX_NOTE_LENGTH))).toHaveLength(MAX_NOTE_LENGTH);
  });
});
