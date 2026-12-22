import type { RefObject } from 'preact';
import { useEffect, useRef, useState } from 'preact/hooks';
import { getCast, onTvMessage, seekTv, sendContentToTv, sendToTv, subscribeCast, useCast, type CastState } from '../../data/cast';
import { CastScrollFollower, contentPositionAt, yForContentPosition, type BlockSpan, type CastCommand, type TvState } from '../../model/cast';
import type { Tab } from '../../model/tab';
import { countMetric } from '../../sentry';

/** How many times to ask the TV to open the tab: the TV app may still be starting, as Cast launches it */
const OPEN_ATTEMPTS = 10;
/** How long to wait for the TV to show the tab after asking, in ms */
const OPEN_WAIT_MS = 3_000;
/** How long to wait for the TV's first state after connecting, to see whether it shows this tab already, in ms */
const TV_STATE_WAIT_MS = 1_000;
/** How long the page must be still before the user's scrolling has ended, in ms */
const SCROLL_REST_MS = 150;
/** How long the page takes to close most of the gap to where the TV is, in ms: quick, but smooth between the TV's updates */
const FOLLOW_TIME_CONSTANT_MS = 80;

/** Why the tab isn't shown on the TV */
export type CastProblem =
  /** Cast opened the receiver page, so the TV doesn't have the Tabs Lite app */
  | 'appMissing'
  /** The TV never said it shows the tab */
  | 'notShown'
  /** The TV can't load it (a private tab) and it's too long for a Cast message */
  | 'tooLong';

/** How the tab page casts, for its toolbar */
export interface TabCast {
  cast: CastState;
  /** Whether the TV shows this tab, so the toolbar's controls drive it and the page scrolls along with it */
  together: boolean;
  problem: CastProblem | null;
  /** Asks the TV to show the tab again, after a problem */
  retry: () => void;
}

/** The view settings the TV opens the tab with, as the page shows it */
export interface CastView {
  /** Half steps */
  transpose: number;
  useFlats: boolean;
  /** How far chords are simplified, or null when they aren't */
  simplifyLevel: number | null;
  /** The level the TV starts at if simplifying is turned on there */
  startLevel: number;
  /** The Pro customization of what simplifying keeps, as JSON, or undefined without one */
  customization: string | undefined;
  /** The chord instrument's Firestore ID; undefined for piano */
  instrument: string | undefined;
  /** The notes of its tuning; undefined for piano */
  tuning: string | undefined;
}

/**
 * While casting, shows `tab` on the TV, answers the TV's requests for its content and keeps the TV's view settings
 * in step with `view`. The TV is authoritative for scrolling: once it shows the tab the page scrolls along with it,
 * and scrolling the page moves the TV (`useCastScrollSync`).
 */
