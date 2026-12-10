import { useEffect, useRef, useState } from 'preact/hooks';
import { countMetric, failureOutcome, reportError } from '../sentry';
import { doc, getDoc } from 'firebase/firestore/lite';
import { db } from '../firebase';
import { useAccount, whenAccountReady } from '../account/account';
import { InviteError, joinPlaylist, joinTabsThroughPlaylist, nameInPlaylist } from '../account/sharing';
import { fetchTabs, normalizeTabId } from '../data/tabs';
import { isPlaylistId, parseShared, PLAYLISTS } from '../model/remotePlaylists';
import { copySharedPlaylist, parseSharedPlaylist, type SharedPlaylist } from '../model/sharedPlaylist';
import { isMember, isSecret, tabsToJoin } from '../model/sharing';
import { navigate } from '../router';
import { updateLibrary } from '../store/library';
import { JoinInvite } from './components/JoinInvite';
import { useLocalOnlyGuard } from './components/LocalOnly';

type State =
  | { kind: 'loading' }
  | { kind: 'missing' }
  | { kind: 'error' }
  /** Opened with an invite to a playlist this account isn't a member of yet */
  | { kind: 'invite'; secret: string }
  /** `member`: shared with this account by invitation, rather than with a link */
  | { kind: 'loaded'; playlist: SharedPlaylist; member: boolean };

/** Tabs of member playlists this page already tried joining, so reopening it doesn't try again. */
const triedJoining = new Set<string>();

/** The page's URL without its invite, once it has been used. */
function dropInvite() {
  const url = new URL(location.href);
  if (!url.searchParams.has('invite')) return;
  url.searchParams.delete('invite');
  navigate(url.pathname + url.search + url.hash, true);
}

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
  const lastUid = useRef(uid);
  useEffect(() => {
    if (uid === lastUid.current) return;
    lastUid.current = uid;
    setReload((n) => n + 1);
  }, [uid]);

  useEffect(() => {
    document.title = 'Shared playlist · Tabs Lite';
  }, []);

  useEffect(() => {
    let cancelled = false;
    if (!isPlaylistId(shareId)) {
      setState({ kind: 'missing' });
      return;
    }
    setState({ kind: 'loading' });
    const load = async () => {
      const account = await whenAccountReady();
      try {
        const snap = await getDoc(doc(db, PLAYLISTS, shareId));
        const data = snap.exists() ? snap.data() : undefined;
        if (data && isMember(data, account.user?.uid)) return { playlist: parseSharedPlaylist(shareId, data), member: true };
        const linked = data ? parseShared(shareId, data) : null;
        return linked ? { playlist: linked, member: false } : null;
      } catch (e) {
        // permission-denied: the playlist is private (not shared with this account) or was deleted
        if ((e as { code?: string }).code === 'permission-denied') return null;
        throw e;
      }
    };
    load().then(
      (loaded) => {
        if (cancelled) return;
        if (!loaded) return setState(secret ? { kind: 'invite', secret } : { kind: 'missing' });
        if (secret) dropInvite();
        setState({ kind: 'loaded', ...loaded });
        document.title = `${loaded.playlist.title || 'Shared playlist'} · Tabs Lite`;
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
      return <p class="status">Loading…</p>;
    case 'missing':
      return (
        <p class="status">
          This playlist is no longer shared{uid ? ' with you' : ''}.{' '}
          {!uid && (
            <>
              If someone invited you to it, <a href="/account">sign in</a> with the account you used.
            </>
          )}
        </p>
      );
    case 'error':
      return <p class="status error">Couldn't load this playlist. Check your connection and try again.</p>;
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
    let newId = '';
    updateLibrary((library) => {
      const [next, id] = copySharedPlaylist(library, playlist);
      newId = id;
      return next;
    });
    navigate(`/playlist/${encodeURIComponent(newId)}`);
  };

  return (
    <section class="playlist-page">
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
              <a href={`/tab/${encodeURIComponent(entry.tabId)}`}>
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

  useEffect(() => {
    let cancelled = false;
    const ids = playlist.entries.map((e) => e.tabId);
    (async () => {
      const loaded = await fetchTabs(ids);
      const readableIds = new Set(ids.filter((id) => loaded.has(normalizeTabId(id))));
      const tried = new Set(ids.filter((id) => triedJoining.has(`${playlist.id}/${id}`)));
      const toJoin = navigator.onLine ? tabsToJoin(ids, readableIds, tried) : [];
      if (!toJoin.length) {
        if (!cancelled) setReadable(readableIds);
        return;
      }
      toJoin.forEach((id) => triedJoining.add(`${playlist.id}/${id}`));
      const name = await nameInPlaylist(playlist.id).catch(() => '');
      const joined = await joinTabsThroughPlaylist(playlist.id, toJoin, name);
      joined.forEach((_, id) => readableIds.add(id));
      if (!cancelled) setReadable(new Set(readableIds));
    })().catch((e) => {
      reportError(e, 'playlist.join_tabs');
      if (!cancelled) setReadable((r) => r ?? new Set());
    });
    return () => {
      cancelled = true;
    };
  }, [playlist]);

  return (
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
          <li key={`${entry.tabId}-${i}`} class={locked ? 'locked' : undefined}>
            {locked ? (
              <span class="locked-entry" title="This tab is private, and hasn't been shared with you">
                {name}
                <span class="song-meta">🔒 Not shared with you</span>
              </span>
            ) : (
              <a href={`/tab/${encodeURIComponent(entry.tabId)}`}>{name}</a>
            )}
            <Transpose transpose={entry.transpose} />
          </li>
        );
      })}
    </ol>
  );
}
