/**
 * `/tv/cast`: a TV's browser (Silk on Fire TV, Samsung and LG TVs) as a cast receiver for the Android app, for TVs
 * without the Tabs Lite TV app. It shows a code the phone connects with, then shows the tab the phone casts and
 * answers its remote the way the Android TV app does (`TvRemoteEffects.kt`, `TabRemote.kt`). It's rendered on its
 * own, without the site's header, account pages, sync or Google Cast (`main.tsx`).
 */
import { render } from 'preact';
import { useEffect, useMemo, useRef, useState } from 'preact/hooks';
import { answerOffer, type CastConnection } from '../data/castConnection';
import { createPairing, deletePairing, listenForOffer, sendAnswer, type Pairing } from '../data/castPairing';
import { fetchTab } from '../data/tabs';
import { contentPositionAt, EMPTY_TV_STATE, yForContentPosition, type BlockSpan, type CastCommand, type TvState } from '../model/cast';
import { formatCastCode, msUntilRenew } from '../model/castCode';
import { CastReceiver, type OpenTab } from '../model/castReceiver';
import { transposeContent } from '../model/chord';
import { effectiveProfile, simplifyContent } from '../model/chordSimplify';
import { isExpected } from '../model/errors';
import { withDefaults, type Tab } from '../model/tab';
import { parseTabContent } from '../model/tabContent';
import { TAB_LINE_HEIGHT } from '../model/tabLayout';
import {
  autoscrollPxPerSecond,
  clampFontSize,
  DEFAULT_AUTOSCROLL_SPEED,
  DEFAULT_TV_FONT_SIZE_SP,
  normalizeSteps,
  pxPerDp,
  simplifyFromCommand,
  type TvSimplify,
} from '../model/tvView';
import { countMetric, reportError, setReportTags } from '../sentry';
import { TabContentBlocks } from './components/TabContentBlocks';
import { useTitle } from './components/useTitle';

/** How long to wait before trying again after getting a code failed, in ms */
const RETRY_MS = 10_000;
/** The error report tag holding the phone's cast session ID, as in the app */
const SESSION_TAG = 'cast_session';

/** Renders the TV page into `root`, in place of the site */
export function renderTvCastPage(root: HTMLElement): void {
  // TVs are watched in the dark, and the app's TV screens are dark too
  document.documentElement.dataset.theme = 'dark';
  render(<TvCastPage />, root);
}

/** What the page shows */
type Screen =
  | { kind: 'starting' }
  | { kind: 'code'; code: string }
  /** Getting a code failed; it tries again by itself */
  | { kind: 'error' }
  /** A phone sent its offer, and the connection is being made */
  | { kind: 'connecting' }
  | { kind: 'connected'; receiver: CastReceiver };

/** The whole page: the code, then whatever the phone casts */
function TvCastPage() {
  const screen = useCastSessions();
  useTitle('Cast to this TV');
  return <div class="tv-cast">{screen.kind === 'connected' ? <ConnectedScreen receiver={screen.receiver} /> : <CodeScreen screen={screen} />}</div>;
}

/** Shows a code, then each phone's session in turn, until the page closes */
function useCastSessions(): Screen {
  const [screen, setScreen] = useState<Screen>({ kind: 'starting' });
  useEffect(() => {
    const abort = new AbortController();
    void (async () => {
      while (!abort.signal.aborted) {
        try {
          await castSession(setScreen, abort.signal);
        } catch (e) {
          if (abort.signal.aborted) return;
          reportError(e, 'cast.receiver');
          setScreen({ kind: 'error' });
          await sleep(RETRY_MS, abort.signal);
        }
      }
    })();
    return () => abort.abort();
  }, []);
  return screen;
}

/**
 * Shows a new code and, once a phone connects with it, lets the phone cast until it stops or the connection ends.
 * Returns without a session when the code is about to expire, so the next one is shown.
 */
