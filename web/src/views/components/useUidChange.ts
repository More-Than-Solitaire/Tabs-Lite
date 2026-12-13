import { useEffect, useRef } from 'preact/hooks';

/** Calls `onChange` when someone signs in or out after the page opened (not for the account it opened with). */
export function useUidChange(uid: string | null, onChange: () => void) {
  const lastUid = useRef(uid);
  useEffect(() => {
    if (uid === lastUid.current) return;
    lastUid.current = uid;
    onChange();
  }, [uid]);
}
