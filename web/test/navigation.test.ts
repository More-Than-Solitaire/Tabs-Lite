import { expect, it, vi } from 'vitest';
import { headerLinks, isCurrentLink, upFrom } from '../src/views/navigation';

// reads the browser's history as it loads
vi.mock('../src/router', () => ({ navigate: vi.fn() }));

/** The links marked as current at `path`, for an admin with Pro, who has all of them */
const current = (path: string) => headerLinks(true, true).flatMap(({ href }) => (isCurrentLink(href, path) ? [href] : []));

it('marks the link a page belongs to', () => {
  expect(current('/')).toEqual(['/']);
  expect(current('/search')).toEqual(['/']);
  expect(current('/song/1')).toEqual(['/']);
  expect(current('/favorites')).toEqual(['/favorites']);
  expect(current('/playlists')).toEqual(['/playlists']);
  expect(current('/playlist/abc')).toEqual(['/playlists']);
  expect(current('/saved-search/abc')).toEqual(['/playlists']);
  expect(current('/tuner')).toEqual(['/tuner']);
  expect(current('/settings')).toEqual(['/settings']);
  expect(current('/account')).toEqual(['/account']);
  expect(current('/review')).toEqual(['/review']);
  expect(current('/tab/1')).toEqual([]);
});

it('goes back to the page a page belongs to, or else the home page', () => {
  expect(upFrom('/playlist/abc')).toBe('/playlists');
  expect(upFrom('/saved-search/abc')).toBe('/playlists');
  expect(upFrom('/song/1')).toBe('/');
  expect(upFrom('/tab/1')).toBe('/');
  expect(upFrom('/settings')).toBe('/');
});
