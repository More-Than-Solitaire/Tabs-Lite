import { asSection, sectionOf, type Section } from '../model/sections';
import type { IconName } from './components/Icon';
import { REVIEW_PATH } from './routes';

/** A link to one of the site's main pages */
export interface NavLink {
  href: string;
  label: string;
  icon: IconName;
}

/** A link in the phone's navigation, to a section whose place is remembered (`openSection`) */
export interface SectionLink extends NavLink {
  href: Section;
}

/** Pro accounts' first link: the home page, where their search is */
const SEARCH: SectionLink = { href: '/', label: 'Search', icon: 'search' };
const LIBRARY: SectionLink[] = [
  { href: '/favorites', label: 'Favorites', icon: 'heart' },
  { href: '/playlists', label: 'Playlists', icon: 'playlist' },
  { href: '/tuner', label: 'Tuner', icon: 'tuner' },
];
/** Behind the avatar on phones, which have no room for them in the navigation */
const PERSONAL: NavLink[] = [
  { href: '/settings', label: 'Settings', icon: 'settings' },
  { href: '/account', label: 'Account', icon: 'person' },
];

/** What the automatic review left to admins, for them only. On phones it's behind the avatar too. */
export const REVIEW: NavLink = { href: REVIEW_PATH, label: 'Review', icon: 'check' };

/** The header's links. Search is only in them with Pro. */
export const headerLinks = (isPlus: boolean, isAdmin: boolean): NavLink[] => [
  ...phoneLinks(isPlus),
  ...(isAdmin ? [REVIEW] : []),
  ...PERSONAL,
];

/** The links in a phone's navigation bar. */
export const phoneLinks = (isPlus: boolean): SectionLink[] => (isPlus ? [SEARCH, ...LIBRARY] : LIBRARY);

/** Whether the page at `path` belongs to the link to `href`, which is then marked as the current one. */
export function isCurrentLink(href: string, path: string): boolean {
  const section = asSection(href);
  return section ? sectionOf(path) === section : path.startsWith(href);
}

/** Where Back goes from the page at `path` when nothing was open before it: its section's first page, or the home page if it has no section. */
export const upFrom = (path: string): Section => sectionOf(path) ?? '/';

/** Whether `path` is a page the phone's navigation opens (or the home page), so it has the avatar rather than Back. */
export const isMainPage = (path: string): boolean => /^\/((favorites|playlists|tuner)\/?)?$/.test(path);

/** Whether `path` is a tab, which has its own bars on phones instead of the navigation. */
export const isTabPath = (path: string): boolean => /^\/tab\/[^/]/.test(path);

/** Whether `path` is the tab editor, whose own bar is at the bottom of the screen. */
export const isEditorPath = (path: string): boolean => /^\/create(\/|$)/.test(path);
