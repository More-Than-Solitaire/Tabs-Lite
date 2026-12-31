import { useEffect, useState } from 'preact/hooks';
import {
  deleteAccount,
  describeAuthError,
  MIN_PASSWORD_LENGTH,
  refreshEntitlement,
  sendEmailLink,
  setPassword,
  signInWithGoogle,
  signOut,
  takeReturnAfterSignIn,
  useAccount,
  type AccountState,
} from '../account/account';
import { cancelAppSignIn, startAppSignIn, useAppSignIn, type AppSignIn } from '../account/appSignIn';
import { passkeysAvailable, signInWithPasskey } from '../account/passkeys';
import { getSyncStatus, requestSync, subscribeSyncStatus, type SyncStatus } from '../account/sync';
import { loadSponsorships, useSponsorships } from '../account/sponsorship';
import { accountSponsorship, isOnlySponsored, joinNames, longDate, sponsoredUntil, sponsorNames } from '../model/sponsorship';
import { formatTvCode } from '../model/tvCode';
import { navigate } from '../router';
import { isIosApp } from '../store/install';
import { openFeedback } from './components/Feedback';
import { Modal } from './components/Modal';
import { Passkeys } from './components/Passkeys';
import { ManageWebSubscription, PlusPurchase, PRO_PRICE } from './components/PlusPurchase';
import { NewResponsesLink } from './components/ReviewResponses';
import { PlusBenefits } from './components/PlusBenefits';
import { SponsorPro } from './components/SponsorPro';
import { TermsNotice } from './components/TermsNotice';
import { useTitle } from './components/useTitle';
import { inThisPlace } from './text';
import { PLAY_SUBSCRIPTIONS_URL, ROKU_SUBSCRIPTIONS_URL, SUPPORT_EMAIL } from './links';
import { accountPageShown } from '../account/proMetrics';

/** Whether the Roku app is out, as only it asks for a password (VITE_ROKU_ENABLED in web/.env) */
const rokuAppReleased = import.meta.env.VITE_ROKU_ENABLED === 'true';

/** Tabs Lite Pro: signing in, the subscription, and managing the account (the app's Account screen). */
export function AccountPage() {
  const account = useAccount(true);
  useTitle('Account');
  useEffect(() => {
    refreshEntitlement();
    void loadSponsorships();
    void accountPageShown();
  }, []);

  // back to the page that asked for an account, such as an invite
  const signedIn = !!account.user;
  useEffect(() => {
    if (!signedIn) return;
    const back = takeReturnAfterSignIn();
    if (back) navigate(back, true);
  }, [signedIn]);

  if (!account.ready) return <p class="status">Loading…</p>;
  return <section>{account.user ? <SignedIn account={account} /> : <SignedOut />}</section>;
}

/** The installed iOS app waiting to be signed in: what to do in Safari, and the code to check there */
function WaitingForSafari({ waiting }: { waiting: AppSignIn }) {
  return (
    <div class="card">
      <h2>Finish in Safari</h2>
      {waiting.email ? (
        <p>We sent a sign-in link to {waiting.email}. Open it, check that it shows this code, and approve it:</p>
      ) : (
        <p>Open tabslite.com/app in Safari, sign in, and enter this code:</p>
      )}
      <p class="app-code">{formatTvCode(waiting.code)}</p>
      <p>Then come back here. The app signs in by itself. The code works for 10 minutes.</p>
      <button type="button" onClick={cancelAppSignIn}>
        Start over
      </button>
    </div>
  );
}

