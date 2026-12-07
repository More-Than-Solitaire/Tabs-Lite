import { useState } from 'preact/hooks';
import { useAccount } from '../../account/account';
import { sharePlaylist, ShareError, stopSharing, useShareLink } from '../../account/sharing';
import { navigate } from '../../router';
import { Modal } from './Modal';

/** Shares a playlist with a link, like the app: Pro only, and the link follows later edits. */
export function ShareButton({
  playlistId,
  title,
  compact,
}: {
  playlistId: string;
  title: string;
  /** A small pill for the list of playlists, instead of a full button */
  compact?: boolean;
}) {
  const account = useAccount();
  const link = useShareLink(playlistId);
  const [open, setOpen] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [copied, setCopied] = useState(false);

  const run = async (action: () => Promise<unknown>): Promise<boolean> => {
    setBusy(true);
    setError(null);
    try {
      await action();
      return true;
    } catch (e) {
      setError(e instanceof ShareError ? e.message : "Something went wrong. Try again.");
      return false;
    } finally {
      setBusy(false);
    }
  };

  const onClick = () => {
    setCopied(false);
    setError(null);
    if (!account.user || !account.isPlus) return navigate('/account');
    setOpen(true);
    if (!link) void run(() => sharePlaylist(playlistId));
  };

  const copy = async () => {
    if (!link) return;
    try {
      await navigator.clipboard.writeText(link);
      setCopied(true);
    } catch {
      setError("Couldn't copy the link. Select it and copy it instead.");
    }
  };

  return (
    <>
      <button
        type="button"
        class={compact ? (link ? 'shared-badge' : 'shared-badge share-action') : undefined}
        onClick={onClick}
        aria-label={compact ? `${link ? 'Shared' : 'Share'}: ${title || 'Untitled playlist'}` : undefined}
        title={link ? 'Shared with a link' : account.isPlus ? undefined : 'Sharing playlists is part of Tabs Lite Pro'}
      >
        {link ? '🔗 Shared' : 'Share'}
      </button>
      {open && (
        <Modal title="Shared playlist" onClose={() => setOpen(false)}>
          {link ? (
            <>
              <p>Anyone with this link can view this playlist and save a copy. The link shows your latest changes.</p>
              <p>
                <input class="share-link" type="text" readOnly value={link} onFocus={(e) => e.currentTarget.select()} aria-label="Link" />
              </p>
            </>
          ) : (
            <p class="status">{busy ? 'Sharing…' : ''}</p>
          )}
          {error && <p class="status error">{error}</p>}
          <div class="actions">
            {link && (
              <>
                <button type="button" class="primary" onClick={copy} disabled={busy}>
                  {copied ? 'Copied' : 'Copy link'}
                </button>
                {typeof navigator.share === 'function' && (
                  <button type="button" disabled={busy} onClick={() => navigator.share({ title, url: link }).catch(() => undefined)}>
                    Send link
                  </button>
                )}
                <button
                  type="button"
                  class="danger"
                  disabled={busy}
                  onClick={() => void run(() => stopSharing(playlistId)).then((ok) => ok && setOpen(false))}
                >
                  Stop sharing
                </button>
              </>
            )}
            {!link && !busy && error && (
              <button type="button" class="primary" onClick={() => void run(() => sharePlaylist(playlistId))}>
                Try again
              </button>
            )}
          </div>
        </Modal>
      )}
    </>
  );
}
