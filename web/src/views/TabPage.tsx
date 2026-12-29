import type { ComponentChildren, RefObject } from 'preact';
import { fullTypeOf } from '../model/versions';
import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from 'preact/hooks';
import { countMetric, failureOutcome, recordMetric, reportError, type Outcome } from '../sentry';
import { fetchMyRating, rateTab } from '../data/ratings';
import { fetchMyNote, saveMyNote } from '../data/notes';
import { MAX_NOTE_LENGTH, normalizeNote, noteOffer, type NoteLoad } from '../model/note';
import { cacheTab, fetchTab, fetchTabs, knownTabNames, normalizeTabId, RESTRICTED_STATUSES, type Tab } from '../data/tabs';
import { InviteError, joinTab } from '../account/sharing';
import { publishOwnTab, setOwnTabStatus } from '../data/create';
import { OfflineError } from '../model/errors';
import { canEditDirectly, isAuthor, isPrivate, isSecret } from '../model/sharing';
import { APPROVED, PENDING, PRIVATE, REJECTED } from '../model/tab';
import { fixLimitOf } from '../model/fixLimit';
import { applyFix } from '../model/ownFix';
import { useOwnFix } from '../data/ownFixes';
import { useIsEscalated } from '../data/reviewResponses';
import { ReviewResponseCard } from './components/ReviewResponses';
import { replacePage } from '../router';
import {
  createTabUrl,
  dropInvite,
  editTabUrl,
  playlistTabUrl,
  playlistUrl,
  suggestFixUrl,
  tabUrl,
  type PlaylistContext,
} from './routes';
import { EditTabDialog } from './components/EditTabDialog';
import { JoinInvite } from './components/JoinInvite';
import { LoadProblem } from './components/LoadProblem';
import { Modal } from './components/Modal';
import { NotFound } from './components/NotFound';
import { PhoneTab, PhoneTabFrame, type TabFacts } from './components/PhoneTab';
import { TabPagePlaceholder } from './components/Placeholders';
import { showSnackbar } from './components/Snackbar';
import { useFadingBars } from './components/useFadingBars';
import { usePlayRecorder } from './components/usePlayRecorder';
import { usePhone } from './components/usePhone';
import { SignInLink } from './components/SignInLink';
import { MembersIcon, TabShareDialog } from './components/Sharing';
import { displayChord, normalizeTranspose, transposeChord, transposeContent, type ChordNotation } from '../model/chord';
import { keyCalculator } from '../model/keyCalculator';
import { keyChoices } from '../model/keyChoices';
import { customizes, effectiveProfile, simplifyContent } from '../model/chordSimplify';
import { KeyCalculatorDialog } from './components/KeyCalculatorDialog';
import { KeyPicker } from './components/KeyPicker';
import { SimplifyChordsDialog, simplifyLabel } from './components/SimplifyChordsDialog';
import { pageTurnerAction } from '../model/pageTurner';
import { DEFAULT_TV_FONT_SIZE_SP } from '../model/tvView';
import { isApplePlatform, tabShortcut, TYPING_SELECTOR } from '../model/shortcuts';
import { ratingSummary, shortRating } from '../model/rating';
import { ratingChange, votesBucket } from '../model/usage';
import { tabOpenContext } from '../usage';
import { displayOrder, FAVORITES_ID, getPlaylist, isFavorite, setEntryTranspose, toggleFavorite, updatePlaylist, type Playlist } from '../model/playlists';
import { useAccount, whenAccountReady } from '../account/account';
import { artistUrl } from '../data/songs';
import { recordSongView } from '../data/search';
import { updateLibrary, useLibrary } from '../store/library';
import { PlaylistsDialog } from './components/PlaylistsDialog';
import { TabTags } from './components/TagChips';
import { TagsDialog } from './components/TagsDialog';
import { useLocalOnlyGuard } from './components/LocalOnly';
import { parseTabContent } from '../model/tabContent';
import { DEFAULT_FONT_SIZE, loadTabSettings, saveTabSettings, usePreferences, type Preferences, type SortBy, type TabSettings } from '../store/settings';
import { autoscrollPxPerSecond, autoscrollSpeedStep, autoscrollStep, MAX_FRAME_MS } from '../model/autoscroll';
import { chordChoice, FIRESTORE_IDS, isStringInstrument, standardTuning } from '../model/chordInstruments';
import { sendToTv, type CastState } from '../data/cast';
import { canOfferCast, CastButton, CastProblemMessage } from './components/Cast';
import { useCastScrollSync, useTabCast, type CastProblem } from './components/useTabCast';
import { ChordDialog } from './components/ChordDialog';
import { askToConfirm } from './components/ConfirmDialog';
import { ChordInstrumentPicker } from './components/ChordInstrumentPicker';
import { ChordStrip } from './components/ChordStrip';
import { openFeedback } from './components/Feedback';
import { TabContentBlocks } from './components/TabContentBlocks';
import { pinchedSize } from '../model/tabGestures';
import { chordRailWidth, compactHeightRatio, defaultFontSize, isLandscape, isTablet, TAB_LINE_HEIGHT } from '../model/tabLayout';
import { TabDescription } from './components/TabDescription';
import { useTitle } from './components/useTitle';
import { useUidChange } from './components/useUidChange';
import { useTabGestures } from './components/useTabGestures';
import { useWakeLock } from './components/useWakeLock';
import { VersionPicker } from './components/VersionPicker';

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
  // kept from when the page opened: once it's used it leaves the URL, which mustn't load the tab again
  const [secret] = useState(() => (invite && isSecret(invite) ? invite : null));
  // Signing in may make a missing tab readable, and signing out hides private ones: load it again then.
  const [reload, setReload] = useState(0);
  const retry = () => setReload((n) => n + 1);
  useUidChange(() => {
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

  const phone = usePhone();
  if (state.kind === 'loaded') {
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
  const page = unloadedPage();
  return phone ? (
    <PhoneTabFrame up={context ? playlistUrl(context.playlistId) : '/'} names={state.kind === 'loading' ? knownNames : null}>
      {page}
    </PhoneTabFrame>
  ) : (
    page
  );

  /** What the page shows instead of the tab */
  function unloadedPage() {
    switch (state.kind) {
      case 'loading':
        return <TabPagePlaceholder names={knownNames} phone={phone !== null} />;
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
            This tab isn't saved on this device yet. Connect to the internet to open it. Tabs in your favorites, playlists and tags are saved
            automatically.
          </LoadProblem>
        );
      case 'error':
        return <LoadProblem onRetry={retry}>Couldn't load this tab. Check your connection and try again.</LoadProblem>;
    }
  }
}

const MIN_FONT = 10;
const MAX_FONT = 28;
/** How much bigger or smaller each A+ or A− makes the TV's text while casting, as the app's remote does */
const TV_ZOOM_STEP = 1.1;
/** The level the TV starts simplifying at when it's turned on there, as in the app */
const SIMPLIFY_START_LEVEL = 1;

/** The link to the entry at `position` in the `order` a playlist is played in, or null past either of its ends. */
function playlistEntryUrl(playlist: Playlist, playlistId: string, order: number[], position: number): string | null {
  const index = order[position];
  const entry = playlist.entries[index];
  return entry ? playlistTabUrl(entry.tabId, { playlistId, index }) : null;
}

function TabView({
  tab: storedTab,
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
  const ownFix = useOwnFix(storedTab.id, uid, onTabChange);
  const isFixSlow = useIsEscalated(storedTab.id, true);
  const isTabSlow = useIsEscalated(storedTab.id, false);
  /** The tab as the user sees it: with their own fix, if they suggested one. Anything saved starts from `storedTab`. */
  const tab = useMemo(() => (ownFix ? applyFix(storedTab, ownFix.fix) : storedTab), [storedTab, ownFix?.fix]);
  const library = useLibrary();
  const [settings, setSettings] = useState<TabSettings>(() => loadTabSettings(tab.id));
  /** The transpose from the link, which isn't saved as the tab's own */
  const [sharedTranspose, setSharedTranspose] = useState(linkTranspose);
  const [prefs, updatePrefs] = usePreferences();
  const [openChord, setOpenChord] = useState<{ chord: string; original?: string } | null>(null);
  // the same function each time, so the tab isn't drawn again whenever the page is
  const showChord = useCallback((chord: string, original?: string) => setOpenChord({ chord, original }), []);
  const [scrolling, setScrolling] = useState(false);
  const [simplifying, setSimplifying] = useState(false);
  const [calculatingKey, setCalculatingKey] = useState(false);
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
    if (!simplify) return parseTabContent(transposed);
    const simplified = simplifyContent(transposed, simplify);
    return parseTabContent(simplified.content, simplified.originals);
  }, [tab.content, transpose, prefs.useFlats, prefs.simplifyLevel, prefs.simplifyCustom, prefs.chordCustomization, isPlus]);
  const hasChords = parsed.chords.length > 0;
  const keys = useMemo(
    () => keyChoices(tab.content, tab.tonality, tab.capo, transpose, prefs.useFlats, simplify),
    [tab.content, tab.tonality, tab.capo, transpose, prefs.useFlats, prefs.simplifyLevel, prefs.simplifyCustom, prefs.chordCustomization, isPlus],
  );
  // the chords as written, since simplified ones say less about the key
  const calculator = useMemo(
    () => keyCalculator(tab.content, tab.tonality, tab.capo, transpose, prefs.useFlats),
    [tab.content, tab.tonality, tab.capo, transpose, prefs.useFlats],
  );
  const openKeyCalculator = calculator && (() => setCalculatingKey(true));

  // Tablets get bigger text by default; in landscape, pinned chords go in a rail at the right of the tab.
  const viewport = useViewport();
  const fontSize = settings.fontSize ?? defaultFontSize(DEFAULT_FONT_SIZE, viewport.width, viewport.height);
  const changeFontSize = (delta: number) =>
    updateSettings((s) => ({ fontSize: Math.min(MAX_FONT, Math.max(MIN_FONT, (s.fontSize ?? fontSize) + delta)) }));
  const phone = usePhone();
  // portrait and landscape each remember whether the chords are pinned
  const landscape = isLandscape(viewport.width, viewport.height);
  const pinned = landscape ? prefs.pinChordsLandscape : prefs.pinChords;
  const railWidth = pinned && hasChords ? chordRailWidth(viewport.width, viewport.height) : 0;
  const toolbar = useRef<HTMLDivElement>(null);
  const article = useRef<HTMLElement>(null);
  const stickyHeight = useHeight(toolbar, phone);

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
  usePlayRecorder(storedTab, together ? tvAutoscroll : scrolling);
  const toggleScrolling = () => (together ? sendToTv({ type: 'Autoscroll', running: !tvAutoscroll }) : setScrolling((s) => !s));
  const onFontSizeChange = (delta: number) => {
    const tvSize = cast.tv?.fontSizeSp ?? 0;
    if (together && tvSize > 0) sendToTv({ type: 'Zoom', fontSizeSp: tvSize * TV_ZOOM_STEP ** delta });
    else changeFontSize(delta);
  };

  // slower with compact spacing, so the shorter song takes as long
  const heightRatio = useMemo(() => (prefs.compactSpacing ? compactHeightRatio(parsed.blocks) : 1), [parsed, prefs.compactSpacing]);
  useAutoscroll(scrolling, autoscrollPxPerSecond(settings.autoscrollSpeed) * heightRatio, article);
  // while casting they stay: this is the TV's remote
  const bars = useFadingBars(scrolling);
  // Page turner and foot pedal support is a Pro feature, like in the app.
  usePageTurner(isPlus ? prefs.pageTurnerMode : 'off', fontSize, article, toggleScrolling);
  // Moving through the playlist from the keyboard goes with the page turner as a Pro feature; the links are for everyone.
  const playlistShortcut = (step: number) => (isPlus && playlist && order && context && position >= 0 ? playlistEntryUrl(playlist, context.playlistId, order, position + step) : null);
  useTabShortcuts({
    textBigger: () => onFontSizeChange(1),
    textSmaller: () => onFontSizeChange(-1),
    textReset: () => (together ? sendToTv({ type: 'Zoom', fontSizeSp: DEFAULT_TV_FONT_SIZE_SP }) : updateSettings(() => ({ fontSize: undefined }))),
    transposeUp: () => setTranspose((t) => t + 1),
    transposeDown: () => setTranspose((t) => t - 1),
    toggleAutoscroll: toggleScrolling,
    autoscrollFaster: () => stepScrollSpeed(true),
    autoscrollSlower: () => stepScrollSpeed(false),
    nextSong: playlistShortcut(1),
    previousSong: playlistShortcut(-1),
  });

  const note = useTabNote(tab.id);
  // after the content, so a tab is rated once it's been seen; private tabs can't be rated
  const myRating = useMyRating(storedTab, rating, setRating);
  // a declined tab can only be read by its author
  const ratingControl = !isPrivate(tab) && tab.status !== REJECTED && <TabRating summary={rating} mine={myRating} />;
  const actions = useTabActions({ tab: storedTab, uid, transpose, snackbar: phone !== null, feedbackTags: castFeedbackTags(cast, castProblem), onTabChange });
  const reviewResponse = (
    <>
      <ReviewResponseCard tab={storedTab} uid={uid} busy={actions.statusBusy} onKeepPrivate={actions.changeStatus} showsOwnFix={ownFix?.declined === true} />
      {ownFix && !ownFix.declined && (
        <p class="notice own-fix">
          {isFixSlow
            ? 'Your suggested fix is taking longer than normal to review. This is the tab with your fix. Only you see it until it’s approved.'
            : 'This is the tab with your suggested fix, which is waiting for review. Only you see it until it’s approved.'}
        </p>
      )}
      {isTabSlow && storedTab.status === PENDING && isAuthor(storedTab, uid) && (
        <p class="notice">Your tab is taking longer than normal to review. You don’t need to do anything.</p>
      )}
    </>
  );

  const chordStrip = {
    chords: parsed.chords,
    choice,
    useFlats: prefs.useFlats,
    notation: prefs.chordNotation,
    pinned,
    onPinnedChange: (pin: boolean) => updatePrefs(landscape ? { pinChordsLandscape: pin } : { pinChords: pin }),
    onChord: showChord,
    // on phones it's in the top bar
    hidePin: phone !== null,
  };
  // in the side rail, pinned chords stick on their own, beside the tab
  const pinnedAbove = pinned && hasChords && railWidth === 0;
  const chordStripAbove = {
    ...chordStrip,
    rows: pinnedAbove ? prefs.pinnedChordRows : null,
    onRowsChange: pinnedAbove ? (pinnedChordRows: number) => updatePrefs({ pinnedChordRows }) : undefined,
  };

  const content = (
    <>
      <TabNote note={note} phone={phone !== null} />
      <TabContentBlocks blocks={parsed.blocks} onChord={showChord} notation={prefs.chordNotation} fontSize={fontSize} compact={prefs.compactSpacing} class="cast-content" />
    </>
  );

  // the chords' rail beside the tab, with `controls` over the tab's end of the screen
  const besideRail = (controls?: ComponentChildren) => (
    <div class="tab-body">
      <div class="tab-main">
        {content}
        {controls}
      </div>
      <aside class="chord-rail-wrapper" style={{ '--tab-sticky-top': `${bars.hidden ? 0 : stickyHeight}px` }}>
        <ChordStrip
          {...chordStrip}
          // like the app's, whose pinned diagrams are too small for them
          fingers={phone === null}
          rail
          railMaxColumns={railWidth}
          railColumns={prefs.pinnedChordColumns}
          onRailColumnsChange={(pinnedChordColumns) => updatePrefs({ pinnedChordColumns })}
        />
      </aside>
    </div>
  );
  const openSimplify = () => {
    // Customize starts off when the choice is exactly one of the slider's levels
    if (prefs.simplifyCustom && !customizes(prefs.chordCustomization, prefs.simplifyLevel)) updatePrefs({ simplifyCustom: false });
    setSimplifying(true);
  };
  const stepScrollSpeed = (faster: boolean) => changeScrollSpeed(autoscrollSpeedStep((together && cast.tv?.autoscrollSpeed) || settings.autoscrollSpeed, faster));
  const changeScrollSpeed = (autoscrollSpeed: number) => {
    updateSettings(() => ({ autoscrollSpeed }));
    if (together) sendToTv({ type: 'Autoscroll', speed: autoscrollSpeed });
  };
  const castButton = isPlus && canOfferCast(cast) ? <CastButton cast={cast} /> : null;
  const castMessage = isPlus && <CastProblemMessage cast={cast} problem={castProblem} onRetry={retryCast} />;
  const simplifyText = hasChords || simplify ? simplifyLabel(prefs, isPlus, simplify !== null) : null;
  const playlistPlace: PlaylistPlace | null =
    playlist && order && context && position >= 0
      ? {
          previous: playlistEntryUrl(playlist, context.playlistId, order, position - 1),
          next: playlistEntryUrl(playlist, context.playlistId, order, position + 1),
          name: context.playlistId === FAVORITES_ID ? 'Favorites' : playlist.title || 'Playlist',
          url: playlistUrl(context.playlistId),
          number: position + 1,
          count: playlist.entries.length,
        }
      : null;

  const pinch = usePinchedText(article, fontSize, (size) => updateSettings(() => ({ fontSize: size })), together ? onFontSizeChange : null);
  useTabGestures(article, phone, {
    ...pinch,
    onTap: bars.reveal,
    songs: playlistPlace && { next: playlistPlace.next !== null, previous: playlistPlace.previous !== null },
    onSwipe: (to) => {
      const url = playlistPlace?.[to];
      if (url) replacePage(url, to);
    },
  });

  const versionPicker = isPlus && tab.songId ? <VersionPicker tab={tab} uid={uid} phone={phone !== null} /> : null;
  const keyPicker = keys && (
    <KeyPicker
      state={{
        keys,
        writtenKey: tab.tonality.trim(),
        canChoose: choice.tuning === standardTuning('guitar'),
        showCapo: choice.tuning !== null,
        notation: prefs.chordNotation,
        onKeyChosen: (steps) => setTranspose(() => steps),
      }}
      phone={phone !== null}
    />
  );
  const dialogs = (
    <>
      {actions.dialogs}
      {calculatingKey && calculator && (
        <KeyCalculatorDialog
          calculator={calculator}
          writtenKey={tab.tonality.trim()}
          notation={prefs.chordNotation}
          onTranspose={setTranspose}
          onClose={() => setCalculatingKey(false)}
        />
      )}
      {simplifying && <SimplifyChordsDialog prefs={prefs} isPlus={isPlus} onChange={updatePrefs} onClose={() => setSimplifying(false)} />}
      {openChord && (
        <ChordDialog
          chord={openChord.chord}
          original={openChord.original}
          choice={chordStrip.choice}
          chordTunings={prefs.chordTunings}
          isPlus={isPlus}
          useFlats={prefs.useFlats}
          notation={prefs.chordNotation}
          onChoiceChange={updatePrefs}
          onClose={() => setOpenChord(null)}
        />
      )}
    </>
  );

  if (phone) {
    return (
      <PhoneTab
        article={article}
        top={toolbar}
        bars={bars}
        up={context ? playlistUrl(context.playlistId) : '/'}
        tab={tab}
        facts={tabFacts(tab, transpose, prefs.useFlats, prefs.chordNotation)}
        ratingText={isPrivate(tab) ? null : shortRating(rating.rating, rating.votes)}
        status={
          <>
            <TabStatus tab={tab} uid={uid} />
            {reviewResponse}
          </>
        }
        keyPicker={keyPicker}
        onKeyCalculator={openKeyCalculator}
        versionPicker={versionPicker}
        isPlus={isPlus}
        actions={actions}
        note={note}
        rating={ratingControl}
        place={playlistPlace}
        transposeControl={<TransposeButtons transpose={transpose} onTranspose={setTranspose} compact />}
        castButton={castButton}
        castMessage={castMessage}
        scrolling={together ? tvAutoscroll : scrolling}
        onScrollingChange={setAutoscroll}
        speedSlider={<SpeedSlider speed={settings.autoscrollSpeed} onChange={changeScrollSpeed} />}
        textSizeControl={
          <TextSizeButtons fontSize={fontSize} free={together} onChange={onFontSizeChange}>
            {/* the TV's text size isn't in the page's units */}
            {!together && <output>{fontSize}</output>}
          </TextSizeButtons>
        }
        simplifyText={simplifyText}
        onSimplify={openSimplify}
        useFlats={prefs.useFlats}
        onUseFlatsChange={(useFlats) => updatePrefs({ useFlats })}
        chords={
          hasChords
            ? {
                pinned,
                onPinnedChange: chordStrip.onPinnedChange,
                pinnedStrip: pinnedAbove && <ChordStrip {...chordStripAbove} fingers={false} />,
                picker: <ChordInstrumentPicker choice={choice} isPlus={isPlus} chordTunings={prefs.chordTunings} onChange={updatePrefs} />,
              }
            : null
        }
        body={(controls) =>
          railWidth > 0 ? (
            besideRail(controls)
          ) : (
            <>
              {content}
              {controls}
            </>
          )
        }
        dialogs={dialogs}
      />
    );
  }

  return (
    // `data-tablet` is for the stylesheet, so it follows the same rule as the text size and the rail's width
    <article ref={article} class={bars.hidden ? 'bars-hidden' : undefined} data-tablet={isTablet(viewport.width, viewport.height) ? '' : undefined}>
      <TabHeader
        tab={tab}
        rating={rating}
        uid={uid}
        isPlus={isPlus}
        transpose={transpose}
        useFlats={prefs.useFlats}
        notation={prefs.chordNotation}
        keyPicker={keyPicker}
        versionPicker={versionPicker}
      />
      {reviewResponse}
      <TabTags tabId={tab.id} onClick={actions.chooseTags} />
      <TabActions tab={tab} actions={actions} onKeyCalculator={openKeyCalculator} />

      {/* Pinned chords stick together with the toolbar; otherwise only the toolbar sticks. */}
      <div class={pinnedAbove ? 'tab-controls pinned' : 'tab-controls'} data-covers={pinnedAbove ? '' : undefined}>
        {hasChords && railWidth === 0 && <ChordStrip {...chordStripAbove} />}
        <TabToolbar
          toolbarRef={toolbar}
          onUse={bars.reveal}
          covers={!pinnedAbove && !bars.hidden}
          transpose={transpose}
          onTranspose={setTranspose}
          simplifyLabel={simplifyText}
          simplified={simplify !== null}
          onSimplify={openSimplify}
          useFlats={prefs.useFlats}
          onUseFlatsChange={(useFlats) => updatePrefs({ useFlats })}
          fontSize={fontSize}
          fontSizeFree={together}
          onFontSizeChange={onFontSizeChange}
          scrolling={together ? tvAutoscroll : scrolling}
          onScrollingChange={setAutoscroll}
          scrollSpeed={settings.autoscrollSpeed}
          onScrollSpeedChange={changeScrollSpeed}
          castButton={castButton}
        />
      </div>
      {castMessage}

      {railWidth > 0 ? besideRail() : content}
      {ratingControl}
      {playlistPlace && <PlaylistNavigation place={playlistPlace} />}
      {dialogs}
    </article>
  );
}

