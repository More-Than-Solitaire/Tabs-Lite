import { useState } from 'preact/hooks';
import { returnAfterSignIn, useAccount } from '../../account/account';
import { MAX_NAME_LENGTH, normalizeName, suggestedName, validateName } from '../../model/sharing';
import { navigate } from '../../router';

/**
 * Opening an invite link to a private tab or playlist: sign in first (accounts are free), then
 * choose the name the owner sees, and join. The tab or playlist can't be read before joining, so
 * this can't show its title.
 */
export function JoinInvite({ what, onJoin }: { what: 'tab' | 'playlist'; onJoin: (name: string) => Promise<void> }) {
  const account = useAccount(true);
  const [name, setName] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  if (!account.ready) return <p class="status">Loading…</p>;
  const thing = what === 'tab' ? 'a private tab' : 'a playlist';

  if (!account.user) {
    return (
      <section class="join-invite">
        <h1>You're invited</h1>
        <p>
          Someone shared {thing} with you on Tabs Lite. Sign in to open it. Accounts are free, and the {what} will be there on
          every device you sign in on.
        </p>
        <button
          type="button"
          class="primary"
          onClick={() => {
            returnAfterSignIn(location.pathname + location.search);
            navigate('/account');
          }}
        >
          Sign in
        </button>
      </section>
    );
  }

  const shown = name ?? suggestedName(account.user.displayName);
  const problem = validateName(shown);
  const join = async () => {
    if (problem || busy) return;
    setBusy(true);
    setError('');
    try {
      await onJoin(normalizeName(shown));
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e));
    } finally {
      setBusy(false);
    }
  };

  return (
    <section class="join-invite">
      <h1>You're invited</h1>
      <p>Someone shared {thing} with you on Tabs Lite.</p>
      <form
        class="stack"
        onSubmit={(e) => {
          e.preventDefault();
          void join();
        }}
      >
        <label>
          Your name
          <input
            type="text"
            value={shown}
            maxLength={MAX_NAME_LENGTH}
            autoComplete="name"
            onInput={(e) => setName(e.currentTarget.value)}
            required
          />
        </label>
        <p class="hint">
          Whoever shared it sees this name in the list of people with access, so they know who you are. They can remove you at any time.
        </p>
        {error && <p class="status error">{error}</p>}
        <div class="actions">
          <button type="submit" class="primary" disabled={!!problem || busy}>
            {busy ? 'Joining…' : `Open the ${what}`}
          </button>
        </div>
      </form>
    </section>
  );
}
