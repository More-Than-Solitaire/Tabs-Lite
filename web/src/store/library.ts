import { useEffect, useState } from 'preact/hooks';
import { emptyLibrary, parseLibrary, type PlaylistLibrary } from '../model/playlists';

/**
 * Favorites and playlists on this browser, in localStorage. Every change goes through [updateLibrary]
 * so open pages (and other tabs, through the `storage` event) see it.
 */
const KEY = 'tabslite:library';
const listeners = new Set<(library: PlaylistLibrary) => void>();
let current: PlaylistLibrary | null = null;
/** Whether the last change couldn't be stored, so it's only in `current` */
let unsaved = false;

export function getLibrary(): PlaylistLibrary {
  if (!current) {
    try {
      const raw = localStorage.getItem(KEY);
      current = raw ? parseLibrary(JSON.parse(raw)) : emptyLibrary();
    } catch {
      current = emptyLibrary();
    }
  }
  return current;
}

export function updateLibrary(change: (library: PlaylistLibrary) => PlaylistLibrary): PlaylistLibrary {
  const next = change(getLibrary());
  if (next === current) return next;
  current = next;
  try {
    localStorage.setItem(KEY, JSON.stringify(next));
    unsaved = false;
  } catch {
    unsaved = true;
    // storage full or disabled: the change lasts until the page closes
  }
  listeners.forEach((l) => l(next));
  return next;
}

/**
 * Reads the library from storage again, in case another page changed it without this one hearing: a
 * page in the back/forward cache gets no `storage` events. Keeps changes that couldn't be stored.
 */
export function reloadLibrary() {
  if (!current || unsaved) return;
  const previous = current;
  current = null;
  const library = getLibrary();
  if (JSON.stringify(library) === JSON.stringify(previous)) current = previous;
  else listeners.forEach((l) => l(library));
}

export function subscribeLibrary(listener: (library: PlaylistLibrary) => void): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

export function useLibrary(): PlaylistLibrary {
  const [library, setLibrary] = useState(getLibrary);
  useEffect(() => subscribeLibrary(setLibrary), []);
  return library;
}

if (typeof window !== 'undefined') {
  window.addEventListener('storage', (event) => {
    if (event.key !== KEY) return;
    current = null;
    unsaved = false;
    const library = getLibrary();
    listeners.forEach((l) => l(library));
  });
  window.addEventListener('pageshow', (event) => event.persisted && reloadLibrary());
}
