import { describe, expect, it } from 'vitest';
import { MAX_NOTE_LENGTH, normalizeNote, noteOffer } from '../src/model/note';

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

  it("offers writing a note only once it's known there's none", () => {
    // a note that's loading or didn't load may be there: a new one would replace it
    expect(noteOffer({ state: 'loading' })).toBe('wait');
    expect(noteOffer({ state: 'failed' })).toBe('retry');
    expect(noteOffer({ state: 'loaded', note: null })).toBe('add');
    expect(noteOffer({ state: 'loaded', note: 'Capo 2' })).toBe('edit');
  });
});
