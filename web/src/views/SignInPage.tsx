import { useEffect, useState } from 'preact/hooks';
import { APP_CODE_PARAM, completeEmailSignIn, describeAuthError, isEmailSignInUrl, pendingEmail, useAccount } from '../account/account';
import { normalizeTvCode } from '../model/tvCode';
import { navigate } from '../router';
import type { QrCode as QrCodeComponent } from './components/QrCode';
import { TermsNotice } from './components/TermsNotice';
import { useTitle } from './components/useTitle';
import { isAndroid, isIos, openInAppUrl } from './links';

/** The QR library is only needed here, so it loads on demand. */
function LazyQrCode(props: { text: string; label: string }) {
  const [Qr, setQr] = useState<typeof QrCodeComponent | null>(null);
  useEffect(() => {
    import('./components/QrCode').then((m) => setQr(() => m.QrCode));
  }, []);
  return Qr ? <Qr {...props} /> : null;
}


/**
 * `/sign-in/`: where emailed sign-in links land. Links asked for on this website finish signing in
 * here. Links the Android app asked for can also finish here, or be handed to the app (Open in app
 * on Android, a QR code elsewhere), like the old GitHub Pages sign-in page did.
 */
export function SignInPage() {
  const account = useAccount(true);
  const isLink = isEmailSignInUrl(location.href);
  const [email, setEmail] = useState(() => pendingEmail() ?? '');
  /** Set if the link was asked for in the site's installed app, which is signed in from here by approving its code */
  const [appCode] = useState(() => normalizeTvCode(new URLSearchParams(location.search).get(APP_CODE_PARAM) ?? ''));
  const next = appCode ? `/app?code=${appCode}` : '/account';
  const [state, setState] = useState<{ kind: 'idle' | 'working' | 'done' } | { kind: 'error'; message: string }>({ kind: 'idle' });
  const autoEmail = pendingEmail();

  useTitle('Sign in');

  const finish = async (address: string) => {
    setState({ kind: 'working' });
    try {
      await completeEmailSignIn(address);
      setState({ kind: 'done' });
      navigate(next, true);
    } catch (e) {
      setState({ kind: 'error', message: describeAuthError(e) });
    }
  };

  // This browser asked for the link: finish right away.
  useEffect(() => {
    if (isLink && autoEmail && !account.user) finish(autoEmail);
  }, []);

  if (!isLink) {
    return (
      <section>
        <h1>Sign in to Tabs Lite</h1>
        <p>
          <a href="/account">Sign in on the Account page</a> with Google, a passkey or an emailed link. Accounts are free.
        </p>
      </section>
    );
  }

  if (account.user) {
    return (
      <section>
        <h1>You're signed in</h1>
        <p>Signed in as {account.user.email}.</p>
        <a class="button" href={next}>
          {appCode ? 'Sign in to the app on your Home Screen' : 'Go to your account'}
        </a>
      </section>
    );
  }

  // The app handles tabslite.com links, whichever host served this page (a preview channel, the
  // firebaseapp.com domain), so the button and the QR code both hand it the link on tabslite.com.
  const appPath = `/sign-in/${location.search}`;

  return (
    <section>
      <h1>Finish signing in</h1>
      {state.kind === 'working' && <p class="status">Signing in…</p>}
      {state.kind === 'error' && <p class="status error">{state.message}</p>}
      {state.kind !== 'working' && (
        <form
          class="stack"
          onSubmit={(e) => {
            e.preventDefault();
            finish(email);
          }}
        >
          <p>{autoEmail ? 'Confirm' : 'Enter'} the email address the link was sent to, to sign in on this browser.</p>
          <label>
            Email
            <input type="email" required value={email} autoComplete="email" onInput={(e) => setEmail(e.currentTarget.value)} />
          </label>
          <div class="actions">
            <button type="submit" class="primary">
              Sign in here
            </button>
          </div>
          <TermsNotice doing="signing in" />
        </form>
      )}

      {!isIos() && !appCode && <h2>Or sign in in the Android app</h2>}
      {isIos() || appCode ? null : isAndroid() ? (
        <p>
          <a class="button" href={openInAppUrl(appPath)}>
            Open in Tabs Lite
          </a>
        </p>
      ) : (
        <>
          <p>Scan this code with your Android phone or tablet to finish signing in in the app:</p>
          <LazyQrCode text={`https://tabslite.com${appPath}`} label="QR code of this sign-in link" />
        </>
      )}
      <p class="hint">This link works once and expires after a few hours. If it doesn't work, ask for a new one.</p>
    </section>
  );
}
