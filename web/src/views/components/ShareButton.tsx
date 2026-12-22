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
import { opensShareDialog } from '../../model/sharing';
import { navigate } from '../../router';
import { Icon } from './Icon';
import { Modal } from './Modal';
import { CopyableLink, InviteLink, MembersIcon, peopleCount, PeopleWithAccess } from './Sharing';

/**
 * Shares a playlist, like the app (Pro only): with a link anyone can open, which follows later
 * edits, or with specific people through invite links, who can then also open the private tabs in it.
 * Without Pro, the owner of a playlist that's already shared can still stop sharing it.
 */
export function ShareButton({
  playlistId,
  title,
  compact,
}: {
  playlistId: string;
  title: string;
  /** A small pill for the list of playlists, instead of a full button; `icon` is just an icon until it's shared */
  compact?: boolean | 'icon';
}) {
  const account = useAccount();
  const share = usePlaylistShare(playlistId);
  const link = share?.link ? shareLink(playlistId) : null;
  const members = share?.members ?? 0;
  const opensDialog = opensShareDialog(!!account.user, account.isPlus, share);
  const [open, setOpen] = useState(false);
  /** How often the invite links were cancelled, so a cancelled link isn't still shown */
  const [cancelled, setCancelled] = useState(0);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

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
    setError(null);
    if (!opensDialog) return navigate('/account');
    setOpen(true);
  };

  const label = link ? '🔗 Shared' : members ? <MembersIcon count={members} /> : 'Share';
  const iconOnly = compact === 'icon' && !link && !members;
  const describe = link ? 'Shared with a link' : members ? `Shared with ${peopleCount(members)}` : 'Share';

  return (
    <>
      <button
        type="button"
        class={iconOnly ? 'icon-button' : compact ? (link || members ? 'shared-badge' : 'shared-badge share-action') : undefined}
        onClick={onClick}
        aria-label={compact ? `${describe}: ${title || 'Untitled playlist'}` : undefined}
        title={opensDialog ? describe : 'Sharing playlists is part of Tabs Lite Pro'}
      >
        {iconOnly ? <Icon name="share" /> : label}
        {!compact && members > 0 && ' Shared'}
      </button>
      {open && (
        <Modal title="Share playlist" onClose={() => setOpen(false)}>
          {link ? (
            <>
              <p>
                Anyone with this link can view this playlist and save a copy.
                {account.isPlus && ' The link shows your latest changes.'}
              </p>
              {!account.isPlus && (
                <p class="hint">
                  Without Tabs Lite Pro, the link doesn't show your latest changes, and once you stop sharing you can't share the playlist
                  again. <a href="/account">Get Pro</a>
                </p>
              )}
              <CopyableLink link={link} title={title} label="Link" error={error} onError={setError} disabled={busy}>
                <button
                  type="button"
                  class="danger"
                  disabled={busy}
                  onClick={() => void run(() => stopSharing(playlistId)).then((ok) => ok && setOpen(false))}
                >
                  Stop sharing
                </button>
              </CopyableLink>
            </>
          ) : (
            <div class="stack">
              {account.isPlus && <h3>Invite people</h3>}
              <InviteLink key={cancelled} title={title} what="playlist" create={() => invitePlaylist(playlistId)} />
              {account.isPlus && (
                <p class="hint">People you invite can also open your private tabs in this playlist, including ones you add later.</p>
              )}
              <PeopleWithAccess
                what="playlist"
                id={playlistId}
                title={title}
                invite={() => invitePlaylist(playlistId)}
                onLinksCancelled={() => setCancelled((n) => n + 1)}
                load={() => playlistAccessList(playlistId)}
                remove={(uid) => removePlaylistMember(playlistId, uid)}
              />
              {account.isPlus && members === 0 && (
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
