import { render } from 'preact';
import './style.css';
import type { ComponentChildren, ComponentType } from 'preact';
import { useEffect, useRef, useState } from 'preact/hooks';
import { getAccount, initAccount, subscribeAccount, useAccount } from './account/account';
import { resumeAppSignIn } from './account/appSignIn';
import { startSharing } from './account/sharing';
import { onProFeatureUsed, startSponsorships } from './account/sponsorship';
import { startSync } from './account/sync';
import { startOfflineSync } from './data/offlineSync';
import { startPrivateTabCleanup } from './data/tabs';
import { FAVORITES_ID, getPlaylist } from './model/playlists';
import { useLibrary } from './store/library';
import { interceptLinks, navigate, replaceUrl, useShownLocation } from './router';
import { isApplePlatform, searchShortcut, TYPING_SELECTOR } from './model/shortcuts';
import { initSentry, reportError, setReportAccount, setReportTags } from './sentry';
import { startUsageMetrics } from './usage';
import { registerServiceWorker, reloadWhenOutdated } from './serviceWorker';
import { startInstallPrompt } from './store/install';
import { applyTheme } from './store/settings';
import { isLetter } from './model/browse';
import { AboutPage } from './views/AboutPage';
import { AccountPage } from './views/AccountPage';
import { NewResponseDot } from './views/components/ReviewResponses';
import { DraftsPage } from './views/DraftsPage';
import { ResponsesPage } from './views/ResponsesPage';
import { startReviewResponses } from './data/reviewResponses';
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
import { TabGuidePage } from './views/TabGuide';
import { TabPage } from './views/TabPage';
import { TunerPage } from './views/TunerPage';
import { ApproveCodePage } from './views/ApproveCodePage';
import { AppBanner } from './views/components/AppBanner';
import { ConfirmDialog } from './views/components/ConfirmDialog';
import { InstallOffer } from './views/components/InstallOffer';
import { ErrorBoundary } from './views/components/ErrorBoundary';
import { OfflineBanner } from './views/components/OfflineBanner';
import { ListPagePlaceholder, SearchPagePlaceholder, SongPagePlaceholder } from './views/components/Placeholders';
import { Feedback, FeedbackButton } from './views/components/Feedback';
import { Icon } from './views/components/Icon';
import { LoadProblem } from './views/components/LoadProblem';
import { PhoneHeader, PhoneNav } from './views/components/PhoneNav';
import { SignInLink } from './views/components/SignInLink';
import { ShortcutList } from './views/components/ShortcutList';
import { Snackbar } from './views/components/Snackbar';
import { SponsorDialog } from './views/components/SponsorDialog';
import { usePageChange } from './views/components/usePageChange';
import { useAppLayout } from './views/components/usePhone';
import { CastBar } from './views/components/Cast';
import { fetchTab } from './data/tabs';
import { startCast, subscribeCast } from './data/cast';
import { PLAY_STORE_URL } from './views/links';
import { useDrafts } from './store/tabDrafts';
import { headerLinks, isCurrentLink } from './views/navigation';
import { useTitle } from './views/components/useTitle';
import { NotFound } from './views/components/NotFound';
import { ProNeededPage } from './views/ProNeededPage';
import { createUrl, DRAFTS_PATH, inviteParam, parsePlaylistContext, searchKinds, searchTags, transposeParam } from './views/routes';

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
    return <PlaylistRoute key={id} id={id} invite={inviteParam(url)} />;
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
  // the user's own tagged songs are for everyone
  if (/^\/search\/?$/.test(path) && searchTags(url).length) return <SearchPage query={url.searchParams.get('q') ?? ''} kinds={searchKinds(url)} tagIds={searchTags(url)} />;
  if (/^\/search\/?$/.test(path))
    return (
      <ProOnly placeholder={<SearchPagePlaceholder />}>
        <SearchPage query={url.searchParams.get('q') ?? ''} kinds={searchKinds(url)} />
      </ProOnly>
    );
  if (/^\/about\/?$/.test(path)) return <AboutPage />;
  if (/^\/guide\/?$/.test(path)) return <TabGuidePage />;

  if (/^\/favorites\/?$/.test(path)) return <PlaylistPage key={FAVORITES_ID} playlistId={FAVORITES_ID} />;
  if (/^\/playlists\/?$/.test(path)) return <PlaylistsPage />;
  if (/^\/settings\/?$/.test(path)) return <SettingsPage />;
  if (/^\/tuner\/?$/.test(path)) return <TunerPage />;
  if (/^\/account\/?$/.test(path)) return <AccountPage />;
  if (/^\/responses\/?$/.test(path)) return <ResponsesPage />;
  if (/^\/review\/?$/.test(path)) return <AdminReview />;
  if (/^\/sign-in\/?$/.test(path)) return <SignInPage />;
  if (/^\/tv\/?$/.test(path)) return <ApproveCodePage key="tv" device="tv" linkCode={url.searchParams.get('code') ?? ''} />;
  if (/^\/app\/?$/.test(path)) return <ApproveCodePage key="app" device="app" linkCode={url.searchParams.get('code') ?? ''} />;
  // the TV cast page runs on its own, without the site around it (see the end of this file)
  if (TV_CAST_PATH.test(path)) return <FullPageLoad />;

  // The create pages start from their query, so they're keyed on it: any change to it starts them over.
  if (/^\/create\/?$/.test(path)) {
    return <CreateTabPage key={url.search} songQuery={url.searchParams.get('q') ?? ''} newSong={url.searchParams.get('new') === '1'} draftToOpen={url.searchParams.get('draft') ?? undefined} />;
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
  if (/^\/drafts\/?$/.test(path)) return <DraftsPage />;
  if (/^\/create\/tab\/?$/.test(path)) {
    const param = (name: string) => url.searchParams.get(name) ?? undefined;
    const song = param('song');
    if (song)
      return (
        <CreateTabPage
          key={url.search}
          songId={song}
          fromTabId={param('from')}
          fixTabId={param('fix')}
          editTabId={param('edit')}
          startInReview={param('review') === '1'}
          draftToOpen={param('draft')}
        />
      );
    const tabId = param('from') ?? param('fix') ?? param('edit');
    if (tabId) return <FindSong key={url.search} url={url} tabId={tabId} />;
  }

  const content = contentPageFor(path);
  if (content) return <ContentPage key={content} page={content} />;

  if (/^\/(index\.html)?$/.test(path)) return <HomePage />;
  return <UnknownPage />;
}

