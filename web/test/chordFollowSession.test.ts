// the scenarios of the app's ChordFollowingTest and ChordCalibrationTest that are the session's
import { beforeEach, expect, it, vi, type Mock } from 'vitest';
import type { ChordFollowing, ListeningFailure } from '../src/audio/chordAudio';
import { ChordFollowSession, type FollowSessionHost, type FollowSessionState } from '../src/audio/chordFollowSession';
import type { ChordFollowState } from '../src/model/chordFollower';
import type { ChordFollowSessionReport } from '../src/model/chordFollowReport';
import type { CalibrationProgress, FollowOptions } from '../src/model/chordListening';
import { DEFAULT_CALIBRATION } from '../src/model/chordTemplate';
import { sequenceOf } from './syntheticGuitar';

const song = sequenceOf('{ch:C} {ch:G} {ch:Am} {ch:F} {ch:C} {ch:G}');
const transposed = sequenceOf('{ch:D} {ch:A} {ch:Bm} {ch:G} {ch:D} {ch:A}');

/** Microphones open now */
let open: number;
let time: number;
let shown: FollowSessionState;
let started: { options: FollowOptions; say: (state: Partial<ChordFollowState>) => void; fail: (failure: ListeningFailure) => void }[];
let seek: Mock<ChordFollowing['seek']>;
let progress: (progress: CalibrationProgress) => void;
let calibrationFails: (failure: ListeningFailure) => void;
let finish: { resolve: (result: unknown) => void; reject: (error: Error) => void };
/** Whether someone is signed in */
let signedIn: boolean;
const tab = { tabId: '42', transpose: 1, simplified: false };
let host: FollowSessionHost;
let session: ChordFollowSession;

beforeEach(() => {
  open = time = 0;
  signedIn = true;
  started = [];
  seek = vi.fn();
  /** Something that listens until it's stopped */
  const listening = () => {
    let on = true;
    open++;
    return () => {
      if (on) open--;
      on = false;
    };
  };
  host = {
    audio: {
      followChords: (options, onState, onFailure) => {
        const stop = listening();
        const say = (state: Partial<ChordFollowState>) => onState({ eventIndex: 0, confidence: 1, status: 'Following', keyOffset: 0, struggling: false, ...state });
        started.push({ options, say, fail: (failure) => (stop(), onFailure(failure)) });
        return {
          seek,
          setLastVisible: vi.fn(),
          stop: async (details) => {
            stop();
            return details && ({ ...details, tab: options.tab } as ChordFollowSessionReport);
          },
        };
      },
      calibrateChords: (_, __, ___, onProgress, onFailure) => {
        const stop = listening();
        progress = onProgress;
        calibrationFails = (failure) => (stop(), onFailure(failure));
        return {
          pause: stop,
          resume: vi.fn(),
          next: vi.fn(),
          setPosition: vi.fn(),
          cancel: stop,
          finish: () => {
            stop();
            return new Promise((resolve, reject) => (finish = { resolve: resolve as (result: unknown) => void, reject }));
          },
        };
      },
    },
    calibration: () => null,
    saveCalibration: vi.fn(),
    onState: (state) => void (shown = state),
    onStruggling: vi.fn(),
    onCalibrated: vi.fn(),
    onFailure: vi.fn(),
    tab: () => tab,
    instrument: () => 'guitar',
    isSignedIn: () => signedIn,
    sendSession: vi.fn(),
    sendCalibration: vi.fn(),
    onError: vi.fn(),
    now: () => time,
  };
  session = new ChordFollowSession(host);
});

/** Plays enough to finish calibrating */
const playThrough = () => progress({ eventIndex: 3, chordChanges: 6, canFinish: true });
/** Lets a promise's answer arrive */
const settle = () => new Promise((resolve) => setTimeout(resolve));

it('shows where the player is, and turns the microphone off when stopped', () => {
  session.start(song, 2, 1);
  expect(started[0].options).toMatchObject({ capo: 2, startIndex: 1 });
  expect(shown).toMatchObject({ eventIndex: 1, status: 'Listening' });
  started[0].say({ eventIndex: 2 });
  expect(shown).toMatchObject({ eventIndex: 2, status: 'Following' });
  session.stop();
  expect(shown).toEqual({ eventIndex: null, status: null, calibration: null });
  expect(open).toBe(0);
});

it('listens again for the new chords when the tab is transposed, from the same place', () => {
  session.start(song, 0, 0);
  started[0].say({ eventIndex: 3 });
  session.start(transposed, 0);
  expect(started[1].options).toMatchObject({ sequence: transposed, startIndex: 3 });
  expect(open).toBe(1);
});

it('moves to a chord tapped at once', () => {
  session.start(song, 0, 0);
  session.setPosition(4, 'Exact');
  expect(seek).toHaveBeenCalledWith(4, 'Exact');
  expect(shown.eventIndex).toBe(4);
});

