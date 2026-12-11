import { useEffect, useMemo, useRef, useState } from 'preact/hooks';
import { countMetric, failureOutcome, recordMetric, reportError, type Outcome } from '../sentry';
import { fetchMyRating, rateTab } from '../data/ratings';
import { fetchMyNote, saveMyNote } from '../data/notes';
import { MAX_NOTE_LENGTH, normalizeNote } from '../model/note';
import { cacheTab, fetchTab, normalizeTabId, OfflineError, RESTRICTED_STATUSES, type Tab } from '../data/tabs';
import { InviteError, joinTab } from '../account/sharing';
import { setOwnTabStatus } from '../data/create';
import { canEditDirectly, isAuthor, isPrivate, isSecret, PENDING, PRIVATE } from '../model/sharing';
import { navigate } from '../router';
import { JoinInvite } from './components/JoinInvite';
import { MembersIcon, TabShareDialog } from './components/Sharing';
import { normalizeTranspose, transposeContent } from '../model/chord';
import { effectiveProfile, simplifyContent } from '../model/chordSimplify';
import { SimplifyChordsDialog, simplifyLabel } from './components/SimplifyChordsDialog';
import { pageTurnerAction } from '../model/pageTurner';
import { isApplePlatform, tabShortcut, TYPING_SELECTOR } from '../model/shortcuts';
import { ratingSummary } from '../model/rating';
import { ratingChange, votesBucket } from '../model/usage';
import { tabOpenContext } from '../usage';
import { FAVORITES_ID, getPlaylist, isFavorite, setEntryTranspose, toggleFavorite, updatePlaylist } from '../model/playlists';
import { useAccount, whenAccountReady } from '../account/account';
import { artistUrl } from '../data/songs';
import { updateLibrary, useLibrary } from '../store/library';
import { AddToPlaylistDialog } from './components/AddToPlaylistDialog';
import { useLocalOnlyGuard } from './components/LocalOnly';
import { parseTabContent } from '../model/tabContent';
import {
  DEFAULT_FONT_SIZE,
  loadPreferences,
  loadTabSettings,
  savePreferences,
  saveTabSettings,
  type Preferences,
  type TabSettings,
} from '../store/settings';
import { chordChoice } from '../model/chordInstruments';
import { ChordDialog } from './components/ChordDialog';
import { ChordStrip } from './components/ChordStrip';
import { TabContentBlocks } from './components/TabContentBlocks';
import { TabColumns } from './components/TabColumns';
import { defaultFontSize, pageTurnTarget, showChordRail, tabColumnCount } from '../model/tabColumns';
import { TabDescription } from './components/TabDescription';
import { createTabUrl, editTabUrl, suggestFixUrl } from './CreateTabPage';

type State =
  | { kind: 'loading' }
  | { kind: 'notFound' }
  | { kind: 'offline' }
  | { kind: 'error'; message: string }
  /** Opened with an invite to a private tab this account can't read yet */
  | { kind: 'invite'; secret: string }
  | { kind: 'loaded'; tab: Tab };

/** Where the tab was opened from, when it's part of a playlist (?playlist=<id>&i=<index>). */
export interface PlaylistContext {
  playlistId: string;
  index: number;
}

/** The tab page's URL without its invite, once the invite has been used (or isn't needed). */
function dropInvite() {
  const url = new URL(location.href);
  if (!url.searchParams.has('invite')) return;
  url.searchParams.delete('invite');
  navigate(url.pathname + url.search + url.hash, true);
}

