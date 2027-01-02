/**
 * Runs on the audio thread: passes what the microphone hears to the port it's given, a chunk at a time. Nothing else happens
 * here, since a slow step on this thread drops audio.
 */

/** Samples sent at a time: about 43 ms at 48 kHz, as often as they're analyzed */
const CHUNK_SIZE = 2048;

/** What the audio thread has, which the DOM's types don't include */
declare class AudioWorkletProcessor {
  /** The port to the node on the page */
  readonly port: MessagePort;
}
/** Makes `processor` available to the page as `name` */
declare function registerProcessor(name: string, processor: typeof AudioWorkletProcessor): void;

registerProcessor(
  'capture',
  class extends AudioWorkletProcessor {
    /** Where the samples go, or null before it's given one and after the microphone closes */
    private output: MessagePort | null = null;
    /** Whether the microphone was closed, so the browser can drop this */
    private closed = false;
    /** The samples not sent yet */
    private chunk = new Float32Array(CHUNK_SIZE);
    /** How many of `chunk`'s samples are filled */
    private filled = 0;

    constructor() {
      super();
      // a port to send to, or null once the microphone is closed
      this.port.onmessage = ({ data }: MessageEvent<MessagePort | null>) => {
        this.output = data;
        this.closed = data === null;
      };
    }

    /** Called with each 128 or so samples; returns whether to go on */
    process([[samples]]: Float32Array[][]): boolean {
      // no channels while nothing is connected
      if (!this.output || !samples) return !this.closed;
      let read = 0;
      while (read < samples.length) {
        const count = Math.min(CHUNK_SIZE - this.filled, samples.length - read);
        this.chunk.set(samples.subarray(read, read + count), this.filled);
        this.filled += count;
        read += count;
        if (this.filled < CHUNK_SIZE) continue;
        this.output.postMessage(this.chunk, [this.chunk.buffer]);
        this.chunk = new Float32Array(CHUNK_SIZE);
        this.filled = 0;
      }
      return true;
    }
  },
);
