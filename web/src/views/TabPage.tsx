import type { ComponentChildren, RefObject } from 'preact';
import { typeOf } from '../model/versions';
import { useEffect, useMemo, useRef, useState } from 'preact/hooks';
import { countMetric, failureOutcome, recordMetric, reportError, type Outcome } from '../sentry';
import { fetchMyRating, rateTab } from '../data/ratings';
import { fetchMyNote, saveMyNote } from '../data/notes';
import { MAX_NOTE_LENGTH, normalizeNote, noteOffer, type NoteLoad } from '../model/note';
import { cacheTab, fetchTab, fetchTabs, knownTabNames, normalizeTabId, RESTRICTED_STATUSES, type Tab } from '../data/tabs';
import { InviteError, joinTab } from '../account/sharing';
import { setOwnTabStatus } from '../data/create';
import { OfflineError } from '../model/errors';
import { canEditDirectly, isAuthor, isPrivate, isSecret } from '../model/sharing';
import { PENDING, PRIVATE } from '../model/tab';
import { replacePage } from '../router';
import {
  createTabUrl,
  dropInvite,
  editTabUrl,
  playlistTabUrl,
  playlistUrl,
  songUrl,
  suggestFixUrl,
  tabUrl,
  type PlaylistContext,
} from './routes';
import { JoinInvite } from './components/JoinInvite';
import { LoadProblem } from './components/LoadProblem';
import { MoreMenu } from './components/MoreMenu';
import { NotFound } from './components/NotFound';
import { TabPagePlaceholder } from './components/Placeholders';
import { SignInLink } from './components/SignInLink';
import { MembersIcon, TabShareDialog } from './components/Sharing';
import { displayChord, normalizeTranspose, transposeChord, transposeContent, type ChordNotation } from '../model/chord';
import { customizes, effectiveProfile, simplifyContent } from '../model/chordSimplify';
import { SimplifyChordsDialog, simplifyLabel } from './components/SimplifyChordsDialog';
import { pageTurnerAction } from '../model/pageTurner';
import { isApplePlatform, tabShortcut, TYPING_SELECTOR } from '../model/shortcuts';
import { ratingSummary, shortRating } from '../model/rating';
import { ratingChange, votesBucket } from '../model/usage';
import { tabOpenContext } from '../usage';
import { displayOrder, FAVORITES_ID, getPlaylist, isFavorite, setEntryTranspose, toggleFavorite, updatePlaylist, type Playlist } from '../model/playlists';
import { useAccount, whenAccountReady } from '../account/account';
import { artistUrl } from '../data/songs';
import { recordSongView } from '../data/search';
import { updateLibrary, useLibrary } from '../store/library';
import { AddToPlaylistDialog } from './components/AddToPlaylistDialog';
import { useLocalOnlyGuard } from './components/LocalOnly';
import { parseTabContent } from '../model/tabContent';
import { DEFAULT_FONT_SIZE, loadTabSettings, saveTabSettings, usePreferences, type Preferences, type SortBy, type TabSettings } from '../store/settings';
import { autoscrollStep } from '../model/autoscroll';
import { chordChoice, FIRESTORE_IDS, isStringInstrument } from '../model/chordInstruments';
import { sendToTv } from '../data/cast';
import { tvAutoscrollSpeed } from '../model/cast';
import { canOfferCast, CastButton, CastProblemMessage } from './components/Cast';
import { useCastScrollSync, useTabCast } from './components/useTabCast';
import { ChordDialog } from './components/ChordDialog';
import { ChordStrip } from './components/ChordStrip';
import { TabContentBlocks } from './components/TabContentBlocks';
import { chordRailWidth, defaultFontSize, isLandscape, isPhoneWidth, isTablet, TAB_LINE_HEIGHT } from '../model/tabLayout';
import { TabDescription } from './components/TabDescription';
import { useTitle } from './components/useTitle';
import { useUidChange } from './components/useUidChange';
import { useWakeLock } from './components/useWakeLock';

type State =
  | { kind: 'loading' }
  | { kind: 'notFound' }
  | { kind: 'offline' }
  | { kind: 'error' }
  /** Opened with an invite to a private tab this account can't read yet */
  | { kind: 'invite'; secret: string }
  | { kind: 'loaded'; tab: Tab };