/** What's written on a tab besides its music, as it's shown: the key follows `transpose` (half steps), spelled in `notation`. */
function tabFacts(tab: Tab, transpose: number, useFlats: boolean, notation: ChordNotation): TabFacts {
  // untransposed, the key keeps its author's spelling (Db) whatever the sharps or flats setting
  const key = transpose === 0 ? tab.tonality : transposeChord(tab.tonality, transpose, useFlats);
  return { type: fullTypeOf(tab), capo: tab.capo > 0 ? `Capo ${tab.capo}` : 'No capo', tuning: tab.tuning, key: key ? displayChord(key, notation) : '' };
}

/** Whether the tab is private, and how many people it's shared with, or its author is waiting for its review. Nothing for other tabs. */
function TabStatus({ tab, uid }: { tab: Tab; uid: string | null }) {
  const privateTab = isPrivate(tab);
  if (!privateTab && !(isAuthor(tab, uid) && tab.status === PENDING)) return null;
  return (
    <p class="tab-status">
      {privateTab ? <span class="private-badge">🔒 Private</span> : <span class="pending-badge">Waiting for review</span>}
      {privateTab && tab.readers.length > 1 && (
        <>
          {' '}
          <MembersIcon count={tab.readers.length - 1} />
        </>
      )}
    </p>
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
  keyPicker,
  versionPicker,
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
  /** Shows the key and capo and chooses another key, or null for a tab without chords, whose details say them */
  keyPicker: ComponentChildren;
  /** Switches to the song's other versions, or null without Pro */
  versionPicker: ComponentChildren;
}) {
  const ratingText = isPrivate(tab) ? null : shortRating(rating.rating, rating.votes);
  const facts = tabFacts(tab, transpose, useFlats, notation);
  const details = [facts.type, !keyPicker && facts.capo, facts.tuning && `Tuning: ${facts.tuning}`, !keyPicker && facts.key && `Key: ${facts.key}`].filter(Boolean);

  return (
    <header class="tab-header">
      <h1>
        {tab.songName}
        {!versionPicker && tab.version > 1 && <span class="version"> (ver {tab.version})</span>}
      </h1>
      <p class="artist">
        {isPlus ? <a href={artistUrl(tab.artistId, tab.artistName)}>{tab.artistName}</a> : tab.artistName}
        {ratingText && (
          <>
            {' · '}
            <span class="header-rating">{ratingText}</span>
          </>
        )}
      </p>
      <TabStatus tab={tab} uid={uid} />
      <div class="tab-summary">
        <p class="details">{details.join(' · ')}</p>
        {keyPicker}
        {versionPicker}
      </div>
      <TabDescription key={tab.id} text={tab.versionDescription} />
    </header>
  );
}

