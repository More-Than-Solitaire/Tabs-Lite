import { render } from 'preact';
import './style.css';
import type { ComponentChildren } from 'preact';
import { useEffect } from 'preact/hooks';
import { getAccount, initAccount, subscribeAccount, useAccount } from './account/account';
import { startSharing } from './account/sharing';
import { startSync } from './account/sync';
import { startOfflineSync } from './data/offlineSync';
import { startPrivateTabCleanup } from './data/tabs';
import { FAVORITES_ID, getPlaylist } from './model/playlists';
import { getLibrary } from './store/library';
import { interceptLinks, navigate, useLocation } from './router';
import { isApplePlatform, searchShortcut, TYPING_SELECTOR } from './model/shortcuts';
import { initSentry, setReportTags } from './sentry';
import { startUsageMetrics } from './usage';
import { registerServiceWorker } from './serviceWorker';
import { applyTheme } from './store/settings';
import { isLetter } from './model/browse';
import { AboutPage, PLAY_STORE_URL } from './views/AboutPage';
import { AccountPage } from './views/AccountPage';
import { ArtistPage } from './views/ArtistPage';
import { BrowseArtistsPage, BrowseSongsPage } from './views/BrowsePages';
import { CreateTabPage, createUrl } from './views/CreateTabPage';
import { ContentPage, contentPageFor } from './views/ContentPage';
import { HomePage } from './views/HomePage';
import { PlaylistPage } from './views/PlaylistPage';
import { PlaylistsPage } from './views/PlaylistsPage';
import { SearchPage } from './views/SearchPage';
import { SettingsPage } from './views/SettingsPage';
import { SharedPlaylistPage } from './views/SharedPlaylistPage';
import { SignInPage } from './views/SignInPage';
import { SongPage } from './views/SongPage';
import { TabPage } from './views/TabPage';
import { TunerPage } from './views/TunerPage';
import { AppBanner } from './views/components/AppBanner';
import { ErrorBoundary } from './views/components/ErrorBoundary';
import { OfflineBanner } from './views/components/OfflineBanner';

function App({ url }: { url: URL }) {
  const path = url.pathname;

  const tab = path.match(/^\/tab\/([^/]+)\/?$/);
  if (tab) {
    const playlistId = url.searchParams.get('playlist');
    const index = Number(url.searchParams.get('i'));
    const context = playlistId && Number.isInteger(index) && index >= 0 ? { playlistId, index } : undefined;
    return <TabPage key={tab[1]} tabId={decodeURIComponent(tab[1])} context={context} invite={url.searchParams.get('invite') ?? undefined} />;
  }

  const song = path.match(/^\/song\/([^/]+)\/?$/);
  if (song)
    return (
      <ProOnly>
        <SongPage key={song[1]} songId={decodeURIComponent(song[1])} type={url.searchParams.get('type')} />
      </ProOnly>
    );

  const artist = path.match(/^\/artist\/([^/]+)\/?$/);
  if (artist)
    return (
      <ProOnly>
        <ArtistPage key={artist[1]} artistId={decodeURIComponent(artist[1])} />
      </ProOnly>
    );

  const playlist = path.match(/^\/playlist\/([^/]+)\/?$/);
  if (playlist) {
    const id = decodeURIComponent(playlist[1]);
    // shared links use the same path as local playlists: one in this browser opens as its own
    if (id === FAVORITES_ID || getPlaylist(getLibrary(), id)) return <PlaylistPage key={id} playlistId={id} />;
    return <SharedPlaylistPage key={id} shareId={id} invite={url.searchParams.get('invite') ?? undefined} />;
  }

  const letter = url.searchParams.get('letter');
  const browseLetter = isLetter(letter) ? letter : undefined;
  if (/^\/songs\/?$/.test(path))
    return (
      <ProOnly>
        <BrowseSongsPage key={browseLetter} letter={browseLetter} />
      </ProOnly>
    );
  if (/^\/artists\/?$/.test(path))
    return (
      <ProOnly>
        <BrowseArtistsPage key={browseLetter} letter={browseLetter} />
      </ProOnly>
    );
  if (/^\/search\/?$/.test(path))
    return (
      <ProOnly>
        <SearchPage query={url.searchParams.get('q') ?? ''} />
      </ProOnly>
    );
  if (/^\/about\/?$/.test(path)) return <AboutPage />;

  if (/^\/favorites\/?$/.test(path)) return <PlaylistPage key={FAVORITES_ID} playlistId={FAVORITES_ID} />;
  if (/^\/playlists\/?$/.test(path)) return <PlaylistsPage />;
  if (/^\/settings\/?$/.test(path)) return <SettingsPage />;
  if (/^\/tuner\/?$/.test(path)) return <TunerPage />;
  if (/^\/account\/?$/.test(path)) return <AccountPage />;
  if (/^\/sign-in\/?$/.test(path)) return <SignInPage />;

  if (/^\/create\/?$/.test(path)) {
    const query = url.searchParams.get('q') ?? '';
    const newSong = url.searchParams.get('new') === '1';
    return <CreateTabPage key={`${query}/${newSong}`} songQuery={query} newSong={newSong} />;
  }
  // the old Create Song page: a new tab, describing the new song in the editor's song picker
  if (/^\/create\/song\/?$/.test(path)) {
    const name = url.searchParams.get('name') ?? '';
    return (
      <ReplaceUrl to={createUrl(name, true)}>
        <CreateTabPage key={`${name}/true`} songQuery={name} newSong />
      </ReplaceUrl>
    );
  }
  const createTabSong = /^\/create\/tab\/?$/.test(path) && url.searchParams.get('song');
  if (createTabSong) {
    const from = url.searchParams.get('from') ?? undefined;
    const fix = url.searchParams.get('fix') ?? undefined;
    const edit = url.searchParams.get('edit') ?? undefined;
    return (
      <CreateTabPage key={`${createTabSong}/${from}/${fix}/${edit}`} songId={createTabSong} fromTabId={from} fixTabId={fix} editTabId={edit} />
    );
  }

  const content = contentPageFor(path);
  if (content) return <ContentPage key={content} page={content} />;

  // anything else lands on the home page
  return <HomePage />;
}