export function TabPage({
  tabId,
  context,
  linkTranspose,
  invite,
}: {
  tabId: string;
  context?: PlaylistContext;
  /** The half steps the link opens the tab in, from a playlist someone shared */
  linkTranspose?: number;
  invite?: string;
}) {
  const [state, setState] = useState<State>({ kind: 'loading' });
  const { user } = useAccount();
  const uid = user?.uid ?? null;
  const secret = invite && isSecret(invite) ? invite : null;
  // Signing in may make a missing tab readable, and signing out hides private ones: load it again then.
  const [reload, setReload] = useState(0);
  const retry = () => setReload((n) => n + 1);
  useUidChange(uid, () => {
    if (state.kind !== 'loaded' || RESTRICTED_STATUSES.includes(state.tab.status)) setReload((n) => n + 1);
  });

  // the first load is the tab being opened; later ones (signing in or out) aren't
  const opening = useMemo(() => tabOpenContext(tabId, context?.playlistId ?? null), [tabId]);
  const openReported = useRef(false);
  /** Whether this opening has counted toward its song's views, so loading again after signing in doesn't */
  const viewRecorded = useRef(false);

  useEffect(() => {
    let cancelled = false;
    setState({ kind: 'loading' });
    const started = performance.now();
    const loaded = (outcome: Outcome) => {
      const duration = performance.now() - started;
      void opening.then((opened) => {
        recordMetric('tab.load.duration_ms', duration, 'millisecond', { outcome, ...opened });
        if (openReported.current) return;
        openReported.current = true;
        countMetric('tab.opened', { outcome, ...opened });
      });
    };
    // an invite needs the account, so wait for it before deciding whether to ask to join
    (secret ? whenAccountReady().then(() => fetchTab(tabId)) : fetchTab(tabId))
      .then((tab) => {
        loaded(tab ? 'success' : 'unavailable');
        if (cancelled) return;
        if (secret && tab) dropInvite();
        // Popular counts public songs only: a private tab's song may itself be private
        if (tab?.songId && !viewRecorded.current && !RESTRICTED_STATUSES.includes(tab.status)) {
          viewRecorded.current = true;
          recordSongView(tab.songId);
        }
        setState(tab ? { kind: 'loaded', tab } : secret ? { kind: 'invite', secret } : { kind: 'notFound' });
      })
      .catch((e: unknown) => {
        loaded(e instanceof OfflineError ? 'offline' : failureOutcome(e));
        if (!(e instanceof OfflineError)) reportError(e, 'tab.load', { tab_id: tabId });
        if (!cancelled) setState(e instanceof OfflineError ? { kind: 'offline' } : { kind: 'error' });
      });
    return () => {
      cancelled = true;
    };
  }, [tabId, secret, reload]);

  const knownNames = useMemo(() => knownTabNames(tabId), [tabId]);
  const names = state.kind === 'loaded' ? state.tab : state.kind === 'loading' ? knownNames : null;
  useTitle(names && `${names.songName} by ${names.artistName}`);
  // from before it has loaded, while the tap that opened it still lets Safari allow it
  useWakeLock(state.kind === 'loading' || state.kind === 'loaded');

  switch (state.kind) {
    case 'loading':
      return <TabPagePlaceholder names={knownNames} />;
    case 'notFound':
      return (
        <NotFound title="This tab couldn't be found">
          {uid ? (
            'If it was a private tab someone shared with you, they may have removed your access.'
          ) : (
            <>
              If it's a private tab, <SignInLink>sign in</SignInLink> with the account that can open it.
            </>
          )}
        </NotFound>
      );
    case 'invite':
      return (
        <JoinInvite
          what="tab"
          onJoin={async (name) => {
            try {
              const tab = await joinTab(tabId, state.secret, name);
              if (!tab) throw new InviteError("You've joined, but the tab couldn't be loaded. Try again in a moment.");
              countMetric('tab.join', { outcome: 'success' });
              dropInvite();
              setState({ kind: 'loaded', tab });
            } catch (e) {
              countMetric('tab.join', { outcome: e instanceof InviteError ? 'unavailable' : failureOutcome(e) });
              if (!(e instanceof InviteError)) reportError(e, 'tab.join', { tab_id: normalizeTabId(tabId) });
              throw e;
            }
          }}
        />
      );
    case 'offline':
      return (
        <LoadProblem onRetry={retry}>
          This tab isn't saved on this device yet. Connect to the internet to open it. Tabs in your favorites and playlists are saved
          automatically.
        </LoadProblem>
      );
    case 'error':
      return <LoadProblem onRetry={retry}>Couldn't load this tab. Check your connection and try again.</LoadProblem>;
    case 'loaded':
      return (
        <TabView
          key={state.tab.id}
          tab={state.tab}
          context={context}
          linkTranspose={linkTranspose}
          onTabChange={(tab) => setState(tab ? { kind: 'loaded', tab } : { kind: 'notFound' })}
        />
      );
  }
}

const MIN_FONT = 10;
const MAX_FONT = 28;
const MIN_SPEED = 1;
const MAX_SPEED = 10;
/** How much bigger or smaller each A+ or A− makes the TV's text while casting, as the app's remote does */
const TV_ZOOM_STEP = 1.1;
/** The level the TV starts simplifying at when it's turned on there, as in the app */
const SIMPLIFY_START_LEVEL = 1;

/** Autoscroll speed slider value → pixels per second (gentle at the low end). */
const pixelsPerSecond = (speed: number) => 4 * 1.4 ** speed;

/** The link to the entry at `position` in the `order` a playlist is played in, or null past either of its ends. */
function playlistEntryUrl(playlist: Playlist, playlistId: string, order: number[], position: number): string | null {
  const index = order[position];
  const entry = playlist.entries[index];
  return entry ? playlistTabUrl(entry.tabId, { playlistId, index }) : null;
}

