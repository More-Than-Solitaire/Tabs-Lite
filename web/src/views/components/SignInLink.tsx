import type { ComponentChildren } from 'preact';
import { returnAfterSignIn } from '../../account/account';

/** A link to sign in that comes back to this page afterwards. `class` can make it look like a button. */
export function SignInLink({ class: className, children }: { class?: string; children: ComponentChildren }) {
  return (
    <a class={className} href="/account" onClick={() => returnAfterSignIn(location.pathname + location.search)}>
      {children}
    </a>
  );
}