/** What an address the site has no page for shows */
function UnknownPage() {
  useTitle('Page not found');
  return <NotFound title="This page couldn't be found">Check the address, or start from the home page.</NotFound>;
}

/**
 * A playlist's page. Shared links use the same path as local playlists: one in this browser opens as its own, also once
 * sync has downloaded it, and stays that way when it's deleted.
 */
function PlaylistRoute({ id, invite }: { id: string; invite?: string }) {
  const library = useLibrary();
  const isOwn = useRef(false);
  isOwn.current ||= id === FAVORITES_ID || !!getPlaylist(library, id);
  return isOwn.current ? <PlaylistPage playlistId={id} /> : <SharedPlaylistPage shareId={id} invite={invite} />;
}

/**
 * Shows `children` with the URL replaced by `to`, the page's current address, for old links. The
 * URL changes without navigating, since `children` is already that page.
 */
function ReplaceUrl({ to, children }: { to: string; children: ComponentChildren }) {
  useEffect(() => replaceUrl(to), [to]);
  return <>{children}</>;
}

/** Adds the song of `tabId` to `url`, an editor's, for a draft from before its song was kept with it */
function FindSong({ url, tabId }: { url: URL; tabId: string }) {
  const [problem, setProblem] = useState<'notFound' | 'failed' | null>(null);
  const load = () => {
    setProblem(null);
    fetchTab(tabId).then(
      (tab) => {
        if (!tab) return setProblem('notFound');
        const params = new URLSearchParams(url.search);
        params.set('song', tab.songId);
        navigate(`${url.pathname}?${params}`, true);
      },
      (e: unknown) => {
        reportError(e, 'create_tab.find_song');
        setProblem('failed');
      },
    );
  };
  useEffect(load, []);
  if (problem === 'notFound') return <p class="status">That tab wasn’t found.</p>;
  if (problem === 'failed') return <LoadProblem onRetry={load}>Couldn’t load this tab.</LoadProblem>;
  return <p class="status">Loading…</p>;
}

/** Loads the current URL again from the server, for pages that aren't part of the site's app */
function FullPageLoad() {
  useEffect(() => location.reload(), []);
  return null;
}

/**
 * Search, browse, artist and song pages are only for signed-in Pro accounts: everyone else is told
 * so, and can sign in there and come back. `placeholder` stands for the page until it's known
 * whether the account has Pro.
 */
function ProOnly({ placeholder, children }: { placeholder: ComponentChildren; children: ComponentChildren }) {
  const { isPlus, plusKnown } = useAccount();
  const allowed = plusKnown && isPlus;
  useEffect(() => {
    if (allowed) void onProFeatureUsed();
  }, [allowed]);
  if (!plusKnown) return <>{placeholder}</>;
  return isPlus ? <>{children}</> : <ProNeededPage />;
}

/** The review page, in a chunk of its own as only admins open it. Anyone else gets the home page, or signs in first. */
function AdminReview() {
  const { ready, user, plusKnown, isAdmin } = useAccount();
  const [page, setPage] = useState<{ Page: ComponentType } | 'failed' | null>(null);
  const load = () => {
    setPage(null);
    import('./views/ReviewPage').then(
      ({ ReviewPage }) => setPage({ Page: ReviewPage }),
      (e: unknown) => {
        reportError(e, 'review.load');
        setPage('failed');
      },
    );
  };
  useEffect(() => {
    if (isAdmin) load();
  }, [isAdmin]);
  if (ready && !user)
    return (
      <p class="status">
        <SignInLink>Sign in</SignInLink> to review tabs and fixes.
      </p>
    );
  if (plusKnown && !isAdmin) return <HomePage />;
  if (page === 'failed') return <LoadProblem onRetry={load}>Couldn’t load this page.</LoadProblem>;
  return page ? <page.Page /> : <p class="status">Loading…</p>;
}

