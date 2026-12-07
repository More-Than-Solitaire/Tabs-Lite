import { describe, expect, it } from 'vitest';
import { canDisplay, selectedType, typeCounts, versionsOfType } from '../src/model/versions';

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
