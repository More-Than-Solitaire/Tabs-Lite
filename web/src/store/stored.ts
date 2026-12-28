import { useEffect, useState } from 'preact/hooks';

/** Something of the user's kept in this browser's localStorage, which pages can watch */
export interface Stored<T> {
  /** What's stored now */
  get: () => T;
  /** Stores what `change` returns, and returns it. Returning what it was given changes nothing. */
  update: (change: (value: T) => T) => T;
  /**
   * Reads it from storage again, in case another page changed it without this one hearing: a page in the back/forward cache gets no
   * `storage` events. Keeps changes that couldn't be stored.
   */
  reload: () => void;
  /** Calls `listener` whenever it changes. Returns a function that stops that. */
  subscribe: (listener: (value: T) => void) => () => void;
  /** What's stored, for a component to follow */
  use: () => T;
}

/**
 * What's in localStorage under `key`. `parse` reads the stored JSON, tolerating anything, and `empty` is what there is before. Every
 * change goes through `update`, so open pages (and other tabs, through the `storage` event) see it.
 */
export function stored<T>(key: string, parse: (value: unknown) => T, empty: () => T): Stored<T> {
  const listeners = new Set<(value: T) => void>();
  let current: T | null = null;
  /** Whether the last change couldn't be stored, so it's only in `current` */
  let unsaved = false;

  const get = (): T => {
    if (current === null) {
      try {
        const raw = localStorage.getItem(key);
        current = raw ? parse(JSON.parse(raw)) : empty();
      } catch {
        current = empty();
      }
    }
    return current;
  };
  const tell = (value: T) => listeners.forEach((l) => l(value));

  const update = (change: (value: T) => T): T => {
    const next = change(get());
    if (next === current) return next;
    current = next;
    try {
      localStorage.setItem(key, JSON.stringify(next));
      unsaved = false;
    } catch {
      // storage full or disabled: the change lasts until the page closes
      unsaved = true;
    }
    tell(next);
    return next;
  };

  const reload = () => {
    if (current === null || unsaved) return;
    const previous = current;
    current = null;
    const value = get();
    if (JSON.stringify(value) === JSON.stringify(previous)) current = previous;
    else tell(value);
  };

  const subscribe = (listener: (value: T) => void) => {
    listeners.add(listener);
    return () => void listeners.delete(listener);
  };

  const use = () => {
    const [value, setValue] = useState(get);
    useEffect(() => subscribe((v) => setValue(() => v)), []);
    return value;
  };

  if (typeof window !== 'undefined') {
    window.addEventListener('storage', (event) => {
      if (event.key !== key) return;
      current = null;
      unsaved = false;
      tell(get());
    });
    window.addEventListener('pageshow', (event) => event.persisted && reload());
  }
  return { get, update, reload, subscribe, use };
}
