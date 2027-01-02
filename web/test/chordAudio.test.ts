import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { calibrateChords, followChords } from '../src/audio/chordAudio';
import type { WorkerReply, WorkerRequest } from '../src/audio/chordWorker';
import { openMicrophone } from '../src/audio/tunerAudio';
import type { ChordFollowSessionReport } from '../src/model/chordFollowReport';
import { DEFAULT_CALIBRATION } from '../src/model/chordTemplate';
import { sequenceOf } from './syntheticGuitar';

vi.mock('../src/audio/captureWorklet?worker&url', () => ({ default: '/capture.js' }));
vi.mock('../src/audio/tunerAudio', () => ({ openMicrophone: vi.fn() }));

/** The worker started last */
let worker: FakeWorker;
class FakeWorker {
  onmessage!: (event: { data: WorkerReply }) => void;
  onerror!: () => void;
  asked: string[] = [];
  terminate = vi.fn();
  constructor() {
    worker = this;
  }
  postMessage = (request: WorkerRequest) => void this.asked.push(request.type);
}

const closeMicrophone = vi.fn();
const context = { sampleRate: 48_000, destination: {}, audioWorklet: { addModule: vi.fn(async () => {}) } };
/** Takes the microphone away, as a call does */
let interrupt: () => void;
const microphone = { source: { context, connect: vi.fn() }, close: closeMicrophone } as unknown as Awaited<ReturnType<typeof openMicrophone>>;

const sequence = sequenceOf('{ch:C} {ch:G}');
/** Lets the microphone open */
const settle = () => new Promise((resolve) => setTimeout(resolve));

beforeEach(() => {
  vi.stubGlobal('Worker', FakeWorker);
  vi.stubGlobal(
    'AudioWorkletNode',
    class {
      port = { postMessage: vi.fn() };
      connect = vi.fn();
      disconnect = vi.fn();
    },
  );
  closeMicrophone.mockClear();
  vi.mocked(openMicrophone).mockReset().mockImplementation(async (onInterrupted) => {
    interrupt = onInterrupted!;
    return microphone;
  });
});
afterEach(() => void vi.unstubAllGlobals());

it('sends the microphone to the worker, and turns both off when stopped', async () => {
  const onState = vi.fn();
  const following = followChords({ sequence }, onState, vi.fn());
  await settle();
  expect(worker.asked).toEqual(['follow', 'open']);
  const state = { eventIndex: 1, confidence: 1, status: 'Following', keyOffset: 0, struggling: false } as const;
  worker.onmessage({ data: { type: 'state', state, seeks: 0 } });
  expect(onState).toHaveBeenCalledWith(state);
  void following.stop(null);
  expect(closeMicrophone).toHaveBeenCalledTimes(1);
  expect(worker.terminate).toHaveBeenCalled();
  // one sent before it stopped
  worker.onmessage({ data: { type: 'state', state, seeks: 0 } });
  expect(onState).toHaveBeenCalledTimes(1);
});

it('leaves the microphone off if stopped while the user is asked to allow it', async () => {
  const onFailure = vi.fn();
  followChords({ sequence }, vi.fn(), onFailure).stop(null);
  await settle();
  expect(closeMicrophone).toHaveBeenCalledTimes(1);
  expect(worker.asked).not.toContain('open');
  expect(onFailure).not.toHaveBeenCalled();
});

it.each([
  ['refused', new DOMException('', 'NotAllowedError')],
  ['failed', new DOMException('', 'NotFoundError')],
])('says when the microphone is %s', async (failure, error) => {
  vi.mocked(openMicrophone).mockRejectedValue(error);
  const onFailure = vi.fn();
  const following = followChords({ sequence }, vi.fn(), onFailure);
  await settle();
  expect(onFailure.mock.calls).toEqual([[failure]]);
  void following.stop(null);
  expect(worker.terminate).toHaveBeenCalled();
});

it('stops, once, when a call takes the microphone', async () => {
  const onFailure = vi.fn();
  followChords({ sequence }, vi.fn(), onFailure);
  await settle();
  interrupt();
  worker.onerror();
  expect(onFailure.mock.calls).toEqual([['interrupted']]);
  expect(closeMicrophone).toHaveBeenCalledTimes(1);
});

const details = { instrument: 'guitar', calibrationOffered: false, calibrationStarted: false };

it('says how following went, with the microphone off, also after a call took it', async () => {
  for (const interrupted of [false, true]) {
    const onState = vi.fn();
    const following = followChords({ sequence }, onState, vi.fn());
    await settle();
    closeMicrophone.mockClear();
    if (interrupted) interrupt();
    const stopped = following.stop(details);
    expect(closeMicrophone).toHaveBeenCalledTimes(1);
    expect(worker.asked.at(-1)).toBe('report');
    worker.onmessage({ data: { type: 'state', state: { eventIndex: 1, confidence: 1, status: 'Following', keyOffset: 0, struggling: false }, seeks: 0 } });
    expect(onState).not.toHaveBeenCalled();
    const report = { tabChords: 2 } as ChordFollowSessionReport;
    worker.onmessage({ data: { type: 'reported', report } });
    expect(await stopped).toBe(report);
    expect(worker.terminate).toHaveBeenCalled();
  }
});

it('has no report if the analysis fails', async () => {
  const failed = followChords({ sequence }, vi.fn(), vi.fn());
  worker.onerror();
  expect(await failed.stop(details)).toBeNull();
  const failing = followChords({ sequence }, vi.fn(), vi.fn()).stop(details);
  worker.onerror();
  expect(await failing).toBeNull();
});

it('keeps what was heard for calibrating while the microphone is off', async () => {
  const calibration = calibrateChords(sequence, 0, null, vi.fn(), vi.fn());
  await settle();
  calibration.pause();
  expect(closeMicrophone).toHaveBeenCalledTimes(1);
  expect(worker.terminate).not.toHaveBeenCalled();
  calibration.resume();
  await settle();
  expect(worker.asked).toEqual(['calibrate', 'open', 'open']);
});

it('works out the calibration with the microphone off', async () => {
  const calibration = calibrateChords(sequence, 0, null, vi.fn(), vi.fn());
  await settle();
  const result = calibration.finish(0, DEFAULT_CALIBRATION, 'guitar');
  expect(closeMicrophone).toHaveBeenCalledTimes(1);
  expect(worker.asked.at(-1)).toBe('finish');
  worker.onmessage({ data: { type: 'finished', result: null } });
  expect(await result).toBeNull();
  expect(worker.terminate).toHaveBeenCalled();
});

it('fails to calibrate if the worker does', async () => {
  const onFailure = vi.fn();
  const result = calibrateChords(sequence, 0, null, vi.fn(), onFailure).finish(0, DEFAULT_CALIBRATION, 'guitar');
  worker.onerror();
  await expect(result).rejects.toThrow();
  expect(onFailure).not.toHaveBeenCalled();
});
