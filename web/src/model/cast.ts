/**
 * The messages the website and the Tabs Lite TV app send each other while casting, ported from the app's
 * `CastProtocol.kt` and `CastMessages.kt` (keep them in step), and how the page scrolls along with the TV
 * (`TabRemoteState.kt`, `CastScrollFollower.kt`). Unknown fields and message types are ignored, as in the app.
 */
import { strings } from './parse';

/** The Cast application registered for Tabs Lite, whose Android TV app is the receiver (Cast Connect) */
export const CAST_APPLICATION_ID = '57B97574';
/** The Cast namespace the sender and the TV send their messages on */
export const CAST_NAMESPACE = 'urn:x-cast:com.gbros.tabslite';
/** The protocol version every message is wrapped with; a TV ignores messages of a newer one */
export const CAST_PROTOCOL_VERSION = 1;
/** The longest message Google Cast carries, in bytes */
export const MAX_MESSAGE_BYTES = 65_536;

/** kotlinx.serialization names a sealed class's subclasses by their full Kotlin names */
const COMMAND = 'com.gbros.tabslite.data.cast.CastCommand.';
/** The prefix of the TV's message type names */
const TV_MESSAGE = 'com.gbros.tabslite.data.cast.CastTvMessage.';

/** What the website asks the TV to do; fields left out keep the TV app's defaults */
export type CastCommand =
  | {
      type: 'OpenTab';
      tabId: string;
      /** Half steps from how the tab is written */
      transpose?: number;
      /** A chord instrument's Firestore ID (`FIRESTORE_IDS`); none for piano */
      instrument?: string;
      /** The notes of that instrument's tuning */
      tuning?: string;
      simplify?: boolean;
      useFlats?: boolean;
      /** How far to simplify, 0 to ORIGINAL_LEVEL */
      simplifyLevel?: number;
      /** A `ChordCustomization` as JSON */
      simplifyCustomization?: string;
      /** The session's random ID, which both sides tag their error reports with */
      session?: string;
    }
  | { type: 'Transpose'; steps: number }
  | { type: 'Simplify'; enabled: boolean; level?: number; customization?: string }
  | { type: 'UseFlats'; enabled: boolean }
  /** Only the fields set change; `speed` is the TV's slider, 0 to 1 */
  | { type: 'Autoscroll'; running?: boolean; speed?: number }
  /** `percent` is 0 to 1, for TVs that don't know `position` (a content position) */
  | { type: 'SeekTo'; percent: number; position?: number }
  /** Scrolls by whole screens and lines of text; negative scrolls up */
  | { type: 'ScrollBy'; pages?: number; lines?: number }
  /** Pins chord fingerings on the TV, or unpins them when empty */
  | { type: 'PinChords'; chords: string[] }
  /** The TV's text size, in sp */
  | { type: 'Zoom'; fontSizeSp: number }
  | { type: 'Stop' }
  /** A tab the TV couldn't load itself, answering its NeedsContent */
  | {
      type: 'ContentFallback';
      tabId: string;
      markup: string;
      songName: string;
      artistName: string;
      tabType: string;
      tabInstrument: string;
      /** Left out for standard tuning */
      tuning?: string;
      capo: number;
    };

/** What the TV says it shows; it's authoritative while casting */
export interface TvState {
  /** Null when the TV shows no tab */
  tabId: string | null;
  title: string | null;
  transpose: number;
  simplify: boolean;
  autoscroll: boolean;
  /** 0 to 1 through the tab */
  progress: number;
  /** In sp; 0 if the TV didn't say */
  fontSizeSp: number;
  /** The TV's autoscroll slider, 0 to 1; null from a TV app that doesn't say */
  autoscrollSpeed: number | null;
  useFlats: boolean | null;
  /** The tab's chords as the TV shows them; null until the tab has loaded, or from a TV app that doesn't say */
  chords: string[] | null;
  /** How far chords are simplified while `simplify`; null otherwise, or from a TV app that doesn't say */
  simplifyLevel: number | null;
  /** Where the top of the TV's view is, as a content position; null from a TV app that doesn't say */
  position: number | null;
}

