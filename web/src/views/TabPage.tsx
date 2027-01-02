import type { ComponentChildren, RefObject } from 'preact';
import { fullTypeOf } from '../model/versions';
import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from 'preact/hooks';
import { countMetric, failureOutcome, recordMetric, reportError, type Outcome } from '../sentry';
import { fetchTab, knownTabNames, normalizeTabId, refreshTab, RESTRICTED_STATUSES, type Tab } from '../data/tabs';
import { InviteError, joinTab } from '../account/sharing';
import { OfflineError } from '../model/errors';
import { isAuthor, isPrivate, isSecret, type StatusAction } from '../model/sharing';
import { PENDING, REJECTED } from '../model/tab';
import { applyFix } from '../model/ownFix';
import { useOwnFix } from '../data/ownFixes';
import { useIsEscalated } from '../data/reviewResponses';
import { ReviewResponseCard } from './components/ReviewResponses';
import { replacePage } from '../router';
import {
  dropInvite,
  playlistTabUrl,
  playlistUrl,
  type PlaylistContext,
} from './routes';
import { JoinInvite } from './components/JoinInvite';
import { LoadProblem } from './components/LoadProblem';
import { NotFound } from './components/NotFound';
import { PhoneTab, PhoneTabFrame, type TabFacts } from './components/PhoneTab';
import { TabPagePlaceholder } from './components/Placeholders';
import { useFadingBars } from './components/useFadingBars';
import { usePlayRecorder } from './components/usePlayRecorder';
import { usePhone } from './components/usePhone';
import { SignInLink } from './components/SignInLink';
import { MembersIcon } from './components/Sharing';
import { displayChord, normalizeTranspose, transposeChord, transposeContent, type ChordNotation } from '../model/chord';
import { keyCalculator } from '../model/keyCalculator';
import { keyChoices } from '../model/keyChoices';
import { customizes, effectiveProfile, simplifyContent } from '../model/chordSimplify';
import { KeyCalculatorDialog } from './components/KeyCalculatorDialog';
import { KeyPicker } from './components/KeyPicker';
import { SimplifyChordsDialog, simplifyLabel } from './components/SimplifyChordsDialog';
import { DEFAULT_TV_FONT_SIZE_SP, SIMPLIFY_START_LEVEL, TV_ZOOM_STEP } from '../model/tvView';
import { shortRating } from '../model/rating';
import { tabOpenContext } from '../usage';
import { FAVORITES_ID, getPlaylist, setEntryTranspose, updatePlaylist, type Playlist } from '../model/playlists';
import { useAccount, whenAccountReady } from '../account/account';
import { artistUrl } from '../data/songs';
import { recordSongView } from '../data/search';
import { canPrint } from '../store/install';
import { updateLibrary, useLibrary } from '../store/library';
import { TagsAndNote, useTabNote } from './components/TabNote';
import { parseTabContent } from '../model/tabContent';
import { DEFAULT_FONT_SIZE, DEFAULT_TAB_SETTINGS, loadTabSettings, MAX_FONT_SIZE, MIN_FONT_SIZE, saveTabSettings, usePreferences, type TabSettings } from '../store/settings';
import { autoscrollPxPerSecond, autoscrollSpeedStep } from '../model/autoscroll';
import { chordChoice, FIRESTORE_IDS, isStringInstrument, standardTuning } from '../model/chordInstruments';
import { sendToTv, type CastState } from '../data/cast';
import { canOfferCast, CastButton, CastProblemMessage } from './components/Cast';
import { useCastScrollSync, useTabCast, type CastProblem } from './components/useTabCast';
import { ChordDialog } from './components/ChordDialog';
import { ChordInstrumentPicker } from './components/ChordInstrumentPicker';
import { ChordStrip } from './components/ChordStrip';
import { availableViewModes, blocksInMode } from '../model/tabViewMode';
import { mostColumns } from '../model/songColumns';
import { Modal } from './components/Modal';
import { SongColumnsView } from './components/SongColumnsView';
import { SongLayoutSettings } from './components/SongLayoutSettings';
import { chordRailWidth, defaultFontSize, heightRatio, isLandscape, isTablet } from '../model/tabLayout';
import { reloadMessage, type ReloadReset } from '../model/reloadReset';
import { showSnackbar } from './components/Snackbar';
import { TabExportDialog } from './components/TabExportDialog';
import { TabDescription } from './components/TabDescription';
import { useTitle } from './components/useTitle';
import { useUidChange } from './components/useUidChange';
import { useTabGestures } from './components/useTabGestures';
import { PlaylistNavigation, usePlaylistOrder, type PlaylistPlace } from './components/PlaylistNavigation';
import { TabRating, useMyRating, type Rating } from './components/TabRating';
import { useAutoscroll } from './components/useAutoscroll';
import { useChordSequence, useSmartScroll, type SmartScrollState } from './components/useSmartScroll';
import { usePageTurner } from './components/usePageTurner';
import { usePinchedText } from './components/usePinchedText';
import { useTabActions, type TabActionsState } from './components/useTabActions';
import { useTabShortcuts } from './components/useTabShortcuts';
import { useWakeLock } from './components/useWakeLock';
import { VersionPicker } from './components/VersionPicker';
import { ViewModeDialog, viewModeName } from './components/ViewModeDialog';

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
  const openChart = useCallback((chord: string, original?: string) => setOpenChord({ chord, original }), []);
  const followFrom = useRef<SmartScrollState['onChordTap']>(() => false);
  const showChord = useCallback((chord: string, original?: string, event?: number) => followFrom.current(event) || openChart(chord, original), []);
  const [scrolling, setScrolling] = useState(false);
  const [simplifying, setSimplifying] = useState(false);
  const [calculatingKey, setCalculatingKey] = useState(false);
  const [choosingViewMode, setChoosingViewMode] = useState(false);
  const [choosingLayout, setChoosingLayout] = useState(false);
  /** The text size at which the song fits on the page, null if it's too long, or undefined before that's known */
  const [fittedFontSize, setFittedFontSize] = useState<number | null | undefined>(undefined);
  const [pinching, setPinching] = useState(false);
  const [exporting, setExporting] = useState(false);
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
  const customization = prefs.simplifyCustom && isPlus ? prefs.chordCustomization : null;
  const simplify = useMemo(() => effectiveProfile(prefs.simplifyLevel, customization), [prefs.simplifyLevel, customization]);
  const shown = useMemo(() => {
    // transposing first, so a simplified chord is spelled like the transposed one
    const transposed = transposeContent(tab.content, transpose, prefs.useFlats);
    return simplify ? simplifyContent(transposed, simplify) : { content: transposed, originals: [] };
  }, [tab.content, transpose, prefs.useFlats, simplify]);
  const unplaced = useMemo(() => parseTabContent(shown.content, shown.originals), [shown]);
  const { sequence, blocks } = useChordSequence(unplaced.blocks);
  const parsed = useMemo(() => ({ chords: unplaced.chords, blocks }), [unplaced, blocks]);
  const viewModes = useMemo(() => availableViewModes(parsed.blocks), [parsed]);
  const viewMode = viewModes.includes(prefs.tabViewMode) ? prefs.tabViewMode : 'Default';
  const shownBlocks = useMemo(() => blocksInMode(viewMode, parsed.blocks), [parsed, viewMode]);
  /** Whether chords are on the screen, to transpose, simplify and pin */
  const hasChords = parsed.chords.length > 0 && viewMode !== 'LyricsOnly';
  const keys = useMemo(
    () => keyChoices(tab.content, tab.tonality, tab.capo, transpose, prefs.useFlats, simplify),
    [tab.content, tab.tonality, tab.capo, transpose, prefs.useFlats, simplify],
  );
  // the chords as written, since simplified ones say less about the key
  const calculator = useMemo(
    () => keyCalculator(tab.content, tab.tonality, tab.capo, transpose, prefs.useFlats),
    [tab.content, tab.tonality, tab.capo, transpose, prefs.useFlats],
  );
  const openKeyCalculator = calculator && (() => setCalculatingKey(true));

  // Tablets get bigger text by default; in landscape, pinned chords go in a rail at the right of the tab.
  const viewport = useViewport();
  const ownFontSize = settings.fontSize ?? defaultFontSize(DEFAULT_FONT_SIZE, viewport.width, viewport.height);
  const fitted = prefs.fitSongOnPage && fittedFontSize ? fittedFontSize : null;
  const fontSize = fitted ?? ownFontSize;
  /** Gives the tab a text size of its own (undefined for the usual one), which stops fitting songs on the page */
  const setFontSize = (size: (current: number) => number | undefined) => {
    updateSettings((s) => ({ fontSize: size(fitted ?? s.fontSize ?? ownFontSize) }));
    if (prefs.fitSongOnPage) updatePrefs({ fitSongOnPage: false });
    setFittedFontSize(undefined);
  };
  const changeFontSize = (delta: number) =>
    setFontSize((current) => Math.min(MAX_FONT_SIZE, Math.max(MIN_FONT_SIZE, Math.round(current) + delta)));
  const phone = usePhone();
  // portrait and landscape each remember whether the chords are pinned
  const landscape = isLandscape(viewport.width, viewport.height);
  const pinned = landscape ? prefs.pinChordsLandscape : prefs.pinChords;
  const toolbar = useRef<HTMLDivElement>(null);
  const article = useRef<HTMLElement>(null);
  const pinsChords = pinned && hasChords;
  const columnsThatFit = mostColumns(useWidestSong(article, phone) - (pinsChords ? NARROWEST_RAIL : 0));
  // columns can't have the pinned chords above them, where they'd take height from each
  const besideColumns = prefs.songColumns !== 'One' && columnsThatFit > 1 ? (isTablet(viewport.width, viewport.height) ? 2 : 1) : 0;
  const railWidth = pinsChords ? chordRailWidth(viewport.width, viewport.height) || besideColumns : 0;
  const stickyHeight = useHeight(toolbar, phone);

  // Casting is a Pro feature, like in the app. While the TV shows the tab, the toolbar drives the TV and the page follows it.
  const choice = chordChoice(prefs, isPlus);
  const { cast, together, problem: castProblem, retry: retryCast } = useTabCast(tab, {
    transpose,
    useFlats: prefs.useFlats,
    simplifyLevel: simplify ? prefs.simplifyLevel : null,
    startLevel: SIMPLIFY_START_LEVEL,
    customization: customization ? JSON.stringify(customization) : undefined,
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
  const smartScroll = useSmartScroll({
    // the chord map shows repeated chords once
    offered: !casting && viewMode !== 'ChordMap',
    isSignedIn: uid !== null,
    scrolling,
    article,
    sticky: toolbar,
    layout: phone,
    sequence,
    capo: tab.capo,
    tab: { tabId: tab.id, transpose, simplified: simplify !== null },
    notation: prefs.chordNotation,
    onChart: openChart,
    onPause: () => setScrolling(false),
  });
  followFrom.current = smartScroll.onChordTap;
  // Space or a page turner's pedal would throw away what was played for the calibration
  const toggleScrolling = () => smartScroll.calibrating || (together ? sendToTv({ type: 'Autoscroll', running: !tvAutoscroll }) : setScrolling((s) => !s));
  const onFontSizeChange = (delta: number) => {
    const tvSize = cast.tv?.fontSizeSp ?? 0;
    if (together && tvSize > 0) sendToTv({ type: 'Zoom', fontSizeSp: tvSize * TV_ZOOM_STEP ** delta });
    else changeFontSize(delta);
  };

  // slower with compact spacing or only some of the tab shown, so the shorter song takes as long
  const shownHeight = useMemo(() => heightRatio(shownBlocks, parsed.blocks, prefs.compactSpacing), [shownBlocks, parsed, prefs.compactSpacing]);
  useAutoscroll(scrolling && !smartScroll.follows, autoscrollPxPerSecond(settings.autoscrollSpeed) * shownHeight, article);
  // while casting they stay: this is the TV's remote
  const bars = useFadingBars(scrolling);
  // Page turner and foot pedal support is a Pro feature, like in the app.
  usePageTurner(isPlus ? prefs.pageTurnerMode : 'off', fontSize, article, toggleScrolling);
  // Moving through the playlist from the keyboard goes with the page turner as a Pro feature; the links are for everyone.
  const playlistShortcut = (step: number) => (isPlus && playlist && order && context && position >= 0 ? playlistEntryUrl(playlist, context.playlistId, order, position + step) : null);
  const canTranspose = viewMode !== 'LyricsOnly';
  useTabShortcuts({
    textBigger: () => onFontSizeChange(1),
    textSmaller: () => onFontSizeChange(-1),
    textReset: () => (together ? sendToTv({ type: 'Zoom', fontSizeSp: DEFAULT_TV_FONT_SIZE_SP }) : setFontSize(() => undefined)),
    // not unseen, while only the lyrics are shown
    transposeUp: () => canTranspose && setTranspose((t) => t + 1),
    transposeDown: () => canTranspose && setTranspose((t) => t - 1),
    toggleAutoscroll: toggleScrolling,
    autoscrollFaster: () => stepScrollSpeed(true),
    autoscrollSlower: () => stepScrollSpeed(false),
    nextSong: playlistShortcut(1),
    previousSong: playlistShortcut(-1),
  });

  const note = useTabNote(tab.id);
  const writingNote = note.draft !== null;
  // autoscroll would take the box away from under the user's typing
  useEffect(() => {
    if (writingNote) setScrolling(false);
  }, [writingNote]);
  // after the content, so a tab is rated once it's been seen; private tabs can't be rated
  const myRating = useMyRating(storedTab, rating, setRating);
  // a declined tab can only be read by its author
  const ratingControl = !isPrivate(tab) && tab.status !== REJECTED && <TabRating summary={rating} mine={myRating} />;
  const actions = useTabActions({ tab: storedTab, uid, transpose, snackbar: phone !== null, feedbackTags: castFeedbackTags(cast, castProblem), onTabChange });
  const reload = useReload(storedTab.id, onTabChange, { settings, transpose, updateSettings, setTranspose });
  const openExport = tab.content.trim() ? () => setExporting(true) : null;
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

  const tagsAndNote = <TagsAndNote tabId={tab.id} note={note} onTagsClick={actions.chooseTags} />;
  const content = (
    <>
      {/* on phones they're with the summary */}
      {!phone && tagsAndNote}
      <SongColumnsView
        article={article}
        sticky={toolbar}
        chosen={prefs.songColumns}
        fit={prefs.fitSongOnPage}
        onFit={setFittedFontSize}
        pinching={pinching}
        fontSize={fontSize}
        fontStyle={prefs.fontStyle}
        blocks={shownBlocks}
        onChord={showChord}
        notation={prefs.chordNotation}
        compact={prefs.compactSpacing}
        following={smartScroll.active}
      />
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
  const simplifyText = hasChords || (simplify && canTranspose) ? simplifyLabel(prefs, isPlus, simplify !== null) : null;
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

  const pinch = usePinchedText(article, fontSize, (size) => setFontSize(() => size), together ? onFontSizeChange : null);
  useTabGestures(article, phone, {
    ...pinch,
    onPinchStart: (target, y) => {
      setPinching(true);
      pinch.onPinchStart(target, y);
    },
    onPinchEnd: () => {
      setPinching(false);
      pinch.onPinchEnd();
    },
    onTap: (event) => {
      bars.reveal();
      smartScroll.onTextTap(event);
    },
    // a swipe to another song would lose the note being written
    songs: !writingNote && playlistPlace ? { next: playlistPlace.next !== null, previous: playlistPlace.previous !== null } : null,
    onSwipe: (to) => {
      const url = playlistPlace?.[to];
      if (url) replacePage(url, to);
    },
  });

  const versionPicker = isPlus && tab.songId ? <VersionPicker tab={tab} uid={uid} phone={phone !== null} /> : null;
  const keyPicker = canTranspose && keys && (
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
  const layoutSettings = (
    <SongLayoutSettings prefs={prefs} mostColumns={columnsThatFit} tooLongToFit={prefs.fitSongOnPage && fittedFontSize === null} onChange={updatePrefs} />
  );
  const dialogs = (
    <>
      {smartScroll.element}
      {choosingLayout && (
        <Modal title="Text and layout" onClose={() => setChoosingLayout(false)}>
          {layoutSettings}
        </Modal>
      )}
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
      {choosingViewMode && (
        <ViewModeDialog
          selected={viewMode}
          available={viewModes}
          onSelect={(tabViewMode) => {
            updatePrefs({ tabViewMode });
            setChoosingViewMode(false);
          }}
          onClose={() => setChoosingViewMode(false)}
        />
      )}
      {exporting && (
        <TabExportDialog tabId={tab.id} content={shown.content} song={tab} notation={prefs.chordNotation} onClose={() => setExporting(false)} />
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
        viewMode={viewModeName(viewMode)}
        onViewMode={() => setChoosingViewMode(true)}
        onExport={openExport}
        onReload={reload}
        versionPicker={versionPicker}
        isPlus={isPlus}
        actions={actions}
        tagsAndNote={tagsAndNote}
        writingNote={writingNote}
        rating={ratingControl}
        place={playlistPlace}
        transposeControl={canTranspose && <TransposeButtons transpose={transpose} onTranspose={setTranspose} compact />}
        castButton={castButton}
        castMessage={castMessage}
        scrolling={together ? tvAutoscroll : scrolling}
        onScrollingChange={setAutoscroll}
        speedSlider={smartScroll.follows ? null : <SpeedSlider speed={settings.autoscrollSpeed} onChange={changeScrollSpeed} />}
        modeToggle={smartScroll.modeToggle}
        calibrating={smartScroll.calibrating}
        textSizeControl={
          <TextSizeButtons fontSize={fontSize} free={together} onChange={onFontSizeChange}>
            {/* the TV's text size isn't in the page's units */}
            {!together && <output>{Math.round(fontSize)}</output>}
          </TextSizeButtons>
        }
        simplifyText={simplifyText}
        onSimplify={openSimplify}
        useFlats={prefs.useFlats}
        onUseFlatsChange={(useFlats) => updatePrefs({ useFlats })}
        layoutSettings={layoutSettings}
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
    <article ref={article} class={bars.hidden ? 'bars-hidden' : undefined} data-wide={prefs.songColumns === 'One' ? undefined : ''} data-tablet={isTablet(viewport.width, viewport.height) ? '' : undefined}>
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
      <TabActions
        actions={actions}
        onKeyCalculator={openKeyCalculator}
        viewMode={viewModeName(viewMode)}
        onViewMode={() => setChoosingViewMode(true)}
        onLayout={() => setChoosingLayout(true)}
        onExport={openExport}
        onReload={reload}
      />

      {/* Pinned chords stick together with the toolbar; otherwise only the toolbar sticks. */}
      <div class={pinnedAbove ? 'tab-controls pinned' : 'tab-controls'} data-covers={pinnedAbove ? '' : undefined}>
        {hasChords && railWidth === 0 && <ChordStrip {...chordStripAbove} />}
        <TabToolbar
          toolbarRef={toolbar}
          onUse={bars.reveal}
          covers={!pinnedAbove && !bars.hidden}
          transpose={transpose}
          onTranspose={canTranspose ? setTranspose : null}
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
          followStatus={smartScroll.statusText}
          modeToggle={smartScroll.modeToggle}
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

/** What feedback says about casting, with the app's names; nothing while not casting. The session's ID is on every report. */
function castFeedbackTags(cast: CastState, problem: CastProblem | null): Record<string, string | undefined> {
  if (cast.status.kind !== 'connecting' && cast.status.kind !== 'connected') return {};
  return { cast_state: cast.status.kind, cast_tv_tab_id: cast.tv?.tabId ?? undefined, cast_problem: problem ?? undefined };
}

/** What the buttons for the author's changes to the tab's review say, with a tooltip where that isn't enough */
const STATUS_BUTTONS: Record<StatusAction, { text: string; title?: string }> = {
  publish: { text: 'Publish' },
  submit: { text: 'Submit for review' },
  takeBack: { text: 'Under review (cancel)', title: 'Make it private again' },
};

/** The buttons under the header, on tablets and computers. */
function TabActions({
  actions,
  onKeyCalculator,
  viewMode,
  onViewMode,
  onLayout,
  onExport,
  onReload,
}: {
  actions: TabActionsState;
  /** Opens the key calculator, or null for a tab without a key or chords */
  onKeyCalculator: (() => void) | null;
  /** What the view mode shown is called */
  viewMode: string;
  /** Opens the choice of view modes */
  onViewMode: () => void;
  /** Opens the choice of columns, spacing and font */
  onLayout: () => void;
  /** Opens the dialog to export the tab to a file, or null for one with nothing in it */
  onExport: (() => void) | null;
  /** Downloads the tab again */
  onReload: () => void;
}) {
  return (
    <div class="tab-actions">
      <button type="button" aria-pressed={actions.favorite} onClick={actions.toggleFavorite}>
        {actions.favorite ? '★ Favorite' : '☆ Favorite'}
      </button>
      <button type="button" onClick={actions.choosePlaylists}>
        Playlists
      </button>
      <button type="button" onClick={actions.share}>
        Share
      </button>
      <button type="button" aria-haspopup="dialog" title="View mode" onClick={onViewMode}>
        {viewMode}
      </button>
      <button type="button" aria-haspopup="dialog" onClick={onLayout}>
        Text and layout
      </button>
      {onKeyCalculator && (
        <button type="button" aria-haspopup="dialog" onClick={onKeyCalculator}>
          Key calculator
        </button>
      )}
      {onExport && (
        <button type="button" aria-haspopup="dialog" onClick={onExport}>
          Export
        </button>
      )}
      {actions.editUrl && (
        <a class="button" href={actions.editUrl}>
          Edit
        </a>
      )}
      {actions.statusActions.map(({ action, run }) => (
        <button key={action} type="button" disabled={actions.statusBusy} onClick={run} title={STATUS_BUTTONS[action].title}>
          {STATUS_BUTTONS[action].text}
        </button>
      ))}
      {actions.contribute && (
        <button type="button" aria-haspopup="dialog" onClick={actions.contribute}>
          Edit tab
        </button>
      )}
      <button type="button" onClick={onReload}>
        Reload
      </button>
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
      <button type="button" aria-label="Smaller text" disabled={!free && fontSize <= MIN_FONT_SIZE} onClick={() => onChange(-1)}>
        A−
      </button>
      {children}
      <button type="button" aria-label="Larger text" disabled={!free && fontSize >= MAX_FONT_SIZE} onClick={() => onChange(1)}>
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
  followStatus,
  modeToggle,
  castButton,
}: {
  toolbarRef: RefObject<HTMLDivElement | null>;
  /** Called whenever it's used, or the keyboard gets to it */
  onUse: () => void;
  /** Whether it sticks over the tab by itself, which a page turner's page leaves out */
  covers: boolean;
  transpose: number;
  /** Transposes, or null while the chords aren't shown */
  onTranspose: ((change: (current: number) => number) => void) | null;
  /** What the simplify button says, or null to leave it out (no chords are shown) */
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
  /** How following the chords goes, shown in place of the speed; null while scrolling at a set speed or not at all */
  followStatus: string | null;
  /** Chooses between following the chords and a set speed, or nothing where the tab can't be followed */
  modeToggle: ComponentChildren;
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
      {onTranspose && <TransposeButtons transpose={transpose} onTranspose={onTranspose} />}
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
        {followStatus === null ? <SpeedSlider speed={scrollSpeed} onChange={onScrollSpeedChange} /> : <span class="follow-status">{followStatus}</span>}
        {modeToggle}
      </div>
      {castButton}
      {canPrint() && (
        <button type="button" class="print" onClick={() => window.print()}>
          Print
        </button>
      )}
    </div>
  );
}

/** About how wide the rail of pinned chords is with one diagram across, with the gap beside it, in px */
const NARROWEST_RAIL = 110;

/** How wide the song in `article` could be with nothing beside it, in px, kept up to date. `layout` changes when it's another element. */
function useWidestSong(article: RefObject<HTMLElement | null>, layout: unknown): number {
  const [width, setWidth] = useState(0);
  useLayoutEffect(() => {
    const main = article.current?.closest('main');
    const page = main?.parentElement;
    if (!main || !page) return;
    const padding = (el: Element) => {
      const { paddingLeft, paddingRight } = getComputedStyle(el);
      return parseFloat(paddingLeft) + parseFloat(paddingRight);
    };
    const measure = () => setWidth(page.clientWidth - padding(page) - padding(main));
    measure();
    const observer = new ResizeObserver(measure);
    observer.observe(page);
    return () => observer.disconnect();
  }, [layout]);
  return width;
}

/**
 * Downloads a tab again when called, and says how it went. As in the app, that puts the tab's text size, autoscroll speed and
 * transposition back to their defaults, which can be undone.
 */
function useReload(
  tabId: string,
  onTabChange: (tab: Tab | null) => void,
  view: {
    settings: TabSettings;
    transpose: number;
    updateSettings: (change: (current: TabSettings) => Partial<TabSettings>) => void;
    setTranspose: (change: (current: number) => number) => void;
  },
): () => void {
  const latest = useRef(view);
  latest.current = view;
  const reloading = useRef(false);
  const open = useRef(true);
  const dismiss = useRef<(() => void) | null>(null);
  useEffect(
    () => () => {
      open.current = false;
      // Undo is only for the tab on the screen
      dismiss.current?.();
    },
    [],
  );

  const resetView = (): ReloadReset | null => {
    const { settings, transpose, updateSettings, setTranspose } = latest.current;
    const reset: ReloadReset = {
      fontSize: settings.fontSize ?? null,
      autoscrollSpeed: settings.autoscrollSpeed === DEFAULT_TAB_SETTINGS.autoscrollSpeed ? null : settings.autoscrollSpeed,
      transpose: transpose === 0 ? null : transpose,
    };
    if (reset.fontSize !== null || reset.autoscrollSpeed !== null) {
      updateSettings(() => ({ fontSize: undefined, autoscrollSpeed: DEFAULT_TAB_SETTINGS.autoscrollSpeed }));
    }
    if (reset.transpose !== null) setTranspose(() => 0);
    return Object.values(reset).some((value) => value !== null) ? reset : null;
  };
  const undo = ({ fontSize, autoscrollSpeed, transpose }: ReloadReset) => {
    const { updateSettings, setTranspose } = latest.current;
    updateSettings(() => ({ ...(fontSize !== null && { fontSize }), ...(autoscrollSpeed !== null && { autoscrollSpeed }) }));
    if (transpose !== null) setTranspose(() => transpose);
  };

  return async () => {
    if (reloading.current) return;
    reloading.current = true;
    dismiss.current = showSnackbar('Reloading…');
    try {
      const tab = await refreshTab(tabId);
      if (!open.current) return;
      onTabChange(tab);
      if (!tab) {
        dismiss.current();
        return;
      }
      const reset = resetView();
      dismiss.current = showSnackbar(reloadMessage(reset), reset ? { label: 'Undo', run: () => undo(reset) } : undefined);
    } catch (e) {
      if (!(e instanceof OfflineError)) reportError(e, 'tab.load', { tab_id: tabId });
      if (!open.current) return;
      dismiss.current = showSnackbar(
        e instanceof OfflineError ? "You're offline. Connect to the internet to reload this tab." : "Couldn't load this tab. Check your connection and try again.",
      );
    } finally {
      reloading.current = false;
    }
  };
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