export function useTabCast(tab: Tab, view: CastView): TabCast {
  const cast = useCast();
  const [problem, setProblem] = useState<CastProblem | null>(null);
  const [attempt, setAttempt] = useState(0);
  const problemRef = useRef(problem);
  problemRef.current = problem;
  const viewRef = useRef(view);
  viewRef.current = view;
  const connected = cast.status.kind === 'connected';
  const together = connected && cast.tv?.tabId === tab.id;
  /** The view settings the TV was last given, so only changes since are sent; null before the tab was opened there */
  const sent = useRef<SentView | null>(null);

  useEffect(() => {
    if (!connected) {
      setProblem(null);
      sent.current = null;
      return;
    }
    let cancelled = false;
    const retrying = attempt > 0;
    setProblem(null);
    problemRef.current = null;
    (async () => {
      // after a reload, or coming back to the tab, the TV may show it already
      await waitForCast((s) => s.tv !== null, TV_STATE_WAIT_MS);
      if (cancelled) return;
      const v = viewRef.current;
      if (getCast().tv?.tabId === tab.id && !retrying) {
        sent.current = sentView(v);
        return;
      }
      const open: CastCommand = {
        type: 'OpenTab',
        tabId: tab.id,
        transpose: steps(v.transpose),
        instrument: v.instrument,
        tuning: v.tuning,
        simplify: v.simplifyLevel !== null,
        useFlats: v.useFlats,
        simplifyLevel: v.simplifyLevel ?? v.startLevel,
        simplifyCustomization: v.customization,
      };
      for (let i = 0; i < OPEN_ATTEMPTS; i++) {
        if (cancelled || problemRef.current) return;
        sent.current = sentView(v);
        sendToTv(open);
        await waitForCast((s) => s.tv?.tabId === tab.id, OPEN_WAIT_MS, () => cancelled || problemRef.current !== null);
        if (cancelled) return;
        if (getCast().tv?.tabId === tab.id) {
          countMetric('cast.tab', { outcome: 'success' });
          return;
        }
      }
      if (cancelled || problemRef.current) return;
      setProblem('notShown');
      countMetric('cast.tab', { outcome: 'error' });
    })();
    return () => {
      cancelled = true;
    };
  }, [connected, tab.id, attempt]);

  useEffect(
    () =>
      onTvMessage((message) => {
        if (message.type === 'NotInstalled') {
          problemRef.current = 'appMissing';
          setProblem('appMissing');
          countMetric('cast.tab', { outcome: 'unavailable' });
        } else if (message.type === 'NeedsContent' && message.tabId === tab.id) {
          const sent = sendContentToTv({
            type: 'ContentFallback',
            tabId: tab.id,
            markup: tab.content,
            songName: tab.songName,
            artistName: tab.artistName,
            tabType: tab.type,
            tabInstrument: tab.instrument,
            tuning: tab.tuning || undefined,
            capo: tab.capo,
          });
          if (!sent) {
            problemRef.current = 'tooLong';
            setProblem('tooLong');
            countMetric('cast.tab', { outcome: 'unavailable' });
          }
        }
      }),
    [tab],
  );

  // changes made here since the TV was given the view settings, sent once it shows the tab
  const now = sentView(view);
  useEffect(() => {
    const before = sent.current;
    if (!together || !before) return;
    sent.current = now;
    if (before.transpose !== now.transpose) sendToTv({ type: 'Transpose', steps: now.transpose });
    if (before.useFlats !== now.useFlats) sendToTv({ type: 'UseFlats', enabled: now.useFlats });
    if (before.simplify !== now.simplify) {
      sendToTv(
        view.simplifyLevel === null
          ? { type: 'Simplify', enabled: false }
          : { type: 'Simplify', enabled: true, level: view.simplifyLevel, customization: view.customization },
      );
    }
  }, [together, now.transpose, now.useFlats, now.simplify]);

  return { cast, together, problem, retry: () => setAttempt((a) => a + 1) };
}

/** The view settings sent to the TV, each as it's compared */
interface SentView {
  /** 0 to 11 half steps */
  transpose: number;
  useFlats: boolean;
  /** The simplify level and customization together */
  simplify: string;
}

/** What of `view` the TV is told about once it shows the tab */
function sentView(view: CastView): SentView {
  return { transpose: steps(view.transpose), useFlats: view.useFlats, simplify: `${view.simplifyLevel}:${view.customization ?? ''}` };
}

/** `transpose` as the 0 to 11 half steps up the app sends */
function steps(transpose: number): number {
  return ((transpose % 12) + 12) % 12;
}

/**
 * Resolves once `done` is true of the casting state, `stop` is true (checked on every state and TV message),
 * or after `timeoutMs`
 */
function waitForCast(done: (s: CastState) => boolean, timeoutMs: number, stop: () => boolean = () => false): Promise<void> {
  return new Promise((resolve) => {
    if (done(getCast()) || stop()) return resolve();
    const finish = () => {
      clearTimeout(timer);
      unsubscribe();
      unsubscribeMessages();
      resolve();
    };
    const timer = setTimeout(finish, timeoutMs);
    const unsubscribe = subscribeCast((s) => (done(s) || stop()) && finish());
    const unsubscribeMessages = onTvMessage(() => stop() && finish());
  });
}

