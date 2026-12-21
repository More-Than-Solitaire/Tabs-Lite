/**
 * Casting tabs to a TV from the browser, through Google Cast's Web Sender SDK (Chrome and Edge only), to the same
 * Tabs Lite TV app phones cast to (`CastRepository.kt` in the app). The SDK is only loaded for Pro accounts
 * (`startCast`), like the app's, so nobody else pays for it.
 */
import { useEffect, useState } from 'preact/hooks';
import {
  CAST_APPLICATION_ID,
  CAST_NAMESPACE,
  decodeTvMessage,
  encodeCommand,
  fitsInMessage,
  type CastCommand,
  type TvMessage,
  type TvState,
} from '../model/cast';
import { countMetric, reportError, setReportTags } from '../sentry';

/** The Web Sender SDK script; it calls `__onGCastApiAvailable` once loaded */
const SENDER_SDK_URL = 'https://www.gstatic.com/cv/js/sender/v1/cast_sender.js?loadCastFramework=1';
/** The least time between two seeks sent, in ms, so scrolling the page doesn't flood the TV */
const SEEK_INTERVAL_MS = 100;
/** The error report tag holding the session's random ID, as in the app */
const SESSION_TAG = 'cast_session';

/** Where casting stands */
export type CastStatus =
  /** This browser can't cast, the account doesn't have Pro, or the SDK hasn't loaded yet */
  | { kind: 'unavailable' }
  /** Not casting; `devices` is whether Cast sees a device to cast to */
  | { kind: 'idle'; devices: boolean }
  /** The TV app is opening, which can take a few seconds */
  | { kind: 'connecting'; tvName: string }
  | { kind: 'connected'; tvName: string }
  /** Casting failed to start */
  | { kind: 'error'; message: string };

/** Everything the page needs to know about casting */
export interface CastState {
  status: CastStatus;
  /** What the TV last said it shows; null when not connected or before it said */
  tv: TvState | null;
}

/** The parts of the Web Sender SDK this uses */
interface CastSession {
  getCastDevice(): { friendlyName: string };
  addMessageListener(namespace: string, listener: (namespace: string, message: string) => void): void;
  sendMessage(namespace: string, message: string): Promise<unknown>;
  endSession(stopCasting: boolean): void;
}
interface CastContext {
  setOptions(options: Record<string, unknown>): void;
  addEventListener(type: string, handler: (event: { sessionState?: string; castState?: string; errorCode?: string }) => void): void;
  getCurrentSession(): CastSession | null;
  getCastState(): string;
  requestSession(): Promise<unknown>;
}
interface CastFramework {
  CastContext: { getInstance(): CastContext };
  CastContextEventType: { SESSION_STATE_CHANGED: string; CAST_STATE_CHANGED: string };
}
declare global {
  interface Window {
    __onGCastApiAvailable?: (available: boolean) => void;
    cast?: { framework: CastFramework };
    chrome?: { cast?: { AutoJoinPolicy: { ORIGIN_SCOPED: string } } };
  }
}

let state: CastState = { status: { kind: 'unavailable' }, tv: null };
/** Called with every change to `state` */
const listeners = new Set<(s: CastState) => void>();
/** Called with every message from the TV that isn't unknown, including states */
const messageListeners = new Set<(m: TvMessage) => void>();
let context: CastContext | null = null;
let session: CastSession | null = null;
/** Whether the TV has shown a tab this session: a state with no tab after one means it was closed on the TV */
let tvShowedTab = false;
/** The ID both devices tag their error reports with, so they can be matched; null outside a session */
let sessionId: string | null = null;
let started = false;

/** The latest casting state */
export function getCast(): CastState {
  return state;
}

/** Calls `listener` with every change to the casting state; returns the function that stops it */
export function subscribeCast(listener: (s: CastState) => void): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

/** The casting state, re-rendering on changes */
export function useCast(): CastState {
  const [s, set] = useState(state);
  useEffect(() => {
    set(state);
    return subscribeCast(set);
  }, []);
  return s;
}

/** Calls `listener` with each message the TV sends; returns the function that stops it */
export function onTvMessage(listener: (m: TvMessage) => void): () => void {
  messageListeners.add(listener);
  return () => messageListeners.delete(listener);
}

/** Replaces the state and tells the listeners */
function update(next: Partial<CastState>) {
  state = { ...state, ...next };
  listeners.forEach((l) => l(state));
}

/**
 * Loads the Cast SDK, once; call it once the account is known to have Pro. Browsers without Cast (Firefox,
 * Safari, any iPhone) don't have `window.chrome`, so they don't load it at all.
 */
export function startCast(): void {
  if (started || !('chrome' in window) || /iPhone|iPad|iPod/.test(navigator.userAgent)) return;
  started = true;
  window.__onGCastApiAvailable = (available) => {
    if (available) init();
  };
  const script = document.createElement('script');
  script.src = SENDER_SDK_URL;
  script.async = true;
  document.head.appendChild(script);
}

