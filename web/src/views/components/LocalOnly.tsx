import { useState } from 'preact/hooks';
import { useAccount } from '../../account/account';
import { hasFlag, setFlag } from '../../store/flags';
import { runsAsApp } from '../../store/install';
import { inThisPlace, mayForgetLibrary } from '../text';
import { isAndroid, PLAY_STORE_URL } from '../links';
import { Modal } from './Modal';
import { proPromptShown } from '../../account/proMetrics';

/** Set once someone chooses Continue, so the warning shows once per visit (per browser tab). */
const ACKNOWLEDGED_KEY = 'tabslite:localOnlyAck';

/**
 * Without Pro, favorites and playlists made on the web stay in this browser. `guard(action)` runs
 * `action` straight away with Pro (they sync) or once the warning was accepted this visit; otherwise
 * it shows the warning, offering the app (on Android) or Pro, and runs `action` if they continue. Render `dialog`.
 */
export function useLocalOnlyGuard() {
  const { isPlus, plusKnown } = useAccount();
  const [pending, setPending] = useState<(() => void) | null>(null);

  const guard = (action: () => void) => {
    // someone who may have Pro isn't told to get it while that loads
    if (isPlus || !plusKnown || hasFlag(ACKNOWLEDGED_KEY, 'session')) action();
    else {
      proPromptShown('sync');
      setPending(() => action);
    }
  };

  const dialog = pending && (
    <Modal title={`Saved only ${inThisPlace()}`} onClose={() => setPending(null)}>
      <p>
        Favorites, playlists, tags and saved searches you make here are kept only {inThisPlace()}, so they're lost if you {runsAsApp() ? 'delete the app' : 'clear its data'} and don't
        show up on your other devices.
        {mayForgetLibrary() && ' The browser may also delete them if you don’t visit this site for a week.'}
      </p>
      <p>
        {isAndroid()
          ? 'Get the Android app to keep them on your phone and use them offline, or get Tabs Lite Pro to sync them everywhere.'
          : 'Get Tabs Lite Pro to sync them everywhere.'}
      </p>
      <div class="actions">
        {isAndroid() && (
          <a class="button primary" href={PLAY_STORE_URL}>
            Get the app
          </a>
        )}
        <a class={isAndroid() ? 'button' : 'button primary'} href="/account">
          Get Pro
        </a>
        <button
          type="button"
          onClick={() => {
            setFlag(ACKNOWLEDGED_KEY, true, 'session');
            pending();
            setPending(null);
          }}
        >
          Continue
        </button>
      </div>
    </Modal>
  );

  return { guard, dialog };
}

/** Top of the Favorites and Playlists pages without Pro, where they're only in this browser: how to keep them. Nothing with Pro. */
export function LibraryBanner() {
  const { isPlus, plusKnown } = useAccount();
  if (isPlus || !plusKnown) return null;
  return (
    <aside class="library-banner">
      {isAndroid() ? (
        <>
          <p>
            Your favorites and playlists are saved only {inThisPlace()}. Get the Android app for the full experience, or{' '}
            <a href="/account" onClick={() => proPromptShown('sync')}>
              get Pro
            </a> to sync them.
          </p>
          <a class="button primary" href={PLAY_STORE_URL}>
            Get the app
          </a>
        </>
      ) : (
        <>
          <p>
            Your favorites and playlists are saved only {inThisPlace()}
            {mayForgetLibrary() && ', and it may delete them if you don’t visit for a week'}. Get Pro to sync them to your other devices.
          </p>
          <a class="button primary" href="/account" onClick={() => proPromptShown('sync')}>
            Get Pro
          </a>
        </>
      )}
    </aside>
  );
}