function SignedOut() {
  const { waiting, problem } = useAppSignIn();
  const inIosApp = isIosApp();
  const [email, setEmail] = useState('');
  const [sentTo, setSentTo] = useState<string | null>(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const until = sponsoredUntil(useSponsorships().active);

  const run = async (action: () => Promise<void>) => {
    setError('');
    setBusy(true);
    try {
      await action();
    } catch (e) {
      setError(describeAuthError(e));
    } finally {
      setBusy(false);
    }
  };

  return (
    <>
      <h1>Account</h1>
      <h2>Accounts are free</h2>
      <p>You don't need Tabs Lite Pro to sign in, rate tabs, keep notes on them, or submit your own.</p>
      {until && <p class="status">Pro is sponsored for everyone until {longDate(until)}. Sign in with a free account to get it.</p>}
      {(error || problem) && <p class="status error">{error || problem}</p>}
      {waiting ? <WaitingForSafari waiting={waiting} /> : <div class="stack sign-in-options">
        <button
          type="button"
          class="primary"
          disabled={busy}
          onClick={() => {
            // in the installed iOS app the popup may never answer, which mustn't keep the other ways from being used
            if (inIosApp) void signInWithGoogle().catch((e) => setError(describeAuthError(e)));
            else void run(signInWithGoogle);
          }}
        >
          Sign in with Google
        </button>
        {passkeysAvailable() && (
          <button type="button" disabled={busy} onClick={() => run(signInWithPasskey)}>
            Sign in with a passkey
          </button>
        )}
        {/* it stays after sending, as in the app, to send another link or correct the address */}
        <form
          class="stack"
          onSubmit={(e) => {
            e.preventDefault();
            run(async () => {
              setSentTo(null);
              if (inIosApp) return startAppSignIn(email.trim());
              await sendEmailLink(email);
              setSentTo(email.trim());
            });
          }}
        >
          <label>
            Email
            <input type="email" required value={email} autoComplete="email" onInput={(e) => setEmail(e.currentTarget.value)} />
          </label>
          <button type="submit" disabled={busy}>
            Email me a sign-in link
          </button>
        </form>
        {sentTo && (
          <p class="status" role="status">
            We sent a sign-in link to {sentTo}. Open it in this browser to finish signing in.
          </p>
        )}
        {inIosApp && (
          <button type="button" class="link-button" disabled={busy} onClick={() => run(() => startAppSignIn(null))}>
            Trouble signing in? Use Safari instead
          </button>
        )}
        <TermsNotice doing="signing in" />
      </div>}
      <div class="card">
        <h2>Tabs Lite Pro</h2>
        <PlusBenefits />
        {/* nobody needs to buy it while it's sponsored */}
        {PRO_PRICE && !until && <p class="hint">{PRO_PRICE}. Sign in first to subscribe.</p>}
      </div>
    </>
  );
}

function SignedIn({ account }: { account: AccountState }) {
  const [confirmingDelete, setConfirmingDelete] = useState(false);
  const [settingPassword, setSettingPassword] = useState(false);
  const [showingBenefits, setShowingBenefits] = useState(false);
  const [error, setError] = useState('');
  const e = account.entitlement;
  const { active } = useSponsorships();

  let status = account.plusKnown ? 'You have a free account. Tabs Lite Pro is optional.' : 'Loading…';
  if (account.isPlus && e) {
    const until = sponsoredUntil(active) ?? e.sponsoredUntil;
    const names = sponsorNames(active);
    const own = accountSponsorship(e);
    const by = (sponsors: string[]) => (sponsors.length ? ` by ${joinNames(sponsors)},` : '');
    if (isOnlySponsored(e) && own && !(until && until > own.until)) status = `Pro is sponsored for you${by(own.name ? [own.name] : [])} until ${longDate(own.until)}.`;
    else if (isOnlySponsored(e) && until) status = `Pro is sponsored for everyone${by(names)} until ${longDate(until)}.`;
    else status = e.hasNoEndDate ? 'Pro is active with no end date.' : `Pro is active until ${e.expiresAt?.toLocaleDateString()}.`;
  }

  const supportHref = `mailto:${SUPPORT_EMAIL}?subject=${encodeURIComponent('[Pro] Tabs Lite support')}&body=${encodeURIComponent(
    `\n\n---\nAccount: ${account.user?.uid}\nSent from tabslite web`,
  )}`;

  return (
    <>
      <h1>Account</h1>
      <NewResponsesLink />
      <p>Signed in as {account.user?.email ?? account.user?.displayName}</p>
      <div class="card">
        <h2>Tabs Lite Pro</h2>
        <p>
          {status}{' '}
          {account.isPlus && (
            <button type="button" class="link-button" onClick={() => setShowingBenefits(true)}>
              What's included
            </button>
          )}
        </p>
        {account.isPlus && <SyncStatusLine />}
        {account.isPlus && (
          <div class="actions">
            {e?.hasPlaySubscription && (
              <a class="button" href={PLAY_SUBSCRIPTIONS_URL} target="_blank" rel="noopener noreferrer">
                Manage Google Play subscription
              </a>
            )}
            {e?.hasRokuSubscription && (
              <a class="button" href={ROKU_SUBSCRIPTIONS_URL} target="_blank" rel="noopener noreferrer">
                Manage Roku subscription
              </a>
            )}
            <ManageWebSubscription account={account} />
            <button type="button" onClick={() => openFeedback({ title: 'Contact priority support' })}>
              Contact priority support
            </button>
          </div>
        )}
        {account.isPlus && (
          <p class="hint">
            Or email <a href={supportHref}>{SUPPORT_EMAIL}</a>
          </p>
        )}
        {account.plusKnown && !account.isPlus && <PlusBenefits />}
        {account.plusKnown && <PlusPurchase account={account} />}
      </div>
      <SponsorPro account={account} />
      <Passkeys />
      {error && <p class="status error">{error}</p>}
      <div class="actions">
        <button type="button" onClick={() => signOut().catch((err) => setError(describeAuthError(err)))}>
          Sign out
        </button>
        {rokuAppReleased && (
          <button type="button" onClick={() => setSettingPassword(true)}>
            Password for Roku
          </button>
        )}
        <button type="button" class="danger" onClick={() => setConfirmingDelete(true)}>
          Delete account
        </button>
      </div>
      <p class="hint">Signing out keeps the favorites, playlists, tags and saved searches {inThisPlace()}.</p>
      {settingPassword && <PasswordDialog onClose={() => setSettingPassword(false)} />}
      {showingBenefits && (
        <Modal title="Tabs Lite Pro" onClose={() => setShowingBenefits(false)}>
          <PlusBenefits />
        </Modal>
      )}
      {confirmingDelete && <DeleteAccountDialog onClose={() => setConfirmingDelete(false)} />}
    </>
  );
}

function SyncStatusLine() {
  const [status, setStatus] = useState<SyncStatus>(getSyncStatus);
  useEffect(() => subscribeSyncStatus(setStatus), []);
  return (
    <p class={status.kind === 'error' ? 'status error' : 'status'}>
      {syncStatusText(status)}{' '}
      {status.kind !== 'syncing' && (
        <button type="button" class="link-button" onClick={() => requestSync()}>
          Sync now
        </button>
      )}
    </p>
  );
}

function syncStatusText(status: SyncStatus): string {
  switch (status.kind) {
    case 'off':
      return 'Sync starts in a moment.';
    case 'syncing':
      return 'Syncing…';
    case 'synced':
      return `Synced at ${new Date(status.at).toLocaleTimeString()}.`;
    case 'error':
      return status.message;
  }
}

/** Sets the account's password, which only the Roku app asks for. */
function PasswordDialog({ onClose }: { onClose: () => void }) {
  const [password, setPasswordText] = useState('');
  const [busy, setBusy] = useState(false);
  const [saved, setSaved] = useState(false);
  const [error, setError] = useState('');

  if (saved) {
    return (
      <Modal title="Password saved" onClose={onClose}>
        <p>Sign in to Tabs Lite on your Roku with your email address and this password.</p>
        <div class="actions">
          <button type="button" class="primary" onClick={onClose}>
            Done
          </button>
        </div>
      </Modal>
    );
  }
  return (
    <Modal title="Password for Roku" onClose={onClose}>
      <p>Tabs Lite on Roku signs in with your email address and a password. You don't need one anywhere else. A new password replaces any you set before.</p>
      {error && <p class="status error">{error}</p>}
      <form
        class="stack"
        onSubmit={async (e) => {
          e.preventDefault();
          setError('');
          setBusy(true);
          try {
            await setPassword(password);
            setSaved(true);
          } catch (err) {
            setError(describeAuthError(err));
          } finally {
            setBusy(false);
          }
        }}
      >
        <label>
          New password
          <input
            type="password"
            required
            minLength={MIN_PASSWORD_LENGTH}
            value={password}
            autoComplete="new-password"
            onInput={(e) => setPasswordText(e.currentTarget.value)}
          />
        </label>
        <p class="hint">At least {MIN_PASSWORD_LENGTH} characters. You'll type it with a remote.</p>
        <div class="actions">
          <button type="button" onClick={onClose} disabled={busy}>
            Cancel
          </button>
          <button type="submit" class="primary" disabled={busy}>
            {busy ? 'Saving…' : 'Save password'}
          </button>
        </div>
      </form>
    </Modal>
  );
}

function DeleteAccountDialog({ onClose }: { onClose: () => void }) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  return (
    <Modal title="Delete account?" onClose={onClose}>
      <p>
        This permanently deletes your account and the playlists, tags and saved searches synced to it. Favorites, playlists, tags and saved searches {inThisPlace()} are kept. A
        Google Play or Roku subscription isn't cancelled automatically; cancel it where you bought it.
      </p>
      {error && <p class="status error">{error}</p>}
      <div class="actions">
        <button type="button" onClick={onClose} disabled={busy}>
          Cancel
        </button>
        <button
          type="button"
          class="danger"
          disabled={busy}
          onClick={async () => {
            setBusy(true);
            try {
              await deleteAccount();
              onClose();
            } catch (e) {
              setError(`Couldn't delete the account: ${describeAuthError(e)}`);
              setBusy(false);
            }
          }}
        >
          {busy ? 'Deleting…' : 'Delete account'}
        </button>
      </div>
    </Modal>
  );
}