it('offers to calibrate once, after several corrections in a minute', () => {
  session.start(song, 0, 0);
  // as following starts
  for (let i = 0; i < 5; i++) session.setPosition(i, 'Scrolled');
  for (time of [10_000, 90_000, 100_000]) session.setPosition(1, 'Near');
  expect(host.onStruggling).not.toHaveBeenCalled();
  time = 110_000;
  session.setPosition(2, 'Near');
  started[0].say({ struggling: true });
  expect(host.onStruggling).toHaveBeenCalledTimes(1);
});

it('offers to calibrate when the follower is struggling', () => {
  session.start(song, 0, 0);
  started[0].say({ struggling: true });
  expect(host.onStruggling).toHaveBeenCalledTimes(1);
});

it('uses a calibration that helped, with the key it found for these chords only', async () => {
  session.start(song, 0, 0);
  session.startCalibration();
  expect(open).toBe(1);
  void session.finishCalibration(); // too early
  expect(shown.calibration).toMatchObject({ fitting: false, canFinish: false });
  playThrough();
  void session.finishCalibration();
  expect(shown.calibration?.fitting).toBe(true);
  expect(open).toBe(0);
  const calibration = { ...DEFAULT_CALIBRATION, sharpness: 9 };
  const report = { capo: 0 };
  finish.resolve({ calibration, keyOffset: 2, improved: true, report });
  await settle();
  expect(host.saveCalibration).toHaveBeenCalledWith(calibration);
  expect(host.onCalibrated).toHaveBeenCalledWith('improved');
  expect(host.sendCalibration).toHaveBeenCalledWith(report);
  expect(started[1].options).toMatchObject({ startIndex: 3, knownKeyOffset: 2 });
  session.start(transposed, 0);
  expect(started[2].options.knownKeyOffset).toBeUndefined();
});

it('changes nothing when calibrating did not help, heard too little or failed', async () => {
  for (const [end, outcome] of [
    [() => finish.resolve({ calibration: DEFAULT_CALIBRATION, keyOffset: 0, improved: false }), 'notBetter'],
    [() => finish.resolve(null), 'tooShort'],
    [() => finish.reject(new Error('no')), 'tooShort'],
  ] as const) {
    session.start(song, 0, 0);
    session.startCalibration();
    playThrough();
    void session.finishCalibration();
    end();
    await settle();
    expect(host.onCalibrated).toHaveBeenLastCalledWith(outcome);
    expect(shown.calibration).toBeNull();
    session.stop();
  }
  expect(host.onError).toHaveBeenCalledTimes(1);
  expect(host.saveCalibration).not.toHaveBeenCalled();
});

it('follows again after a calibration is cancelled, or the chords change during one', () => {
  session.start(song, 0, 0);
  session.startCalibration();
  session.cancelCalibration();
  expect(started).toHaveLength(2);
  session.startCalibration();
  session.start(transposed, 0);
  expect(shown.calibration).toBeNull();
  expect(started).toHaveLength(3);
  expect(open).toBe(1);
});

it('leaves the microphone off if autoscroll was paused while the calibration was worked out', async () => {
  session.start(song, 0, 0);
  session.startCalibration();
  playThrough();
  void session.finishCalibration();
  session.stop();
  finish.resolve({ calibration: DEFAULT_CALIBRATION, keyOffset: 0, improved: true });
  await settle();
  expect(host.saveCalibration).toHaveBeenCalled();
  expect(started).toHaveLength(1);
  expect(open).toBe(0);
});

it('says when the microphone fails, and ends a calibration with it', () => {
  session.start(song, 0, 0);
  started[0].fail('refused');
  expect(host.onFailure).toHaveBeenCalledWith('refused');
  expect(shown.status).toBeNull();
  session.start(song, 0, 0);
  session.startCalibration();
  calibrationFails('interrupted');
  expect(shown.calibration).toBeNull();
  expect(open).toBe(0);
});

/** What's sent about sessions so far */
const sent = () => vi.mocked(host.sendSession).mock.calls.map(([report]) => report);

it('sends how following went each time it stops, and which tab it was', async () => {
  session.start(song, 0, 0);
  expect(sent()).toHaveLength(0);
  session.start(transposed, 0);
  session.close();
  await settle();
  const report = { instrument: 'guitar', calibrationOffered: false, calibrationStarted: false, tab };
  expect(sent()).toEqual([report, report]);
});

it('says in the report that calibrating was offered and started', async () => {
  session.start(song, 0, 0);
  started[0].say({ struggling: true });
  session.startCalibration();
  session.cancelCalibration();
  session.stop();
  await settle();
  expect(sent()).toMatchObject([
    { calibrationOffered: true, calibrationStarted: true },
    { calibrationOffered: false, calibrationStarted: false },
  ]);
});

it('sends how it went until a call took the microphone', async () => {
  session.start(song, 0, 0);
  started[0].fail('interrupted');
  await settle();
  expect(sent()).toHaveLength(1);
});

it('sends nothing once signed out', async () => {
  session.start(song, 0, 0);
  signedIn = false;
  session.startCalibration();
  playThrough();
  void session.finishCalibration();
  finish.resolve({ calibration: DEFAULT_CALIBRATION, keyOffset: 0, improved: false, report: {} });
  await settle();
  expect(sent()).toHaveLength(0);
  expect(host.sendCalibration).not.toHaveBeenCalled();
});
