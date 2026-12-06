import { useEffect, useState } from 'preact/hooks';
import { emptyLibrary, parseLibrary, type PlaylistLibrary } from '../model/playlists';

/**
 * Favorites and playlists on this browser, in localStorage. Every change goes through [updateLibrary]
 * so open pages (and other tabs, through the `storage` event) see it.
 */
const KEY = 'tabslite:library';
const listeners = new Set<(library: PlaylistLibrary) => void>();
let current: PlaylistLibrary | null = null;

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
  } catch {
    // storage full or disabled: the change lasts until the page closes
  }
  listeners.forEach((l) => l(next));
  return next;
}

/** Replaces the whole library without treating it as a local edit (used by account sync). */
export function replaceLibrary(library: PlaylistLibrary) {
  updateLibrary(() => library);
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
    const library = getLibrary();
    listeners.forEach((l) => l(library));
  });
}
