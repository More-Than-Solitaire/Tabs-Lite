import { useEffect, useState } from 'preact/hooks';

/** A value many parts of the page show, which tells them when it changes */
export interface Store<S> {
  get(): S;
  set(next: S): void;
  /** Calls `listener` with every change; returns the function that stops it */
  subscribe(listener: (value: S) => void): () => void;
}

/** A store that starts with `initial` */
export function createStore<S>(initial: S): Store<S> {
  let value = initial;
  const listeners = new Set<(value: S) => void>();
  return {
    get: () => value,
    set(next) {
      value = next;
      listeners.forEach((l) => l(value));
    },
    subscribe(listener) {
      listeners.add(listener);
      return () => void listeners.delete(listener);
    },
  };
}

const same = <T>(value: T): T => value;

/** What `select` makes of the store's value (all of it, by default), re-rendering on changes. It's run again when `key` changes. */
export function useStore<S, T = S>(store: Store<S>, select: (value: S) => T = same as unknown as (value: S) => T, key?: string): T {
  const [selected, setSelected] = useState(() => select(store.get()));
  useEffect(() => {
    // it may have changed since the render
    setSelected(() => select(store.get()));
    return store.subscribe((value) => setSelected(() => select(value)));
  }, [store, key]);
  return selected;
}
