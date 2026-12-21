import { useState } from 'preact/hooks';
import { callFunction, returnAfterSignIn, useAccount } from '../account/account';
import { formatTvCode, isCompleteTvCode, normalizeTvCode, tvApprovalError } from '../model/tvCode';
import { navigate } from '../router';
import { reportError } from '../sentry';
import { useTitle } from './components/useTitle';

/** Refusals that are about the code, rather than something going wrong */
const EXPECTED_ERRORS = ['functions/not-found', 'functions/invalid-argument', 'functions/failed-precondition', 'functions/unavailable'];

/**
 * `/tv`: signs a TV running Tabs Lite in to this account, by the code it shows (the app's
 * TvApprovalScreen). The TV's QR code opens it with the code filled in (`?code=`), but a link never
 * approves by itself: somebody could send a link with the code of their own TV to get into the
 * account of whoever opens it.
 */
export function TvPage({ linkCode }: { linkCode: string }) {
  const account = useAccount(true);
  const [code, setCode] = useState(() => formatTvCode(normalizeTvCode(linkCode)));
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [done, setDone] = useState(false);
  useTitle('Sign in on a TV');

  const approve = async () => {
    setError('');
    setBusy(true);
    try {
      await callFunction('approveTvSignIn', { userCode: normalizeTvCode(code) });
      setDone(true);
    } catch (e) {
      const errorCode = (e as { code?: string }).code;
      if (!errorCode || !EXPECTED_ERRORS.includes(errorCode)) reportError(e, 'account.approve_tv');
      setError(tvApprovalError(errorCode));
    } finally {
      setBusy(false);
    }
  };

  if (!account.ready) return <p class="status">Loading…</p>;
  return (
    <section>
      <h1>Sign in on a TV</h1>
      {done ? (
        <p class="status">Done. Your TV signs in within a few seconds.</p>
      ) : !account.user ? (
        <>
          <p>Sign in here first, then come back to approve the TV.</p>
          <button
            type="button"
            class="primary"
            onClick={() => {
              const letters = normalizeTvCode(code);
              returnAfterSignIn(letters ? `/tv?code=${letters}` : '/tv');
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
            Code on the TV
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
            Only continue if this code is on your own TV right now. If someone sent you this code or a link with it, don't
            continue: they'd get into your account.
          </p>
          <p>The TV will be signed in as {account.user.email ?? account.user.displayName}.</p>
          {error && <p class="status error">{error}</p>}
          <button type="submit" class="primary" disabled={busy || !isCompleteTvCode(code)}>
            {busy ? 'Signing in…' : 'Sign in on the TV'}
          </button>
        </form>
      )}
      <p class="tv-cast-link">
        TV without the Tabs Lite app? Open <a href="/tv/cast">tabslite.com/tv/cast</a> in its browser to cast to it from the Android app.
      </p>
    </section>
  );
}