function TabView({
  tab,
  context,
  linkTranspose,
  onTabChange,
}: {
  tab: Tab;
  context?: PlaylistContext;
  linkTranspose?: number;
  onTabChange: (tab: Tab | null) => void;
}) {
  const { isPlus, user } = useAccount();
  const uid = user?.uid ?? null;
  const library = useLibrary();
  const [settings, setSettings] = useState<TabSettings>(() => loadTabSettings(tab.id));
  /** The transpose from the link, which isn't saved as the tab's own */
  const [sharedTranspose, setSharedTranspose] = useState(linkTranspose);
  const [prefs, updatePrefs] = usePreferences();
  const [openChord, setOpenChord] = useState<string | null>(null);
  const [scrolling, setScrolling] = useState(false);
  const [simplifying, setSimplifying] = useState(false);
  /** The tab's shared rating, which changes when the user rates it */
  const [rating, setRating] = useState<Rating>({ rating: tab.rating, votes: tab.votes });

  // Functional updates so quick repeated clicks build on each other instead of on a stale render.
  const updateSettings = (change: (current: TabSettings) => Partial<TabSettings>) =>
    setSettings((current) => {
      const next = { ...current, ...change(current) };
      saveTabSettings(tab.id, next);
      return next;
    });

  // Opened from a playlist: the entry's transpose applies, like the app's playlist entries.
  const playlist = context ? getPlaylist(library, context.playlistId) : undefined;
  const entry = context && playlist?.entries[context.index]?.tabId === tab.id ? playlist.entries[context.index] : undefined;
  const order = usePlaylistOrder(playlist, prefs.favoritesSort);
  const position = order && entry && context ? order.indexOf(context.index) : -1;
  const transpose = entry ? entry.transpose : (sharedTranspose ?? settings.transpose);
  const setTranspose = (change: (current: number) => number) => {
    if (entry && context) {
      updateLibrary((lib) =>
        updatePlaylist(lib, context.playlistId, (p) => setEntryTranspose(p, context.index, normalizeTranspose(change(p.entries[context.index]?.transpose ?? 0)))),
      );
    } else if (sharedTranspose !== undefined) {
      setSharedTranspose((t) => normalizeTranspose(change(t ?? 0)));
    } else {
      updateSettings((s) => ({ transpose: normalizeTranspose(change(s.transpose)) }));
    }
  };

  // Customizing which chords simplifying keeps is a Pro feature, like page turner support.
  const simplify = effectiveProfile(prefs.simplifyLevel, prefs.simplifyCustom && isPlus ? prefs.chordCustomization : null);
  const parsed = useMemo(() => {
    // transposing first, so a simplified chord is spelled like the transposed one
    const transposed = transposeContent(tab.content, transpose, prefs.useFlats);
    return parseTabContent(simplify ? simplifyContent(transposed, simplify) : transposed);
  }, [tab.content, transpose, prefs.useFlats, prefs.simplifyLevel, prefs.simplifyCustom, prefs.chordCustomization, isPlus]);
  const hasChords = parsed.chords.length > 0;

  // Tablets get bigger text by default; in landscape, pinned chords go in a rail at the right of the tab.
  const viewport = useViewport();
  const fontSize = settings.fontSize ?? defaultFontSize(DEFAULT_FONT_SIZE, viewport.width, viewport.height);
  const changeFontSize = (delta: number) =>
    updateSettings((s) => ({ fontSize: Math.min(MAX_FONT, Math.max(MIN_FONT, (s.fontSize ?? fontSize) + delta)) }));
  const phone = isPhoneWidth(viewport.width);
  // portrait and landscape each remember whether the chords are pinned
  const landscape = isLandscape(viewport.width, viewport.height);
  const pinned = landscape ? prefs.pinChordsLandscape : prefs.pinChords;
  const railWidth = pinned && hasChords ? chordRailWidth(viewport.width, viewport.height) : 0;
  const toolbar = useRef<HTMLDivElement>(null);
  const article = useRef<HTMLElement>(null);
  const stickyHeight = useHeight(toolbar);

  // Casting is a Pro feature, like in the app. While the TV shows the tab, the toolbar drives the TV and the page follows it.
  const choice = chordChoice(prefs, isPlus);
  const { cast, together, problem: castProblem, retry: retryCast } = useTabCast(tab, {
    transpose,
    useFlats: prefs.useFlats,
    simplifyLevel: simplify ? prefs.simplifyLevel : null,
    startLevel: SIMPLIFY_START_LEVEL,
    customization: prefs.simplifyCustom && isPlus ? JSON.stringify(prefs.chordCustomization) : undefined,
    instrument: isStringInstrument(choice.instrument) ? FIRESTORE_IDS[choice.instrument] : undefined,
    tuning: choice.tuning?.notes,
  });
  const casting = cast.status.kind === 'connecting' || cast.status.kind === 'connected';
  useCastScrollSync(together, article, toolbar);
  // the TV autoscrolls, and the page follows it
  useEffect(() => {
    if (casting) setScrolling(false);
  }, [casting]);
  const tvAutoscroll = together && cast.tv?.autoscroll === true;
  const setAutoscroll = (on: boolean) => (together ? sendToTv({ type: 'Autoscroll', running: on }) : setScrolling(on));
  const toggleScrolling = () => (together ? sendToTv({ type: 'Autoscroll', running: !tvAutoscroll }) : setScrolling((s) => !s));
  const onFontSizeChange = (delta: number) => {
    const tvSize = cast.tv?.fontSizeSp ?? 0;
    if (together && tvSize > 0) sendToTv({ type: 'Zoom', fontSizeSp: tvSize * TV_ZOOM_STEP ** delta });
    else changeFontSize(delta);
  };

  useAutoscroll(scrolling, pixelsPerSecond(settings.scrollSpeed), article, () => setScrolling(false));
  // Page turner and foot pedal support is a Pro feature, like in the app.
  usePageTurner(isPlus ? prefs.pageTurnerMode : 'off', fontSize, toggleScrolling);
  // Moving through the playlist from the keyboard goes with the page turner as a Pro feature; the links are for everyone.
  const playlistShortcut = (step: number) => (isPlus && playlist && order && context && position >= 0 ? playlistEntryUrl(playlist, context.playlistId, order, position + step) : null);
  useTabShortcuts({
    textBigger: () => onFontSizeChange(1),
    textSmaller: () => onFontSizeChange(-1),
    transposeUp: () => setTranspose((t) => t + 1),
    transposeDown: () => setTranspose((t) => t - 1),
    toggleAutoscroll: toggleScrolling,
    nextSong: playlistShortcut(1),
    previousSong: playlistShortcut(-1),
  });

  const chordStrip = {
    chords: parsed.chords,
    choice,
    useFlats: prefs.useFlats,
    notation: prefs.chordNotation,
    pinned,
    onPinnedChange: (pin: boolean) => updatePrefs(landscape ? { pinChordsLandscape: pin } : { pinChords: pin }),
    onChord: setOpenChord,
  };
  // in the side rail, pinned chords stick on their own, beside the tab
  const pinnedAbove = pinned && hasChords && railWidth === 0;

  const content = (
    <>
      <TabNote tabId={tab.id} />
      <TabContentBlocks blocks={parsed.blocks} onChord={setOpenChord} notation={prefs.chordNotation} fontSize={fontSize} class="cast-content" />
    </>
  );

  return (
    // `data-tablet` is for the stylesheet, so it follows the same rule as the text size and the rail's width
    <article ref={article} data-tablet={isTablet(viewport.width, viewport.height) ? '' : undefined}>
      <TabHeader tab={tab} rating={rating} uid={uid} isPlus={isPlus} transpose={transpose} useFlats={prefs.useFlats} notation={prefs.chordNotation} />
      <TabActions tab={tab} uid={uid} phone={phone} transpose={transpose} onTabChange={onTabChange} />

      {/* Pinned chords stick together with the toolbar; otherwise only the toolbar sticks. */}
      <div class={pinnedAbove ? 'tab-controls pinned' : 'tab-controls'}>
        {hasChords && railWidth === 0 && <ChordStrip {...chordStrip} />}
        <TabToolbar
          toolbarRef={toolbar}
          phone={phone}
          transpose={transpose}
          onTranspose={setTranspose}
          simplifyLabel={hasChords || simplify ? simplifyLabel(prefs, isPlus, simplify !== null) : null}
          simplified={simplify !== null}
          onSimplify={() => {
            // Customize starts off when the choice is exactly one of the slider's levels
            if (prefs.simplifyCustom && !customizes(prefs.chordCustomization, prefs.simplifyLevel)) updatePrefs({ simplifyCustom: false });
            setSimplifying(true);
          }}
          useFlats={prefs.useFlats}
          onUseFlatsChange={(useFlats) => updatePrefs({ useFlats })}
          fontSize={fontSize}
          fontSizeFree={together}
          onFontSizeChange={onFontSizeChange}
          scrolling={together ? tvAutoscroll : scrolling}
          onScrollingChange={setAutoscroll}
          scrollSpeed={settings.scrollSpeed}
          onScrollSpeedChange={(scrollSpeed) => {
            updateSettings(() => ({ scrollSpeed }));
            if (together) sendToTv({ type: 'Autoscroll', speed: tvAutoscrollSpeed(scrollSpeed, MIN_SPEED, MAX_SPEED) });
          }}
          castButton={isPlus && canOfferCast(cast) ? <CastButton cast={cast} /> : null}
        />
      </div>
      {isPlus && <CastProblemMessage cast={cast} problem={castProblem} onRetry={retryCast} />}

      {railWidth > 0 ? (
        <div class="tab-body">
          <div class="tab-main">{content}</div>
          <aside class="chord-rail-wrapper" style={{ '--tab-sticky-top': `${stickyHeight}px` }}>
            <ChordStrip
              {...chordStrip}
              rail
              railMaxColumns={railWidth}
              railColumns={prefs.pinnedChordColumns}
              onRailColumnsChange={(pinnedChordColumns) => updatePrefs({ pinnedChordColumns })}
            />
          </aside>
        </div>
      ) : (
        content
      )}

      {/* after the content, so a tab is rated once it's been seen; private tabs can't be rated */}
      {!isPrivate(tab) && <TabRating tab={tab} summary={rating} onSummaryChange={setRating} />}

      {playlist && order && context && position >= 0 && <PlaylistNavigation playlist={playlist} playlistId={context.playlistId} order={order} position={position} />}

      {simplifying && <SimplifyChordsDialog prefs={prefs} isPlus={isPlus} onChange={updatePrefs} onClose={() => setSimplifying(false)} />}

      {openChord && (
        <ChordDialog
          chord={openChord}
          choice={chordStrip.choice}
          chordTunings={prefs.chordTunings}
          isPlus={isPlus}
          useFlats={prefs.useFlats}
          notation={prefs.chordNotation}
          onChoiceChange={updatePrefs}
          onClose={() => setOpenChord(null)}
        />
      )}
    </article>
  );
}

