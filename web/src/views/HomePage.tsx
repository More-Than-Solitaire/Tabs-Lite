import { useEffect, useMemo, useState } from 'preact/hooks';
import { isExpected } from '../model/errors';
import { useEntryState } from '../router';
import { reportError } from '../sentry';
import { useAccount } from '../account/account';
import { fetchTopSongs } from '../data/search';
import { fetchTabs, type Tab } from '../data/tabs';
import { FAVORITES_ID, insertEntries, removeEntries, updatePlaylist, type Playlist } from '../model/playlists';
import { isPrivate } from '../model/sharing';
import { updateLibrary, useLibrary } from '../store/library';
import { FeatureList } from './components/FeatureList';
import { LoadProblem } from './components/LoadProblem';
import { HomePlaceholder, Loading, SongResultsPlaceholder } from './components/Placeholders';
import { OpenLink } from './components/OpenLink';
import { SearchBox } from './components/SearchBox';
import { usePhone } from './components/usePhone';
import type { SearchSong } from '../model/songSearch';
import { useTagsByTab } from '../store/tags';
import { SavedTabRow } from './components/SongList';
import { resultKey, SongResults } from './components/SongResults';
import { showSnackbar } from './components/Snackbar';
import { useSongSelection, type SongSelection } from './components/SongSelection';
import { isAndroid, isIos, openInAppUrl, PLAY_STORE_URL } from './links';
import { playlistUrl } from './routes';
import { songCount } from './text';

/**
 * The landing page. Signed-in Pro accounts get search and browse; everyone else is pointed to the
 * Android app, or on an iPhone or iPad, which has no app, to Pro. Until a signed-in account's Pro status is known, it shows a placeholder.
 */
export function HomePage() {
  const { isPlus, plusKnown } = useAccount();

  useEffect(() => {
    document.title = 'Tabs Lite: guitar tabs and chords';
  }, []);

  if (!plusKnown) return <HomePlaceholder />;
  return isPlus ? <DiscoveryHome /> : <AppPromoHome />;
}

/** For everyone without Pro: finding tabs happens in the Android app, so this points people on Android to it, and people on iOS to Pro. */
function AppPromoHome() {
  const account = useAccount();
  const signedIn = account.ready && !!account.user;
  const android = isAndroid();
  const ios = isIos();
  const accountButton = android || ios ? 'button small' : 'button primary large';
  const phone = usePhone();

  return (
    <div class="home">
      {/* on phones the heading shares its row with the avatar, like the other main pages */}
      {phone && <h1>Tabs Lite</h1>}
      <section class="hero">
        {phone ? (
          <h2>Guitar tabs and chords for any song, in any key. Free, with no ads.</h2>
        ) : (
          <div class="hero-title">
            <img src="/icon.png" alt="" width="64" height="64" />
            <div>
              <h1>Tabs Lite</h1>
              <p class="tagline">Guitar tabs and chords for any song, in any key. Free, with no ads.</p>
            </div>
          </div>
        )}
        <p class="hero-text">
          {android
            ? 'Search over a million tabs, save your favorites and build setlists in the Android app.'
            : ios
            ? 'Save your favorites, build setlists and tune your instrument here. With Tabs Lite Pro, search over a million tabs and keep Tabs Lite on your Home Screen, with your playlists synced.'
            : (
              <>
                Save your favorites, build setlists and tune your instrument here. Searching over a million tabs is in the{' '}
                <a href={PLAY_STORE_URL}>Android app</a>.
              </>
            )}
        </p>
        <div class="hero-actions">
          {/* opens the app if it's installed and the Play Store otherwise; there's no app for other devices */}
          {android && (
            <a class="button primary large" href={openInAppUrl('/')}>
              Get it on Google Play
            </a>
          )}
          {ios && (
            <a class="button primary large" href="/account">
              Get Tabs Lite Pro
            </a>
          )}
          {account.ready &&
            (signedIn ? (
              <a class={accountButton} href="/account">
                Account
              </a>
            ) : (
              <a class={accountButton} href="/account">
                Sign in / Sign up
              </a>
            ))}
        </div>
      </section>

      <OpenLink />
      <FeatureList />

      <p class="home-contribute">
        Missing a song, or know a better version? <a href="/create">Contribute a tab</a>.
      </p>
    </div>
  );
}

const RECENT_FAVORITES = 8;

