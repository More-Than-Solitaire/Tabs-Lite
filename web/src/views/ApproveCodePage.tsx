import { useState } from 'preact/hooks';
import { callFunction, returnAfterSignIn, signOut, useAccount } from '../account/account';
import { codeApprovalError, formatTvCode, isCompleteTvCode, normalizeTvCode, type CodeDevice } from '../model/tvCode';
import { navigate } from '../router';
import { reportError } from '../sentry';
import { useTitle } from './components/useTitle';

/** Refusals that are about the code, rather than something going wrong */
const EXPECTED_ERRORS = ['functions/not-found', 'functions/invalid-argument', 'functions/failed-precondition', 'functions/unavailable'];

/** What the page says for each device whose code it approves */
const TEXT: Record<CodeDevice, { title: string; label: string; place: string; signsIn: string; button: string; first: string; done: string }> = {
  tv: {
    title: 'Sign in on a TV',
    label: 'Code on the TV',
    place: 'on your own TV',
    signsIn: 'The TV',
    button: 'Sign in on the TV',
    first: 'Sign in here first, then come back to approve the TV.',
    done: 'Done. Your TV signs in within a few seconds.',
  },
  app: {
    title: 'Sign in to the app on your Home Screen',
    label: 'Code in the app',
    place: 'in Tabs Lite on your own Home Screen',
    signsIn: 'The app',
    button: 'Sign in to the app',
    first: 'Sign in here first, then come back to approve the app.',
    done: 'Done. Go back to Tabs Lite on your Home Screen, which signs in within a few seconds.',
  },
};

/**
 * `/tv`: signs a TV running Tabs Lite in to this account, by the code it shows (the app's
 * TvApprovalScreen). The TV's QR code opens it with the code filled in (`?code=`), but a link never
 * approves by itself: somebody could send a link with the code of their own TV to get into the
 * account of whoever opens it.
 *
 * `/app` does the same for the site installed on an iPhone's Home Screen, whose emailed links open in Safari (`appSignIn.ts`).
 */
export function ApproveCodePage({ device, linkCode }: { device: CodeDevice; linkCode: string }) {
  const text = TEXT[device];
  const account = useAccount(true);
  const [code, setCode] = useState(() => formatTvCode(normalizeTvCode(linkCode)));
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [done, setDone] = useState(false);
  useTitle(text.title);

  const approve = async () => {
    setError('');
    setBusy(true);
    try {
      await callFunction('approveTvSignIn', { userCode: normalizeTvCode(code) });
      setDone(true);
    } catch (e) {
      const errorCode = (e as { code?: string }).code;
      if (!errorCode || !EXPECTED_ERRORS.includes(errorCode)) reportError(e, `account.approve_${device}`);
      setError(codeApprovalError(errorCode, device));
    } finally {
      setBusy(false);
    }
  };

  if (!account.ready) return <p class="status">Loading…</p>;
  return (
    <section>
      <h1>{text.title}</h1>
      {done ? (
        <p class="status">{text.done}</p>
      ) : !account.user ? (
        <>
          <p>{text.first}</p>
          <button
            type="button"
            class="primary"
            onClick={() => {
              const letters = normalizeTvCode(code);
              returnAfterSignIn(letters ? `/${device}?code=${letters}` : `/${device}`);
              navigate('/account');
            }}
          >
            Sign in
          </button>
        </>
      ) : (
        <form
          class="stack"
          onSubmit={(e) => {
            e.preventDefault();
            void approve();
          }}
        >
          <label>
            {text.label}
            <input
              type="text"
              class="tv-code"
              required
              value={code}
              autoComplete="off"
              autoCapitalize="characters"
              spellcheck={false}
              onInput={(e) => {
                setCode(e.currentTarget.value.toUpperCase());
                setError('');
              }}
            />
          </label>
          <p>
            Only continue if this code is {text.place} right now. If someone sent you this code or a link with it, don't
            continue: they'd get into your account.
          </p>
          <p>
            {text.signsIn} will be signed in as {account.user.email ?? account.user.displayName}.{' '}
            {device === 'app' && (
              <button type="button" class="link-button" onClick={() => void signOut().catch((e) => reportError(e, 'account.sign_out'))}>
                Use another account
              </button>
            )}
          </p>
          {error && <p class="status error">{error}</p>}
          <button type="submit" class="primary" disabled={busy || !isCompleteTvCode(code)}>
            {busy ? 'Signing in…' : text.button}
          </button>
        </form>
      )}
      {device === 'tv' && (
        <p class="tv-cast-link">
          TV without the Tabs Lite app? Open <a href="/cast">tabslite.com/cast</a> in its browser to cast to it from the Android app.
        </p>
      )}
    </section>
  );
}