/** Pages that have a search box of their own, so the header doesn't add another */
function hasOwnSearch(path: string): boolean {
  return path === '/' || /^\/search\/?$/.test(path);
}

/** The site's name and links across the top, in tablets' and computers' browsers. */
function Header({ path }: { path: string }) {
  const { isPlus, isAdmin } = useAccount();
  return (
    <header class="site-header">
      <a href="/" class="site-name">
        <img src="/icon.png" alt="" width="28" height="28" />
        <span>Tabs Lite</span>
      </a>
      <nav aria-label="Main" data-move="fade">
        {headerLinks(isPlus, isAdmin).map(({ href, label, icon }) => (
          <a key={href} href={href} aria-current={isCurrentLink(href, path) ? 'page' : undefined}>
            <span class="nav-icon">
              <Icon name={icon} />
            </span>
            <span>{label}</span>
            {href === '/account' && <NewResponseDot />}
          </a>
        ))}
      </nav>
      {/* search (Pro only) from every page, except those with their own search box */}
      {isPlus && !hasOwnSearch(path) && (
        <div class="header-search">
          <SearchBox />
        </div>
      )}
    </header>
  );
}

/** The site's other pages. The stylesheet hides it on phones, where Settings links to them, as in the installed app on tablets. */
function Footer() {
  const { isPlus } = useAccount();
  const drafts = useDrafts().length;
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
        {drafts > 0 && <a href={DRAFTS_PATH}>Drafts ({drafts})</a>}
        <a href="/Privacy">Privacy policy</a>
        <a href="/terms">Terms of use</a>
        <a href="/dmca">Copyright</a>
        <a href={PLAY_STORE_URL}>Android app</a>
        <FeedbackButton class="link-button" />
      </nav>
    </footer>
  );
}

/**
 * Ctrl/⌘ F focuses the page's search field (the browser's find in page still works on pages without one), and
 * Ctrl/⌘ K or / does too, going to the home page's search field (Pro accounts' home page has one) from a page
 * without one. Never while typing or in a dialog, and not from the tab editor, which it would leave.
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
    } else if (shortcut === 'search' && getAccount().isPlus && !document.querySelector('main .create-editor')) {
      event.preventDefault();
      navigate('/'); // its search field takes focus as it opens
    }
  });
}

function Root() {
  const url = useShownLocation();
  const main = useRef<HTMLElement>(null);
  const announcement = usePageChange(url.pathname, main);
  const layout = useAppLayout();
  return (
    <>
      <AppBanner />
      <InstallOffer path={url.pathname} />
      <OfflineBanner />
      {!layout && <Header path={url.pathname} />}
      <CastBar />
      {layout && <PhoneHeader key={url.pathname} path={url.pathname} layout={layout} />}
      <main ref={main} tabIndex={-1}>
        <ErrorBoundary key={url.pathname}>
          <App url={url} />
        </ErrorBoundary>
      </main>
      {layout !== 'tablet' && <Footer />}
      {layout && <PhoneNav path={url.pathname} layout={layout} />}
      <Feedback />
      <Snackbar />
      <SponsorDialog />
      <ConfirmDialog />
      <ShortcutList />
      <p class="visually-hidden" aria-live="polite">
        {announcement}
      </p>
    </>
  );
}

initSentry();
// errors and logs name the account by its ID, and everything says whether someone is signed in and has Pro
subscribeAccount((account) => {
  setReportAccount(account.user?.uid ?? null);
  setReportTags({ signed_in: String(account.user != null), pro: String(account.isPlus) });
});
if (TV_CAST_PATH.test(location.pathname)) {
  // a TV's browser receiving a cast: none of the site's account, sync or Cast work, and the page in a chunk of its own
  initAccount();
  void import('./views/TvCastPage').then(({ renderTvCastPage }) => renderTvCastPage(document.getElementById('root')!));
} else {
  // casting is Pro, so only Pro accounts load Google's Cast SDK
  subscribeAccount((account) => account.isPlus && startCast());
  let casting = false;
  subscribeCast(({ status }) => {
    if (status.kind === 'connected' && !casting) void onProFeatureUsed();
    casting = status.kind === 'connected';
  });
  startSponsorships();
  applyTheme();
  initAccount();
  resumeAppSignIn();
  startSharing();
  startSync();
  startOfflineSync();
  startPrivateTabCleanup();
  startReviewResponses();
  registerServiceWorker();
  reloadWhenOutdated();
  startInstallPrompt();
  interceptLinks();
  // iOS only shows pressed styles (:active) on pages that listen for touches
  document.addEventListener('touchstart', () => {}, { passive: true });
  startSearchShortcut();
  startUsageMetrics();
  render(<Root />, document.getElementById('root')!);
}