/** A message from the TV, or `unknown` for one from a newer app */
export type TvMessage = { type: 'State'; state: TvState } | { type: 'NeedsContent'; tabId: string } | { type: 'NotInstalled' } | { type: 'unknown' };

/** The text to send the TV for `command` */
export function encodeCommand(command: CastCommand): string {
  const { type, ...fields } = command;
  return JSON.stringify({ v: CAST_PROTOCOL_VERSION, message: { type: COMMAND + type, ...fields } });
}

/** The TV's message in `text`, `unknown` if it's from a newer protocol or of a type this doesn't know, or null if it isn't one of ours */
export function decodeTvMessage(text: string): TvMessage | null {
  let envelope: unknown;
  try {
    envelope = JSON.parse(text);
  } catch {
    return null;
  }
  if (!isObject(envelope) || !isObject(envelope.message)) return null;
  const version = typeof envelope.v === 'number' ? envelope.v : CAST_PROTOCOL_VERSION;
  if (version > CAST_PROTOCOL_VERSION) return { type: 'unknown' };
  const m = envelope.message;
  switch (m.type) {
    case TV_MESSAGE + 'State':
      return { type: 'State', state: readState(m) };
    case TV_MESSAGE + 'NeedsContent':
      return typeof m.tabId === 'string' ? { type: 'NeedsContent', tabId: m.tabId } : null;
    // the receiver page writes this name by hand (`web/public/startcast.html`)
    case 'NotInstalled':
      return { type: 'NotInstalled' };
    default:
      return { type: 'unknown' };
  }
}

/** A State message's fields, with the app's defaults for those missing */
function readState(m: Record<string, unknown>): TvState {
  const num = (v: unknown, fallback: number) => (typeof v === 'number' && Number.isFinite(v) ? v : fallback);
  const optionalNum = (v: unknown) => (typeof v === 'number' && Number.isFinite(v) ? v : null);
  return {
    tabId: typeof m.tabId === 'string' ? m.tabId : null,
    title: typeof m.title === 'string' ? m.title : null,
    transpose: num(m.transpose, 0),
    simplify: m.simplify === true,
    autoscroll: m.autoscroll === true,
    progress: num(m.progress, 0),
    fontSizeSp: num(m.fontSizeSp, 0),
    autoscrollSpeed: optionalNum(m.autoscrollSpeed),
    useFlats: typeof m.useFlats === 'boolean' ? m.useFlats : null,
    chords: Array.isArray(m.chords) ? strings(m.chords) : null,
    simplifyLevel: optionalNum(m.simplifyLevel),
    position: optionalNum(m.position),
  };
}