/**
 * What the user can do with a tab: favorite, add to a playlist, share, and what its author (edit, submit for review) or
 * its other readers (write a new version, suggest a fix) can. Render `dialogs`.
 */
function useTabActions({
  tab,
  uid,
  transpose,
  snackbar,
  feedbackTags,
  onTabChange,
}: {
  tab: Tab;
  uid: string | null;
  /** The transpose the tab is shown in, which a favorite or playlist entry made here keeps */
  transpose: number;
  /** Whether to say how it went in a snackbar, rather than in `message` and `error` */
  snackbar: boolean;
  /** What feedback about the tab says besides its ID */
  feedbackTags: Record<string, string | undefined>;
  onTabChange: (tab: Tab | null) => void;
}) {
  const library = useLibrary();
  const localOnly = useLocalOnlyGuard();
  const [choosingPlaylists, setChoosingPlaylists] = useState(false);
  const [choosingTags, setChoosingTags] = useState(false);
  const [sharingPrivately, setSharingPrivately] = useState(false);
  const [choosingEdit, setChoosingEdit] = useState(false);
  const [shareMessage, setShareMessage] = useState('');
  const [statusBusy, setStatusBusy] = useState(false);
  const [statusError, setStatusError] = useState('');
  const favorite = isFavorite(library, tab.id);
  const toggleFavoriteTab = () => updateLibrary((lib) => toggleFavorite(lib, tab.id, transpose));
  const privateTab = isPrivate(tab);
  const editable = canEditDirectly(tab, uid);
  const { isAdmin } = useAccount();
  const publishes = isAdmin;
  /** An admin can open a private tab that isn't shared with them, but not share or leave it */
  const seenAsAdmin = privateTab && isAdmin && !!uid && !tab.readers.includes(uid);
  const canContribute = !!tab.songId && !editable && !privateTab;

  /** Runs a change of the author's tab, showing the tab as it is after it. */
  const change = async (run: () => Promise<Tab>, publishing: boolean) => {
    setStatusBusy(true);
    setStatusError('');
    const fail = (text: string) => (snackbar ? showSnackbar(text) : setStatusError(text));
    try {
      const changed = await run();
      onTabChange(changed);
      if (publishing && changed.status !== APPROVED) fail(NOT_PUBLISHED);
    } catch (e) {
      reportError(e, 'tab.set_status', { tab_id: tab.id });
      fail(CHANGE_FAILED);
    } finally {
      setStatusBusy(false);
    }
  };

  /** Publish the admin's own tab, private or waiting for review. */
  const publish = async () => {
    const sure = await askToConfirm({ title: 'Publish this tab?', text: 'Anyone can find it in search, and it stops being private.', action: 'Publish' });
    if (!sure) return;
    await change(() => (tab.status === PENDING ? publishOwnTab(tab) : setOwnTabStatus(tab, PENDING)), true);
  };

  /** Submit the author's private tab for review, or take a pending one back. */
  const changeStatus = async (status: typeof PRIVATE | typeof PENDING) => {
    // a declined tab isn't public any more, so there's nothing to warn about
    const question =
      tab.status === REJECTED
        ? null
        : status === PENDING
        ? { title: 'Submit this tab for review?', text: 'Once moderators approve it, anyone can find it in search, and it stops being private.', action: 'Submit for review' }
        : { title: 'Take this tab back from review?', text: 'It becomes private again, so only you and the people you share it with can see it.', action: 'Take it back' };
    if (question && !(await askToConfirm(question))) return;
    await change(() => setOwnTabStatus(tab, status), false);
  };

  const say = (text: string) => {
    if (snackbar) showSnackbar(text);
    else {
      setShareMessage(text);
      setTimeout(() => setShareMessage(''), 4000);
    }
  };

  const share = async () => {
    if (privateTab && !seenAsAdmin) {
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
      say('Link copied');
    } catch (e) {
      if ((e as DOMException)?.name !== 'AbortError') say(url);
    }
  };

  const dialogs = (
    <>
      {choosingPlaylists && <PlaylistsDialog songs={[{ tabId: tab.id, transpose, isPrivate: privateTab }]} onClose={() => setChoosingPlaylists(false)} />}
      {choosingTags && <TagsDialog tabIds={[tab.id]} from="tab" onClose={() => setChoosingTags(false)} />}
      {sharingPrivately && <TabShareDialog tab={tab} onClose={() => setSharingPrivately(false)} onChange={onTabChange} />}
      {choosingEdit && canContribute && (
        <EditTabDialog
          versionUrl={createTabUrl(tab.songId, tab.id)}
          fixUrl={suggestFixUrl(tab.songId, tab.id)}
          limit={fixLimitOf(tab, uid, publishes)}
          onClose={() => setChoosingEdit(false)}
        />
      )}
      {localOnly.dialog}
    </>
  );

  return {
    favorite,
    toggleFavorite: () => (favorite ? toggleFavoriteTab() : localOnly.guard(toggleFavoriteTab)),
    chooseTags: () => localOnly.guard(() => setChoosingTags(true)),
    choosePlaylists: () => localOnly.guard(() => setChoosingPlaylists(true)),
    share: () => void share(),
    /** Where the author edits the tab, or null for anyone else */
    editUrl: tab.songId && editable ? editTabUrl(tab.songId, tab.id) : null,
    /** Submits the author's private tab for review, or makes a pending or declined one private */
    changeStatus: () => void changeStatus(tab.status === PRIVATE ? PENDING : PRIVATE),
    /** Publishes the tab without review, or null for anyone but an admin with a tab of their own to publish */
    publish: publishes && editable && (tab.status === PRIVATE || tab.status === PENDING) ? () => void publish() : null,
    statusBusy,
    /** Asks other readers whether to write their own version or fix the tab, or null where they can't */
    contribute: canContribute ? () => setChoosingEdit(true) : null,
    sendFeedback: () => openFeedback({ tabId: tab.id, tags: feedbackTags }),
    message: shareMessage,
    error: statusError,
    dialogs,
  };
}