/** The song, its artist and rating, whether the tab is private or waiting for review, and its details. */
function TabHeader({
  tab,
  rating,
  uid,
  isPlus,
  transpose,
  useFlats,
  notation,
}: {
  tab: Tab;
  rating: Rating;
  uid: string | null;
  isPlus: boolean;
  /** The half steps the tab is shown in, which move its key too */
  transpose: number;
  useFlats: boolean;
  /** How the key is written, like the tab's chords */
  notation: ChordNotation;
}) {
  const privateTab = isPrivate(tab);
  const ratingText = privateTab ? null : shortRating(rating.rating, rating.votes);
  // untransposed, the key keeps its author's spelling (Db) whatever the sharps or flats setting
  const key = transpose === 0 ? tab.tonality : transposeChord(tab.tonality, transpose, useFlats);
  const details = [
    typeOf(tab),
    tab.capo > 0 ? `Capo ${tab.capo}` : 'No capo',
    tab.tuning && `Tuning: ${tab.tuning}`,
    key && `Key: ${displayChord(key, notation)}`,
  ].filter(Boolean);

  return (
    <header class="tab-header">
      <h1>
        {tab.songName}
        {tab.version > 1 && <span class="version"> (ver {tab.version})</span>}
      </h1>
      <p class="artist">
        {isPlus ? <a href={artistUrl(tab.artistId, tab.artistName)}>{tab.artistName}</a> : tab.artistName}
        {isPlus && tab.songId && (
          <>
            {' · '}
            <a href={songUrl(tab.songId)}>Other versions</a>
          </>
        )}
        {ratingText && (
          <>
            {' · '}
            <span class="header-rating">{ratingText}</span>
          </>
        )}
      </p>
      {(privateTab || (isAuthor(tab, uid) && tab.status === PENDING)) && (
        <p class="tab-status">
          {privateTab ? <span class="private-badge">🔒 Private</span> : <span class="pending-badge">Waiting for review</span>}
          {privateTab && tab.readers.length > 1 && (
            <>
              {' '}
              <MembersIcon count={tab.readers.length - 1} />
            </>
          )}
        </p>
      )}
      <p class="details">{details.join(' · ')}</p>
      <TabDescription key={tab.id} text={tab.versionDescription} />
    </header>
  );
}

