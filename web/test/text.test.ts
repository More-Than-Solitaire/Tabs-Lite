import { describe, expect, it } from 'vitest';
import { longAgo, playsLabel, versionDetails } from '../src/views/text';

describe('versionDetails', () => {
  it('says the capo, key and difficulty a version has', () => {
    expect(versionDetails({ capo: 2, tonality: 'F#m', difficulty: 'novice' })).toBe('Capo 2 · F#m · Novice');
    expect(versionDetails({ capo: 0, tonality: 'Em', difficulty: '' })).toBe('Em');
    expect(versionDetails({ capo: 0, tonality: '', difficulty: '' })).toBe('');
  });
});

describe('longAgo', () => {
  const DAY = 86_400_000;
  const ago = (ms: number) => longAgo(0, ms);
  it('says how long ago something was, also after weeks and years', () => {
    expect(ago(0)).toBe('1 minute ago');
    expect(ago(2 * 3_600_000)).toBe('2 hours ago');
    expect(ago(DAY)).toBe('yesterday');
    expect(ago(6 * DAY)).toBe('6 days ago');
    expect(ago(15 * DAY)).toBe('2 weeks ago');
    expect(ago(95 * DAY)).toBe('3 months ago');
    expect(ago(364 * DAY)).toBe('11 months ago');
    expect(ago(800 * DAY)).toBe('2 years ago');
  });
});

describe('playsLabel', () => {
  const now = Date.now();
  it('says when or how often a song was played in a list sorted by that', () => {
    const plays = { lastAt: now - 2 * 3_600_000, count: 2 };
    expect(playsLabel('notPlayedRecently', plays, 1)).toBe('Last played 2 hours ago');
    expect(playsLabel('mostPlayed', plays, 1)).toBe('Played 2 times in the past year');
    expect(playsLabel('mostPlayed', { ...plays, count: 1 }, 1)).toBe('Played 1 time in the past year');
    expect(playsLabel('songName', plays, 1)).toBeNull();
  });
  it('doesn’t say a song was never played, which isn’t known', () => {
    expect(playsLabel('mostPlayed', null, 1)).toBe('No recorded plays');
    expect(playsLabel('notPlayedRecently', null, 0)).toBe('No recorded plays');
    expect(playsLabel('notPlayedRecently', null, now - 3 * 3_600_000)).toBe('No recorded plays · Added 3 hours ago');
  });
});
