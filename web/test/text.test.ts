import { describe, expect, it } from 'vitest';
import { versionDetails } from '../src/views/text';

describe('versionDetails', () => {
  it('says the capo, key and difficulty a version has', () => {
    expect(versionDetails({ capo: 2, tonality: 'F#m', difficulty: 'novice' })).toBe('Capo 2 · F#m · Novice');
    expect(versionDetails({ capo: 0, tonality: 'Em', difficulty: '' })).toBe('Em');
    expect(versionDetails({ capo: 0, tonality: '', difficulty: '' })).toBe('');
  });
});