/** What feedback says about casting, with the app's names; nothing while not casting. The session's ID is on every report. */
function castFeedbackTags(cast: CastState, problem: CastProblem | null): Record<string, string | undefined> {
  if (cast.status.kind !== 'connecting' && cast.status.kind !== 'connected') return {};
  return { cast_state: cast.status.kind, cast_tv_tab_id: cast.tv?.tabId ?? undefined, cast_problem: problem ?? undefined };
}

/** What a tab's page or menu offers to do with it (`useTabActions`) */
export type TabActionsState = ReturnType<typeof useTabActions>;

/** Shown when submitting a tab for review, or taking it back, failed */
const CHANGE_FAILED = "Couldn't change the tab. Check your connection and try again.";

/** Shown when an admin's tab couldn't be published, so it waits for review like anyone's */
const NOT_PUBLISHED = "Couldn't publish the tab, so it's waiting for review. Try again later.";

/** The buttons under the header, on tablets and computers. */
function TabActions({
  tab,
  actions,
  onKeyCalculator,
}: {
  tab: Tab;
  actions: TabActionsState;
  /** Opens the key calculator, or null for a tab without a key or chords */
  onKeyCalculator: (() => void) | null;
}) {
  return (
    <div class="tab-actions">
      <button type="button" aria-pressed={actions.favorite} onClick={actions.toggleFavorite}>
        {actions.favorite ? '★ Favorite' : '☆ Favorite'}
      </button>
      <button type="button" onClick={actions.choosePlaylists}>
        Playlists
      </button>
      <button type="button" onClick={actions.chooseTags}>
        Tags
      </button>
      <button type="button" onClick={actions.share}>
        Share
      </button>
      {onKeyCalculator && (
        <button type="button" aria-haspopup="dialog" onClick={onKeyCalculator}>
          Key calculator
        </button>
      )}
      {actions.editUrl && (
        <>
          <a class="button" href={actions.editUrl}>
            Edit
          </a>
          {actions.publish && (
            <button type="button" disabled={actions.statusBusy} onClick={actions.publish}>
              Publish
            </button>
          )}
          {tab.status === PRIVATE ? (
            !actions.publish && (
              <button type="button" disabled={actions.statusBusy} onClick={actions.changeStatus}>
                Submit for review
              </button>
            )
          ) : tab.status === REJECTED ? null : (
            <button type="button" disabled={actions.statusBusy} onClick={actions.changeStatus} title="Make it private again">
              Under review (cancel)
            </button>
          )}
        </>
      )}
      {actions.contribute && (
        <button type="button" aria-haspopup="dialog" onClick={actions.contribute}>
          Edit tab
        </button>
      )}
      <button type="button" onClick={actions.sendFeedback}>
        Send feedback
      </button>
      {actions.message && <span class="status">{actions.message}</span>}
      {actions.error && <span class="status error">{actions.error}</span>}
    </div>
  );
}