/** The command in `text`, `unknown` if it's from a newer protocol or of a type this doesn't know, or null if it isn't one of ours (or is missing a field it needs, as the app's decoding fails) */
export function decodeCommand(text: string): CastCommand | { type: 'unknown' } | null {
  let envelope: unknown;
  try {
    envelope = JSON.parse(text);
  } catch {
    return null;
  }
  if (!isObject(envelope) || !isObject(envelope.message)) return null;
  const version = typeof envelope.v === 'number' ? envelope.v : CAST_PROTOCOL_VERSION;
  if (version > CAST_PROTOCOL_VERSION) return { type: 'unknown' };
  const m = envelope.message;
  if (typeof m.type !== 'string' || !m.type.startsWith(COMMAND)) return { type: 'unknown' };
  const num = (v: unknown): v is number => typeof v === 'number' && Number.isFinite(v);
  const optional = <T>(v: unknown, check: (v: unknown) => v is T): T | undefined => (check(v) ? v : undefined);
  const str = (v: unknown): v is string => typeof v === 'string';
  const bool = (v: unknown): v is boolean => typeof v === 'boolean';
  switch (m.type.slice(COMMAND.length)) {
    case 'OpenTab':
      if (!str(m.tabId)) return null;
      return withoutUndefined({
        type: 'OpenTab',
        tabId: m.tabId,
        transpose: optional(m.transpose, num),
        instrument: optional(m.instrument, str),
        tuning: optional(m.tuning, str),
        simplify: optional(m.simplify, bool),
        useFlats: optional(m.useFlats, bool),
        simplifyLevel: optional(m.simplifyLevel, num),
        simplifyCustomization: optional(m.simplifyCustomization, str),
        session: optional(m.session, str),
      });
    case 'Transpose':
      return num(m.steps) ? { type: 'Transpose', steps: m.steps } : null;
    case 'Simplify':
      if (!bool(m.enabled)) return null;
      return withoutUndefined({ type: 'Simplify', enabled: m.enabled, level: optional(m.level, num), customization: optional(m.customization, str) });
    case 'UseFlats':
      return bool(m.enabled) ? { type: 'UseFlats', enabled: m.enabled } : null;
    case 'Autoscroll':
      return withoutUndefined({ type: 'Autoscroll', running: optional(m.running, bool), speed: optional(m.speed, num) });
    case 'SeekTo':
      return num(m.percent) ? withoutUndefined({ type: 'SeekTo', percent: m.percent, position: optional(m.position, num) }) : null;
    case 'ScrollBy':
      return withoutUndefined({ type: 'ScrollBy', pages: optional(m.pages, num), lines: optional(m.lines, num) });
    case 'Zoom':
      return num(m.fontSizeSp) ? { type: 'Zoom', fontSizeSp: m.fontSizeSp } : null;
    case 'PinChords':
      return Array.isArray(m.chords) ? { type: 'PinChords', chords: m.chords.filter(str) } : null;
    case 'Stop':
      return { type: 'Stop' };
    case 'ContentFallback':
      if (!str(m.tabId) || !str(m.markup)) return null;
      return withoutUndefined({
        type: 'ContentFallback',
        tabId: m.tabId,
        markup: m.markup,
        songName: optional(m.songName, str) ?? '',
        artistName: optional(m.artistName, str) ?? '',
        tabType: optional(m.tabType, str) ?? '',
        tabInstrument: optional(m.tabInstrument, str) ?? '',
        tuning: optional(m.tuning, str),
        capo: optional(m.capo, num) ?? 0,
      });
    default:
      return { type: 'unknown' };
  }
}

/** `value` without the fields that are undefined, so decoded commands compare equal to hand-written ones */
function withoutUndefined(value: CastCommand): CastCommand {
  return Object.fromEntries(Object.entries(value).filter(([, v]) => v !== undefined)) as CastCommand;
}

/** A message the TV sends the phone */
export type OutgoingTvMessage = { type: 'State'; state: TvState } | { type: 'NeedsContent'; tabId: string };

/** What a TV showing no tab says */
export const EMPTY_TV_STATE: TvState = {
  tabId: null,
  title: null,
  transpose: 0,
  simplify: false,
  autoscroll: false,
  progress: 0,
  fontSizeSp: 0,
  autoscrollSpeed: null,
  useFlats: null,
  chords: null,
  simplifyLevel: null,
  position: null,
};

/** The text to send the phone for `message`, with every field written as the Android TV app does (`encodeDefaults`) */
export function encodeTvMessage(message: OutgoingTvMessage): string {
  const fields = message.type === 'State' ? message.state : { tabId: message.tabId };
  return JSON.stringify({ v: CAST_PROTOCOL_VERSION, message: { type: TV_MESSAGE + message.type, ...fields } });
}

