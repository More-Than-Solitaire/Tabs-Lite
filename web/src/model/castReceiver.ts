/**
 * The TV's end of casting on the website's TV page (`/tv/cast`), a port of the app's `CastReceiver.kt` (keep them in
 * step). The TV is authoritative, so the phone follows whatever is published last. Changes that are only how far the
 * tab is scrolled are sent at most every `stateIntervalMs`; every other change as soon as that allows.
 */
import { decodeCommand, EMPTY_TV_STATE, encodeTvMessage, type CastCommand, type TvState } from './cast';

/** An OpenTab command */
export type OpenTab = Extract<CastCommand, { type: 'OpenTab' }>;

/** Sends text to the phone; the connection itself is the caller's, which reports its events to the receiver */
export type SendToPhone = (text: string) => void;

/** The timers the receiver waits with, so tests can control time */
export interface Timers {
  setTimeout(run: () => void, ms: number): unknown;
  clearTimeout(handle: unknown): void;
}

/** The browser's own timers */
const BROWSER_TIMERS: Timers = {
  setTimeout: (run, ms) => globalThis.setTimeout(run, ms),
  clearTimeout: (handle) => globalThis.clearTimeout(handle as ReturnType<typeof setTimeout>),
};

/** Takes the phone's commands and tells it what the TV shows; the caller passes in the connection's events and text */
export class CastReceiver {
  /** Called with each command, in order; unknown ones (from a newer app) are left out */
  private readonly commandListeners = new Set<(command: CastCommand) => void>();
  /** Called whenever `pendingOpen` or `phoneConnected` changes */
  private readonly changeListeners = new Set<() => void>();
  /** Backs `pendingOpen` */
  private pending: OpenTab | null = null;
  /** Whether a phone is connected now */
  private connected = false;
  /** Whether the phone said stop, since it last opened a tab or connected */
  private stopped = false;
  /** What the TV shows now, as last published; null before any screen has said */
  private latest: TvState | null = null;
  /** The state last sent to the phone, or null before any */
  private lastSent: TvState | null = null;
  /** The wait before sending a scroll-only change, or null when none is pending */
  private throttle: unknown = null;
  /** The only screen that may say what the TV shows */
  private shownBy: ReceiverScreen | null = null;
  /** Backs `sessionId` */
  private session: string | null = null;

  /**
   * @param send sends text to the phone
   * @param onSession called with the phone's cast session ID to tag error reports with, or null once it stops
   * @param stateIntervalMs the least time between states that only differ in how far the tab is scrolled, in ms
   */
  constructor(
    private readonly send: SendToPhone,
    private readonly onSession: (session: string | null) => void = () => {},
    private readonly stateIntervalMs = 100,
    private readonly timers: Timers = BROWSER_TIMERS,
  ) {}

  /** Calls `listener` with each command from now on; returns a function that stops it */
  onCommand(listener: (command: CastCommand) => void): () => void {
    this.commandListeners.add(listener);
    return () => this.commandListeners.delete(listener);
  }

  /** Calls `listener` whenever `pendingOpen` or `phoneConnected` changes; returns a function that stops it */
  onChange(listener: () => void): () => void {
    this.changeListeners.add(listener);
    return () => this.changeListeners.delete(listener);
  }

  /**
   * The latest OpenTab whose view settings the tab view hasn't applied yet. The view for that tab may open after the
   * command arrived, so it can't count on `onCommand`.
   */
  get pendingOpen(): OpenTab | null {
    return this.pending;
  }

  /** The view showing `open`'s tab has applied its settings; clears `pendingOpen` unless a newer one arrived */
  openApplied(open: OpenTab): void {
    if (this.pending === open) this.setPending(null);
  }

  /** Whether a phone is casting to this TV: connected, and it hasn't said stop */
  get phoneConnected(): boolean {
    return this.connected && !this.stopped;
  }

  /** The phone's cast session this TV's error reports are tagged with, or null */
  get sessionId(): string | null {
    return this.session;
  }

  /** A phone connected (also when one restarts a session): it's told what the TV shows, so it needn't wait to find out */
  senderConnected(): void {
    this.connected = true;
    this.stopped = false;
    this.changed();
    this.send(encodeTvMessage({ type: 'State', state: this.latest ?? EMPTY_TV_STATE }));
  }

  /** The phone went away, with or without saying stop */
  senderDisconnected(): void {
    this.connected = false;
    this.changed();
  }

