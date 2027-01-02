import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { calibrateChords, followChords } from '../src/audio/chordAudio';
import type { WorkerReply, WorkerRequest } from '../src/audio/chordWorker';
import { openMicrophone } from '../src/audio/tunerAudio';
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
  following.stop();
  expect(closeMicrophone).toHaveBeenCalledTimes(1);
  expect(worker.terminate).toHaveBeenCalled();
  // one sent before it stopped
  worker.onmessage({ data: { type: 'state', state, seeks: 0 } });
  expect(onState).toHaveBeenCalledTimes(1);
});

it('leaves the microphone off if stopped while the user is asked to allow it', async () => {
  const onFailure = vi.fn();
  followChords({ sequence }, vi.fn(), onFailure).stop();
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
  followChords({ sequence }, vi.fn(), onFailure);
  await settle();
  expect(onFailure.mock.calls).toEqual([[failure]]);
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

it('keeps what was heard for calibrating while the microphone is off', async () => {
  const calibration = calibrateChords(sequence, 0, vi.fn(), vi.fn());
  await settle();
  calibration.pause();
  expect(closeMicrophone).toHaveBeenCalledTimes(1);
  expect(worker.terminate).not.toHaveBeenCalled();
  calibration.resume();
  await settle();
  expect(worker.asked).toEqual(['calibrate', 'open', 'open']);
});

it('works out the calibration with the microphone off', async () => {
  const calibration = calibrateChords(sequence, 0, vi.fn(), vi.fn());
  await settle();
  const result = calibration.finish(0, DEFAULT_CALIBRATION);
  expect(closeMicrophone).toHaveBeenCalledTimes(1);
  expect(worker.asked.at(-1)).toBe('finish');
  worker.onmessage({ data: { type: 'finished', result: null } });
  expect(await result).toBeNull();
  expect(worker.terminate).toHaveBeenCalled();
});

it('fails to calibrate if the worker does', async () => {
  const onFailure = vi.fn();
  const result = calibrateChords(sequence, 0, vi.fn(), onFailure).finish(0, DEFAULT_CALIBRATION);
  worker.onerror();
  await expect(result).rejects.toThrow();
  expect(onFailure).not.toHaveBeenCalled();
});
