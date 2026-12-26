import { returnAfterSignIn } from '../../account/account';
import { runsAsApp } from '../../store/install';

/**
 * Shown to signed-out users on the page that submits tabs and fixes, which needs an account. The
 * account page opens in a new tab, so this page keeps the work in progress; `onSignIn` saves it as a draft, in
 * case this page is closed meanwhile. In the installed app a new tab could be a browser with a sign-in of its own, so
 * there it opens in the app, and the draft is there on coming back.
 */
export function SignInToSubmit({ onSignIn }: { onSignIn: () => void }) {
  const inApp = runsAsApp();
  return (
    <div class="notice">
      <p>Sign in to add songs and tabs or suggest fixes. Accounts are free, and your name isn’t shown with what you submit.</p>
      <a class="button primary" href="/account"
        target={inApp ? undefined : '_blank'}
        rel="noopener"
        onClick={() => {
          onSignIn();
          if (inApp) returnAfterSignIn(location.pathname + location.search);
        }}
      >
        Sign in
      </a>
    </div>
  );
}
