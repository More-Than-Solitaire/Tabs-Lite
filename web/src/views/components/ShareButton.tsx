import { useState } from 'preact/hooks';
import { useAccount } from '../../account/account';
import {
  invitePlaylist,
  playlistAccessList,
  removePlaylistMember,
  sharePlaylist,
  ShareError,
  stopSharing,
  usePlaylistShare,
} from '../../account/sharing';
import { shareLink } from '../../model/sharedPlaylist';
import { navigate } from '../../router';
import { Modal } from './Modal';
import { InviteLink, MembersIcon, peopleCount, PeopleWithAccess } from './Sharing';

/**
 * Shares a playlist, like the app (Pro only): with a link anyone can open, which follows later
 * edits, or with specific people through invite links, who can then also open the private tabs in it.
 */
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
  const share = usePlaylistShare(playlistId);
  const link = share?.link ? shareLink(playlistId) : null;
  const members = share?.members ?? 0;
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
      setError(e instanceof ShareError ? e.message : 'Something went wrong. Try again.');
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

  const label = link ? '🔗 Shared' : members ? <MembersIcon count={members} /> : 'Share';
  const describe = link ? 'Shared with a link' : members ? `Shared with ${peopleCount(members)}` : 'Share';

  return (
    <>
      <button
        type="button"
        class={compact ? (link || members ? 'shared-badge' : 'shared-badge share-action') : undefined}
        onClick={onClick}
        aria-label={compact ? `${describe}: ${title || 'Untitled playlist'}` : undefined}
        title={account.isPlus ? describe : 'Sharing playlists is part of Tabs Lite Pro'}
      >
        {label}
        {!compact && members > 0 && ' Shared'}
      </button>
      {open && (
        <Modal title="Share playlist" onClose={() => setOpen(false)}>
          {link ? (
            <>
              <p>Anyone with this link can view this playlist and save a copy. The link shows your latest changes.</p>
              <p>
                <input class="share-link" type="text" readOnly value={link} onFocus={(e) => e.currentTarget.select()} aria-label="Link" />
              </p>
              {error && <p class="status error">{error}</p>}
              <div class="actions">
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
              </div>
            </>
          ) : (
            <div class="stack">
              <h3>Invite people</h3>
              <InviteLink title={title} what="playlist" create={() => invitePlaylist(playlistId)} />
              <p class="hint">People you invite can also open your private tabs in this playlist, including ones you add later.</p>
              <PeopleWithAccess
                what="playlist"
                load={() => playlistAccessList(playlistId)}
                remove={(uid) => removePlaylistMember(playlistId, uid)}
              />
              {members === 0 && (
                <>
                  <h3>Anyone with the link</h3>
                  <p>Or share a link that anyone can open without signing in. Playlists with private tabs can't be shared this way.</p>
                  {error && <p class="status error">{error}</p>}
                  <div class="actions">
                    <button type="button" disabled={busy} onClick={() => void run(() => sharePlaylist(playlistId))}>
                      {busy ? 'Sharing…' : 'Share with a link'}
                    </button>
                  </div>
                </>
              )}
            </div>
          )}
        </Modal>
      )}
    </>
  );
}
