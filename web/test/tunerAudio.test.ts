import { afterEach, beforeEach, expect, it, vi } from 'vitest';

const node = () => ({ connect: vi.fn(), disconnect: vi.fn(), start: vi.fn(), stop: vi.fn() });
const track = { stop: vi.fn() };
const session = { type: 'auto' };
const context = {
  state: 'running',
  sampleRate: 48_000,
  resume: vi.fn(async () => {}),
  createBuffer: (_: number, length: number) => ({ getChannelData: () => new Float32Array(length) }),
  createBufferSource: node,
  createMediaStreamSource: node,
  createAnalyser: () => ({ ...node(), fftSize: 0, getFloatTimeDomainData: () => {} }),
};
/** The session's type at the moment the microphone was asked for */
let typeWhenAsked = '';
const getUserMedia = vi.fn();

let audio: typeof import('../src/audio/tunerAudio');

beforeEach(async () => {
  vi.useFakeTimers();
  vi.resetModules();
  session.type = 'auto';
  context.state = 'running';
  context.resume.mockClear();
  track.stop.mockClear();
  getUserMedia.mockReset().mockImplementation(async () => {
    typeWhenAsked = session.type;
    return { getTracks: () => [track] };
  });
  vi.stubGlobal('window', globalThis);
  vi.stubGlobal('navigator', { audioSession: session, mediaDevices: { getUserMedia } });
  vi.stubGlobal('AudioContext', function () {
    return context;
  });
  audio = await import('../src/audio/tunerAudio');
});
afterEach(() => {
  vi.useRealTimers();
  vi.unstubAllGlobals();
});

it('plays tones as playback, which the silent switch leaves alone', () => {
  audio.playTone(440);
  expect(session.type).toBe('playback');
});

it('can record before it asks for the microphone, and until it stops', async () => {
  const listener = await audio.listen(4096, () => {});
  expect(typeWhenAsked).toBe('play-and-record');
  audio.playTone(440);
  expect(session.type).toBe('play-and-record');
  listener.stop();
  expect(session.type).toBe('playback');
  expect(track.stop).toHaveBeenCalled();
});

it('goes back to playback when the microphone is refused', async () => {
  getUserMedia.mockRejectedValue(new DOMException('', 'NotAllowedError'));
  await expect(audio.listen(4096, () => {})).rejects.toThrow();
  expect(session.type).toBe('playback');
});

it('releases the microphone if the audio cannot start', async () => {
  context.state = 'interrupted';
  context.resume.mockRejectedValueOnce(new Error('interrupted'));
  await expect(audio.listen(4096, () => {})).rejects.toThrow('interrupted');
  expect(track.stop).toHaveBeenCalled();
  expect(session.type).toBe('playback');
});

it.each(['suspended', 'interrupted'])('resumes audio that is %s', async (state) => {
  context.state = state;
  audio.playTone(440);
  expect(context.resume).toHaveBeenCalledTimes(1);
  (await audio.listen(4096, () => {})).stop();
  expect(context.resume).toHaveBeenCalledTimes(2);
});

it('works in browsers without audio sessions', async () => {
  vi.stubGlobal('navigator', { mediaDevices: { getUserMedia } });
  audio.playTone(440);
  (await audio.listen(4096, () => {})).stop();
});