async function castSession(setScreen: (screen: Screen) => void, signal: AbortSignal): Promise<void> {
  const pairing = await createPairing();
  if (signal.aborted) return void deletePairing(pairing.code);
  setScreen({ kind: 'code', code: pairing.code });
  const offer = await waitForOffer(pairing, signal);
  if (offer === null) return void deletePairing(pairing.code);

  setScreen({ kind: 'connecting' });
  let connection: CastConnection | null = null;
  let opened = false;
  let endSession = () => {};
  const ended = new Promise<void>((resolve) => (endSession = resolve));
  const receiver = new CastReceiver(
    (text) => connection?.send(text),
    (session) => setReportTags({ [SESSION_TAG]: session ?? undefined }),
  );
  try {
    connection = await answerOffer(offer, {
      onOpen: () => {
        opened = true;
        countMetric('cast.receiver.session', { outcome: 'success' });
        // the phone has read the answer, and nothing else may connect with this code
        void deletePairing(pairing.code);
        receiver.senderConnected();
        setScreen({ kind: 'connected', receiver });
      },
      onText: (text) => receiver.receive(text),
      onEnd: () => endSession(),
    });
    await sendAnswer(pairing.code, connection.answer);
    // the phone said stop: the TV goes back to its code, as the TV app goes back to its home screen
    receiver.onCommand((command) => command.type === 'Stop' && endSession());
    signal.addEventListener('abort', () => endSession(), { once: true });
    await ended;
  } finally {
    connection?.close();
    receiver.senderDisconnected();
    receiver.dispose();
    if (receiver.sessionId) setReportTags({ [SESSION_TAG]: undefined });
    if (!opened) {
      countMetric('cast.receiver.session', { outcome: 'error' });
      void deletePairing(pairing.code);
    }
  }
}

/** The phone's offer for `pairing`, or null once it's time for a new code (or `signal` aborts) */
function waitForOffer(pairing: Pairing, signal: AbortSignal): Promise<string | null> {
  return new Promise((resolve, reject) => {
    let stop: (() => void) | null = null;
    let done = false;
    const finish = (offer: string | null, error?: unknown) => {
      if (done) return;
      done = true;
      clearTimeout(timer);
      stop?.();
      signal.removeEventListener('abort', onAbort);
      if (error === undefined) resolve(offer);
      else reject(error);
    };
    const onAbort = () => finish(null);
    const timer = setTimeout(() => finish(null), msUntilRenew(pairing.expiresAt, Date.now()));
    signal.addEventListener('abort', onAbort);
    listenForOffer(
      pairing.code,
      (offer) => finish(offer),
      (e) => finish(null, e),
    ).then(
      (unsubscribe) => (done ? unsubscribe() : (stop = unsubscribe)),
      (e) => finish(null, e),
    );
  });
}

/** Resolves after `ms`, or as soon as `signal` aborts */
function sleep(ms: number, signal: AbortSignal): Promise<void> {
  return new Promise((resolve) => {
    const timer = setTimeout(resolve, ms);
    signal.addEventListener('abort', () => {
      clearTimeout(timer);
      resolve();
    });
  });
}

/** The code to connect with, and how */
function CodeScreen({ screen }: { screen: Exclude<Screen, { kind: 'connected' }> }) {
  return (
    <main class="tv-cast-code">
      <h1>
        <img src="/icon.png" alt="" width="64" height="64" />
        Tabs Lite
      </h1>
      {screen.kind === 'code' ? (
        <>
          <p class="tv-cast-code-value" aria-label={`Code ${screen.code.split('').join(' ')}`}>
            {formatCastCode(screen.code)}
          </p>
          <p>On your phone: Cast → Connect with a code</p>
        </>
      ) : screen.kind === 'connecting' ? (
        <p class="status">Connecting…</p>
      ) : screen.kind === 'error' ? (
        <p class="status error">Couldn't get a code. Trying again…</p>
      ) : (
        <p class="status">Getting a code…</p>
      )}
    </main>
  );
}

