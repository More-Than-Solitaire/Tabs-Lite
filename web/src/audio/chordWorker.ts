/** The worker Smart Scroll listens in, so analyzing what's heard never holds up scrolling. `chordAudio.ts` starts it. */
import type { ChordFollowCalibrationResult } from '../model/chordCalibrator';
import type { ChordFollowState, SeekPrecision } from '../model/chordFollower';
import type { ChordFollowSessionReport, ChordFollowTab, SessionDetails } from '../model/chordFollowReport';
import { CalibrationListener, FollowListener, type CalibrationProgress, type FollowOptions } from '../model/chordListening';
import type { ChordSequence } from '../model/chordSequence';
import type { ChordFollowCalibration } from '../model/chordTemplate';

/** What the page asks of the worker: to follow or calibrate first, then the rest */
export type WorkerRequest =
  | { type: 'follow'; options: FollowOptions }
  | { type: 'calibrate'; sequence: ChordSequence; startIndex: number; tab: ChordFollowTab | null }
  /** The microphone was opened; its samples come through `port` */
  | { type: 'open'; port: MessagePort; sampleRate: number }
  | { type: 'seek'; eventIndex: number; precision: SeekPrecision }
  | { type: 'visible'; eventIndex: number | null }
  | { type: 'next' }
  | { type: 'position'; eventIndex: number }
  | { type: 'finish'; capo: number; current: ChordFollowCalibration; instrument: string }
  /** Following is over: says how it went */
  | { type: 'report'; details: SessionDetails };

/** What the worker tells the page */
export type WorkerReply =
  /** `seeks` is how many seeks it had been asked for by then */
  | { type: 'state'; state: ChordFollowState; seeks: number }
  | { type: 'progress'; progress: CalibrationProgress }
  | { type: 'finished'; result: ChordFollowCalibrationResult | null }
  | { type: 'reported'; report: ChordFollowSessionReport | null };

/** Follows the chords, or null when calibrating */
let following: FollowListener | null = null;
/** Calibrates, or null when following */
let calibrating: CalibrationListener | null = null;
/** How many times the page has asked to seek */
let seeks = 0;
/** Where the microphone's samples come from, or null before it opens */
let samples: MessagePort | null = null;

/** Tells the page something */
const reply = (message: WorkerReply) => postMessage(message);

/** Takes in the samples coming through `port` from now on, at `sampleRate` Hz */
function open(port: MessagePort, sampleRate: number): void {
  // what's left of the last microphone's sound mustn't mix with this one's
  samples?.close();
  samples = port;
  const listener = following ?? calibrating;
  listener?.open(sampleRate);
  port.onmessage = ({ data }: MessageEvent<Float32Array>) => listener?.hear(data);
}

addEventListener('message', ({ data }: MessageEvent<WorkerRequest>) => {
  switch (data.type) {
    case 'follow':
      following = new FollowListener(data.options, (state) => reply({ type: 'state', state, seeks }));
      break;
    case 'calibrate':
      calibrating = new CalibrationListener(data.sequence, data.startIndex, (progress) => reply({ type: 'progress', progress }), data.tab);
      break;
    case 'open':
      open(data.port, data.sampleRate);
      break;
    case 'seek':
      seeks++;
      following?.seek(data.eventIndex, data.precision);
      break;
    case 'visible':
      following?.setLastVisible(data.eventIndex);
      break;
    case 'next':
      calibrating?.next();
      break;
    case 'position':
      calibrating?.setPosition(data.eventIndex);
      break;
    case 'finish':
      reply({ type: 'finished', result: calibrating?.finish(data.capo, data.current, data.instrument) ?? null });
      break;
    case 'report':
      reply({ type: 'reported', report: following?.sessionReport(data.details) ?? null });
  }
});
