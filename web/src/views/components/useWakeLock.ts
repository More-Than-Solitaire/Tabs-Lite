import { useEffect } from 'preact/hooks';

/** Keeps the screen on while `active` and the page is showing, where the browser allows it. */
export function useWakeLock(active = true) {
  useEffect(() => {
    if (!active) return;
    let lock: WakeLockSentinel | undefined;
    let released = false;
    const request = () => {
      if (document.visibilityState !== 'visible' || (lock && !lock.released)) return;
      navigator.wakeLock
        ?.request('screen')
        .then((l) => (released ? void l.release() : (lock = l)))
        .catch(() => {});
    };
    request();
    // the browser lets go of it whenever the page is hidden
    document.addEventListener('visibilitychange', request);
    // Safari may only allow it right after a tap, which can be over by the time a page has loaded
    document.addEventListener('click', request);
    return () => {
      released = true;
      document.removeEventListener('click', request);
      document.removeEventListener('visibilitychange', request);
      void lock?.release().catch(() => {});
    };
  }, [active]);
}