/**
 * While `together`, scrolls the window along with the TV, and moves the TV wherever the user scrolls the page.
 * Positions are counted in the content blocks inside `article` (`.cast-content > .block`, one per block the app
 * shows) and line up under the sticky controls `sticky` once they're stuck at the top.
 */
export function useCastScrollSync(together: boolean, article: RefObject<HTMLElement | null>, sticky: RefObject<HTMLElement | null>): void {
  useEffect(() => {
    if (!together) return;
    const follower = new CastScrollFollower();
    let frame = 0;
    let lastFrame = performance.now();
    let lastY: number | null = null;
    let lastTv: TvState | null = null;
    let moving = false;
    let movedAt = 0;

    const step = (now: number) => {
      frame = requestAnimationFrame(step);
      const elapsed = Math.min(100, Math.max(0, now - lastFrame));
      lastFrame = now;
      const layout = measure(article.current, sticky.current);
      const y = window.scrollY;
      const position = layout && contentPositionAt(y + layout.lineOffset, layout.headerTop, layout.blocks);
      const scrollable = document.documentElement.scrollHeight - window.innerHeight;
      const percent = scrollable > 0 ? y / scrollable : 0;

      // the page's own scrolling is over between frames, so any other movement is the user's (or the page turner's)
      const userMoved = lastY !== null && Math.abs(y - lastY) > 1;
      lastY = y;
      if (userMoved || (moving && now - movedAt > SCROLL_REST_MS)) {
        // and where it came to rest, in case the last seek was dropped as too soon after another
        if (position !== null) {
          follower.onUserScrolled(position, now);
          seekTv(percent, position);
        }
        moving = userMoved;
        if (userMoved) movedAt = now;
        return;
      }
      if (moving) return;

      const tv = getCast().tv;
      if (tv !== lastTv) {
        lastTv = tv;
        if (tv?.position != null) follower.onTvPosition(tv.position, now, tv.autoscroll);
      }
      const target = follower.target(now);
      if (target === null || !layout) return;
      const targetY = yForContentPosition(target, layout.headerTop, layout.blocks);
      if (targetY === null) return;
      const delta = targetY - layout.lineOffset - y;
      if (Math.abs(delta) < 1) return;
      const move = delta * (1 - Math.exp(-elapsed / FOLLOW_TIME_CONSTANT_MS));
      window.scrollTo({ top: y + (Math.abs(move) < 1 ? delta : move), behavior: 'instant' });
      lastY = window.scrollY;
    };
    frame = requestAnimationFrame(step);
    return () => cancelAnimationFrame(frame);
  }, [together]);
}

/**
 * Where the tab's header and content blocks are, in px from the top of the document, and how far below the top of
 * the window the two screens line up: under the sticky controls once they're stuck there. Null before the page shows.
 */
function measure(article: HTMLElement | null, sticky: HTMLElement | null): { headerTop: number; blocks: BlockSpan[]; lineOffset: number } | null {
  if (!article) return null;
  const scrollY = window.scrollY;
  const elements = article.querySelectorAll<HTMLElement>('.cast-content > .block');
  const blocks: BlockSpan[] = [];
  elements.forEach((el, i) => {
    const rect = el.getBoundingClientRect();
    blocks.push({ top: rect.top + scrollY, bottom: rect.bottom + scrollY });
    if (i > 0) blocks[i - 1].bottom = blocks[i].top;
  });
  // pinned chords stick together with the toolbar, in a wrapper
  const stuck = sticky?.parentElement?.classList.contains('pinned') ? sticky.parentElement : sticky;
  const rect = stuck?.getBoundingClientRect();
  // it sticks below the notch, where there is one
  const stuckTop = stuck ? parseFloat(getComputedStyle(stuck).top) || 0 : 0;
  const lineOffset = rect && rect.top <= stuckTop + 1 ? Math.max(0, rect.bottom) : 0;
  return { headerTop: article.getBoundingClientRect().top + scrollY, blocks, lineOffset };
}
