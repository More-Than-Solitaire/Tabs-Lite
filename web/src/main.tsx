import { render } from 'preact';
import './style.css';
import type { ComponentChildren } from 'preact';
import { useEffect, useRef } from 'preact/hooks';
import { getAccount, initAccount, subscribeAccount, useAccount } from './account/account';
import { startSharing } from './account/sharing';
import { startSync } from './account/sync';
import { startOfflineSync } from './data/offlineSync';
import { startPrivateTabCleanup } from './data/tabs';
import { FAVORITES_ID, getPlaylist } from './model/playlists';
import { getLibrary } from './store/library';
import { interceptLinks, navigate, replaceUrl, useShownLocation } from './router';
import { isApplePlatform, searchShortcut, TYPING_SELECTOR } from './model/shortcuts';
import { initSentry, setReportTags } from './sentry';
import { startUsageMetrics } from './usage';
import { registerServiceWorker } from './serviceWorker';
import { startInstallPrompt } from './store/install';
import { applyTheme } from './store/settings';
import { isLetter } from './model/browse';
import { AboutPage } from './views/AboutPage';
import { AccountPage } from './views/AccountPage';
import { ArtistPage } from './views/ArtistPage';
import { BrowseArtistsPage, BrowseSongsPage } from './views/BrowsePages';
import { CreateTabPage } from './views/CreateTabPage';
import { ContentPage, contentPageFor } from './views/ContentPage';
import { HomePage } from './views/HomePage';
import { PlaylistPage } from './views/PlaylistPage';
import { PlaylistsPage } from './views/PlaylistsPage';
import { SearchPage } from './views/SearchPage';
import { SearchBox } from './views/components/SearchBox';
import { SettingsPage } from './views/SettingsPage';
import { SharedPlaylistPage } from './views/SharedPlaylistPage';
import { SignInPage } from './views/SignInPage';
import { SongPage } from './views/SongPage';
import { TabPage } from './views/TabPage';
import { TunerPage } from './views/TunerPage';
import { TvPage } from './views/TvPage';
import { AppBanner } from './views/components/AppBanner';
import { InstallOffer } from './views/components/InstallOffer';
import { ErrorBoundary } from './views/components/ErrorBoundary';
import { OfflineBanner } from './views/components/OfflineBanner';
import { ListPagePlaceholder, SearchPagePlaceholder, SongPagePlaceholder } from './views/components/Placeholders';
import { usePageChange } from './views/components/usePageChange';
import { CastBar } from './views/components/Cast';
import { startCast } from './data/cast';
import { PLAY_STORE_URL } from './views/links';
import { createUrl, inviteParam, parsePlaylistContext, searchKinds, transposeParam } from './views/routes';

/** The TV cast page: `/cast`, or `/tv/cast`, its first address, which people may have saved on their TV */
const TV_CAST_PATH = /^(\/tv)?\/cast\/?$/;

