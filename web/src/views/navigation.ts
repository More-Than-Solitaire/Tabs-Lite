import type { IconName } from './components/Icon';

/** A link to one of the site's main pages */
export interface NavLink {
  href: string;
  label: string;
  icon: IconName;
}

/** Pro accounts' first link: the home page, where their search is */
const SEARCH: NavLink = { href: '/', label: 'Search', icon: 'search' };
const LIBRARY: NavLink[] = [
  { href: '/favorites', label: 'Favorites', icon: 'heart' },
  { href: '/playlists', label: 'Playlists', icon: 'playlist' },
  { href: '/tuner', label: 'Tuner', icon: 'tuner' },
];
/** Behind the avatar on phones, which have no room for them in the navigation */
const PERSONAL: NavLink[] = [
  { href: '/settings', label: 'Settings', icon: 'settings' },
  { href: '/account', label: 'Account', icon: 'person' },
];

/** The header's links. Search is only in them with Pro, and isn't advertised to anyone else. */
export const headerLinks = (isPlus: boolean): NavLink[] => [...phoneLinks(isPlus), ...PERSONAL];

/** The links in a phone's navigation bar. */
export const phoneLinks = (isPlus: boolean): NavLink[] => (isPlus ? [SEARCH, ...LIBRARY] : LIBRARY);

/** The pages `App` wraps in `ProOnly`: search, a song, an artist, and browsing songs and artists */
const PRO_PATHS = /^\/(search|songs?|artists?)(\/|$)/;

/** Whether the page at `path` belongs to the link to `href`, which is then marked as the current one. */
export function isCurrentLink(href: string, path: string): boolean {
  if (href === SEARCH.href) return path === '/' || PRO_PATHS.test(path);
  if (href === '/playlists') return path.startsWith('/playlist');
  return path.startsWith(href);
}

/** Whether `path` is a page the phone's navigation opens (or the home page), so it has the avatar rather than Back. */
export const isMainPage = (path: string): boolean => /^\/((favorites|playlists|tuner)\/?)?$/.test(path);

/** Whether `path` is a tab, which has its own bars on phones instead of the navigation. */
export const isTabPath = (path: string): boolean => /^\/tab\/[^/]/.test(path);

/** Whether `path` is the tab editor, whose own bar is at the bottom of the screen. */
export const isEditorPath = (path: string): boolean => /^\/create(\/|$)/.test(path);
