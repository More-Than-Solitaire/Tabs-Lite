import type { ComponentChildren } from 'preact';
import { returnAfterSignIn } from '../../account/account';

/** A link to sign in that comes back to this page afterwards. */
export function SignInLink({ children }: { children: ComponentChildren }) {
  return (
    <a href="/account" onClick={() => returnAfterSignIn(location.pathname + location.search)}>
      {children}
    </a>
  );
}