/** Transposes down and up a half step, with the half steps between them, which resets it. */
function TransposeButtons({
  transpose,
  onTranspose,
  compact = false,
}: {
  transpose: number;
  onTranspose: (change: (current: number) => number) => void;
  /** Whether it says either "Transpose" or by how much, like the app's, rather than both */
  compact?: boolean;
}) {
  const halfSteps = transpose > 0 ? `+${transpose}` : `${transpose}`;
  return (
    <div class="group transpose" role="group" aria-label="Transpose">
      <button type="button" aria-label="Transpose down" onClick={() => onTranspose((t) => t - 1)}>
        −
      </button>
      <button type="button" class="value" title="Reset transpose" disabled={transpose === 0} onClick={() => onTranspose(() => 0)}>
        {compact && transpose !== 0 ? (
          <>
            <span class="half-steps">{halfSteps}</span>
            <span class="reset" aria-hidden="true">
              ✕
            </span>
          </>
        ) : compact ? (
          'Transpose'
        ) : (
          `Transpose ${halfSteps}`
        )}
      </button>
      <button type="button" aria-label="Transpose up" onClick={() => onTranspose((t) => t + 1)}>
        +
      </button>
    </div>
  );
}

/** Makes the text smaller or bigger, with `children` between the buttons. */
function TextSizeButtons({
  fontSize,
  free,
  onChange,
  children,
}: {
  fontSize: number;
  /** Whether the buttons stay enabled whatever `fontSize` is: they size the TV's text while casting */
  free: boolean;
  /** Called with +1 or -1 */
  onChange: (delta: number) => void;
  children?: ComponentChildren;
}) {
  return (
    <div class="group" role="group" aria-label="Text size">
      <button type="button" aria-label="Smaller text" disabled={!free && fontSize <= MIN_FONT} onClick={() => onChange(-1)}>
        A−
      </button>
      {children}
      <button type="button" aria-label="Larger text" disabled={!free && fontSize >= MAX_FONT} onClick={() => onChange(1)}>
        A+
      </button>
    </div>
  );
}