/** While a phone is connected: the tab it casts, or a note to pick one */
function ConnectedScreen({ receiver }: { receiver: CastReceiver }) {
  const [tabId, setTabId] = useState<string | null>(() => receiver.pendingOpen?.tabId ?? null);
  useEffect(() => receiver.onCommand((command) => command.type === 'OpenTab' && setTabId(command.tabId)), [receiver]);
  useWakeLock();
  if (!tabId) {
    return (
      <main class="tv-cast-code">
        <p>Connected. Open a tab on your phone to show it here.</p>
      </main>
    );
  }
  return <TvTab key={tabId} tabId={tabId} receiver={receiver} />;
}

/** Keeps the TV's screen on while the page shows something, where the browser allows it */
function useWakeLock() {
  useEffect(() => {
    let lock: WakeLockSentinel | undefined;
    let released = false;
    const request = () => {
      if (document.visibilityState !== 'visible') return;
      navigator.wakeLock
        ?.request('screen')
        .then((l) => (released ? void l.release() : (lock = l)))
        .catch(() => {});
    };
    request();
    // the browser lets go of it whenever the page is hidden
    document.addEventListener('visibilitychange', request);
    return () => {
      released = true;
      document.removeEventListener('visibilitychange', request);
      void lock?.release().catch(() => {});
    };
  }, []);
}

/** How the TV shows the tab: what the phone's remote changes */
interface TvViewSettings {
  /** 0 to 11 half steps from how the tab is written */
  transpose: number;
  simplify: TvSimplify | null;
  useFlats: boolean;
  fontSizeSp: number;
  autoscroll: boolean;
  /** The autoscroll slider, 0 to 1 */
  autoscrollSpeed: number;
}

/** How a tab starts on the TV before the phone's OpenTab is applied */
const DEFAULT_VIEW: TvViewSettings = {
  transpose: 0,
  simplify: null,
  useFlats: false,
  fontSizeSp: DEFAULT_TV_FONT_SIZE_SP,
  autoscroll: false,
  autoscrollSpeed: DEFAULT_AUTOSCROLL_SPEED,
};

/** The tab being loaded, shown, or waited for from the phone */
type TabLoad = { kind: 'loading' } | { kind: 'shown'; tab: Tab } | { kind: 'fromPhone' };