/**
 * The buttons under the header: favorite, add to a playlist, share, and what the tab's author (edit,
 * submit for review) or its other readers (suggest a fix, write a new version) can do with it.
 */
function TabActions({
  tab,
  uid,
  phone,
  transpose,
  onTabChange,
}: {
  tab: Tab;
  uid: string | null;
  /** Whether to keep suggesting a fix and writing a new version in a menu, so the buttons fit one row */
  phone: boolean;
  /** The transpose the tab is shown in, which a favorite or playlist entry made here keeps */
  transpose: number;
  onTabChange: (tab: Tab | null) => void;
}) {
  const library = useLibrary();
  const localOnly = useLocalOnlyGuard();
  const [addingToPlaylist, setAddingToPlaylist] = useState(false);
  const [sharingPrivately, setSharingPrivately] = useState(false);
  const [shareMessage, setShareMessage] = useState('');
  const [statusBusy, setStatusBusy] = useState(false);
  const [statusError, setStatusError] = useState('');
  const favorite = isFavorite(library, tab.id);
  const toggleFavoriteTab = () => updateLibrary((lib) => toggleFavorite(lib, tab.id, transpose));
  const privateTab = isPrivate(tab);
  const editable = canEditDirectly(tab, uid);

  /** Submit the author's private tab for review, or take a pending one back. */
  const changeStatus = async (status: typeof PRIVATE | typeof PENDING) => {
    const question =
      status === PENDING
        ? 'Submit this tab for review? Once moderators approve it, anyone can find it in search, and it stops being private.'
        : 'Take this tab back from review? It becomes private again, so only you and the people you share it with can see it.';
    if (!confirm(question)) return;
    setStatusBusy(true);
    setStatusError('');
    try {
      onTabChange(await setOwnTabStatus(tab, status));
    } catch (e) {
      reportError(e, 'tab.set_status', { tab_id: tab.id });
      setStatusError("Couldn't change the tab. Check your connection and try again.");
    } finally {
      setStatusBusy(false);
    }
  };

  const share = async () => {
    if (privateTab) {
      setSharingPrivately(true);
      return;
    }
    const url = location.origin + tabUrl(tab.id);
    const title = `${tab.songName} by ${tab.artistName}`;
    try {
      if (navigator.share) {
        await navigator.share({ title, url });
        return;
      }
      await navigator.clipboard.writeText(url);
      setShareMessage('Link copied');
    } catch (e) {
      if ((e as DOMException)?.name !== 'AbortError') setShareMessage(url);
    }
    setTimeout(() => setShareMessage(''), 4000);
  };

  const fixAndVersion = tab.songId && !editable && !privateTab && (
    <>
      <a
        class="button"
        href={suggestFixUrl(tab.songId, tab.id)}
        title="Typos, chord placement, or moving notes into the description. Replaces this tab once moderators approve it."
      >
        Suggest a fix
      </a>
      <a
        class="button"
        href={createTabUrl(tab.songId, tab.id)}
        title="Different wording, chords or verse arrangement. Appears next to this one as its own version."
      >
        New version
      </a>
    </>
  );

  return (
    <>
      <div class="tab-actions">
        <button type="button" aria-pressed={favorite} onClick={() => (favorite ? toggleFavoriteTab() : localOnly.guard(toggleFavoriteTab))}>
          {favorite ? '★ Favorite' : '☆ Favorite'}
        </button>
        <button type="button" onClick={() => localOnly.guard(() => setAddingToPlaylist(true))}>
          + Playlist
        </button>
        <button type="button" onClick={share}>
          Share
        </button>
        {tab.songId && editable && (
          <>
            <a class="button" href={editTabUrl(tab.songId, tab.id)}>
              Edit
            </a>
            {tab.status === PRIVATE ? (
              <button type="button" disabled={statusBusy} onClick={() => void changeStatus(PENDING)}>
                Submit for review
              </button>
            ) : (
              <button type="button" disabled={statusBusy} onClick={() => void changeStatus(PRIVATE)} title="Make it private again">
                Under review (cancel)
              </button>
            )}
          </>
        )}
        {fixAndVersion && (phone ? <MoreMenu label="More actions">{fixAndVersion}</MoreMenu> : fixAndVersion)}
        {shareMessage && <span class="status">{shareMessage}</span>}
        {statusError && <span class="status error">{statusError}</span>}
      </div>

      {addingToPlaylist && (
        <AddToPlaylistDialog tabId={tab.id} transpose={transpose} isPrivate={privateTab} onClose={() => setAddingToPlaylist(false)} />
      )}
      {sharingPrivately && <TabShareDialog tab={tab} onClose={() => setSharingPrivately(false)} onChange={onTabChange} />}
      {localOnly.dialog}
    </>
  );
}

