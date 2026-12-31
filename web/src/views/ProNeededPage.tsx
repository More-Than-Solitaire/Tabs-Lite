import { useAccount } from '../account/account';
import { SignInLink } from './components/SignInLink';
import { useTitle } from './components/useTitle';
import { isAndroid, isIos, openInAppUrl, PLAY_STORE_URL } from './links';
import { useEffect } from 'preact/hooks';
import { proPromptShown } from '../account/proMetrics';

/** What search, browse, artist and song pages show without Pro: that they need it, and where else to search. */
export function ProNeededPage() {
  const { user } = useAccount();
  const title = user ? 'This page needs Tabs Lite Pro' : 'Sign in to open this page';
  useTitle(title);
  useEffect(() => proPromptShown('search'), []);
  return (
    <section class="not-found">
      <h1>{title}</h1>
      <p class="status">
        Searching and browsing songs on this site needs Tabs Lite Pro.{!user && ' If you have it, sign in to carry on.'}
        {/* there's no app for iPhones and iPads */}
        {!isIos() && ' In the Android app, they’re free.'}
      </p>
      <div class="actions">
        {user ? (
          <a class="button primary" href="/account">
            Get Pro
          </a>
        ) : (
          <SignInLink class="button primary">Sign in</SignInLink>
        )}
        {!isIos() && (
          <a class="button" href={isAndroid() ? openInAppUrl('/') : PLAY_STORE_URL}>
            {isAndroid() ? 'Open the app' : 'Get the Android app'}
          </a>
        )}
        <a class="button" href="/">
          Go to the home page
        </a>
      </div>
    </section>
  );
}