/** The tab `tabId` (as the phone names it), shown and scrolled as the phone asks */
function TvTab({ tabId, receiver }: { tabId: string; receiver: CastReceiver }) {
  const [load, setLoad] = useState<TabLoad>({ kind: 'loading' });
  const loadRef = useRef(load);
  loadRef.current = load;
  const [view, setView] = useState<TvViewSettings>(DEFAULT_VIEW);
  const [windowHeight, setWindowHeight] = useState(window.innerHeight);
  const article = useRef<HTMLElement>(null);
  const tab = load.kind === 'shown' ? load.tab : null;
  const scale = pxPerDp(windowHeight);
  const fontPx = view.fontSizeSp * scale;
  useTitle(tab?.songName ?? null);

  useEffect(() => {
    const onResize = () => setWindowHeight(window.innerHeight);
    window.addEventListener('resize', onResize);
    return () => window.removeEventListener('resize', onResize);
  }, []);

  // a tab this TV can't read (a private one) may come from the phone, each time it asks for it
  useEffect(() => {
    let cancelled = false;
    const askPhone = () => {
      if (cancelled) return;
      setLoad((l) => (l.kind === 'shown' ? l : { kind: 'fromPhone' }));
      receiver.requestContent(tabId);
    };
    fetchTab(tabId).then(
      (found) => (cancelled ? undefined : found ? setLoad({ kind: 'shown', tab: found }) : askPhone()),
      (e) => {
        if (!isExpected(e, navigator.onLine)) reportError(e, 'cast.receiver', { tab_id: tabId });
        askPhone();
      },
    );
    const stop = receiver.onCommand((command) => {
      if (command.type === 'ContentFallback' && command.tabId === tabId) {
        setLoad((l) =>
          l.kind === 'shown'
            ? l
            : {
                kind: 'shown',
                tab: withDefaults({
                  id: tabId,
                  songName: command.songName,
                  artistName: command.artistName,
                  type: command.tabType,
                  instrument: command.tabInstrument,
                  tuning: command.tuning ?? '',
                  capo: command.capo,
                  content: command.markup,
                }),
              },
        );
      } else if (command.type === 'OpenTab' && command.tabId === tabId && loadRef.current.kind === 'fromPhone') {
        receiver.requestContent(tabId);
      }
    });
    return () => {
      cancelled = true;
      stop();
    };
  }, [tabId, receiver]);

  // the OpenTab's view settings, once the tab is there (it may have arrived before this view opened, or again later)
  const [, setPendingChanged] = useState(0);
  useEffect(() => receiver.onChange(() => setPendingChanged((n) => n + 1)), [receiver]);
  const open = receiver.pendingOpen;
  useEffect(() => {
    if (!tab || !open || open.tabId !== tabId) return;
    setView((v) => applyOpen(v, open));
    receiver.openApplied(open);
  }, [tab, open, tabId, receiver]);

  /** Where the tab's header and content blocks are on the page, in px from the top of the document */
  const measure = (): { headerTop: number; blocks: BlockSpan[] } | null => {
    const el = article.current;
    if (!el) return null;
    const scrollY = window.scrollY;
    const blocks: BlockSpan[] = [];
    el.querySelectorAll<HTMLElement>('.cast-content > .block').forEach((block, i) => {
      const rect = block.getBoundingClientRect();
      blocks.push({ top: rect.top + scrollY, bottom: rect.bottom + scrollY });
      if (i > 0) blocks[i - 1].bottom = blocks[i].top;
    });
    return { headerTop: el.getBoundingClientRect().top + scrollY, blocks };
  };

  // the phone's remote: scrolling here, everything else in the view settings
  const fontPxRef = useRef(fontPx);
  fontPxRef.current = fontPx;
  useEffect(
    () =>
      receiver.onCommand((command) => {
        if (command.type === 'SeekTo') {
          const layout = measure();
          const scrollable = document.documentElement.scrollHeight - window.innerHeight;
          const y = command.position !== undefined && layout ? yForContentPosition(command.position, layout.headerTop, layout.blocks) : null;
          window.scrollTo({ top: y ?? command.percent * scrollable, behavior: 'instant' });
        } else if (command.type === 'ScrollBy') {
          const px = (command.pages ?? 0) * window.innerHeight + (command.lines ?? 0) * fontPxRef.current * TAB_LINE_HEIGHT;
          window.scrollBy({ top: px, behavior: 'smooth' });
        } else {
          setView((v) => applyCommand(v, command));
        }
      }),
    [receiver],
  );

  useAutoscroll(view.autoscroll && tab !== null, autoscrollPxPerSecond(view.autoscrollSpeed, scale));

  const parsed = useMemo(() => {
    if (!tab) return null;
    // transposing first, so a simplified chord is spelled like the transposed one
    const transposed = transposeContent(tab.content, view.transpose, view.useFlats);
    const profile = view.simplify && effectiveProfile(view.simplify.level, view.simplify.customization);
    return parseTabContent(profile ? simplifyContent(transposed, profile) : transposed);
  }, [tab, view.transpose, view.useFlats, view.simplify]);

  // what the TV shows, for the phone; only the view opened last is listened to
  const [screen] = useState(() => receiver.screenOpened());
  useEffect(() => () => screen.close(), [screen]);
  const stateRef = useRef<TvState | null>(null);
  stateRef.current = tab
    ? {
        ...EMPTY_TV_STATE,
        tabId,
        title: tab.songName,
        transpose: view.transpose,
        simplify: view.simplify !== null,
        useFlats: view.useFlats,
        fontSizeSp: view.fontSizeSp,
        autoscroll: view.autoscroll,
        autoscrollSpeed: view.autoscrollSpeed,
      }
    : null;
  const publish = () => {
    const base = stateRef.current;
    if (!base) return;
    const layout = measure();
    const scrollable = document.documentElement.scrollHeight - window.innerHeight;
    const progress = scrollable > 0 ? Math.min(1, Math.max(0, window.scrollY / scrollable)) : 0;
    const position = layout && contentPositionAt(window.scrollY, layout.headerTop, layout.blocks);
    // a hundredth of the tab is plenty for a progress bar, and of a block for the phone to follow
    screen.publish({ ...base, progress: round2(progress), position: position === null ? null : round2(position) });
  };
  const publishRef = useRef(publish);
  publishRef.current = publish;
  useEffect(() => {
    const onScroll = () => publishRef.current();
    window.addEventListener('scroll', onScroll, { passive: true });
    window.addEventListener('resize', onScroll);
    return () => {
      window.removeEventListener('scroll', onScroll);
      window.removeEventListener('resize', onScroll);
    };
  }, []);
  useEffect(() => publish(), [tab, view, fontPx]);

  if (load.kind !== 'shown' || !parsed || !tab) {
    return (
      <main class="tv-cast-code">
        <p class="status">{load.kind === 'fromPhone' ? 'Getting the tab from your phone…' : 'Loading…'}</p>
      </main>
    );
  }
  const details = [tab.capo > 0 ? `Capo ${tab.capo}` : '', tab.tuning && tab.tuning !== 'E A D G B E' ? `Tuning ${tab.tuning}` : ''].filter(Boolean);
  return (
    <article ref={article} class="tv-cast-tab" style={{ fontSize: `${fontPx}px` }}>
      <header>
        <h1>{tab.songName}</h1>
        <p class="status">
          {tab.artistName}
          {details.length > 0 && ` · ${details.join(' · ')}`}
        </p>
      </header>
      <TabContentBlocks blocks={parsed.blocks} onChord={() => {}} fontSize={fontPx} class="cast-content" />
    </article>
  );
}