/** The sticky row of controls over the tab: transpose, simplify, flats, text size, autoscroll, Cast and print. */
function TabToolbar({
  toolbarRef,
  phone,
  transpose,
  onTranspose,
  simplifyLabel,
  simplified,
  onSimplify,
  useFlats,
  onUseFlatsChange,
  fontSize,
  fontSizeFree,
  onFontSizeChange,
  scrolling,
  onScrollingChange,
  scrollSpeed,
  onScrollSpeedChange,
  castButton,
}: {
  toolbarRef: RefObject<HTMLDivElement | null>;
  /** Whether to keep only transpose, autoscroll and Cast in the row, and the other controls in a menu */
  phone: boolean;
  transpose: number;
  onTranspose: (change: (current: number) => number) => void;
  /** What the simplify button says, or null to leave it out (a tab without chords) */
  simplifyLabel: string | null;
  simplified: boolean;
  onSimplify: () => void;
  useFlats: boolean;
  onUseFlatsChange: (useFlats: boolean) => void;
  fontSize: number;
  /** Whether A− and A+ stay enabled whatever `fontSize` is: they size the TV's text while casting */
  fontSizeFree: boolean;
  /** Called with +1 or -1 */
  onFontSizeChange: (delta: number) => void;
  scrolling: boolean;
  onScrollingChange: (scrolling: boolean) => void;
  scrollSpeed: number;
  onScrollSpeedChange: (speed: number) => void;
  /** The Cast button, or null where casting isn't offered */
  castButton: ComponentChildren;
}) {
  const transposeButtons = (
    <div class="group" role="group" aria-label="Transpose">
      <button type="button" aria-label="Transpose down" onClick={() => onTranspose((t) => t - 1)}>
        −
      </button>
      <button type="button" class="value" title="Reset transpose" disabled={transpose === 0} onClick={() => onTranspose(() => 0)}>
        <span class="wide-only">Transpose </span>
        {transpose > 0 ? `+${transpose}` : transpose}
      </button>
      <button type="button" aria-label="Transpose up" onClick={() => onTranspose((t) => t + 1)}>
        +
      </button>
    </div>
  );
  const simplifyButton = simplifyLabel !== null && (
    <button type="button" title="Simplify chords" aria-pressed={simplified} onClick={onSimplify}>
      {simplifyLabel}
    </button>
  );
  const flatsButton = (
    <button type="button" aria-pressed={useFlats} title="Use flats instead of sharps" onClick={() => onUseFlatsChange(!useFlats)}>
      {useFlats ? '♭' : '♯'}
    </button>
  );
  const textSizeButtons = (
    <div class="group" role="group" aria-label="Text size">
      <button type="button" aria-label="Smaller text" disabled={!fontSizeFree && fontSize <= MIN_FONT} onClick={() => onFontSizeChange(-1)}>
        A−
      </button>
      <button type="button" aria-label="Larger text" disabled={!fontSizeFree && fontSize >= MAX_FONT} onClick={() => onFontSizeChange(1)}>
        A+
      </button>
    </div>
  );
  const scrollButton = (
    <button type="button" class="scroll-button" aria-pressed={scrolling} onClick={() => onScrollingChange(!scrolling)}>
      {scrolling ? '❚❚ Pause' : '▶ Scroll'}
    </button>
  );
  const speedSlider = (
    <input
      type="range"
      min={MIN_SPEED}
      max={MAX_SPEED}
      value={scrollSpeed}
      aria-label="Autoscroll speed"
      onInput={(e) => onScrollSpeedChange(Number(e.currentTarget.value))}
    />
  );

  if (phone) {
    return (
      <div ref={toolbarRef} class="toolbar" role="toolbar" aria-label="Tab controls">
        {transposeButtons}
        {scrollButton}
        {castButton}
        <MoreMenu label="More controls">
          <div class="row">
            <span>Scroll speed</span>
            {speedSlider}
          </div>
          <div class="row">
            <span>Text size</span>
            {textSizeButtons}
          </div>
          {simplifyButton && (
            <div class="row">
              <span>Chords</span>
              {simplifyButton}
            </div>
          )}
          <div class="row">
            <span>Sharps or flats</span>
            {flatsButton}
          </div>
        </MoreMenu>
      </div>
    );
  }

  return (
    <div ref={toolbarRef} class="toolbar" role="toolbar" aria-label="Tab controls">
      {transposeButtons}
      {simplifyButton}
      {flatsButton}
      {textSizeButtons}
      <div class="group" role="group" aria-label="Autoscroll">
        {scrollButton}
        {speedSlider}
      </div>
      {castButton}
      <button type="button" class="print" onClick={() => window.print()}>
        Print
      </button>
    </div>
  );
}

/** A tab's average rating and how many people rated it */
type Rating = Pick<Tab, 'rating' | 'votes'>;

/**
 * The tab's shared rating, and stars to give it your own. Anyone signed in can rate (not just Pro),
 * like in the app; the backend's `rateTab` does the math and returns the new rating.
 */
function TabRating({ tab, summary, onSummaryChange }: { tab: Tab; summary: Rating; onSummaryChange: (summary: Rating) => void }) {
  const { ready, user } = useAccount();
  const uid = user?.uid ?? null;
  const [mine, setMine] = useState<number | null>(null);
  const [error, setError] = useState('');
  // Set once the user rates, so a slower load of their earlier rating doesn't overwrite it.
  const ratedRef = useRef(false);

  useEffect(() => {
    setMine(null);
    setError('');
    ratedRef.current = false;
    if (!uid) return;
    let cancelled = false;
    fetchMyRating(uid, tab.id)
      .then((stars) => {
        if (!cancelled && !ratedRef.current) setMine(stars);
      })
      .catch((e: unknown) => console.warn("Couldn't load your rating", e));
    return () => {
      cancelled = true;
    };
  }, [uid, tab.id]);

  const rate = async (stars: number) => {
    const previous = mine;
    ratedRef.current = true;
    setMine(stars);
    setError('');
    const rated = (outcome: Outcome) =>
      recordMetric('tab.rating.stars', stars, undefined, {
        outcome,
        change: ratingChange(stars, previous),
        previous_stars: previous ?? 0,
        tab_votes: votesBucket(summary.votes),
      });
    try {
      const result = await rateTab(tab.id, stars);
      onSummaryChange({ rating: result.rating, votes: result.votes });
      setMine(result.stars);
      // so reopening the tab shows the new rating rather than the cached one
      cacheTab({ ...tab, rating: result.rating, votes: result.votes });
      rated('success');
    } catch (e) {
      console.warn("Couldn't save the rating", e);
      rated(failureOutcome(e));
      setMine(previous);
      setError("Couldn't save your rating. Please try again.");
    }
  };

  return (
    <div class="tab-rating">
      {uid ? (
        <span class="rating-picker" role="group" aria-label="Your rating">
          <span class="label">Your rating:</span>
          {[1, 2, 3, 4, 5].map((n) => (
            <button
              key={n}
              type="button"
              class={mine !== null && n <= mine ? 'star filled' : 'star'}
              aria-label={`Rate ${n} ${n === 1 ? 'star' : 'stars'}`}
              aria-pressed={mine === n}
              onClick={() => rate(n)}
            >
              {mine !== null && n <= mine ? '★' : '☆'}
            </button>
          ))}
        </span>
      ) : (
        ready && <SignInLink>Sign in to rate</SignInLink>
      )}
      <span class="summary">{ratingSummary(summary.rating, summary.votes)}</span>
      {error &&<span class="status error">{error}</span>}
    </div>
  );
}

