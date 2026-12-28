import { createStore, useStore, type Store } from './state';

/** A value kept in localStorage, which every open page sees the changes to */
export interface StoredValue<S> {
  get(): S;
  /** Changes it, and returns what it is then. If it can't be stored, the change lasts until the page closes. */
  update(change: (value: S) => S): S;
  subscribe: Store<S>['subscribe'];
  /** The value, re-rendering on changes */
  use(): S;
}

/** The value under `key`, which `parse` reads; it's given undefined for nothing stored */
export function storedValue<S>(key: string, parse: (stored: unknown) => S): StoredValue<S> {
  const read = (): S => {
    try {
      const raw = localStorage.getItem(key);
      return parse(raw ? JSON.parse(raw) : undefined);
    } catch {
      return parse(undefined);
    }
  };
  let store: Store<S> | null = null;
  /** Whether the last change couldn't be stored, so it's only in `store` */
  let unsaved = false;
  // on first use, since storage may be stubbed or filled after this module loads
  const loaded = () => (store ??= createStore(read()));
  if (typeof window !== 'undefined') {
    window.addEventListener('storage', (event) => event.key === key && store?.set(read()));
    // a page in the back/forward cache gets no `storage` events
    window.addEventListener('pageshow', (event) => event.persisted && !unsaved && store?.set(read()));
  }
  return {
    get: () => loaded().get(),
    update(change) {
      const next = change(loaded().get());
      try {
        localStorage.setItem(key, JSON.stringify(next));
        unsaved = false;
      } catch {
        unsaved = true; // storage full or disabled
      }
      loaded().set(next);
      return next;
    },
    subscribe: (listener) => loaded().subscribe(listener),
    use: () => useStore(loaded()),
  };
}