/** `view` with an OpenTab's settings applied, as the app's `onRemoteOpen` does */
function applyOpen(view: TvViewSettings, open: OpenTab): TvViewSettings {
  const transposed = applyCommand(view, { type: 'Transpose', steps: open.transpose ?? 0 });
  const simplified = applyCommand(transposed, { type: 'Simplify', enabled: open.simplify ?? false, level: open.simplifyLevel, customization: open.simplifyCustomization });
  return open.useFlats === undefined ? simplified : applyCommand(simplified, { type: 'UseFlats', enabled: open.useFlats });
}

/** `view` with `command` applied; each command says the value to show, so one that arrives twice does no harm */
function applyCommand(view: TvViewSettings, command: CastCommand): TvViewSettings {
  switch (command.type) {
    case 'Transpose':
      return { ...view, transpose: normalizeSteps(command.steps) };
    case 'Simplify':
      return { ...view, simplify: simplifyFromCommand(command.enabled, command.level, command.customization) };
    case 'UseFlats':
      return { ...view, useFlats: command.enabled };
    case 'Autoscroll':
      return {
        ...view,
        autoscroll: command.running ?? view.autoscroll,
        autoscrollSpeed: command.speed === undefined ? view.autoscrollSpeed : Math.min(1, Math.max(0, command.speed)),
      };
    case 'Zoom':
      return { ...view, fontSizeSp: clampFontSize(command.fontSizeSp) };
    default:
      return view;
  }
}

/** `value` to two decimal places */
function round2(value: number): number {
  return Math.round(value * 100) / 100;
}

/** Scrolls the window at `pxPerSecond` while `active`; it stays on at the end of the tab, as on the TV app */
function useAutoscroll(active: boolean, pxPerSecond: number) {
  const speed = useRef(pxPerSecond);
  speed.current = pxPerSecond;
  useEffect(() => {
    if (!active) return;
    let frame = 0;
    let last = performance.now();
    let carry = 0; // sub-pixel distance not scrolled yet
    const step = (now: number) => {
      carry += ((now - last) / 1000) * speed.current;
      last = now;
      const px = Math.floor(carry);
      if (px > 0) {
        carry -= px;
        window.scrollBy(0, px);
      }
      frame = requestAnimationFrame(step);
    };
    frame = requestAnimationFrame(step);
    return () => cancelAnimationFrame(frame);
  }, [active]);
}