/** `icon` is a Material icon path on a 24×24 grid (library_music, person, edit). */
const QUICK_LINKS = [
  {
    href: '/songs',
    title: 'Browse songs',
    text: 'Popular songs, or A to Z',
    icon: 'M20 2H8c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V4c0-1.1-.9-2-2-2zm-2 5h-3v5.5a2.5 2.5 0 0 1-5 0 2.5 2.5 0 0 1 2.5-2.5c.57 0 1.08.19 1.5.51V5h4v2zM4 6H2v14c0 1.1.9 2 2 2h14v-2H4V6z',
  },
  {
    href: '/artists',
    title: 'Browse artists',
    text: 'Popular artists, or A to Z',
    icon: 'M12 12c2.21 0 4-1.79 4-4s-1.79-4-4-4-4 1.79-4 4 1.79 4 4 4zm0 2c-2.67 0-8 1.34-8 4v2h16v-2c0-2.66-5.33-4-8-4z',
  },
  {
    href: '/create',
    title: 'Contribute',
    text: 'Add a missing song or a better version',
    icon: 'M3 17.25V21h3.75L17.81 9.94l-3.75-3.75L3 17.25zM20.71 7.04a.996.996 0 0 0 0-1.41l-2.34-2.34a.996.996 0 0 0-1.41 0l-1.83 1.83 3.75 3.75 1.83-1.83z',
  },
];

/**
 * The home page for signed-in Pro accounts: search, browse links, their library and popular songs.
 * Only advertised on iPhones and iPads, which have no app to search in.
 */
function DiscoveryHome() {
  const library = useLibrary();
  const phone = usePhone();
  const hasLibrary = library.favorites.entries.length > 0 || library.playlists.length > 0;
  const favorites = useRecentFavorites();
  const popular = usePopularSongs();
  const { selection, bar } = useSongSelection(
    [
      ...favorites.recent.map(({ tabId, transpose }) => {
        const tab = favorites.tabs?.get(tabId);
        return { key: favoriteKey(tabId), tabId, transpose, isPrivate: !!tab && isPrivate(tab), removable: true };
      }),
      ...(Array.isArray(popular.songs) ? popular.songs : []).flatMap((song) =>
        song.versions.slice(0, 1).map((best) => ({ key: resultKey(song), tabId: best.id, transpose: 0, isPrivate: false, removable: false })),
      ),
    ],
    {
      onRemove: (keys) => {
        const removed = library.favorites.entries.map((entry, index) => ({ index, entry })).filter(({ entry }) => keys.includes(favoriteKey(entry.tabId)));
        updateLibrary((lib) => updatePlaylist(lib, FAVORITES_ID, (p) => removeEntries(p, removed.map((r) => r.index))));
        showSnackbar(`Removed ${songCount(removed.length)} from favorites`, {
          label: 'Undo',
          run: () => updateLibrary((lib) => updatePlaylist(lib, FAVORITES_ID, (p) => insertEntries(p, removed))),
        });
      },
    },
  );

  return (
    <div class="home">
      {bar}
      <section class="hero compact">
        <div class="hero-title">
          <img src="/icon.png" alt="" width="64" height="64" />
          <div>
            <h1>Tabs Lite</h1>
            <p class="tagline">What are you playing today?</p>
          </div>
        </div>
        {/* on phones a focused search covers the screen, so it waits to be tapped */}
        <SearchBox autoFocus={!phone} large />
      </section>

      <nav class="quick-links" aria-label="Browse">
        {QUICK_LINKS.map((l) => (
          <a key={l.href} class="quick-link" href={l.href}>
            <svg viewBox="0 0 24 24" aria-hidden="true">
              <path d={l.icon} />
            </svg>
            <span>
              <strong>{l.title}</strong>
              <span>{l.text}</span>
            </span>
          </a>
        ))}
      </nav>
      <OpenLink />

      {hasLibrary && <YourLibrary favorites={favorites} selection={selection} />}
      <PopularSongs popular={popular} selection={selection} />
    </div>
  );
}

/** How many popular songs the home page lists; `/top` sends up to 50 */
const POPULAR_SHOWN = 20;

