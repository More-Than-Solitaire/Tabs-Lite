import { describe, expect, it } from 'vitest';
import { canDisplay, isListed, isTakenDown, keepSavedContent, selectedType, typeCounts, versionsOfType } from '../src/model/versions';

const v = (type: string, content = '[ch]C[/ch]') => ({ type, content });

describe('canDisplay', () => {
  it('leaves out videos and versions without content', () => {
    expect(canDisplay(v('Chords'))).toBe(true);
    expect(canDisplay(v('Video', 'JIDdI-AtK-Q'))).toBe(false);
    expect(canDisplay(v('Tabs', '  \n'))).toBe(false);
  });
});

describe('typeCounts', () => {
  it('counts displayable versions per type, chords first then the usual order', () => {
    const tabs = [v('Bass Tabs'), v('Tabs'), v('Video', 'abc'), v('Chords'), v('Tabs'), v('Ukulele Chords'), v('Tabs', '')];
    expect(typeCounts(tabs)).toEqual([
      { type: 'Chords', count: 1 },
      { type: 'Tabs', count: 2 },
      { type: 'Ukulele Chords', count: 1 },
      { type: 'Bass Tabs', count: 1 },
    ]);
  });

  it('always offers chords, even with none', () => {
    expect(typeCounts([v('Tabs')])).toEqual([
      { type: 'Chords', count: 0 },
      { type: 'Tabs', count: 1 },
    ]);
  });

  it('puts unknown types last, alphabetically, and counts untyped versions as chords', () => {
    expect(typeCounts([v('Zither'), v('Drum Tabs'), v('Banjo'), v('')]).map((t) => t.type)).toEqual(['Chords', 'Drum Tabs', 'Banjo', 'Zither']);
    expect(typeCounts([v('')])[0]).toEqual({ type: 'Chords', count: 1 });
  });
});

describe('selectedType', () => {
  const offered = typeCounts([v('Tabs')]);
  it('uses the requested type when it is offered, otherwise chords', () => {
    expect(selectedType('Tabs', offered)).toBe('Tabs');
    expect(selectedType('Video', offered)).toBe('Chords');
    expect(selectedType(null, offered)).toBe('Chords');
  });
});

describe('versionsOfType', () => {
  it('keeps the order and drops undisplayable versions', () => {
    const tabs = [v('Tabs', 'a'), v('Chords'), v('Tabs', ''), v('Tabs', 'b')];
    expect(versionsOfType(tabs, 'Tabs').map((t) => t.content)).toEqual(['a', 'b']);
  });
});

describe('taken-down versions', () => {
  const removed = (type: string) => ({ type, content: '', status: 'takedown' });

  it('lists them, after the others, without counting them', () => {
    const tabs = [removed('Chords'), v('Chords'), removed('Bass Tabs'), removed('Video')];
    expect(isTakenDown(tabs[0])).toBe(true);
    expect(isTakenDown(tabs[1])).toBe(false);
    expect(canDisplay(tabs[0])).toBe(false);
    expect(isListed(tabs[0])).toBe(true);
    expect(isListed(tabs[3])).toBe(false);
    expect(versionsOfType(tabs, 'Chords')).toEqual([tabs[1], tabs[0]]);
    expect(typeCounts(tabs)).toEqual([
      { type: 'Chords', count: 1 },
      { type: 'Bass Tabs', count: 0 },
    ]);
  });

  it('keeps the content saved before a tab was taken down', () => {
    const saved = { type: 'Chords', content: '[ch]C[/ch] saved', status: 'approved' };
    expect(keepSavedContent(removed('Chords'), saved)).toEqual({ type: 'Chords', content: '[ch]C[/ch] saved', status: 'takedown' });
    expect(keepSavedContent(removed('Chords'), undefined)).toEqual(removed('Chords'));
    const updated = v('Chords', '[ch]G[/ch] new');
    expect(keepSavedContent(updated, saved)).toBe(updated);
  });
});