/**
 * The signed in user's private note on the tab, shown before the tab's content, with an editor. Like
 * ratings, any signed in user can write one (not just Pro); the app shows the same note.
 */
function TabNote({ tabId }: { tabId: string }) {
  const { ready, user } = useAccount();
  const uid = user?.uid ?? null;
  const [load, setLoad] = useState<NoteLoad>({ state: 'loading' });
  const [draft, setDraft] = useState<string | null>(null); // the editor's text while it's open
  const [error, setError] = useState('');
  // Loading again after it failed
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    setLoad({ state: 'loading' });
    setDraft(null);
    setError('');
    if (!uid) return;
    let cancelled = false;
    fetchMyNote(uid, tabId).then(
      (note) => !cancelled && setLoad({ state: 'loaded', note }),
      (e: unknown) => {
        console.warn("Couldn't load your note", e);
        // not "no note": one may be there, which a new note would replace
        if (!cancelled) setLoad({ state: 'failed' });
      },
    );
    return () => {
      cancelled = true;
    };
  }, [uid, tabId, attempt]);

  const note = load.state === 'loaded' ? load.note : null;

  const save = async (text: string) => {
    // only once the note has loaded, so it isn't replaced unseen
    if (!uid || load.state !== 'loaded') return;
    const previous = load.note;
    setLoad({ state: 'loaded', note: normalizeNote(text) });
    setDraft(null);
    setError('');
    try {
      const saved = await saveMyNote(uid, tabId, text);
      setLoad({ state: 'loaded', note: saved });
    } catch (e) {
      console.warn("Couldn't save the note", e);
      setLoad({ state: 'loaded', note: previous });
      // back to the editor with what was written, unless it was being deleted or they're already writing again
      if (normalizeNote(text) !== null) setDraft((current) => current ?? text);
      setError("Couldn't save your note. Please try again.");
    }
  };

  // keeps the note's place, so the tab doesn't move down once the account is known
  if (!ready) return <div class="tab-note" />;
  if (!uid) {
    return (
      <div class="tab-note">
        <SignInLink>Sign in to add a note</SignInLink>
      </div>
    );
  }
  if (draft !== null && load.state === 'loaded') {
    return (
      <form
        class="tab-note editing"
        onSubmit={(e) => {
          e.preventDefault();
          void save(draft);
        }}
      >
        <label for="tab-note-text">Your note</label>
        <textarea
          id="tab-note-text"
          rows={4}
          maxLength={MAX_NOTE_LENGTH}
          placeholder="Only you can see this note"
          value={draft}
          onInput={(e) => setDraft(e.currentTarget.value)}
          autoFocus
        />
        {error && <p class="status error">{error}</p>}
        <div class="actions">
          {note !== null && (
            <button type="button" onClick={() => void save('')}>
              Delete
            </button>
          )}
          <button
            type="button"
            onClick={() => {
              setDraft(null);
              setError('');
            }}
          >
            Cancel
          </button>
          <button type="submit" class="primary">
            Save
          </button>
        </div>
      </form>
    );
  }
  const offer = noteOffer(load);
  return (
    <div class="tab-note">
      {offer === 'wait' && <span class="status">Loading your note…</span>}
      {offer === 'retry' && (
        <>
          <span class="status error">Couldn't load your note.</span>
          <button type="button" onClick={() => setAttempt((n) => n + 1)}>
            Try again
          </button>
        </>
      )}
      {offer === 'edit' && (
        <>
          <span class="label">Your note</span>
          <p class="text">{note}</p>
          <button type="button" onClick={() => setDraft(note)}>
            Edit note
          </button>
        </>
      )}
      {offer === 'add' && (
        <button type="button" onClick={() => setDraft('')}>
          Add note
        </button>
      )}
      {error && <span class="status error">{error}</span>}
    </div>
  );
}

/** The order `playlist` is played in (`displayOrder`), or null until the names Favorites are sorted by are loaded. */
function usePlaylistOrder(playlist: Playlist | undefined, sortBy: SortBy): number[] | null {
  const byName = playlist?.id === FAVORITES_ID && sortBy !== 'dateAdded';
  const ids = byName ? playlist.entries.map((e) => e.tabId).join(',') : '';
  const [tabs, setTabs] = useState<Map<string, Tab> | null>(null);
  useEffect(() => {
    if (!ids) return;
    let cancelled = false;
    fetchTabs(ids.split(',')).then(
      (result) => !cancelled && setTabs(result),
      (e: unknown) => {
        console.warn("Couldn't load the names of your favorites", e);
        if (!cancelled) setTabs(new Map());
      },
    );
    return () => {
      cancelled = true;
    };
  }, [ids]);
  return useMemo(() => (playlist && (!byName || tabs) ? displayOrder(playlist, sortBy, tabs) : null), [playlist, sortBy, byName, tabs]);
}