/** Whether `value` is a JSON object */
function isObject(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

/** Whether `text` fits in one Cast message */
export function fitsInMessage(text: string): boolean {
  return new TextEncoder().encode(text).length <= MAX_MESSAGE_BYTES;
}

/** The TV's autoscroll slider (0 to 1) for the website's speed `value` from `min` to `max` */
export function tvAutoscrollSpeed(value: number, min: number, max: number): number {
  return max > min ? Math.min(1, Math.max(0, (value - min) / (max - min))) : 0;
}

/**
 * Where a content block is on the page, in px from the top of the document: from its own top to the next block's
 * (so the gap between two blocks counts as the first's), or to its bottom for the last
 */
export interface BlockSpan {
  top: number;
  bottom: number;
}

/**
 * Where `y` (px from the top of the document) is in the tab's content, in the app's content positions: the index of
 * the content block there plus how far through it, so two screens of different sizes and fonts show the same lines.
 * Above the first block (the header from `headerTop`) it runs from -1 to 0. Null without blocks.
 */
export function contentPositionAt(y: number, headerTop: number, blocks: BlockSpan[]): number | null {
  if (blocks.length === 0) return null;
  const first = blocks[0].top;
  if (y < first) return first > headerTop ? clamp01((y - headerTop) / (first - headerTop)) - 1 : 0;
  for (let i = 0; i < blocks.length; i++) {
    const { top, bottom } = blocks[i];
    if (y < bottom) return i + clamp01((y - top) / Math.max(1, bottom - top));
  }
  return blocks.length;
}

/** The px from the top of the document of the content `position` (as from `contentPositionAt`); null without blocks */
export function yForContentPosition(position: number, headerTop: number, blocks: BlockSpan[]): number | null {
  if (blocks.length === 0) return null;
  if (position < 0) return headerTop + (clamp01(position + 1) * (blocks[0].top - headerTop));
  const index = Math.floor(position);
  if (index >= blocks.length) return blocks[blocks.length - 1].bottom;
  const { top, bottom } = blocks[index];
  return top + (position - index) * (bottom - top);
}

/** `value` kept within 0 to 1 */
function clamp01(value: number): number {
  return Math.min(1, Math.max(0, value));
}

/** Weight of each new measurement of the TV's speed, which arrives a little unevenly */
const SMOOTHING = 0.4;
/** More than this many blocks between two states is a jump (a seek, or paging), not autoscroll */
const MAX_AUTOSCROLL_STEP_BLOCKS = 2;

/**
 * Where a page showing the tab the TV shows should be scrolled to, in content positions, so it keeps up with the TV
 * between its updates. While the user scrolls the page it leads instead, and the TV's states sent before the TV caught
 * up are ignored. Times are in ms from any one clock. A port of the app's `CastScrollFollower`.
 */
export class CastScrollFollower {
  /** The TV's last position taken, or null before the first or while the user leads */
  private tvPosition: number | null = null;
  /** When `tvPosition` arrived */
  private tvAt = 0;
  /** How fast the TV autoscrolls, in blocks per ms */
  private velocity = 0;
  /** Where the user last scrolled to, while their scrolling leads */
  private userPosition: number | null = null;
  /** When the user last scrolled */
  private userAt = 0;

  /**
   * @param graceMs how long after the user last scrolled the TV's states are ignored, unless one shows it caught up
   * @param caughtUpBlocks how close a TV state must be to where the user scrolled to show the TV caught up
   * @param maxGuessMs how far ahead of the TV's last state to guess, at most
   */
  constructor(
    private readonly graceMs = 1_500,
    private readonly caughtUpBlocks = 0.5,
    private readonly maxGuessMs = 400,
  ) {}

  /** Whether the user's scrolling leads, and the TV's states are being ignored */
  get leading(): boolean {
    return this.userPosition !== null;
  }

  /** The TV said it's at `position` at `now`, autoscrolling if `autoscrolling` */
  onTvPosition(position: number, now: number, autoscrolling: boolean): void {
    const sent = this.userPosition;
    if (sent !== null) {
      if (Math.abs(position - sent) > this.caughtUpBlocks && now - this.userAt < this.graceMs) return;
      this.userPosition = null;
      this.tvPosition = null;
    }
    const previous = this.tvPosition;
    const elapsed = now - this.tvAt;
    if (!autoscrolling) {
      this.velocity = 0;
    } else if (previous !== null && elapsed > 0 && Math.abs(position - previous) <= MAX_AUTOSCROLL_STEP_BLOCKS) {
      const measured = Math.max(0, (position - previous) / elapsed);
      this.velocity = this.velocity === 0 ? measured : this.velocity * (1 - SMOOTHING) + measured * SMOOTHING;
    }
    this.tvPosition = position;
    this.tvAt = now;
  }

  /** The user scrolled the page to `position` at `now`; the page leads until the TV catches up */
  onUserScrolled(position: number, now: number): void {
    this.userPosition = position;
    this.userAt = now;
  }

  /** Where the page should be at `now`, or null to leave it (the user leads, or the TV hasn't said) */
  target(now: number): number | null {
    if (this.userPosition !== null || this.tvPosition === null) return null;
    const ahead = Math.min(this.maxGuessMs, Math.max(0, now - this.tvAt));
    return this.tvPosition + this.velocity * ahead;
  }
}