export function TabPage({ tabId, context, invite }: { tabId: string; context?: PlaylistContext; invite?: string }) {
  const [state, setState] = useState<State>({ kind: 'loading' });
  const { user } = useAccount();
  const uid = user?.uid ?? null;
  const secret = invite && isSecret(invite) ? invite : null;
  // Signing in may make a missing tab readable, and signing out hides private ones: load it again then.
  const [reload, setReload] = useState(0);
  const lastUid = useRef(uid);
  useEffect(() => {
    if (uid === lastUid.current) return;
    lastUid.current = uid;
    if (state.kind !== 'loaded' || RESTRICTED_STATUSES.includes(state.tab.status)) setReload((n) => n + 1);
  }, [uid]);

  // the first load is the tab being opened; later ones (signing in or out) aren't
  const opening = useMemo(() => tabOpenContext(tabId, context?.playlistId ?? null), [tabId]);
  const openReported = useRef(false);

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
        setState(tab ? { kind: 'loaded', tab } : secret ? { kind: 'invite', secret } : { kind: 'notFound' });
      })
      .catch((e: unknown) => {
        loaded(e instanceof OfflineError ? 'offline' : failureOutcome(e));
        if (!(e instanceof OfflineError)) reportError(e, 'tab.load', { tab_id: tabId });
        if (!cancelled) setState(e instanceof OfflineError ? { kind: 'offline' } : { kind: 'error', message: String(e) });
      });
    return () => {
      cancelled = true;
    };
  }, [tabId, secret, reload]);

  useEffect(() => {
    if (state.kind === 'loaded') document.title = `${state.tab.songName} by ${state.tab.artistName} · Tabs Lite`;
  }, [state]);

  switch (state.kind) {
    case 'loading':
      return <p class="status">Loading…</p>;
    case 'notFound':
      return (
        <p class="status">
          This tab couldn't be found.{uid ? ' If it was a private tab someone shared with you, they may have removed your access.' : ''}
        </p>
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
        <p class="status">
          This tab isn't saved on this device yet. Connect to the internet to open it. Tabs in your favorites and playlists are saved
          automatically.
        </p>
      );
    case 'error':
      return <p class="status error">Couldn't load this tab: {state.message}</p>;
    case 'loaded':
      return (
        <TabView
          key={state.tab.id}
          tab={state.tab}
          context={context}
          onTabChange={(tab) => setState(tab ? { kind: 'loaded', tab } : { kind: 'notFound' })}
        />
      );
  }
}

const MIN_FONT = 10;
const MAX_FONT = 28;
const MIN_SPEED = 1;
const MAX_SPEED = 10;

/** Autoscroll speed slider value → pixels per second (gentle at the low end). */
const pixelsPerSecond = (speed: number) => 4 * 1.4 ** speed;

