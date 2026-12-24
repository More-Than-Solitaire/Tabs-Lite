import { useEffect, useRef } from 'preact/hooks';
import { useAccount } from '../../account/account';

/**
 * Calls `onChange` when someone signs in or out after the page opened. Restoring the session as the site loads isn't
 * that: what the page is loading waits for it.
 */
export function useUidChange(onChange: () => void) {
  const { ready, user } = useAccount();
  /** Undefined until the session is restored */
  const uid = ready ? (user?.uid ?? null) : undefined;
  const lastUid = useRef(uid);
  useEffect(() => {
    const last = lastUid.current;
    if (uid === last) return;
    lastUid.current = uid;
    if (last !== undefined) onChange();
  }, [uid]);
}
