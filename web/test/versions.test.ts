import { describe, expect, it } from 'vitest';
import { canDisplay, chordsInstrument, noOthersText, selectedType, typeCounts, typeOf, versionGroups, versionsOfType } from '../src/model/versions';

const v = (type: string, content = '[ch]C[/ch]', instrument?: string) => ({ type, instrument, content });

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

  it('groups old combined names with the same kind stored as a type and an instrument', () => {
    const tabs = [v('Ukulele Chords'), v('Chords', 'x', 'ukulele'), v('Chords', 'x', 'guitar'), v('Tabs', 'x', 'bass'), v('Bass Tabs')];
    expect(typeCounts(tabs)).toEqual([
      { type: 'Chords', count: 1 },
      { type: 'Ukulele Chords', count: 2 },
      { type: 'Bass Tabs', count: 2 },
    ]);
    expect(versionsOfType(tabs, 'Ukulele Chords')).toHaveLength(2);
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

describe('typeOf', () => {
  it('names a type and an instrument by the combined name older tabs and Ultimate Guitar use', () => {
    expect(typeOf({ type: 'Chords', instrument: 'ukulele' })).toBe('Ukulele Chords');
    expect(typeOf({ type: 'Tabs', instrument: 'bass' })).toBe('Bass Tabs');
    expect(typeOf({ type: 'Tabs', instrument: 'Drums' })).toBe('Drum Tabs');
    expect(typeOf({ type: 'Chords', instrument: 'guitar' })).toBe('Chords');
    expect(typeOf({ type: 'Tabs' })).toBe('Tabs');
    expect(typeOf({ type: 'Ukulele Chords' })).toBe('Ukulele Chords');
  });

  it('counts a form on an instrument without a kind of its own as the form, like the app', () => {
    expect(typeOf({ type: 'Chords', instrument: 'piano' })).toBe('Chords');
    expect(typeOf({ type: 'Zither', instrument: 'bass' })).toBe('Zither');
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

describe('noOthersText', () => {
  it('says when a song has no other versions, or no other types', () => {
    expect(noOthersText([{ kind: 'Chords', versions: ['a'] }])).toBe('This is the only version of this song.');
    expect(noOthersText([{ kind: 'Chords', versions: ['a', 'b'] }])).toBe('This song has no other types of tab.');
    expect(noOthersText([{ kind: 'Chords', versions: ['a'] }, { kind: 'Guitar Tabs', versions: ['b'] }])).toBeNull();
  });
});

describe('versionGroups', () => {
  const tab = (id: string, votes: number, type = 'Chords', content = 'x', instrument = '') => ({ id, votes, type, content, instrument });
  const ids = (groups: ReturnType<typeof versionGroups<ReturnType<typeof tab>>>) => groups.map((g) => [g.kind, g.versions.map((v) => v.id)]);

  it('groups all chords together and each instrument of tablature by itself, most voted first', () => {
    const shown = tab('a', 5);
    const versions = [
      tab('drums', 1, 'Drum Tabs'),
      tab('banjo', 9, 'Tabs', 'x', 'banjo'),
      tab('b', 1),
      shown,
      tab('uke', 9, 'Ukulele Chords'),
      tab('guitar', 2, 'Tabs'),
      tab('bass', 3, 'Tabs', 'x', 'bass'),
      tab('oldBass', 4, 'Bass Tabs'),
      tab('empty', 30, 'Chords', ''),
    ];
    expect(ids(versionGroups(versions, shown))).toEqual([
      ['Chords', ['uke', 'a', 'b']],
      ['Guitar Tabs', ['guitar']],
      ['Bass Tabs', ['oldBass', 'bass']],
      ['Banjo Tabs', ['banjo']],
      ['Drum Tabs', ['drums']],
    ]);
  });

  it('puts the kind of the tab shown first', () => {
    const shown = tab('bass', 1, 'Bass Tabs');
    expect(ids(versionGroups([tab('g', 9, 'Tabs'), tab('c', 9), shown], shown))).toEqual([
      ['Bass Tabs', ['bass']],
      ['Chords', ['c']],
      ['Guitar Tabs', ['g']],
    ]);
  });

  it('always has the tab shown, which may be private or the only one', () => {
    const shown = tab('mine', 0);
    expect(ids(versionGroups([], shown))).toEqual([['Chords', ['mine']]]);
    expect(ids(versionGroups([tab('b', 3)], shown))).toEqual([['Chords', ['b', 'mine']]]);
  });
});

describe('chordsInstrument', () => {
  it('names the instrument of chords that are not for guitar', () => {
    expect(chordsInstrument({ type: 'Ukulele Chords' })).toBe('Ukulele');
    expect(chordsInstrument({ type: 'Chords', instrument: 'banjo' })).toBe('Banjo');
    expect(chordsInstrument({ type: 'Chords', instrument: 'piano' })).toBe('Piano');
    expect(chordsInstrument({ type: 'Chords', instrument: 'guitar' })).toBe('');
    expect(chordsInstrument({ type: 'Tabs', instrument: 'banjo' })).toBe('');
  });
});