function TabView({ tab, context, onTabChange }: { tab: Tab; context?: PlaylistContext; onTabChange: (tab: Tab | null) => void }) {
  const [sharingPrivately, setSharingPrivately] = useState(false);
  const [statusBusy, setStatusBusy] = useState(false);
  const [statusError, setStatusError] = useState('');
  const [settings, setSettings] = useState<TabSettings>(() => loadTabSettings(tab.id));
  const [prefs, setPrefs] = useState<Preferences>(loadPreferences);
  const [openChord, setOpenChord] = useState<string | null>(null);
  const [scrolling, setScrolling] = useState(false);
  const [addingToPlaylist, setAddingToPlaylist] = useState(false);
  const [simplifying, setSimplifying] = useState(false);
  const [shareMessage, setShareMessage] = useState('');
  const library = useLibrary();
  const favorite = isFavorite(library, tab.id);
  const localOnly = useLocalOnlyGuard();
  const toggleFavoriteTab = () => updateLibrary((lib) => toggleFavorite(lib, tab.id, transpose));

  // Opened from a playlist: the entry's transpose applies, like the app's playlist entries.
  const playlist = context ? getPlaylist(library, context.playlistId) : undefined;
  const entry = playlist?.entries[context!.index]?.tabId === tab.id ? playlist.entries[context!.index] : undefined;
  const transpose = entry ? entry.transpose : settings.transpose;
  const setTranspose = (change: (current: number) => number) => {
    if (entry && context) {
      updateLibrary((lib) =>
        updatePlaylist(lib, context.playlistId, (p) => setEntryTranspose(p, context.index, normalizeTranspose(change(p.entries[context.index]?.transpose ?? 0)))),
      );
    } else {
      updateSettings((s) => ({ transpose: normalizeTranspose(change(s.transpose)) }));
    }
  };

  // Functional updates so quick repeated clicks build on each other instead of on a stale render.
  const updateSettings = (change: (current: TabSettings) => Partial<TabSettings>) =>
    setSettings((current) => {
      const next = { ...current, ...change(current) };
      saveTabSettings(tab.id, next);
      return next;
    });
  const updatePrefs = (change: (current: Preferences) => Partial<Preferences>) =>
    setPrefs((current) => {
      const next = { ...current, ...change(current) };
      savePreferences(next);
      return next;
    });

  // Customizing which chords simplifying keeps is a Pro feature, like page turner support.
  const { isPlus } = useAccount();
  const simplify = effectiveProfile(prefs.simplifyLevel, prefs.simplifyCustom && isPlus ? prefs.chordCustomization : null);
  const parsed = useMemo(() => {
    // transposing first, so a simplified chord is spelled like the transposed one
    const transposed = transposeContent(tab.content, transpose, prefs.useFlats);
    return parseTabContent(simplify ? simplifyContent(transposed, simplify) : transposed);
  }, [tab.content, transpose, prefs.useFlats, prefs.simplifyLevel, prefs.simplifyCustom, prefs.chordCustomization, isPlus]);

  // Tablets get bigger text by default, and two columns and a chord rail when there's room.
  const viewport = useViewport();
  const fontSize = settings.fontSize ?? defaultFontSize(DEFAULT_FONT_SIZE, viewport.width, viewport.height);
  const columns = tabColumnCount(prefs.tabColumns, viewport.width, viewport.height);
  const chordRail = parsed.chords.length > 0 && showChordRail(columns, viewport.width, viewport.height);
  const toolbar = useRef<HTMLDivElement>(null);
  const stickyHeight = useHeight(toolbar);
  const pages = useRef<HTMLElement[]>([]);
  /** In columns, where a page turn scrolls to: the next or previous page's top, under the sticky toolbar. */
  const pageTurn = (direction: 'forward' | 'back') =>
    columns > 1
      ? pageTurnTarget(
          pages.current.map((page) => Math.round(page.getBoundingClientRect().top + window.scrollY - stickyHeight)),
          window.scrollY,
          direction,
        )
      : null;

  useAutoscroll(scrolling, pixelsPerSecond(settings.scrollSpeed), () => setScrolling(false));
  // Page turner and foot pedal support is a Pro feature, like in the app.
  usePageTurner(isPlus ? prefs.pageTurnerMode : 'off', fontSize, () => setScrolling((s) => !s), pageTurn);
  // Moving through the playlist from the keyboard goes with the page turner as a Pro feature; the links are for everyone.
  const playlistIndex = entry && context ? context.index : -1;
  const songUrl = (i: number) =>
    isPlus && playlist && context && i >= 0 && i < playlist.entries.length
      ? `/tab/${encodeURIComponent(playlist.entries[i].tabId)}?playlist=${encodeURIComponent(context.playlistId)}&i=${i}`
      : null;
  useTabShortcuts({
    textBigger: () => updateSettings((s) => ({ fontSize: Math.min(MAX_FONT, (s.fontSize ?? fontSize) + 1) })),
    textSmaller: () => updateSettings((s) => ({ fontSize: Math.max(MIN_FONT, (s.fontSize ?? fontSize) - 1) })),
    transposeUp: () => setTranspose((t) => t + 1),
    transposeDown: () => setTranspose((t) => t - 1),
    toggleAutoscroll: () => setScrolling((s) => !s),
    nextSong: playlistIndex >= 0 ? songUrl(playlistIndex + 1) : null,
    previousSong: playlistIndex >= 0 ? songUrl(playlistIndex - 1) : null,
  });

  const { user } = useAccount();
  const uid = user?.uid ?? null;
  const privateTab = isPrivate(tab);
  const mine = isAuthor(tab, uid);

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
    const url = `${location.origin}/tab/${encodeURIComponent(tab.id)}`;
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

  const details = [
    tab.type,
    tab.capo > 0 ? `Capo ${tab.capo}` : 'No capo',
    tab.tuning && `Tuning: ${tab.tuning}`,
    tab.tonality && `Key: ${tab.tonality}`,
  ].filter(Boolean);

  // in the side rail, pinned chords stick on their own, beside the tab
  const pinChords = prefs.pinChords && parsed.chords.length > 0 && !chordRail;
  const transposeLabel =transpose > 0 ? `+${transpose}` : String(transpose);

  const content = (
    <>
      <TabNote tabId={tab.id} />
      <div class={columns > 1 ? 'tab-content columns' : 'tab-content'} style={{ fontSize: `${fontSize}px` }}>
        {columns > 1 ? (
          <TabColumns
            blocks={parsed.blocks}
            columns={columns}
            pageHeight={viewport.height - stickyHeight}
            fontSize={fontSize}
            onChord={setOpenChord}
            notation={prefs.chordNotation}
            pagesRef={pages}
          />
        ) : (
          <TabContentBlocks blocks={parsed.blocks} onChord={setOpenChord} notation={prefs.chordNotation} />
        )}
      </div>
    </>
  );

  return (
    <article class={columns > 1 || chordRail ? 'tab-wide' : undefined}>
      <header class="tab-header">
        <h1>
          {tab.songName}
          {tab.version > 1 && <span class="version"> (ver {tab.version})</span>}
        </h1>
        {isPlus ? (
          <p class="artist">
            <a href={artistUrl(tab.artistId, tab.artistName)}>{tab.artistName}</a>
            {tab.songId && (
              <>
                {' · '}
                <a href={`/song/${encodeURIComponent(tab.songId)}`}>Other versions</a>
              </>
            )}
          </p>
        ) : (
          <p class="artist">{tab.artistName}</p>
        )}
        {(privateTab || (mine && tab.status === PENDING)) && (
          <p class="tab-status">
            {privateTab ? (
              <span class="private-badge">🔒 Private</span>
            ) : (
              <span class="pending-badge">Waiting for review</span>
            )}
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

      <div class="tab-actions">
        <button
          type="button"
          aria-pressed={favorite}
          onClick={() => (favorite ? toggleFavoriteTab() : localOnly.guard(toggleFavoriteTab))}
        >
          {favorite ? '★ Favorite' : '☆ Favorite'}
        </button>
        <button type="button" onClick={() => localOnly.guard(() => setAddingToPlaylist(true))}>
          + Playlist
        </button>
        <button type="button" onClick={share}>
          Share
        </button>
        {tab.songId && canEditDirectly(tab, uid) && (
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
        {tab.songId && !canEditDirectly(tab, uid) && !privateTab && (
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
        )}
        {shareMessage && <span class="status">{shareMessage}</span>}
        {statusError && <span class="status error">{statusError}</span>}
      </div>

      {/* Pinned chords stick together with the toolbar; otherwise only the toolbar sticks. */}
      <div class={pinChords ? 'tab-controls pinned' : 'tab-controls'}>
        {parsed.chords.length > 0 && !chordRail && (
          <ChordStrip
            chords={parsed.chords}
            choice={chordChoice(prefs, isPlus)}
            useFlats={prefs.useFlats}
            notation={prefs.chordNotation}
            pinned={prefs.pinChords}
            onPinnedChange={(pinned) => updatePrefs(() => ({ pinChords: pinned }))}
            onChord={setOpenChord}
          />
        )}
        <div ref={toolbar} class="toolbar" role="toolbar" aria-label="Tab controls">
          <div class="group" role="group" aria-label="Transpose">
            <button
              type="button"
              aria-label="Transpose down"
              onClick={() => setTranspose((t) => t - 1)}
            >
              −
            </button>
            <button
              type="button"
              class="value"
              title="Reset transpose"
              disabled={transpose === 0}
              onClick={() => setTranspose(() => 0)}
            >
              <span class="wide-only">Transpose </span>
              {transposeLabel}
            </button>
            <button
              type="button"
              aria-label="Transpose up"
              onClick={() => setTranspose((t) => t + 1)}
            >
              +
            </button>
          </div>
          {parsed.chords.length > 0 || simplify ? (
            <button type="button" title="Simplify chords" aria-pressed={simplify !== null} onClick={() => setSimplifying(true)}>
              {simplifyLabel(prefs, isPlus, simplify !== null)}
            </button>
          ) : null}
          <button
            type="button"
            aria-pressed={prefs.useFlats}
            title="Use flats instead of sharps"
            onClick={() => updatePrefs((p) => ({ useFlats: !p.useFlats }))}
          >
            {prefs.useFlats ? '♭' : '♯'}
          </button>
          <div class="group" role="group" aria-label="Text size">
            <button
              type="button"
              aria-label="Smaller text"
              disabled={fontSize <= MIN_FONT}
              onClick={() => updateSettings((s) => ({ fontSize: Math.max(MIN_FONT, (s.fontSize ?? fontSize) - 1) }))}
            >
              A−
            </button>
            <button
              type="button"
              aria-label="Larger text"
              disabled={fontSize >= MAX_FONT}
              onClick={() => updateSettings((s) => ({ fontSize: Math.min(MAX_FONT, (s.fontSize ?? fontSize) + 1) }))}
            >
              A+
            </button>
          </div>
          <div class="group" role="group" aria-label="Autoscroll">
            <button type="button" aria-pressed={scrolling} onClick={() => setScrolling(!scrolling)}>
              {scrolling ? '❚❚ Pause' : '▶ Scroll'}
            </button>
            <input
              type="range"
              min={MIN_SPEED}
              max={MAX_SPEED}
              value={settings.scrollSpeed}
              aria-label="Autoscroll speed"
              onInput={(e) => {
                const scrollSpeed = Number(e.currentTarget.value);
                updateSettings(() => ({ scrollSpeed }));
              }}
            />
          </div>
          <button type="button" class="print" onClick={() => window.print()}>
            Print
          </button>
        </div>
      </div>

      {chordRail ? (
        <div class="tab-body">
          <div class="tab-main">{content}</div>
          <aside class={prefs.pinChords ? 'chord-rail-wrapper pinned' : 'chord-rail-wrapper'} style={{ '--tab-sticky-top': `${stickyHeight}px` }}>
            <ChordStrip
              chords={parsed.chords}
              choice={chordChoice(prefs, isPlus)}
              useFlats={prefs.useFlats}
              notation={prefs.chordNotation}
              pinned={prefs.pinChords}
              onPinnedChange={(pinned) => updatePrefs(() => ({ pinChords: pinned }))}
              onChord={setOpenChord}
              rail
            />
          </aside>
        </div>
      ) : (
        content
      )}

      {/* rate the tab once you've seen all of it */}
      {/* private tabs can't be rated */}
      {!privateTab && <TabRating tab={tab} />}

      {playlist && context && entry && <PlaylistNavigation playlistId={context.playlistId} index={context.index} />}

      {simplifying && (
        <SimplifyChordsDialog prefs={prefs} isPlus={isPlus} onChange={(change) => updatePrefs(() => change)} onClose={() => setSimplifying(false)} />
      )}

      {addingToPlaylist && (
        <AddToPlaylistDialog tabId={tab.id} transpose={transpose} isPrivate={privateTab} onClose={() => setAddingToPlaylist(false)} />
      )}
      {sharingPrivately && <TabShareDialog tab={tab} onClose={() => setSharingPrivately(false)} onChange={onTabChange} />}
      {localOnly.dialog}

      {openChord && (
        <ChordDialog
          chord={openChord}
          choice={chordChoice(prefs, isPlus)}
          chordTunings={prefs.chordTunings}
          isPlus={isPlus}
          useFlats={prefs.useFlats}
          notation={prefs.chordNotation}
          onChoiceChange={(change) => updatePrefs(() => change)}
          onClose={() => setOpenChord(null)}
        />
      )}
    </article>
  );
}

/**
 * The tab's shared rating, and stars to give it your own. Anyone signed in can rate (not just Pro),
 * like in the app; the backend's `rateTab` does the math and returns the new rating.
 */
function TabRating({ tab }: { tab: Tab }) {
  const { ready, user } = useAccount();
  const uid = user?.uid ?? null;
  const [summary, setSummary] = useState({ rating: tab.rating, votes: tab.votes });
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
      setSummary({ rating: result.rating, votes: result.votes });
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
        ready && <a href="/account">Sign in to rate</a>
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
  const [note, setNote] = useState<string | null>(null);
  const [draft, setDraft] = useState<string | null>(null); // the editor's text while it's open
  const [error, setError] = useState('');
  // Set once the user saves, so a slower load of their earlier note doesn't overwrite it.
  const savedRef = useRef(false);

  useEffect(() => {
    setNote(null);
    setDraft(null);
    setError('');
    savedRef.current = false;
    if (!uid) return;
    let cancelled = false;
    fetchMyNote(uid, tabId)
      .then((text) => {
        if (!cancelled && !savedRef.current) setNote(text);
      })
      .catch((e: unknown) => console.warn("Couldn't load your note", e));
    return () => {
      cancelled = true;
    };
  }, [uid, tabId]);

  const save = async (text: string) => {
    if (!uid) return;
    const previous = note;
    savedRef.current = true;
    setNote(normalizeNote(text));
    setDraft(null);
    setError('');
    try {
      setNote(await saveMyNote(uid, tabId, text));
    } catch (e) {
      console.warn("Couldn't save the note", e);
      setNote(previous);
      setError("Couldn't save your note. Please try again.");
    }
  };

  if (!ready) return null;
  if (!uid) {
    return (
      <div class="tab-note">
        <a href="/account">Sign in to add a note</a>
      </div>
    );
  }
  if (draft !== null) {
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
        <div class="actions">
          {note !== null && (
            <button type="button" onClick={() => void save('')}>
              Delete
            </button>
          )}
          <button type="button" onClick={() => setDraft(null)}>
            Cancel
          </button>
          <button type="submit" class="primary">
            Save
          </button>
        </div>
      </form>
    );
  }
  return (
    <div class="tab-note">
      {note !== null ? (
        <>
          <span class="label">Your note</span>
          <p class="text">{note}</p>
          <button type="button" onClick={() => setDraft(note)}>
            Edit note
          </button>
        </>
      ) : (
        <button type="button" onClick={() => setDraft('')}>
          Add note
        </button>
      )}
      {error && <span class="status error">{error}</span>}
    </div>
  );
}

/** Previous/next links through the playlist the tab was opened from. */
function PlaylistNavigation({ playlistId, index }: { playlistId: string; index: number }) {
  const library = useLibrary();
  const playlist = getPlaylist(library, playlistId);
  if (!playlist) return null;
  const href = (i: number) => `/tab/${encodeURIComponent(playlist.entries[i].tabId)}?playlist=${encodeURIComponent(playlistId)}&i=${i}`;
  const name = playlistId === FAVORITES_ID ? 'Favorites' : playlist.title || 'Playlist';
  return (
    <nav class="playlist-nav" aria-label="Playlist">
      {index > 0 ? (
        <a class="button" href={href(index - 1)} rel="prev">
          ‹ Previous
        </a>
      ) : (
        <span />
      )}
      <a href={`/playlist/${encodeURIComponent(playlistId)}`}>
        {name} · {index + 1} of {playlist.entries.length}
      </a>
      {index < playlist.entries.length - 1 ? (
        <a class="button" href={href(index + 1)} rel="next">
          Next ›
        </a>
      ) : (
        <span />
      )}
    </nav>
  );
}

/** Keyboard and Bluetooth page-turner control, following the page turner setting. */
function usePageTurner(
  mode: Preferences['pageTurnerMode'],
  fontSize: number,
  toggleAutoscroll: () => void,
  /** Where scrolling a page goes instead, in columns (the next or previous page's top), or null */
  pageTurn: (direction: 'forward' | 'back') => number | null,
) {
  const toggleRef = useRef(toggleAutoscroll);
  toggleRef.current = toggleAutoscroll;
  const pageTurnRef = useRef(pageTurn);
  pageTurnRef.current = pageTurn;
  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.defaultPrevented || event.ctrlKey || event.metaKey || event.altKey) return;
      const target = event.target as HTMLElement | null;
      if (target?.closest('input, textarea, select, button, a, dialog, [contenteditable]')) return;
      const action = pageTurnerAction(event.key, event.repeat, mode, window.innerHeight, fontSize * 2.8);
      if (!action) return;
      event.preventDefault();
      if (action.kind === 'toggleAutoscroll') {
        toggleRef.current();
        return;
      }
      const page = mode === 'pageDown' && action.by ? pageTurnRef.current(action.by > 0 ? 'forward' : 'back') : null;
      if (page !== null) window.scrollTo({ top: page, behavior: 'smooth' });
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
        navigate(url);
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

/** Scrolls the window while `active`, keeping the screen awake where the browser allows it. */
function useAutoscroll(active: boolean, speed: number, onEnd: () => void) {
  const speedRef = useRef(speed);
  speedRef.current = speed;
  const onEndRef = useRef(onEnd);
  onEndRef.current = onEnd;

  useEffect(() => {
    if (!active) return;
    let frame = 0;
    let last = performance.now();
    let carry = 0; // sub-pixel distance not scrolled yet
    let wakeLock: WakeLockSentinel | undefined;
    navigator.wakeLock
      ?.request('screen')
      .then((lock) => (wakeLock = lock))
      .catch(() => {});

    const step = (now: number) => {
      carry += ((now - last) / 1000) * speedRef.current;
      last = now;
      const px = Math.floor(carry);
      if (px > 0) {
        carry -= px;
        window.scrollBy(0, px);
      }
      const atBottom = window.innerHeight + window.scrollY >= document.documentElement.scrollHeight - 1;
      if (atBottom) onEndRef.current();
      else frame = requestAnimationFrame(step);
    };
    frame = requestAnimationFrame(step);

    return () => {
      cancelAnimationFrame(frame);
      wakeLock?.release().catch(() => {});
    };
  }, [active]);
}