  /** Text the phone sent */
  receive(text: string): void {
    const command = decodeCommand(text);
    if (command === null || command.type === 'unknown') return;
    if (command.type === 'OpenTab') {
      this.stopped = false;
      this.setPending(command);
    } else if (command.type === 'Stop') {
      this.stopped = true;
      this.setPending(null);
    }
    this.tagSession(command);
    this.commandListeners.forEach((listener) => listener(command));
    // a tab that's already shown changes nothing, so say so: the phone may have missed it
    if (command.type === 'OpenTab' && this.latest?.tabId === command.tabId) {
      this.send(encodeTvMessage({ type: 'State', state: this.latest }));
    }
  }

  /** A tab view opened. While one tab replaces another both may be there for a moment, so only the one opened last is listened to. */
  screenOpened(): ReceiverScreen {
    const screen = new ReceiverScreen(this);
    this.shownBy = screen;
    return screen;
  }

  /** Asks the phone for the content of `tabId`, which the TV couldn't load itself */
  requestContent(tabId: string): void {
    this.send(encodeTvMessage({ type: 'NeedsContent', tabId }));
  }

  /** Called by `screen` with what it shows */
  publishFrom(screen: ReceiverScreen, state: TvState): void {
    if (this.shownBy === screen) this.setLatest(state);
  }

  /** Called by `screen` as it closes */
  closeFrom(screen: ReceiverScreen): void {
    if (this.shownBy !== screen) return;
    this.shownBy = null;
    this.setLatest(EMPTY_TV_STATE);
  }

  /** Stops the wait for a scroll-only change, for when the receiver is no longer used */
  dispose(): void {
    if (this.throttle !== null) this.timers.clearTimeout(this.throttle);
    this.throttle = null;
  }

  /** Records `state` as what the TV shows, and sends it now or, if only the scrolling changed, once the interval is over */
  private setLatest(state: TvState): void {
    this.latest = state;
    // a pending send takes the newest state when it goes
    if (this.throttle !== null) return;
    const previous = this.lastSent;
    if (previous !== null && sameState(state, previous)) return;
    if (previous !== null && sameState(withoutScroll(state), withoutScroll(previous))) {
      // only scrolling changed: don't flood the phone while the tab moves
      this.throttle = this.timers.setTimeout(() => {
        this.throttle = null;
        this.flush();
      }, this.stateIntervalMs);
    } else {
      this.flush();
    }
  }

  /** Sends the latest state, unless it's what was sent last */
  private flush(): void {
    const state = this.latest;
    if (state === null || (this.lastSent !== null && sameState(state, this.lastSent))) return;
    this.lastSent = state;
    this.send(encodeTvMessage({ type: 'State', state }));
  }

  /** Sets `pendingOpen` and tells the listeners */
  private setPending(open: OpenTab | null): void {
    this.pending = open;
    this.changed();
  }

  /** Tells the change listeners */
  private changed(): void {
    this.changeListeners.forEach((listener) => listener());
  }

  /**
   * So the TV's error reports can be found with what the phone reported. A phone whose cast session ended without
   * saying stop leaves the tag until the next session replaces it.
   */
  private tagSession(command: CastCommand): void {
    if (command.type === 'OpenTab' && command.session !== undefined && command.session !== this.session) {
      this.session = command.session;
      this.onSession(command.session);
    } else if (command.type === 'Stop' && this.session !== null) {
      this.session = null;
      this.onSession(null);
    }
  }
}

/** A tab view on the TV, which may publish what it shows while it's the one opened last */
export class ReceiverScreen {
  /** Made by `CastReceiver.screenOpened` */
  constructor(private readonly receiver: CastReceiver) {}

  /** Tells the phone `state` is what the TV shows, if this is the view opened last */
  publish(state: TvState): void {
    this.receiver.publishFrom(this, state);
  }

  /** The TV shows no tab, unless another view has opened since */
  close(): void {
    this.receiver.closeFrom(this);
  }
}

/** `state` with its scrolling (`progress` and `position`) cleared, to compare states apart from scrolling */
function withoutScroll(state: TvState): TvState {
  return { ...state, progress: 0, position: null };
}

/** Whether two states say the same */
function sameState(a: TvState, b: TvState): boolean {
  return (Object.keys(a) as (keyof TvState)[]).every((key) => a[key] === b[key]);
}