function App({ url }: { url: URL }) {
  const path = url.pathname;

  const tab = path.match(/^\/tab\/([^/]+)\/?$/);
  if (tab) return <TabPage key={tab[1]} tabId={decodeURIComponent(tab[1])} context={parsePlaylistContext(url)} linkTranspose={transposeParam(url)} invite={inviteParam(url)} />;

  const song = path.match(/^\/song\/([^/]+)\/?$/);
  if (song)
    return (
      <ProOnly placeholder={<SongPagePlaceholder />}>
        <SongPage key={song[1]} songId={decodeURIComponent(song[1])} type={url.searchParams.get('type')} />
      </ProOnly>
    );

  const artist = path.match(/^\/artist\/([^/]+)\/?$/);
  if (artist)
    return (
      <ProOnly placeholder={<ListPagePlaceholder />}>
        <ArtistPage key={artist[1]} artistId={decodeURIComponent(artist[1])} />
      </ProOnly>
    );

  const playlist = path.match(/^\/playlist\/([^/]+)\/?$/);
  if (playlist) {
    const id = decodeURIComponent(playlist[1]);
    // shared links use the same path as local playlists: one in this browser opens as its own
    if (id === FAVORITES_ID || getPlaylist(getLibrary(), id)) return <PlaylistPage key={id} playlistId={id} />;
    return <SharedPlaylistPage key={id} shareId={id} invite={inviteParam(url)} />;
  }

  const letter = url.searchParams.get('letter');
  const browseLetter = isLetter(letter) ? letter : undefined;
  if (/^\/songs\/?$/.test(path))
    return (
      <ProOnly placeholder={<ListPagePlaceholder />}>
        <BrowseSongsPage key={browseLetter} letter={browseLetter} />
      </ProOnly>
    );
  if (/^\/artists\/?$/.test(path))
    return (
      <ProOnly placeholder={<ListPagePlaceholder artists={false} />}>
        <BrowseArtistsPage key={browseLetter} letter={browseLetter} />
      </ProOnly>
    );
  if (/^\/search\/?$/.test(path))
    return (
      <ProOnly placeholder={<SearchPagePlaceholder />}>
        <SearchPage query={url.searchParams.get('q') ?? ''} kinds={searchKinds(url)} />
      </ProOnly>
    );
  if (/^\/about\/?$/.test(path)) return <AboutPage />;

  if (/^\/favorites\/?$/.test(path)) return <PlaylistPage key={FAVORITES_ID} playlistId={FAVORITES_ID} />;
  if (/^\/playlists\/?$/.test(path)) return <PlaylistsPage />;
  if (/^\/settings\/?$/.test(path)) return <SettingsPage />;
  if (/^\/tuner\/?$/.test(path)) return <TunerPage />;
  if (/^\/account\/?$/.test(path)) return <AccountPage />;
  if (/^\/sign-in\/?$/.test(path)) return <SignInPage />;
  if (/^\/tv\/?$/.test(path)) return <TvPage linkCode={url.searchParams.get('code') ?? ''} />;
  // the TV cast page runs on its own, without the site around it (see the end of this file)
  if (TV_CAST_PATH.test(path)) return <FullPageLoad />;

  // The create pages start from their query, so they're keyed on it: any change to it starts them over.
  if (/^\/create\/?$/.test(path)) {
    return <CreateTabPage key={url.search} songQuery={url.searchParams.get('q') ?? ''} newSong={url.searchParams.get('new') === '1'} />;
  }
  // the old Create Song page: a new tab, describing the new song in the editor's song picker
  if (/^\/create\/song\/?$/.test(path)) {
    const name = url.searchParams.get('name') ?? '';
    return (
      <ReplaceUrl to={createUrl(name, true)}>
        <CreateTabPage key={url.search} songQuery={name} newSong />
      </ReplaceUrl>
    );
  }
  const createTabSong = /^\/create\/tab\/?$/.test(path) && url.searchParams.get('song');
  if (createTabSong) {
    const param = (name: string) => url.searchParams.get(name) ?? undefined;
    return <CreateTabPage key={url.search} songId={createTabSong} fromTabId={param('from')} fixTabId={param('fix')} editTabId={param('edit')} />;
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
  useEffect(() => replaceUrl(to), [to]);
  return <>{children}</>;
}

/** Loads the current URL again from the server, for pages that aren't part of the site's app */
function FullPageLoad() {
  useEffect(() => location.reload(), []);
  return null;
}

/**
 * Search, browse, artist and song pages are only for signed-in Pro accounts, and aren't advertised:
 * everyone else gets the home page, which points them to the app. `placeholder` stands for the page until it's known
 * whether the account has Pro.
 */
function ProOnly({ placeholder, children }: { placeholder: ComponentChildren; children: ComponentChildren }) {
  const { isPlus, plusKnown } = useAccount();
  if (!plusKnown) return <>{placeholder}</>;
  return isPlus ? <>{children}</> : <HomePage />;
}

/** A link in the header. `icon` is a Material icon path on a 24×24 grid, shown with the label on tablets and phones. */
interface NavLink {
  href: string;
  label: string;
  icon: string;
}

const NAV: NavLink[] = [
  {
    href: '/favorites',
    label: 'Favorites',
    icon: 'M16.5 3c-1.74 0-3.41.81-4.5 2.09C10.91 3.81 9.24 3 7.5 3 4.42 3 2 5.42 2 8.5c0 3.78 3.4 6.86 8.55 11.54L12 21.35l1.45-1.32C18.6 15.36 22 12.28 22 8.5 22 5.42 19.58 3 16.5 3zm-4.4 15.55-.1.1-.1-.1C7.14 14.24 4 11.39 4 8.5 4 6.5 5.5 5 7.5 5c1.54 0 3.04.99 3.57 2.36h1.87C13.46 5.99 14.96 5 16.5 5c2 0 3.5 1.5 3.5 3.5 0 2.89-3.14 5.74-7.9 10.05z',
  },
  { href: '/playlists', label: 'Playlists', icon: 'M19 9H2v2h17V9zm0-4H2v2h17V5zM2 15h13v-2H2v2zm15-2v6l5-3-5-3z' },
  { href: '/tuner', label: 'Tuner', icon: 'M7 18h2V6H7v12zm4 4h2V2h-2v20zm-8-8h2v-4H3v4zm12 4h2V6h-2v12zm4-8v4h2v-4h-2z' },
  {
    href: '/settings',
    label: 'Settings',
    icon: 'M19.14 12.94c.04-.3.06-.61.06-.94 0-.32-.02-.64-.07-.94l2.03-1.58a.49.49 0 0 0 .12-.61l-1.92-3.32a.488.488 0 0 0-.59-.22l-2.39.96c-.5-.38-1.03-.7-1.62-.94l-.36-2.54a.484.484 0 0 0-.48-.41h-3.84c-.24 0-.43.17-.47.41l-.36 2.54c-.59.24-1.13.57-1.62.94l-2.39-.96c-.22-.08-.47 0-.59.22L2.74 8.87c-.12.21-.08.47.12.61l2.03 1.58c-.05.3-.09.63-.09.94s.02.64.07.94l-2.03 1.58a.49.49 0 0 0-.12.61l1.92 3.32c.12.22.37.29.59.22l2.39-.96c.5.38 1.03.7 1.62.94l.36 2.54c.05.24.24.41.48.41h3.84c.24 0 .44-.17.47-.41l.36-2.54c.59-.24 1.13-.56 1.62-.94l2.39.96c.22.08.47 0 .59-.22l1.92-3.32c.12-.22.07-.47-.12-.61l-2.01-1.58zM12 15.6c-1.98 0-3.6-1.62-3.6-3.6s1.62-3.6 3.6-3.6 3.6 1.62 3.6 3.6-1.62 3.6-3.6 3.6z',
  },
  {
    href: '/account',
    label: 'Account',
    icon: 'M12 12c2.21 0 4-1.79 4-4s-1.79-4-4-4-4 1.79-4 4 1.79 4 4 4zm0 2c-2.67 0-8 1.34-8 4v2h16v-2c0-2.66-5.33-4-8-4z',
  },
];

/** Pro accounts' first link: the home page, where their search is */
const SEARCH_NAV: NavLink = {
  href: '/',
  label: 'Search',
  icon: 'M15.5 14h-.79l-.28-.27A6.471 6.471 0 0 0 16 9.5 6.5 6.5 0 1 0 9.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z',
};

/** The pages `App` wraps in `ProOnly`: search, a song, an artist, and browsing songs and artists */
const PRO_PATHS = /^\/(search|songs?|artists?)(\/|$)/;

/** Pages that have a search box of their own, so the header doesn't add another */
function hasOwnSearch(path: string): boolean {
  return path === '/' || /^\/search\/?$/.test(path);
}

function Header({ path }: { path: string }) {
  const { isPlus } = useAccount();
  const nav = isPlus ? [SEARCH_NAV, ...NAV] : NAV;
  const current = (href: string) => {
    if (href === SEARCH_NAV.href) return path === '/' || PRO_PATHS.test(path);
    if (href === '/playlists') return path.startsWith('/playlist');
    return path.startsWith(href);
  };
  return (
    <header class="site-header">
      <a href="/" class="site-name">
        <img src="/icon.png" alt="" width="28" height="28" />
        <span>Tabs Lite</span>
      </a>
      <nav aria-label="Main">
        {nav.map(({ href, label, icon }) => (
          <a key={href} href={href} aria-current={current(href) ? 'page' : undefined}>
            <svg class="nav-icon" viewBox="0 0 24 24" aria-hidden="true">
              <path d={icon} />
            </svg>
            <span>{label}</span>
          </a>
        ))}
      </nav>
      {/* search (Pro only) from every page, except those with their own search box; phones only have the Search link */}
      {isPlus && !hasOwnSearch(path) && (
        <div class="header-search">
          <SearchBox />
        </div>
      )}
    </header>
  );
}

/** The site's other pages. The stylesheet hides it on phones, where Settings links to them. */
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
    const field = document.querySelector<HTMLInputElement>('main [data-search-field]');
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
  const url = useShownLocation();
  const main = useRef<HTMLElement>(null);
  const announcement = usePageChange(url.pathname, main);
  return (
    <>
      <AppBanner />
      <InstallOffer path={url.pathname} />
      <OfflineBanner />
      <Header path={url.pathname} />
      <CastBar />
      <main ref={main} tabIndex={-1}>
        <ErrorBoundary key={url.pathname}>
          <App url={url} />
        </ErrorBoundary>
      </main>
      <Footer />
      <p class="visually-hidden" aria-live="polite">
        {announcement}
      </p>
    </>
  );
}

initSentry();
if (TV_CAST_PATH.test(location.pathname)) {
  // a TV's browser receiving a cast: none of the site's account, sync or Cast work, and the page in a chunk of its own
  initAccount();
  void import('./views/TvCastPage').then(({ renderTvCastPage }) => renderTvCastPage(document.getElementById('root')!));
} else {
  // whether someone is signed in and has Pro, never who they are
  subscribeAccount((account) => setReportTags({ signed_in: String(account.user != null), pro: String(account.isPlus) }));
  // casting is Pro, so only Pro accounts load Google's Cast SDK
  subscribeAccount((account) => account.isPlus && startCast());
  applyTheme();
  initAccount();
  startSharing();
  startSync();
  startOfflineSync();
  startPrivateTabCleanup();
  registerServiceWorker();
  startInstallPrompt();
  interceptLinks();
  // iOS only shows pressed styles (:active) on pages that listen for touches
  document.addEventListener('touchstart', () => {}, { passive: true });
  startSearchShortcut();
  startUsageMetrics();
  render(<Root />, document.getElementById('root')!);
}