/** Sets up the SDK once it has loaded */
function init() {
  const framework = window.cast?.framework;
  if (!framework) return;
  context = framework.CastContext.getInstance();
  context.setOptions({
    receiverApplicationId: CAST_APPLICATION_ID,
    autoJoinPolicy: window.chrome?.cast?.AutoJoinPolicy.ORIGIN_SCOPED,
    // launches the Android TV app (Cast Connect) rather than the receiver page, which only runs where the app isn't installed
    androidReceiverCompatible: true,
  });
  const types = framework.CastContextEventType;
  context.addEventListener(types.CAST_STATE_CHANGED, ({ castState }) => {
    if (castState === 'NO_DEVICES_AVAILABLE' || castState === 'NOT_CONNECTED') {
      if (state.status.kind === 'idle' || state.status.kind === 'unavailable') update({ status: { kind: 'idle', devices: castState === 'NOT_CONNECTED' } });
    }
  });
  context.addEventListener(types.SESSION_STATE_CHANGED, ({ sessionState, errorCode }) => {
    switch (sessionState) {
      case 'SESSION_STARTING':
        update({ status: { kind: 'connecting', tvName: '' } });
        break;
      case 'SESSION_STARTED':
      case 'SESSION_RESUMED':
        connected(sessionState === 'SESSION_STARTED');
        break;
      case 'SESSION_START_FAILED':
        // closing the device picker isn't a failure
        if (errorCode === 'cancel') ended();
        else {
          ended();
          update({ status: { kind: 'error', message: "Couldn't connect to the TV" } });
          countMetric('cast.session', { outcome: 'error' });
        }
        break;
      case 'SESSION_ENDED':
        ended();
        break;
    }
  });
  update({ status: { kind: 'idle', devices: context.getCastState() !== 'NO_DEVICES_AVAILABLE' } });
}

/** A session started, or was found still running after the page loaded */
function connected(isNew: boolean) {
  const current = context?.getCurrentSession();
  if (!current) return;
  session = current;
  tvShowedTab = false;
  sessionId = randomSessionId();
  setReportTags({ [SESSION_TAG]: sessionId });
  current.addMessageListener(CAST_NAMESPACE, (_, text) => received(text));
  update({ status: { kind: 'connected', tvName: current.getCastDevice().friendlyName }, tv: null });
  if (isNew) countMetric('cast.session', { outcome: 'success' });
}

/** The session is over */
function ended() {
  session = null;
  sessionId = null;
  tvShowedTab = false;
  setReportTags({ [SESSION_TAG]: undefined });
  update({ status: { kind: 'idle', devices: true }, tv: null });
}

/** Handles the text of a message from the TV */
function received(text: string) {
  const message = decodeTvMessage(text);
  if (!message || message.type === 'unknown') return;
  if (message.type === 'State') {
    if (message.state.tabId === null && tvShowedTab) {
      // closed on the TV, which ends casting; the app stays open there for whoever is using the TV
      session?.endSession(false);
      return;
    }
    if (message.state.tabId !== null) tvShowedTab = true;
    update({ tv: message.state });
  }
  messageListeners.forEach((l) => l(message));
}

/** Opens Chrome's Cast dialog: to pick a TV, or to stop casting to the one connected */
export function chooseTv(): void {
  context?.requestSession().catch(() => {}); // a failure arrives as SESSION_START_FAILED too
}

/** Sends `command` to the TV while connected */
export function sendToTv(command: CastCommand): void {
  if (!session || state.status.kind !== 'connected') return;
  const text = encodeCommand(command.type === 'OpenTab' ? { ...command, session: sessionId ?? undefined } : command);
  session.sendMessage(CAST_NAMESPACE, text).catch((e) => reportError(e, 'cast.send'));
}

/** Sends a tab the TV couldn't load itself; false if it's too long for a Cast message */
export function sendContentToTv(content: Extract<CastCommand, { type: 'ContentFallback' }>): boolean {
  if (!fitsInMessage(encodeCommand(content))) return false;
  sendToTv(content);
  return true;
}

/** Tells the TV to stop, then ends the session */
export function stopCasting(): void {
  sendToTv({ type: 'Stop' });
  session?.endSession(true);
}

let pendingSeek: CastCommand | null = null;
let seekTimer: ReturnType<typeof setTimeout> | null = null;

/** Moves the TV to the content `position`, `percent` (0 to 1) of the way through; the latest of quick seeks wins */
export function seekTv(percent: number, position: number | null): void {
  pendingSeek = { type: 'SeekTo', percent: Math.min(1, Math.max(0, percent)), position: position ?? undefined };
  if (seekTimer) return;
  const flush = () => {
    if (!pendingSeek) {
      seekTimer = null;
      return;
    }
    sendToTv(pendingSeek);
    pendingSeek = null;
    seekTimer = setTimeout(flush, SEEK_INTERVAL_MS);
  };
  flush();
}

/** 16 random hex digits, as the app's `CastRepository.randomSessionId` */
function randomSessionId(): string {
  return Array.from(crypto.getRandomValues(new Uint8Array(8)), (b) => b.toString(16).padStart(2, '0')).join('');
}
