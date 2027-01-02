/**
 * Listens to the microphone to follow a tab's chords (Smart Scroll) or to calibrate that. The audio goes straight from the audio
 * thread to a worker, which works out the notes and forgets it; it's never recorded or sent anywhere. What leaves the worker is the
 * position, and numbers about how it went (`chordFollowReport.ts`).
 */
import type { ChordFollowCalibrationResult } from '../model/chordCalibrator';
import type { ChordFollowState, SeekPrecision } from '../model/chordFollower';
import type { ChordFollowSessionReport, ChordFollowTab, SessionDetails } from '../model/chordFollowReport';
import type { CalibrationProgress, FollowOptions } from '../model/chordListening';
import type { ChordSequence } from '../model/chordSequence';
import type { ChordFollowCalibration } from '../model/chordTemplate';
import captureUrl from './captureWorklet?worker&url';
import type { WorkerReply, WorkerRequest } from './chordWorker';
import { openMicrophone, type Microphone } from './tunerAudio';

/**
 * Why listening stopped by itself: the user or browser refused the microphone, a call or another app took it, or it (or the
 * analysis) failed
 */
export type ListeningFailure = 'refused' | 'interrupted' | 'failed';

/** Following a tab's chords, until it's stopped; that has to be done also after it failed */
export interface ChordFollowing {
  /** Moves to the chord at `eventIndex`, which the player tapped or scrolled to */
  seek(eventIndex: number, precision: SeekPrecision): void;
  /** The last chord on the player's screen is now `eventIndex` (null if unknown), which it doesn't move past */
  setLastVisible(eventIndex: number | null): void;
  /** Turns the microphone off for good. Returns how following went, or null if too little was heard, the analysis failed or `details` is null. */
  stop(details: SessionDetails | null): Promise<ChordFollowSessionReport | null>;
}

/** Calibrating chord following, until it's finished or cancelled */
export interface ChordCalibration {
  /** Turns the microphone off while the screen is away, keeping what was heard */
  pause(): void;
  /** Turns the microphone back on after `pause` */
  resume(): void;
  /** The player moved on to the next chord */
  next(): void;
  /** The player says they're on the chord at `eventIndex` */
  setPosition(eventIndex: number): void;
  /**
   * Turns the microphone off and works out a calibration to use instead of `current` on a tab with `capo`: null if too little was
   * heard. Fails if it can't be worked out. `instrument`, the one picked in the settings, is for its report.
   */
  finish(capo: number, current: ChordFollowCalibration, instrument: string): Promise<ChordFollowCalibrationResult | null>;
  /** Turns the microphone off and forgets what was heard */
  cancel(): void;
}

/**
 * Starts following the chords as `options` say, asking for the microphone the first time; call it from a tap, or the browser may not
 * start the audio. `onFailure` is called at most once, after which it has stopped.
 */
export function followChords(
  options: FollowOptions,
  onState: (state: ChordFollowState) => void,
  onFailure: (failure: ListeningFailure) => void,
): ChordFollowing {
  let seeks = 0;
  /** Takes the report, once it's stopped */
  let reported: ((report: ChordFollowSessionReport | null) => void) | null = null;
  const finish = (report: ChordFollowSessionReport | null) => {
    listening.stop();
    reported?.(report);
  };
  const listening = new Listening(
    (message) => {
      if (message.type === 'reported') finish(message.report);
      // one worked out before the last seek arrived would show the place from before it
      if (message.type === 'state' && message.seeks === seeks && !reported) onState(message.state);
    },
    (failure) => (reported ? finish(null) : onFailure(failure)),
  );
  listening.ask({ type: 'follow', options });
  listening.open();
  return {
    seek(eventIndex, precision) {
      seeks++;
      listening.ask({ type: 'seek', eventIndex, precision });
    },
    setLastVisible: (eventIndex) => listening.ask({ type: 'visible', eventIndex }),
    stop: (details) =>
      new Promise((resolve) => {
        reported = resolve;
        listening.close();
        if (details && listening.canAnalyze) listening.ask({ type: 'report', details });
        else finish(null);
      }),
  };
}