/** Previous/next links through the playlist the tab was opened from. They replace the page, so Back returns to the playlist. */
function PlaylistNavigation({ playlist, playlistId, order, position }: { playlist: Playlist; playlistId: string; order: number[]; position: number }) {
  const previous = playlistEntryUrl(playlist, playlistId, order, position - 1);
  const next = playlistEntryUrl(playlist, playlistId, order, position + 1);
  const name = playlistId === FAVORITES_ID ? 'Favorites' : playlist.title || 'Playlist';
  return (
    <nav class="playlist-nav" aria-label="Playlist">
      {previous ? (
        <a class="button" href={previous} rel="prev" data-replace>
          ‹ Previous
        </a>
      ) : (
        <span />
      )}
      <a href={playlistUrl(playlistId)}>
        {name} · {position + 1} of {playlist.entries.length}
      </a>
      {next ? (
        <a class="button" href={next} rel="next" data-replace>
          Next ›
        </a>
      ) : (
        <span />
      )}
    </nav>
  );
}

/** Keyboard and Bluetooth page-turner control, following the page turner setting. */
function usePageTurner(mode: Preferences['pageTurnerMode'], fontSize: number, toggleAutoscroll: () => void) {
  const toggleRef = useRef(toggleAutoscroll);
  toggleRef.current = toggleAutoscroll;
  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.defaultPrevented || event.ctrlKey || event.metaKey || event.altKey) return;
      const target = event.target as HTMLElement | null;
      if (target?.closest(`${TYPING_SELECTOR}, button, a, dialog`)) return;
      // a line of lyrics with its chords above it
      const lineHeight = fontSize * TAB_LINE_HEIGHT * 2;
      const action = pageTurnerAction(event.key, event.repeat, mode, window.innerHeight, lineHeight);
      if (!action) return;
      event.preventDefault();
      if (action.kind === 'toggleAutoscroll') toggleRef.current();
      else if (action.by) window.scrollBy({ top: action.by, behavior: 'smooth' });
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [mode, fontSize]);
}

/** The viewport's size in CSS px, updated when it changes (resizing, rotating). */
function useViewport(): { width: number; height: number } {
  const read = () => ({ width: window.innerWidth, height: window.innerHeight });
  const [size, setSize] = useState(read);
  useEffect(() => {
    const onResize = () => setSize((current) => {
      const next = read();
      return next.width === current.width && next.height === current.height ? current : next;
    });
    window.addEventListener('resize', onResize);
    return () => window.removeEventListener('resize', onResize);
  }, []);
  return size;
}

/** An element's height in px (including its border), kept up to date. */
function useHeight(element: { current: HTMLElement | null }): number {
  const [height, setHeight] = useState(0);
  useEffect(() => {
    const el = element.current;
    if (!el) return;
    const observer = new ResizeObserver(() => setHeight(el.offsetHeight));
    observer.observe(el);
    return () => observer.disconnect();
  }, []);
  return height;
}

interface TabShortcutActions {
  textBigger: () => void;
  textSmaller: () => void;
  transposeUp: () => void;
  transposeDown: () => void;
  toggleAutoscroll: () => void;
  /** Where the next and previous songs of the playlist are, or null where the shortcut does nothing */
  nextSong: string | null;
  previousSong: string | null;
}

/** The tab page's keyboard shortcuts (see `tabShortcut`), except while typing or in a dialog. */
function useTabShortcuts(actions: TabShortcutActions) {
  const actionsRef = useRef(actions);
  actionsRef.current = actions;
  useEffect(() => {
    const apple = isApplePlatform(navigator.platform);
    const onKey = (event: KeyboardEvent) => {
      if (event.defaultPrevented) return;
      const target = event.target as HTMLElement | null;
      if (target?.closest(`${TYPING_SELECTOR}, dialog`)) return;
      const shortcut = tabShortcut(event, apple);
      if (!shortcut) return;
      const a = actionsRef.current;
      if (shortcut === 'nextSong' || shortcut === 'previousSong') {
        const url = shortcut === 'nextSong' ? a.nextSong : a.previousSong;
        if (!url) return; // left to the browser (⌘← is Back in some)
        event.preventDefault();
        replacePage(url);
        return;
      }
      event.preventDefault();
      // a held Ctrl+Enter repeats; toggling on every repeat would flicker autoscroll on and off
      if (shortcut === 'toggleAutoscroll' && event.repeat) return;
      a[shortcut]();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, []);
}

/** The longest pause between frames autoscroll makes up for, in ms: after a longer one (another browser tab) it carries on from where it was */
const MAX_FRAME_MS = 100;

/** Scrolls the window at `speed` (CSS px per second) while `active`; the tab in `article` is drawn up to a pixel further along, to move smoothly. */
function useAutoscroll(active: boolean, speed: number, article: RefObject<HTMLElement | null>, onEnd: () => void) {
  const speedRef = useRef(speed);
  speedRef.current = speed;
  const onEndRef = useRef(onEnd);
  onEndRef.current = onEnd;
  useEffect(() => {
    const content = article.current?.querySelector<HTMLElement>('.tab-content');
    if (!active || !content) return;
    let frame = 0;
    let last = performance.now();
    let carry = 0;
    // a layer of its own, so moving it doesn't redraw the text every frame
    content.style.willChange = 'transform';

    const step = (now: number) => {
      const move = autoscrollStep(carry, Math.min(MAX_FRAME_MS, now - last), speedRef.current, window.devicePixelRatio);
      last = now;
      carry = move.carry;
      if (move.scroll > 0) window.scrollBy(0, move.scroll);
      content.style.transform = `translateY(${-move.offset}px)`;
      const atBottom = window.innerHeight + window.scrollY >= document.documentElement.scrollHeight - 1;
      if (atBottom) onEndRef.current();
      else frame = requestAnimationFrame(step);
    };
    frame = requestAnimationFrame(step);

    return () => {
      cancelAnimationFrame(frame);
      content.style.transform = '';
      content.style.willChange = '';
    };
  }, [active]);
}
