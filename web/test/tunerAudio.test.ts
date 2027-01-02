import { afterEach, beforeEach, expect, it, vi } from 'vitest';

const node = () => ({ connect: vi.fn(), disconnect: vi.fn(), start: vi.fn(), stop: vi.fn(), onended: null as (() => void) | null });
/** The tones played, in order */
const tones: ReturnType<typeof node>[] = [];
const track = Object.assign(new EventTarget(), { stop: vi.fn(), readyState: 'live', muted: false });
const session = { type: 'auto' };
const context = Object.assign(new EventTarget(), {
  state: 'running',
  sampleRate: 48_000,
  resume: vi.fn(async () => {}),
  suspend: vi.fn(async () => {}),
  createBuffer: (_: number, length: number) => ({ getChannelData: () => new Float32Array(length) }),
  createBufferSource: () => {
    tones.push(node());
    return tones.at(-1);
  },
  createMediaStreamSource: () => ({ ...node(), context }),
  createAnalyser: () => ({ ...node(), fftSize: 0, getFloatTimeDomainData: () => {} }),
});
/** What waits for a finger to let go */
let touchEnd: (() => void) | null = null;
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
  context.suspend.mockClear();
  tones.length = 0;
  track.stop.mockClear();
  track.muted = false;
  getUserMedia.mockReset().mockImplementation(async () => {
    typeWhenAsked = session.type;
    return { getTracks: () => [track] };
  });
  vi.stubGlobal('window', globalThis);
  touchEnd = null;
  vi.stubGlobal('addEventListener', (type: string, listener: () => void) => void (type === 'touchend' && (touchEnd = listener)));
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

it('lets go of the audio when the microphone is refused', async () => {
  getUserMedia.mockRejectedValue(new DOMException('', 'NotAllowedError'));
  await expect(audio.listen(4096, () => {})).rejects.toThrow();
  expect(session.type).toBe('auto');
});

it('releases the microphone if the audio cannot start', async () => {
  context.state = 'interrupted';
  context.resume.mockRejectedValueOnce(new Error('interrupted'));
  await expect(audio.listen(4096, () => {})).rejects.toThrow('interrupted');
  expect(track.stop).toHaveBeenCalled();
  expect(session.type).toBe('auto');
});

it('gives up when the audio waits for a tap that never comes', async () => {
  context.resume.mockReturnValueOnce(new Promise(() => {}));
  const listening = expect(audio.listen(4096, () => {})).rejects.toThrow("didn't start");
  await vi.advanceTimersByTimeAsync(5000);
  await listening;
  expect(track.stop).toHaveBeenCalled();
});

it("lets other apps' music go on once the last tone has ended", () => {
  audio.playTone(440);
  audio.playTone(220);
  context.suspend.mockClear();
  tones[0].onended!(); // cut short by the second
  expect(context.suspend).not.toHaveBeenCalled();
  tones[1].onended!();
  expect(context.suspend).toHaveBeenCalledTimes(1);
  expect(session.type).toBe('auto');
});

it('keeps the audio while the tuner listens', async () => {
  const listener = await audio.listen(4096, () => {});
  audio.playTone(440);
  context.suspend.mockClear();
  tones[0].onended!();
  expect(context.suspend).not.toHaveBeenCalled();
  listener.stop();
  expect(context.suspend).toHaveBeenCalledTimes(1);
});

it.each(['suspended', 'interrupted'])('resumes audio that is %s', async (state) => {
  context.state = state;
  audio.playTone(440);
  expect(context.resume).toHaveBeenCalledTimes(1);
  (await audio.listen(4096, () => {})).stop();
  expect(context.resume).toHaveBeenCalledTimes(2);
});

it('starts a tone played by a long press once the finger lets go, unless another took over', () => {
  context.state = 'suspended';
  audio.playTone(440);
  const letGo = touchEnd!;
  context.resume.mockClear();
  letGo();
  expect(context.resume).toHaveBeenCalledTimes(1);
  audio.playTone(220);
  context.resume.mockClear();
  letGo();
  expect(context.resume).not.toHaveBeenCalled();
});

it('works in browsers without audio sessions', async () => {
  vi.stubGlobal('navigator', { mediaDevices: { getUserMedia } });
  audio.playTone(440);
  (await audio.listen(4096, () => {})).stop();
});

it('says when a call or another app takes the microphone, but not when it comes back at once', async () => {
  const onInterrupted = vi.fn();
  const listener = await audio.listen(4096, () => {}, onInterrupted);
  track.muted = true;
  track.dispatchEvent(new Event('mute'));
  track.muted = false;
  await vi.advanceTimersByTimeAsync(5000);
  expect(onInterrupted).not.toHaveBeenCalled();
  context.state = 'interrupted';
  context.dispatchEvent(new Event('statechange'));
  await vi.advanceTimersByTimeAsync(5000);
  expect(onInterrupted).toHaveBeenCalledTimes(1);
  listener.stop();
});

it('is not interrupted by its own stopping', async () => {
  const onInterrupted = vi.fn();
  (await audio.listen(4096, () => {}, onInterrupted)).stop();
  context.state = 'suspended';
  context.dispatchEvent(new Event('statechange'));
  await vi.advanceTimersByTimeAsync(5000);
  expect(onInterrupted).not.toHaveBeenCalled();
});