/** Starts calibrating from the chord at `startIndex` of `sequence`, which is `tab`'s (null if unknown); otherwise as `followChords`. */
export function calibrateChords(
  sequence: ChordSequence,
  startIndex: number,
  tab: ChordFollowTab | null,
  onProgress: (progress: CalibrationProgress) => void,
  onFailure: (failure: ListeningFailure) => void,
): ChordCalibration {
  /** Settles `finish`, once it's called */
  let finished: Settle | null = null;
  const listening = new Listening(
    (message) => {
      if (message.type === 'progress') onProgress(message.progress);
      if (message.type !== 'finished') return;
      listening.stop();
      finished?.resolve(message.result);
    },
    (failure) => {
      listening.stop();
      if (finished) finished.reject(new Error("Couldn't work out a calibration"));
      else onFailure(failure);
    },
  );
  listening.ask({ type: 'calibrate', sequence, startIndex, tab });
  listening.open();
  return {
    pause: () => listening.close(),
    resume: () => listening.open(),
    next: () => listening.ask({ type: 'next' }),
    setPosition: (eventIndex) => listening.ask({ type: 'position', eventIndex }),
    finish(capo, current, instrument) {
      listening.close();
      return new Promise((resolve, reject) => {
        finished = { resolve, reject };
        listening.ask({ type: 'finish', capo, current, instrument });
      });
    },
    cancel: () => listening.stop(),
  };
}

/** How to settle `ChordCalibration.finish`'s promise */
interface Settle {
  /** Gives it its result */
  resolve(result: ChordFollowCalibrationResult | null): void;
  /** Makes it fail */
  reject(error: Error): void;
}

/** A worker, and the microphone it hears */
class Listening {
  /** Analyzes what's heard */
  private readonly worker = new Worker(new URL('./chordWorker.ts', import.meta.url), { type: 'module' });
  /** Turns the microphone off, or null while it's off */
  private closeMicrophone: (() => void) | null = null;
  /** Whether it has stopped for good */
  private stopped = false;
  /** Whether the microphone was refused or taken away, after which the worker can still say how it went */
  private microphoneFailed = false;

  /** `onReply` gets what the worker says, and `onFailure` is called if it stops by itself */
  constructor(
    onReply: (message: WorkerReply) => void,
    private readonly onFailure: (failure: ListeningFailure) => void,
  ) {
    // a message sent just before stopping can still arrive
    this.worker.onmessage = ({ data }: MessageEvent<WorkerReply>) => this.stopped || onReply(data);
    this.worker.onerror = () => {
      const reported = this.stopped || this.microphoneFailed;
      this.stop();
      if (!reported) onFailure('failed');
    };
  }

  /** Whether the worker still answers */
  get canAnalyze(): boolean {
    return !this.stopped;
  }

  /** Sends `request` to the worker, with the port it has, if any */
  ask(request: WorkerRequest): void {
    this.worker.postMessage(request, request.type === 'open' ? [request.port] : []);
  }

  /** Turns the microphone on, if it's off */
  open(): void {
    if (this.stopped || this.microphoneFailed || this.closeMicrophone) return;
    let microphone: Microphone | null = null;
    let node: AudioWorkletNode | null = null;
    const close = () => {
      node?.port.postMessage(null);
      node?.disconnect();
      microphone?.close();
    };
    this.closeMicrophone = close;
    /** Whether this microphone was turned off meanwhile, as it can be while the user is asked to allow it */
    const isClosed = () => this.closeMicrophone !== close;
    const connect = async () => {
      const opened = await openMicrophone(() => isClosed() || this.fail('interrupted'));
      if (isClosed()) return opened.close();
      microphone = opened;
      const { context } = opened.source;
      await context.audioWorklet.addModule(captureUrl);
      if (isClosed()) return;
      node = new AudioWorkletNode(context, 'capture', { channelCount: 1, channelCountMode: 'explicit' });
      const { port1, port2 } = new MessageChannel();
      node.port.postMessage(port1, [port1]);
      this.ask({ type: 'open', port: port2, sampleRate: context.sampleRate });
      opened.source.connect(node);
      // it plays only silence, but browsers may not run what isn't connected to the speakers
      node.connect(context.destination);
    };
    connect().catch((e: unknown) => {
      if (!isClosed()) this.fail((e as Error).name === 'NotAllowedError' ? 'refused' : 'failed');
    });
  }

  /** Turns the microphone off, keeping the worker */
  close(): void {
    const close = this.closeMicrophone;
    this.closeMicrophone = null;
    close?.();
  }

  /** Turns the microphone off and ends the worker */
  stop(): void {
    this.stopped = true;
    this.close();
    this.worker.terminate();
  }

  /** Turns the microphone off because of `failure`, once */
  private fail(failure: ListeningFailure): void {
    if (this.stopped || this.microphoneFailed) return;
    this.microphoneFailed = true;
    this.close();
    this.onFailure(failure);
  }
}
