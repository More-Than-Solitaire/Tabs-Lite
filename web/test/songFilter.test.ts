import { describe, expect, it } from 'vitest';
import { filterSongs, toggleValue, type FilterGroup, type FilterValue, type SongFilter } from '../src/model/songFilter';
import { withDefaults, type Tab } from '../src/model/tab';

const song = (id: string, artistName: string, more: Partial<Tab> = {}) =>
  withDefaults({ id, songName: id, artistName, type: 'Chords', tuning: 'E A D G B E', ...more });

// the same songs and cases as the app's SongFilterTest
const songs = [
  song('Wonderwall', 'Oasis', { difficulty: 'novice', capo: 2, content: '[ch]Em[/ch]Today is [ch]G[/ch]gonna be the day' }),
  song('Hurt', 'Johnny Cash', { difficulty: 'intermediate' }),
  song('Blackbird', 'The Beatles', { type: 'Tabs', difficulty: 'advanced', tuning: 'D G D G B D' }),
  song('Riptide', 'Vance Joy', { instrument: 'ukulele', tuning: '' }),
];
const list = (id: string, ...tabIds: string[]) => ({ id, entries: tabIds.map((tabId) => ({ tabId })) });
const playlists = [list('1', 'Wonderwall', 'Hurt'), list('2', 'Hurt')];

const tags = [list('9', 'Hurt', 'Riptide')];

const filterBy = (text: string, ...picked: FilterValue[]) => filterSongs(songs, { text, picked }, { playlists, tags }, (s) => s);
const left = (...picked: FilterValue[]) => filterBy('', ...picked).items.map((s) => s.id);
const find = (text: string, ...picked: FilterValue[]) => filterBy(text, ...picked).items.map((s) => s.id);
const counts = (group: FilterGroup, text = '', ...picked: FilterValue[]) =>
  Object.fromEntries((filterBy(text, ...picked).options[group] ?? []).map((o) => [o.value, o.count]));

describe('filterSongs', () => {
  it('leaves every song without a filter', () => {
    expect(left()).toEqual(songs.map((s) => s.id));
    expect(find(' artist:')).toEqual(songs.map((s) => s.id));
  });
  it('takes any picked value of a group', () => {
    expect(left('difficulty:novice', 'difficulty:intermediate')).toEqual(['Wonderwall', 'Hurt']);
    expect(left('kind:Tabs', 'kind:Ukulele')).toEqual(['Blackbird', 'Riptide']);
  });
  it('needs every picked playlist', () => {
    expect(left('playlists:1')).toEqual(['Wonderwall', 'Hurt']);
    expect(left('playlists:1', 'playlists:2')).toEqual(['Hurt']);
  });
  it('needs every picked tag', () => {
    expect(left('tags:9')).toEqual(['Hurt', 'Riptide']);
    expect(left('tags:9', 'playlists:1')).toEqual(['Hurt']);
  });
  it('needs every group and the text to match', () => {
    expect(left('playlists:1', 'capo:2')).toEqual(['Wonderwall']);
    expect(left('kind:Tabs', 'capo:2')).toEqual([]);
    expect(find('cash', 'playlists:1')).toEqual(['Hurt']);
  });
  it('finds lyrics without their chords, and names stored without their punctuation', () => {
    expect(find('lyrics:"today is gonna"')).toEqual(['Wonderwall']);
    expect(find('lyrics:em')).toEqual([]);
    expect(find('hurt!')).toEqual(['Hurt']);
  });
  it('counts how many songs a pick would leave', () => {
    // the other difficulties still count their own songs, as any of them will do
    expect(counts('difficulty', '', 'difficulty:novice')).toEqual({ 'difficulty:novice': 1, 'difficulty:intermediate': 1, 'difficulty:advanced': 1 });
    expect(counts('kind', '', 'difficulty:novice')).toEqual({ 'kind:Chords': 1 });
    expect(counts('playlists', '', 'playlists:2')).toEqual({ 'playlists:2': 1, 'playlists:1': 1 });
    expect(counts('capo', 'hurt', 'capo:2')['capo:2']).toBe(0);
  });
  it('offers only groups that narrow the list down, and known values', () => {
    expect(filterSongs([songs[1], songs[1]], { text: '', picked: [] }, {}, (s) => s).options).toEqual({});
    expect(counts('tuning')).toEqual({ 'tuning:E A D G B E': 2, 'tuning:D G D G B D': 1 });
    expect(Object.keys(counts('difficulty'))).toHaveLength(3);
  });
  it('finds a song that has only its names by them, its tags and playlists', () => {
    const names = [{ id: 'Hurt', songName: 'Hurt', artistName: 'Johnny Cash' }, songs[0]];
    const by = (text: string, ...picked: FilterValue[]) => filterSongs(names, { text, picked }, { playlists, tags }, (s) => s);
    expect(by('cash').items).toEqual([names[0]]);
    expect(by('', 'tags:9').items).toEqual([names[0]]);
    expect(by('', 'capo:0').items).toEqual([]);
    expect(by('').options.capo?.map((o) => o.value)).toEqual(['capo:2']);
  });
  it('only finds songs whose tab is loaded', () => {
    const unknown = (filter: SongFilter) => filterSongs(['x'], filter, {}, () => undefined).items;
    expect(unknown({ text: '', picked: [] })).toEqual(['x']);
    expect(unknown({ text: 'x', picked: [] })).toEqual([]);
  });
});

it('toggles a value', () => {
  const picked = toggleValue({ text: 'a', picked: [] }, 'capo:2');
  expect(picked).toEqual({ text: 'a', picked: ['capo:2'] });
  expect(toggleValue(picked, 'capo:2').picked).toEqual([]);
});
