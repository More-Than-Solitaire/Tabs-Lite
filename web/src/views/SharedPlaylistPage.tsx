import { useEffect, useState } from 'preact/hooks';
import { countMetric, failureOutcome, reportError } from '../sentry';
import { useAccount, whenAccountReady } from '../account/account';
import { InviteError, joinPlaylist } from '../account/sharing';
import { fetchSharedPlaylist, type FetchedSharedPlaylist } from '../data/sharedPlaylists';
import { isPlaylistId } from '../model/remotePlaylists';
import { copySharedPlaylist } from '../model/sharedPlaylist';
import { isSecret } from '../model/sharing';
import { navigate } from '../router';
import { getLibrary, updateLibrary } from '../store/library';
import { JoinInvite } from './components/JoinInvite';
import { LoadProblem } from './components/LoadProblem';
import { ListPagePlaceholder } from './components/Placeholders';
import { SharedSongs } from './components/SharedSongs';
import { SignInLink } from './components/SignInLink';
import { useLocalOnlyGuard } from './components/LocalOnly';
import { useTitle } from './components/useTitle';
import { useUidChange } from './components/useUidChange';
import { dropInvite, playlistUrl } from './routes';
import { songCount } from './text';

type State =
  | { kind: 'loading' }
  | { kind: 'missing' }
  | { kind: 'error' }
  /** Opened with an invite to a playlist this account isn't a member of yet */
  | { kind: 'invite'; secret: string }
  | ({ kind: 'loaded' } & FetchedSharedPlaylist);

/**
 * A playlist someone shared (/playlist/{shareId}): with a link, which anyone can open, signed in or
 * not, or with this account by invitation (`?invite=` the first time). Only sharing needs Pro.
 */
export function SharedPlaylistPage({ shareId, invite }: { shareId: string; invite?: string }) {
  const [state, setState] = useState<State>({ kind: 'loading' });
  const [reload, setReload] = useState(0);
  const localOnly = useLocalOnlyGuard();
  const { user } = useAccount();
  const uid = user?.uid ?? null;
  const secret = invite && isSecret(invite) ? invite : null;
  // signing in or out changes which playlists this account is a member of
  useUidChange(() => setReload((n) => n + 1));
  useTitle((state.kind === 'loaded' && state.playlist.title) || 'Shared playlist');

  useEffect(() => {
    let cancelled = false;
    if (!isPlaylistId(shareId)) {
      setState({ kind: 'missing' });
      return;
    }
    setState({ kind: 'loading' });
    whenAccountReady()
      .then((account) => fetchSharedPlaylist(shareId, account.user?.uid))
      .then(
        (loaded) => {
          if (cancelled) return;
          if (!loaded) return setState(secret ? { kind: 'invite', secret } : { kind: 'missing' });
          if (secret) dropInvite();
          setState({ kind: 'loaded', ...loaded });
        },
        (e) => {
          reportError(e, 'shared_playlist.load');
          if (!cancelled) setState({ kind: 'error' });
        },
      );
    return () => {
      cancelled = true;
    };
  }, [shareId, secret, reload]);

  switch (state.kind) {
    case 'loading':
      return <ListPagePlaceholder />;
    case 'missing':
      return (
        <p class="status">
          This playlist is no longer shared{uid ? ' with you' : ''}.{' '}
          {!uid && (
            <>
              If someone invited you to it, <SignInLink>sign in</SignInLink> with the account you used.
            </>
          )}
        </p>
      );
    case 'error':
      return <LoadProblem onRetry={() => setReload((n) => n + 1)}>Couldn't load this playlist. Check your connection and try again.</LoadProblem>;
    case 'invite':
      return (
        <JoinInvite
          what="playlist"
          onJoin={async (name) => {
            try {
              await joinPlaylist(shareId, state.secret, name);
              countMetric('playlist.join', { outcome: 'success' });
              dropInvite();
              setReload((n) => n + 1);
            } catch (e) {
              countMetric('playlist.join', { outcome: e instanceof InviteError ? 'unavailable' : failureOutcome(e) });
              if (!(e instanceof InviteError)) reportError(e, 'playlist.join');
              throw e;
            }
          }}
        />
      );
  }

  const { playlist, member } = state;
  const saveCopy = () => {
    const [withCopy, id] = copySharedPlaylist(getLibrary(), playlist);
    updateLibrary(() => withCopy);
    navigate(playlistUrl(id));
  };

  return (
    <section>
      <h1>{playlist.title || 'Shared playlist'}</h1>
      {playlist.description && <p>{playlist.description}</p>}
      <p class="hint">
        {member ? 'Shared with you' : 'Shared playlist'} · {songCount(playlist.entries.length)}
      </p>
      <SharedSongs playlist={playlist} member={member}>
        {!member && (
          <button type="button" class="primary" onClick={() => localOnly.guard(saveCopy)}>
            Save a copy
          </button>
        )}
      </SharedSongs>
      {localOnly.dialog}
    </section>
  );
}
