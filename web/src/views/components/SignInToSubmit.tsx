/**
 * Shown to signed-out users on the pages that submit songs, tabs and fixes, which need an account.
 * `newTab` opens the account page in a new tab, so work in progress on this page isn't lost.
 */
export function SignInToSubmit({ newTab = false }: { newTab?: boolean }) {
  return (
    <div class="notice">
      <p>Sign in to add songs and tabs or suggest fixes. Accounts are free, and your name isn’t shown with what you submit.</p>
      <a class="button primary" href="/account" {...(newTab ? { target: '_blank', rel: 'noopener' } : {})}>
        Sign in
      </a>
    </div>
  );
}
