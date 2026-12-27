import { useState } from 'preact/hooks';

/** Where a flag is kept: in this browser, or only until the browser tab closes */
type FlagStorage = 'local' | 'session';

/** Looked up on each use, since reading the property itself throws where storage is disabled */
const storageOf = (kind: FlagStorage): Storage => (kind === 'local' ? localStorage : sessionStorage);

/** Whether the flag `key` was set here, now or on an earlier visit; false if storage is disabled */
export function hasFlag(key: string, storage: FlagStorage = 'local'): boolean {
  try {
    return storageOf(storage).getItem(key) === '1';
  } catch {
    return false;
  }
}

/** Sets or clears the flag `key`. With storage disabled it isn't remembered. */
export function setFlag(key: string, on = true, storage: FlagStorage = 'local'): void {
  try {
    if (on) storageOf(storage).setItem(key, '1');
    else storageOf(storage).removeItem(key);
  } catch {
    // storage disabled: whatever it's for asks or shows again next time
  }
}

/** Whether something was dismissed here for good, remembered as the flag `key`, and a function that dismisses it */
export function useDismissed(key: string): [boolean, () => void] {
  const [dismissed, setDismissed] = useState(() => hasFlag(key));
  const dismiss = () => {
    setDismissed(true);
    setFlag(key);
  };
  return [dismissed, dismiss];
}
