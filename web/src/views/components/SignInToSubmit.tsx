/**
 * Shown to signed-out users on the page that submits tabs and fixes, which needs an account. The
 * account page opens in a new tab, so this page keeps the work in progress; `onSignIn` saves it, in
 * case this page is closed meanwhile.
 */
export function SignInToSubmit({ onSignIn }: { onSignIn: () => void }) {
  return (
    <div class="notice">
      <p>Sign in to add songs and tabs or suggest fixes. Accounts are free, and your name isn’t shown with what you submit.</p>
      <a class="button primary" href="/account" target="_blank" rel="noopener" onClick={onSignIn}>
        Sign in
      </a>
    </div>
  );
}
