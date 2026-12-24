import { useEffect, useState } from 'preact/hooks';
import { countMetric, failureOutcome, reportError } from '../sentry';
import { getAccount, useAccount, whenAccountReady } from '../account/account';
import { InviteError, joinPlaylist, joinTabsThroughPlaylist, nameInPlaylist } from '../account/sharing';
import { fetchSharedPlaylist, type FetchedSharedPlaylist } from '../data/sharedPlaylists';
import { fetchTabs, normalizeTabId } from '../data/tabs';
import { OfflineError } from '../model/errors';
import { isPlaylistId } from '../model/remotePlaylists';
import { copySharedPlaylist, type SharedPlaylist } from '../model/sharedPlaylist';
import { isSecret, tabsToJoin } from '../model/sharing';
import { navigate } from '../router';
import { getLibrary, updateLibrary } from '../store/library';
import { JoinInvite } from './components/JoinInvite';
import { LoadProblem } from './components/LoadProblem';
import { ListPagePlaceholder } from './components/Placeholders';
import { SignInLink } from './components/SignInLink';
import { useLocalOnlyGuard } from './components/LocalOnly';
import { useTitle } from './components/useTitle';
import { useUidChange } from './components/useUidChange';
import { dropInvite, playlistUrl, sharedTabUrl } from './routes';

type State =
  | { kind: 'loading' }
  | { kind: 'missing' }
  | { kind: 'error' }
  /** Opened with an invite to a playlist this account isn't a member of yet */
  | { kind: 'invite'; secret: string }
  | ({ kind: 'loaded' } & FetchedSharedPlaylist);

/** Tabs of member playlists that turned an account down (`uid/playlist/tab`), so reopening one doesn't try again. */
const triedJoining = new Set<string>();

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
  useUidChange(uid, () => setReload((n) => n + 1));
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
        {member ? 'Shared with you' : 'Shared playlist'} · {playlist.entries.length === 1 ? '1 song' : `${playlist.entries.length} songs`}
      </p>
      {!member && (
        <div class="actions">
          <button type="button" class="primary" onClick={() => localOnly.guard(saveCopy)}>
            Save a copy
          </button>
        </div>
      )}
      {member ? (
        <MemberEntries playlist={playlist} />
      ) : (
        <ol class="song-list">
          {playlist.entries.map((entry, i) => (
            <li key={`${entry.tabId}-${i}`}>
              <a href={sharedTabUrl(entry.tabId, entry.transpose)}>
                <span class="song-name">{entry.songName || entry.tabId}</span>
                <span class="song-artist">{entry.artistName}</span>
              </a>
              <Transpose transpose={entry.transpose} />
            </li>
          ))}
        </ol>
      )}
      {localOnly.dialog}
    </section>
  );
}

function Transpose({ transpose }: { transpose: number }) {
  return transpose !== 0 ? <span class="song-meta">{transpose > 0 ? `+${transpose}` : transpose} semitones</span> : null;
}

/**
 * The entries of a playlist shared with this account. The owner's private tabs in it are joined
 * through the playlist the first time; tabs this account still can't read are shown locked.
 */
function MemberEntries({ playlist }: { playlist: SharedPlaylist }) {
  /** Tab IDs this account can read, once known */
  const [readable, setReadable] = useState<Set<string> | null>(null);
  /** Whether it couldn't be found out which tabs this account can read */
  const [failed, setFailed] = useState(false);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    let cancelled = false;
    setFailed(false);
    const ids = playlist.entries.map((e) => e.tabId);
    const triedKey = (id: string) => `${getAccount().user?.uid}/${playlist.id}/${id}`;
    (async () => {
      const loaded = await fetchTabs(ids);
      const readableIds = new Set(ids.filter((id) => loaded.has(normalizeTabId(id))));
      const tried = new Set(ids.filter((id) => triedJoining.has(triedKey(id))));
      const toJoin = tabsToJoin(ids, readableIds, tried);
      if (toJoin.length) {
        // these may only be missing because they aren't saved on this device
        if (!navigator.onLine) throw new OfflineError();
        const name = await nameInPlaylist(playlist.id).catch(() => '');
        const joined = await joinTabsThroughPlaylist(playlist.id, toJoin, name);
        // only once the server has answered for all of them, so a dropped connection doesn't lock them
        toJoin.forEach((id) => triedJoining.add(triedKey(id)));
        joined.forEach((_, id) => readableIds.add(id));
      }
      if (!cancelled) setReadable(readableIds);
    })().catch((e) => {
      reportError(e, 'playlist.join_tabs');
      if (!cancelled) setFailed(true);
    });
    return () => {
      cancelled = true;
    };
  }, [playlist, attempt]);

  const list = (
    <ol class="song-list">
      {playlist.entries.map((entry, i) => {
        const locked = readable !== null && !readable.has(entry.tabId);
        const name = (
          <>
            <span class="song-name">{entry.songName || (locked ? 'Private tab' : entry.tabId)}</span>
            <span class="song-artist">{entry.artistName}</span>
          </>
        );
        return (
          <li key={`${entry.tabId}-${i}`}>
            {locked ? (
              <span class="locked-entry" title="This tab is private, and hasn't been shared with you">
                {name}
                <span class="song-meta">🔒 Not shared with you</span>
              </span>
            ) : (
              <a href={sharedTabUrl(entry.tabId, entry.transpose)}>{name}</a>
            )}
            <Transpose transpose={entry.transpose} />
          </li>
        );
      })}
    </ol>
  );
  return (
    <>
      {failed && (
        <LoadProblem onRetry={() => setAttempt((n) => n + 1)}>Couldn't open every tab in this playlist. Check your connection and try again.</LoadProblem>
      )}
      {list}
    </>
  );
}