/**
 * Shows `children` with the URL replaced by `to`, the page's current address, for old links. The
 * URL changes without navigating, since `children` is already that page.
 */
function ReplaceUrl({ to, children }: { to: string; children: ComponentChildren }) {
  useEffect(() => history.replaceState(null, '', to), [to]);
  return <>{children}</>;
}

/**
 * Search, browse, artist and song pages are only for signed-in Pro accounts, and aren't advertised:
 * everyone else gets the home page, which points them to the app.
 */
function ProOnly({ children }: { children: ComponentChildren }) {
  const { isPlus, plusKnown } = useAccount();
  if (!plusKnown) return <p class="status">Loading…</p>;
  return isPlus ? <>{children}</> : <HomePage />;
}

const NAV: [string, string][] = [
  ['/favorites', 'Favorites'],
  ['/playlists', 'Playlists'],
  ['/tuner', 'Tuner'],
  ['/settings', 'Settings'],
  ['/account', 'Account'],
];

function Header({ path }: { path: string }) {
  const { isPlus } = useAccount();
  const nav: [string, string][] = isPlus ? [['/', 'Search'], ...NAV] : NAV;
  const current = (href: string) => {
    if (href === '/') return path === '/' || /^\/(search|songs?|artists?)(\/|$)/.test(path);
    if (href === '/playlists') return path.startsWith('/playlist');
    return path.startsWith(href);
  };
  return (
    <header class="site-header">
      <a href="/" class="site-name">
        <img src="/icon.png" alt="" width="28" height="28" />
        Tabs Lite
      </a>
      <nav aria-label="Main">
        {nav.map(([href, label]) => (
          <a key={href} href={href} aria-current={current(href) ? 'page' : undefined}>
            {label}
          </a>
        ))}
      </nav>
    </header>
  );
}

function Footer() {
  const { isPlus } = useAccount();
  return (
    <footer class="site-footer">
      <nav aria-label="More">
        <a href="/about">About</a>
        {isPlus && (
          <>
            <a href="/songs">Songs</a>
            <a href="/artists">Artists</a>
          </>
        )}
        <a href="/create">Contribute</a>
        <a href="/Privacy">Privacy policy</a>
        <a href="/dmca">Copyright</a>
        <a href={PLAY_STORE_URL}>Android app</a>
      </nav>
    </footer>
  );
}

/**
 * Ctrl/⌘ F focuses the page's search field (the browser's find in page still works on pages without one), and /
 * does too, going to the home page's search field (Pro accounts' home page has one) from a page without one. Never
 * while typing or in a dialog.
 */
function startSearchShortcut() {
  const apple = isApplePlatform(navigator.platform);
  window.addEventListener('keydown', (event) => {
    if (event.defaultPrevented) return;
    const shortcut = searchShortcut(event, apple);
    if (!shortcut) return;
    const target = event.target as HTMLElement | null;
    if (target?.closest(`${TYPING_SELECTOR}, dialog`)) return;
    const field = document.querySelector<HTMLInputElement>('main input[type="search"][name="q"]');
    if (field) {
      event.preventDefault();
      field.focus();
      field.select();
    } else if (shortcut === 'slash' && getAccount().isPlus) {
      event.preventDefault();
      navigate('/'); // its search field takes focus as it opens
    }
  });
}

function Root() {
  const url = useLocation();
  return (
    <>
      <AppBanner />
      <OfflineBanner />
      <Header path={url.pathname} />
      <main>
        <ErrorBoundary key={url.pathname}>
          <App url={url} />
        </ErrorBoundary>
      </main>
      <Footer />
    </>
  );
}

initSentry();
// whether someone is signed in and has Pro, never who they are
subscribeAccount((account) => setReportTags({ signed_in: String(account.user != null), pro: String(account.isPlus) }));
applyTheme();
initAccount();
startSharing();
startSync();
startOfflineSync();
startPrivateTabCleanup();
registerServiceWorker();
interceptLinks();
startSearchShortcut();
startUsageMetrics();
render(<Root />, document.getElementById('root')!);
