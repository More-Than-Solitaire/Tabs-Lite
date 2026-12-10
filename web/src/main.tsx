import { render } from 'preact';
import './style.css';
import { initAccount, subscribeAccount } from './account/account';
import { startSharing } from './account/sharing';
import { startSync } from './account/sync';
import { startOfflineSync } from './data/offlineSync';
import { FAVORITES_ID, getPlaylist } from './model/playlists';
import { getLibrary } from './store/library';
import { interceptLinks, useLocation } from './router';
import { initSentry, setReportTags } from './sentry';
import { registerServiceWorker } from './serviceWorker';
import { applyTheme } from './store/settings';
import { AboutPage, PLAY_STORE_URL } from './views/AboutPage';
import { AccountPage } from './views/AccountPage';
import { CreateSongPage } from './views/CreateSongPage';
import { CreateStartPage } from './views/CreateStartPage';
import { CreateTabPage } from './views/CreateTabPage';
import { ContentPage, contentPageFor } from './views/ContentPage';
import { HomePage } from './views/HomePage';
import { PlaylistPage } from './views/PlaylistPage';
import { PlaylistsPage } from './views/PlaylistsPage';
import { SettingsPage } from './views/SettingsPage';
import { SharedPlaylistPage } from './views/SharedPlaylistPage';
import { SignInPage } from './views/SignInPage';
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
    return <TabPage key={tab[1]} tabId={decodeURIComponent(tab[1])} context={context} />;
  }

  const playlist = path.match(/^\/playlist\/([^/]+)\/?$/);
  if (playlist) {
    const id = decodeURIComponent(playlist[1]);
    // shared links use the same path as local playlists: one in this browser opens as its own
    if (id === FAVORITES_ID || getPlaylist(getLibrary(), id)) return <PlaylistPage key={id} playlistId={id} />;
    return <SharedPlaylistPage key={id} shareId={id} />;
  }

  if (/^\/about\/?$/.test(path)) return <AboutPage />;

  if (/^\/favorites\/?$/.test(path)) return <PlaylistPage key={FAVORITES_ID} playlistId={FAVORITES_ID} />;
  if (/^\/playlists\/?$/.test(path)) return <PlaylistsPage />;
  if (/^\/settings\/?$/.test(path)) return <SettingsPage />;
  if (/^\/tuner\/?$/.test(path)) return <TunerPage />;
  if (/^\/account\/?$/.test(path)) return <AccountPage />;
  if (/^\/sign-in\/?$/.test(path)) return <SignInPage />;

  if (/^\/create\/?$/.test(path)) return <CreateStartPage query={url.searchParams.get('q') ?? ''} />;
  if (/^\/create\/song\/?$/.test(path)) return <CreateSongPage initialName={url.searchParams.get('name') ?? ''} />;
  const createTabSong = /^\/create\/tab\/?$/.test(path) && url.searchParams.get('song');
  if (createTabSong) {
    const from = url.searchParams.get('from') ?? undefined;
    const fix = url.searchParams.get('fix') ?? undefined;
    return <CreateTabPage key={`${createTabSong}/${from}/${fix}`} songId={createTabSong} fromTabId={from} fixTabId={fix} />;
  }

  const content = contentPageFor(path);
  if (content) return <ContentPage key={content} page={content} />;

  // anything else, including the old search and browse pages, lands on the home page
  return <HomePage />;
}

const NAV: [string, string][] = [
  ['/favorites', 'Favorites'],
  ['/playlists', 'Playlists'],
  ['/tuner', 'Tuner'],
  ['/settings', 'Settings'],
  ['/account', 'Account'],
];

function Header({ path }: { path: string }) {
  const current = (href: string) => {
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
        {NAV.map(([href, label]) => (
          <a key={href} href={href} aria-current={current(href) ? 'page' : undefined}>
            {label}
          </a>
        ))}
      </nav>
    </header>
  );
}

function Footer() {
  return (
    <footer class="site-footer">
      <nav aria-label="More">
        <a href="/about">About</a>
        <a href="/create">Contribute</a>
        <a href="/Privacy">Privacy policy</a>
        <a href="/dmca">Copyright</a>
        <a href={PLAY_STORE_URL}>Android app</a>
      </nav>
    </footer>
  );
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
registerServiceWorker();
interceptLinks();
render(<Root />, document.getElementById('root')!);