/** The songs most viewed on Tabs Lite in the last 30 days: null while they load. `retry` loads them again after they failed. */
function usePopularSongs() {
  const [popular, setPopular] = useEntryState<SearchSong[] | 'error' | null>('popular', null);
  /** Goes up to load the songs again after they failed */
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    if (Array.isArray(popular)) return; // came back to them
    let cancelled = false;
    setPopular(null);
    fetchTopSongs().then(
      (songs) => !cancelled && setPopular(songs.slice(0, POPULAR_SHOWN)),
      (e: unknown) => {
        if (!isExpected(e, navigator.onLine)) reportError(e, 'home.popular');
        if (!cancelled) setPopular('error');
      },
    );
    return () => {
      cancelled = true;
    };
  }, [attempt]);

  return { songs: popular, retry: () => setAttempt((n) => n + 1) };
}

/** The most viewed songs, each with its best chords. */
function PopularSongs({ popular: { songs, retry }, selection }: { popular: ReturnType<typeof usePopularSongs>; selection: SongSelection }) {
  return (
    <section>
      <div class="section-title">
        <h2>Popular on Tabs Lite</h2>
        <a href="/songs">More songs</a>
      </div>
      {songs === null && (
        <Loading>
          <SongResultsPlaceholder rows={POPULAR_SHOWN} />
        </Loading>
      )}
      {songs === 'error' && <LoadProblem onRetry={retry}>Couldn't load popular songs.</LoadProblem>}
      {Array.isArray(songs) && <SongResults songs={songs} selection={selection} />}
    </section>
  );
}

/** The key a recent favorite is picked by */
const favoriteKey = (tabId: string): string => `favorite:${tabId}`;

/** The favorites added last, with the tabs that are known so far. */
function useRecentFavorites() {
  const library = useLibrary();
  const recent = useMemo(
    () => [...library.favorites.entries].sort((a, b) => b.dateAdded - a.dateAdded).slice(0, RECENT_FAVORITES),
    [library.favorites],
  );
  const [tabs, setTabs] = useEntryState<Map<string, Tab> | null>('recentFavorites', null);
  /** Whether tabs that aren't saved on this device are still being downloaded */
  const [loading, setLoading] = useState(true);
  const idKey = recent.map((e) => e.tabId).join(',');

  useEffect(() => {
    let cancelled = false;
    const show = (result: Map<string, Tab>) => void (!cancelled && setTabs(result));
    setLoading(true);
    fetchTabs(recent.map((e) => e.tabId), show)
      .then(show, (e) => reportError(e, 'home.recent'))
      .finally(() => !cancelled && setLoading(false));
    return () => {
      cancelled = true;
    };
  }, [idKey]);

  return { recent, tabs, loading };
}

/** Signed in: recent favorites and playlists instead of the feature tour. */
function YourLibrary({ favorites: { recent, tabs, loading }, selection }: { favorites: ReturnType<typeof useRecentFavorites>; selection: SongSelection }) {
  const library = useLibrary();
  const tagsByTab = useTagsByTab();
  return (
    <>
      {recent.length > 0 && (
        <section>
          <div class="section-title">
            <h2>Recent favorites</h2>
            <a href="/favorites">All {library.favorites.entries.length}</a>
          </div>
          <ul class={`song-list entry-list${selection.enabled ? ' selectable' : ''}`}>
            {recent.map(({ tabId }) => (
              <SavedTabRow key={tabId} tabId={tabId} tab={tabs?.get(tabId)} loading={loading} songKey={favoriteKey(tabId)} selection={selection} tags={tagsByTab.get(tabId)} />
            ))}
          </ul>
        </section>
      )}

      {library.playlists.length > 0 && (
        <section>
          <div class="section-title">
            <h2>Your playlists</h2>
            <a href="/playlists">All playlists</a>
          </div>
          <ul class="playlist-cards">
            {[...library.playlists]
              .sort((a, b) => b.dateModified - a.dateModified)
              .map((p) => (
                <PlaylistCard key={p.id} playlist={p} />
              ))}
          </ul>
        </section>
      )}
    </>
  );
}

function PlaylistCard({ playlist }: { playlist: Playlist }) {
  const count = playlist.entries.length;
  return (
    <li>
      <a class="playlist-card" href={playlistUrl(playlist.id)}>
        <span class="playlist-title">{playlist.title || 'Untitled playlist'}</span>
        {playlist.description && <span class="playlist-description">{playlist.description}</span>}
        <span class="song-meta">{songCount(count)}</span>
      </a>
    </li>
  );
}
