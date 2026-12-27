import { useEffect, useState } from 'preact/hooks';
import { describeAuthError } from '../../account/account';
import {
  addPasskey,
  canConfirmWithGoogle,
  confirmWithGoogle,
  confirmWithPasskey,
  listPasskeys,
  passkeysAvailable,
  removePasskey,
  SignInAgainError,
  type Passkey,
} from '../../account/passkeys';
import { askToConfirm } from './ConfirmDialog';
import { Modal } from './Modal';
import { showSnackbar } from './Snackbar';

const date = (ms: number) => new Date(ms).toLocaleDateString();

/** The signed-in account's passkeys, with adding and removing them. Nothing where passkeys can't be used. */
export function Passkeys() {
  const [passkeys, setPasskeys] = useState<Passkey[] | null>(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [confirming, setConfirming] = useState(false);
  const available = passkeysAvailable();

  const run = async (action: () => Promise<void>) => {
    setError('');
    setBusy(true);
    try {
      await action();
    } catch (e) {
      if (e instanceof SignInAgainError) setConfirming(true);
      else setError(describeAuthError(e));
    } finally {
      setBusy(false);
    }
  };

  const load = () => run(async () => setPasskeys(await listPasskeys()));
  useEffect(() => {
    if (available) void load();
  }, []);
  if (!available) return null;

  const add = () =>
    run(async () => {
      const added = await addPasskey();
      setPasskeys((all) => [...(all ?? []), added]);
      showSnackbar('Passkey added');
    });

  const remove = async ({ id, name }: Passkey) => {
    const text = `“${name}” will no longer sign in to your account. You can also delete it from the device or password manager it's saved in.`;
    if (!(await askToConfirm({ title: 'Remove passkey?', text, action: 'Remove', danger: true }))) return;
    await run(async () => {
      await removePasskey(id);
      setPasskeys((all) => all?.filter((p) => p.id !== id) ?? null);
      showSnackbar('Passkey removed');
    });
  };

  return (
    <div class="card">
      <h2>Passkeys</h2>
      <p>Sign in with your fingerprint, face or screen lock, with nothing to type.</p>
      {error && <p class="status error">{error}</p>}
      {!passkeys && !error && <p class="status">Loading…</p>}
      {!!passkeys?.length && (
        <ul class="passkeys">
          {passkeys.map((passkey) => (
            <li key={passkey.id}>
              <div>
                <div>{passkey.name}</div>
                <div class="hint">
                  Added {date(passkey.createdAt)}
                  {passkey.lastUsedAt && `, last used ${date(passkey.lastUsedAt)}`}
                </div>
              </div>
              <button type="button" disabled={busy} aria-label={`Remove ${passkey.name}`} onClick={() => remove(passkey)}>
                Remove
              </button>
            </li>
          ))}
        </ul>
      )}
      <div class="actions">
        {passkeys ? (
          <button type="button" disabled={busy} onClick={add}>
            Add a passkey
          </button>
        ) : (
          error && (
            <button type="button" disabled={busy} onClick={load}>
              Try again
            </button>
          )
        )}
      </div>
      {confirming && (
        <ConfirmItsYou
          hasPasskeys={!!passkeys?.length}
          onClose={() => setConfirming(false)}
          onAdd={() => {
            setConfirming(false);
            void add();
          }}
        />
      )}
    </div>
  );
}

/** Asks someone who signed in a while ago to do it again, then to add the passkey: browsers want a new click for that */
function ConfirmItsYou({ hasPasskeys, onClose, onAdd }: { hasPasskeys: boolean; onClose: () => void; onAdd: () => void }) {
  const [hasGoogle, setHasGoogle] = useState<boolean | null>(null);
  const [confirmed, setConfirmed] = useState(false);
  const [error, setError] = useState('');
  useEffect(() => {
    canConfirmWithGoogle().then(setHasGoogle, () => setHasGoogle(false));
  }, []);

  const confirm = async (how: () => Promise<void>) => {
    setError('');
    try {
      await how();
      setConfirmed(true);
    } catch (e) {
      setError(describeAuthError(e));
    }
  };

  if (confirmed) {
    return (
      <Modal title="Add a passkey" onClose={onClose}>
        <p>Thanks, that's you. You can add the passkey now.</p>
        <div class="actions">
          <button type="button" onClick={onClose}>
            Cancel
          </button>
          <button type="button" class="primary" onClick={onAdd}>
            Add a passkey
          </button>
        </div>
      </Modal>
    );
  }
  return (
    <Modal title="Confirm it's you" onClose={onClose}>
      <p>A passkey gives lasting access to your account, so sign in again before adding one.</p>
      {error && <p class="status error">{error}</p>}
      {hasGoogle === false && !hasPasskeys && <p>Sign out, sign in with a new emailed link, and add the passkey within 10 minutes.</p>}
      <div class="actions">
        <button type="button" onClick={onClose}>
          {hasGoogle === false && !hasPasskeys ? 'Close' : 'Cancel'}
        </button>
        {hasPasskeys && (
          <button type="button" class={hasGoogle ? undefined : 'primary'} onClick={() => confirm(confirmWithPasskey)}>
            Use a passkey
          </button>
        )}
        {hasGoogle && (
          <button type="button" class="primary" onClick={() => confirm(confirmWithGoogle)}>
            Continue with Google
          </button>
        )}
      </div>
    </Modal>
  );
}
