import { describe, expect, it } from 'vitest';
import { leftAt, parseLeftAt, REOPEN_FOR_MS, sectionOf, SectionStacks } from '../src/model/sections';

const page = (id: string, url: string) => ({ id, url });
const start = () => new SectionStacks('/favorites', page('f', '/favorites'));

it('knows which section a page belongs to', () => {
  expect(sectionOf('/')).toBe('/');
  expect(sectionOf('/search')).toBe('/');
  expect(sectionOf('/playlist/abc')).toBe('/playlists');
  expect(sectionOf('/saved-search/abc')).toBe('/playlists');
  expect(sectionOf('/tab/1')).toBeNull();
  expect(sectionOf('/settings')).toBeNull();
});

describe('SectionStacks', () => {
  it('keeps the pages open in each section', () => {
    const s = start();
    s.opened(page('t', '/tab/1?list=favorites'), false);
    expect(s.current).toBe('/favorites');
    s.returned(page('f', '/favorites'), '/favorites');
    s.opened(page('p', '/playlists'), false);
    s.opened(page('x', '/playlist/x'), false);
    s.opened(page('f2', '/favorites'), false);
    expect(s.pagesToOpen('/playlists')).toEqual([page('p', '/playlists'), page('x', '/playlist/x')]);
  });

  it('goes to the first page from inside the section, and of one not opened yet', () => {
    const s = start();
    s.opened(page('s', '/settings'), false);
    expect(s.pagesToOpen('/favorites')).toEqual([page('f', '/favorites')]);
    expect(s.pagesToOpen('/tuner')).toEqual([{ id: null, url: '/tuner' }]);
  });

  it("puts the section's first page before one opened from a link elsewhere", () => {
    const s = new SectionStacks('/', page('h', '/'));
    s.opened(page('x', '/playlist/x'), false);
    s.opened(page('h2', '/'), false);
    expect(s.pagesToOpen('/playlists')).toEqual([{ id: null, url: '/playlists' }, page('x', '/playlist/x')]);
  });

  it('replaces the page on screen, starts over at the first page, and forgets all but the last few', () => {
    const s = start();
    s.opened(page('1', '/tab/1'), false);
    s.opened(page('2', '/tab/2'), true);
    expect(s.open.map((p) => p.id)).toEqual(['f', '2']);
    for (let i = 0; i < 20; i++) s.opened(page(`t${i}`, `/tab/${i}`), false);
    expect(s.open).toHaveLength(8);
    expect(s.open[0].id).toBe('f');
    s.opened(page('f2', '/favorites'), true);
    expect(s.open.map((p) => p.id)).toEqual(['f2']);
  });
});

describe('where the app was left', () => {
  const pages = [page('p', '/playlists'), page('x', '/playlist/x'), page('t', '/tab/1?list=x&at=0')];

  it('is remembered for a few hours', () => {
    const json = JSON.stringify(leftAt('/playlists', pages, 420, 1000));
    expect(parseLeftAt(json, 2000)).toEqual({ at: 1000, section: '/playlists', urls: pages.map((p) => p.url), scroll: 420 });
    expect(parseLeftAt(json, 1001 + REOPEN_FOR_MS)).toBeNull();
    expect(parseLeftAt(json, 500)).toBeNull();
  });

  it('can be a saved search', () => {
    const urls = ['/playlists', '/saved-search/abc?q=love'];
    const json = JSON.stringify(leftAt('/playlists', urls.map((url) => page(url, url)), 0, 1000));
    expect(parseLeftAt(json, 2000)).toMatchObject({ urls });
  });

  it('stops before the editor, signing in and invites', () => {
    expect(leftAt('/playlists', [...pages, page('c', '/create/tab?fix=1')], 420, 0)).toMatchObject({ urls: pages.map((p) => p.url), scroll: 0 });
    expect(leftAt('/', [page('s', '/sign-in/?oobCode=x')], 0, 0)).toBeNull();
    expect(leftAt('/', [page('i', '/tab/1?invite=secret')], 0, 0)).toBeNull();
  });

  it('ignores anything else that is stored', () => {
    for (const json of [null, '', '{', '[]', '{"at":1,"section":"/x","urls":["/"]}', '{"at":1,"section":"/","urls":["https://example.com"]}', '{"at":1,"section":"/","urls":["//example.com"]}'])
      expect(parseLeftAt(json, 2)).toBeNull();
  });
});
