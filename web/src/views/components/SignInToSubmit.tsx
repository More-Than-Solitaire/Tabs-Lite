/**
 * Shown to signed-out users on the page that submits tabs and fixes, which needs an account. The
 * account page opens in a new tab, so work in progress on this page isn't lost.
 */
export function SignInToSubmit() {
  return (
    <div class="notice">
      <p>Sign in to add songs and tabs or suggest fixes. Accounts are free, and your name isn’t shown with what you submit.</p>
      <a class="button primary" href="/account" target="_blank" rel="noopener">
        Sign in
      </a>
    </div>
  );
}
