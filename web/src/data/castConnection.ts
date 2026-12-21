/**
 * The TV page's WebRTC connection to a phone (`/tv/cast`): it answers the phone's offer, takes the data channel the
 * phone opens, and carries the same text messages as Google Cast does to the Android TV app. Signaling is
 * non-trickle: every ICE candidate is in the offer and the answer, so one Firestore write each way is enough.
 */
import { fitsInMessage } from '../model/cast';

/** The STUN server both ends use to find their public addresses; there's no TURN server */
const ICE_SERVERS: RTCIceServer[] = [{ urls: 'stun:stun.l.google.com:19302' }];
/** How long to wait for every ICE candidate, in ms, before answering with those found so far */
const ICE_GATHERING_TIMEOUT_MS = 5_000;
/** How long the phone has to open its data channel after the answer is made, in ms, before the session is given up */
const OPEN_TIMEOUT_MS = 30_000;
/** How long after closing the data channel the connection is closed, in ms */
const CLOSE_DELAY_MS = 500;
/** The data channel's label the phone opens; others are ignored */
const CHANNEL_LABEL = 'tabslite';

/** What happens on the connection */
export interface ConnectionEvents {
  /** The phone's data channel is open: messages can go both ways */
  onOpen(): void;
  /** Text the phone sent */
  onText(text: string): void;
  /** The session is over (the channel closed, the connection failed or never opened); called once */
  onEnd(): void;
}

/** A connection answering one phone's offer */
export interface CastConnection {
  /** The answer to write to the pairing document, as JSON `{type: 'answer', sdp}` */
  answer: string;
  /** Sends `text` to the phone; false if it's too long for a message or the channel isn't open */
  send(text: string): boolean;
  /** Ends the session; `onEnd` isn't called for it */
  close(): void;
}

/** The SDP of the phone's offer in `offer` (JSON text), or throws if it isn't one */
function readOffer(offer: string): string {
  const parsed: unknown = JSON.parse(offer);
  const { type, sdp } = (parsed ?? {}) as { type?: unknown; sdp?: unknown };
  if (type !== 'offer' || typeof sdp !== 'string') throw new Error('The cast offer is not a WebRTC offer');
  return sdp;
}

/** Answers the phone's `offer` (JSON text), telling `events` what happens from then on. Throws if the offer can't be answered. */
export async function answerOffer(offer: string, events: ConnectionEvents): Promise<CastConnection> {
  const sdp = readOffer(offer);
  const pc = new RTCPeerConnection({ iceServers: ICE_SERVERS });
  let channel: RTCDataChannel | null = null;
  let ended = false;
  let openTimer: ReturnType<typeof setTimeout> | undefined;

  const shutDown = () => {
    clearTimeout(openTimer);
    channel?.close();
    // closing the connection at once can drop the channel's close before it reaches the phone, which then waits for a timeout
    setTimeout(() => pc.close(), CLOSE_DELAY_MS);
  };
  const end = () => {
    if (ended) return;
    ended = true;
    shutDown();
    events.onEnd();
  };

  pc.ondatachannel = (event) => {
    // a second channel would be a phone app this page doesn't know
    if (event.channel.label !== CHANNEL_LABEL || channel) return;
    channel = event.channel;
    channel.onopen = () => {
      clearTimeout(openTimer);
      events.onOpen();
    };
    channel.onmessage = (message) => {
      if (typeof message.data === 'string') events.onText(message.data);
    };
    channel.onclose = end;
    // already open by the time it arrives on some browsers
    if (channel.readyState === 'open') channel.onopen(new Event('open'));
  };
  // `disconnected` can recover by itself, so only these end the session
  pc.onconnectionstatechange = () => {
    if (pc.connectionState === 'failed' || pc.connectionState === 'closed') end();
  };

  try {
    await pc.setRemoteDescription({ type: 'offer', sdp });
    await pc.setLocalDescription(await pc.createAnswer());
    await iceGatheringComplete(pc);
  } catch (e) {
    ended = true;
    shutDown();
    throw e;
  }
  const local = pc.localDescription;
  if (!local) {
    ended = true;
    shutDown();
    throw new Error('No local description after answering the cast offer');
  }
  openTimer = setTimeout(end, OPEN_TIMEOUT_MS);

  return {
    answer: JSON.stringify({ type: 'answer', sdp: local.sdp }),
    send: (text) => {
      if (ended || channel?.readyState !== 'open' || !fitsInMessage(text)) return false;
      channel.send(text);
      return true;
    },
    close: () => {
      ended = true;
      shutDown();
    },
  };
}

/** Resolves once `pc` has gathered every ICE candidate, or after `ICE_GATHERING_TIMEOUT_MS` with those it has */
function iceGatheringComplete(pc: RTCPeerConnection): Promise<void> {
  if (pc.iceGatheringState === 'complete') return Promise.resolve();
  return new Promise((resolve) => {
    const done = () => {
      clearTimeout(timer);
      pc.removeEventListener('icegatheringstatechange', check);
      resolve();
    };
    const check = () => pc.iceGatheringState === 'complete' && done();
    const timer = setTimeout(done, ICE_GATHERING_TIMEOUT_MS);
    pc.addEventListener('icegatheringstatechange', check);
  });
}