/** How fast the tab autoscrolls, from 0, where it stays still until the slider moves up, to 1. */
function SpeedSlider({ speed, onChange }: { speed: number; onChange: (speed: number) => void }) {
  return (
    <input
      type="range"
      min={0}
      max={1}
      step={0.01}
      value={speed}
      aria-label="Autoscroll speed"
      onInput={(e) => onChange(Number(e.currentTarget.value))}
    />
  );
}

/** The sticky row of controls over the tab on tablets and computers: transpose, simplify, flats, text size, autoscroll, Cast and print. */
function TabToolbar({
  toolbarRef,
  onUse,
  covers,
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
  /** Called whenever it's used, or the keyboard gets to it */
  onUse: () => void;
  /** Whether it sticks over the tab by itself, which a page turner's page leaves out */
  covers: boolean;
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
  return (
    <div
      ref={toolbarRef}
      class="toolbar"
      data-bar
      data-covers={covers ? '' : undefined}
      role="toolbar"
      aria-label="Tab controls"
      onPointerDown={onUse}
      onInput={onUse}
      onKeyDown={onUse}
      onFocusIn={onUse}
    >
      <TransposeButtons transpose={transpose} onTranspose={onTranspose} />
      {simplifyLabel !== null && (
        <button type="button" class={simplified ? 'primary' : undefined} title="Simplify chords" aria-pressed={simplified} onClick={onSimplify}>
          {simplifyLabel}
        </button>
      )}
      <button type="button" aria-pressed={useFlats} title="Use flats instead of sharps" onClick={() => onUseFlatsChange(!useFlats)}>
        {useFlats ? '♭' : '♯'}
      </button>
      <TextSizeButtons fontSize={fontSize} free={fontSizeFree} onChange={onFontSizeChange} />
      <div class="group" role="group" aria-label="Autoscroll">
        <button type="button" class="scroll-button" aria-pressed={scrolling} onClick={() => onScrollingChange(!scrolling)}>
          {scrolling ? '❚❚ Pause' : '▶ Scroll'}
        </button>
        <SpeedSlider speed={scrollSpeed} onChange={onScrollSpeedChange} />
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
 * The user's own rating of the tab, and `rate` to change it, which reports the new shared rating to `onSummaryChange`.
 * Anyone signed in can rate (not just Pro), like in the app; the backend's `rateTab` does the math. Private tabs have none.
 */
function useMyRating(tab: Tab, summary: Rating, onSummaryChange: (summary: Rating) => void) {
  const { ready, user } = useAccount();
  const uid = isPrivate(tab) ? null : (user?.uid ?? null);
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

  return { ready, signedIn: uid !== null, stars: mine, error, rate };
}

/** The tab's shared rating, and stars to give it your own, or a link to sign in to. */
function TabRating({ summary, mine: { ready, signedIn, stars, error, rate } }: { summary: Rating; mine: ReturnType<typeof useMyRating> }) {
  return (
    <div class="tab-rating">
      {signedIn ? (
        <span class="rating-picker" role="group" aria-label="Your rating">
          <span class="label">Your rating:</span>
          {[1, 2, 3, 4, 5].map((n) => (
            <button
              key={n}
              type="button"
              class={stars !== null && n <= stars ? 'star filled' : 'star'}
              aria-label={`Rate ${n} ${n === 1 ? 'star' : 'stars'}`}
              aria-pressed={stars === n}
              onClick={() => void rate(n)}
            >
              {stars !== null && n <= stars ? '★' : '☆'}
            </button>
          ))}
        </span>
      ) : (
        ready && <SignInLink>Sign in to rate</SignInLink>
      )}
      <span class="summary">{ratingSummary(summary.rating, summary.votes)}</span>
      {error && <span class="status error">{error}</span>}
    </div>
  );
}

/**
 * The signed in user's private note on the tab, and its editor's text. Like ratings, any signed in user can write one
 * (not just Pro); the app shows the same note.
 */
function useTabNote(tabId: string) {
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

  return {
    ready,
    signedIn: uid !== null,
    note,
    offer: noteOffer(load),
    /** The editor's text, or null while it's closed */
    draft: load.state === 'loaded' ? draft : null,
    setDraft,
    cancel: () => {
      setDraft(null);
      setError('');
    },
    save: (text: string) => void save(text),
    /** Loads the note again after that failed */
    retry: () => setAttempt((n) => n + 1),
    error,
  };
}

/** The user's note on the tab and what can be done with it (`useTabNote`) */
export type TabNoteState = ReturnType<typeof useTabNote>;

/** The user's note before the tab's content, or its editor. On phones only a note there is shows, and its editor is a sheet; the More sheet has the rest. */
function TabNote({ note: { ready, signedIn, note, offer, draft, setDraft, cancel, save, retry, error }, phone }: { note: TabNoteState; phone: boolean }) {
  const editor = draft !== null && (
    <NoteEditor draft={draft} hasNote={note !== null} error={error} onInput={setDraft} onSave={save} onCancel={cancel} />
  );
  if (phone) {
    /** Closes the sheet; a swipe that wasn't meant to can be undone */
    const close = () => {
      cancel();
      if (draft !== null && draft !== (note ?? '')) showSnackbar("Your note wasn't saved", { label: 'Undo', run: () => setDraft(draft) });
    };
    return (
      <>
        {editor && (
          <Modal title="Your note" onClose={close}>
            {editor}
          </Modal>
        )}
        {note !== null && (
          <button type="button" class="tab-note-card" onClick={() => setDraft(note)}>
            <strong>Your note:</strong> {note}
          </button>
        )}
        {error && !editor && <p class="status error">{error}</p>}
      </>
    );
  }
  // keeps the note's place, so the tab doesn't move down once the account is known
  if (!ready) return <div class="tab-note" />;
  if (!signedIn) {
    return (
      <div class="tab-note">
        <SignInLink>Sign in to add a note</SignInLink>
      </div>
    );
  }
  if (editor) return editor;
  return (
    <div class="tab-note">
      {offer === 'wait' && <span class="status">Loading your note…</span>}
      {offer === 'retry' && (
        <>
          <span class="status error">Couldn't load your note.</span>
          <button type="button" onClick={retry}>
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

/** Writes the user's note on the tab. `draft` is what's written so far, and `hasNote` whether there's one saved to delete. */
function NoteEditor({
  draft,
  hasNote,
  error,
  onInput,
  onSave,
  onCancel,
}: {
  draft: string;
  hasNote: boolean;
  /** Why it couldn't be saved, or '' */
  error: string;
  onInput: (text: string) => void;
  /** Called with '' to delete the note */
  onSave: (text: string) => void;
  onCancel: () => void;
}) {
  return (
    <form
      class="tab-note editing"
      onSubmit={(e) => {
        e.preventDefault();
        onSave(draft);
      }}
    >
      <label for="tab-note-text">Your note</label>
      <textarea
        id="tab-note-text"
        rows={4}
        maxLength={MAX_NOTE_LENGTH}
        placeholder="Only you can see this note"
        value={draft}
        onInput={(e) => onInput(e.currentTarget.value)}
        autoFocus
      />
      {error && <p class="status error">{error}</p>}
      <div class="actions">
        {hasNote && (
          <button type="button" onClick={() => onSave('')}>
            Delete
          </button>
        )}
        <button type="button" onClick={onCancel}>
          Cancel
        </button>
        <button type="submit" class="primary">
          Save
        </button>
      </div>
    </form>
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
    const show = (result: Map<string, Tab>) => void (!cancelled && setTabs(result));
    fetchTabs(ids.split(','), show).then(show, (e: unknown) => {
      console.warn("Couldn't load the names of your favorites", e);
      if (!cancelled) setTabs((known) => known ?? new Map());
    });
    return () => {
      cancelled = true;
    };
  }, [ids]);
  return useMemo(() => (playlist && (!byName || tabs) ? displayOrder(playlist, sortBy, tabs) : null), [playlist, sortBy, byName, tabs]);
}

/** Where the tab is in the playlist it was opened from. The links are null past either end. */
export interface PlaylistPlace {
  previous: string | null;
  next: string | null;
  name: string;
  /** The playlist's own page */
  url: string;
  /** The song's number in it, from 1 */
  number: number;
  count: number;
}

/** Previous/next links through the playlist the tab was opened from. They replace the page, so Back returns to the playlist. */
function PlaylistNavigation({ place: { previous, next, name, url, number, count } }: { place: PlaylistPlace }) {
  return (
    <nav class="playlist-nav" aria-label="Playlist">
      {previous ? (
        <a class="button" href={previous} rel="prev" data-replace>
          ‹ Previous
        </a>
      ) : (
        <span />
      )}
      <a href={url}>
        {name} · {number} of {count}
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

/**
 * What pinching the tab does (`useTabGestures`): `onSize` with the new text size in px, keeping the music under the
 * fingers where it is, or while `onTvStep` is set, `onTvStep` with 1 or -1 for each step the TV's text grows or shrinks.
 */
function usePinchedText(article: RefObject<HTMLElement | null>, fontSize: number, onSize: (size: number) => void, onTvStep: ((step: number) => void) | null) {
  const start = useRef({ size: fontSize, tvSteps: 0 });
  /** The block of the tab between the fingers, how far down it they are (0 to 1), and where that is on the screen */
  const anchor = useRef<{ block: Element; part: number; y: number } | null>(null);
  useLayoutEffect(() => {
    if (!anchor.current?.block.isConnected) return;
    const { block, part, y } = anchor.current;
    const rect = block.getBoundingClientRect();
    window.scrollBy({ top: rect.top + part * rect.height - y, behavior: 'instant' });
  }, [fontSize]);
  return {
    onPinchStart: (target: Element, y: number) => {
      start.current = { size: fontSize, tvSteps: 0 };
      const blocks = [...(article.current?.querySelectorAll('.tab-content > .block') ?? [])];
      const block = target.closest('.block') ?? blocks.find((b) => b.getBoundingClientRect().bottom > y);
      const rect = block?.getBoundingClientRect();
      anchor.current = block && rect?.height ? { block, part: (y - rect.top) / rect.height, y } : null;
    },
    onPinch: (ratio: number) => {
      if (onTvStep) {
        const steps = Math.round(Math.log(ratio) / Math.log(TV_ZOOM_STEP));
        const step = Math.sign(steps - start.current.tvSteps);
        start.current.tvSteps += step;
        if (step) onTvStep(step);
        return;
      }
      const size = pinchedSize(start.current.size, ratio, MIN_FONT, MAX_FONT);
      if (size !== fontSize) onSize(size);
    },
    onPinchEnd: () => void (anchor.current = null),
  };
}

/** Keyboard and Bluetooth page-turner control, following the page turner setting. */
function usePageTurner(mode: Preferences['pageTurnerMode'], fontSize: number, article: RefObject<HTMLElement | null>, toggleAutoscroll: () => void) {
  const toggleRef = useRef(toggleAutoscroll);
  toggleRef.current = toggleAutoscroll;
  /** Whether focus was last moved by a click or tap, which leaves it on a control nobody means to use with the keyboard */
  const focusByPointer = useRef(false);
  useEffect(() => {
    const onPointer = () => void (focusByPointer.current = true);
    const onTab = (event: KeyboardEvent) => {
      if (event.key === 'Tab') focusByPointer.current = false;
    };
    window.addEventListener('pointerdown', onPointer, true);
    window.addEventListener('keydown', onTab, true);
    return () => {
      window.removeEventListener('pointerdown', onPointer, true);
      window.removeEventListener('keydown', onTab, true);
    };
  }, []);
  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.defaultPrevented || event.ctrlKey || event.metaKey || event.altKey) return;
      const target = event.target as HTMLElement | null;
      if (target?.closest(`${TYPING_SELECTOR}, dialog`)) return;
      // the arrows, Space and Enter are a control's own when it was reached with the keyboard (or a screen reader)
      if (!focusByPointer.current && target?.closest('button, a, input')) return;
      // a line of lyrics with its chords above it
      const lineHeight = fontSize * TAB_LINE_HEIGHT * 2;
      // the bars and pinned chords cover part of the screen, so a page is what shows between them
      const covering = [...(article.current?.querySelectorAll<HTMLElement>('[data-covers]') ?? [])];
      const readable = window.innerHeight - covering.reduce((sum, bar) => sum + bar.offsetHeight, 0);
      const action = pageTurnerAction(event.key, event.repeat, mode, readable, lineHeight);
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

/** An element's height in px (including its border), kept up to date. `layout` changes when it's another element. */
function useHeight(element: { current: HTMLElement | null }, layout: unknown): number {
  const [height, setHeight] = useState(0);
  useEffect(() => {
    const el = element.current;
    if (!el) return;
    const observer = new ResizeObserver(() => setHeight(el.offsetHeight));
    observer.observe(el);
    return () => observer.disconnect();
  }, [layout]);  return height;
}

interface TabShortcutActions {
  textBigger: () => void;
  textSmaller: () => void;
  textReset: () => void;
  transposeUp: () => void;
  transposeDown: () => void;
  toggleAutoscroll: () => void;
  autoscrollFaster: () => void;
  autoscrollSlower: () => void;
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
        replacePage(url, shortcut === 'nextSong' ? 'next' : 'previous');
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

/** Scrolls the window at `speed` (CSS px per second) while `active`, waiting at the end of the page as the app does; the tab in `article` is drawn up to a pixel further along, to move smoothly. */
function useAutoscroll(active: boolean, speed: number, article: RefObject<HTMLElement | null>) {
  const speedRef = useRef(speed);
  speedRef.current = speed;
  useEffect(() => {
    const content = article.current?.querySelector<HTMLElement>('.tab-content');
    if (!active || !content) return;
    let frame = 0;
    let last = performance.now();
    let carry = 0;
    // a layer of its own, so moving it doesn't redraw the text every frame
    content.style.willChange = 'transform';

    const step = (now: number) => {
      frame = requestAnimationFrame(step);
      if (window.innerHeight + window.scrollY >= document.documentElement.scrollHeight - 1) {
        // the offset would keep nudging a tab that can't scroll further
        last = now;
        carry = 0;
        content.style.transform = '';
        return;
      }
      const move = autoscrollStep(carry, Math.min(MAX_FRAME_MS, now - last), speedRef.current, window.devicePixelRatio);
      last = now;
      carry = move.carry;
      if (move.scroll > 0) window.scrollBy(0, move.scroll);
      content.style.transform = `translateY(${-move.offset}px)`;
    };
    frame = requestAnimationFrame(step);

    return () => {
      cancelAnimationFrame(frame);
      content.style.transform = '';
      content.style.willChange = '';
    };
  }, [active]);
}
