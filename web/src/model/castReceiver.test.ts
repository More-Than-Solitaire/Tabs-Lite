import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { decodeTvMessage, EMPTY_TV_STATE, encodeCommand, type CastCommand, type TvMessage, type TvState } from './cast';
import { CastReceiver } from './castReceiver';

/** A state of the tab `tabId` with `fields` changed from a TV showing nothing */
const state = (fields: Partial<TvState>): TvState => ({ ...EMPTY_TV_STATE, ...fields });

describe('CastReceiver', () => {
  let sent: string[];
  let tags: (string | null)[];
  let receiver: CastReceiver;
  /** What the TV sent the phone, decoded */
  const messages = (): TvMessage[] => sent.map((text) => decodeTvMessage(text)!);
  const progresses = () => messages().map((m) => (m.type === 'State' ? m.state.progress : null));
  const phoneSends = (command: CastCommand) => receiver.receive(encodeCommand(command));

  beforeEach(() => {
    vi.useFakeTimers();
    sent = [];
    tags = [];
    receiver = new CastReceiver(
      (text) => sent.push(text),
      (session) => tags.push(session),
      200,
    );
  });
  afterEach(() => {
    receiver.dispose();
    vi.useRealTimers();
  });

  it('passes on commands and ignores unknown ones', () => {
    const received: CastCommand[] = [];
    receiver.onCommand((c) => received.push(c));
    phoneSends({ type: 'OpenTab', tabId: '5', transpose: 2 });
    receiver.receive('{"v":2,"message":{"type":"Levitate"}}');
    receiver.receive('{"v":1,"message":{"type":"com.gbros.tabslite.data.cast.CastCommand.Levitate"}}');
    receiver.receive('not json');
    phoneSends({ type: 'Stop' });
    expect(received).toEqual([{ type: 'OpenTab', tabId: '5', transpose: 2 }, { type: 'Stop' }]);
  });

  it('sends the state published to the phone', () => {
    const s = state({ tabId: '5', title: 'Song', progress: 0.1 });
    receiver.screenOpened().publish(s);
    expect(messages()).toEqual([{ type: 'State', state: s }]);
  });

  it('throttles scrolling but not other changes', () => {
    const screen = receiver.screenOpened();
    const first = state({ tabId: '5', progress: 0 });
    screen.publish(first);
    screen.publish({ ...first, progress: 0.1 });
    screen.publish({ ...first, progress: 0.2 });
    vi.advanceTimersByTime(50);
    // the second scroll waits for the interval, and only the newest is sent
    expect(progresses()).toEqual([0]);
    vi.advanceTimersByTime(300);
    expect(progresses()).toEqual([0, 0.2]);
    // a change that isn't scrolling goes straight out
    screen.publish({ ...first, progress: 0.2, autoscroll: true });
    expect(sent).toHaveLength(3);
    expect(messages()[2]).toMatchObject({ type: 'State', state: { autoscroll: true } });
  });

  it('tells a phone that connects what the TV shows', () => {
    receiver.senderConnected();
    // nothing is open, which the phone is told so it doesn't wait to find out
    expect(messages()).toEqual([{ type: 'State', state: EMPTY_TV_STATE }]);
    sent = [];
    const s = state({ tabId: '5' });
    receiver.screenOpened().publish(s);
    receiver.senderConnected();
    expect(messages()).toEqual([
      { type: 'State', state: s },
      { type: 'State', state: s },
    ]);
  });

  it("doesn't clear a tab that replaced another when the old one closes", () => {
    const old = receiver.screenOpened();
    old.publish(state({ tabId: '5' }));
    const next = receiver.screenOpened();
    next.publish(state({ tabId: '6' }));
    // the old view goes away after the new one is there, and may still change meanwhile
    old.publish(state({ tabId: '5', progress: 0.5 }));
    old.close();
    expect(messages()).toEqual([
      { type: 'State', state: state({ tabId: '5' }) },
      { type: 'State', state: state({ tabId: '6' }) },
    ]);
    next.close();
    expect(messages().at(-1)).toEqual({ type: 'State', state: EMPTY_TV_STATE });
  });

  it('tells a phone asking for the tab that is shown that it is', () => {
    const s = state({ tabId: '5' });
    receiver.screenOpened().publish(s);
    sent = [];
    phoneSends({ type: 'OpenTab', tabId: '5' });
    phoneSends({ type: 'OpenTab', tabId: '6' });
    expect(messages()).toEqual([{ type: 'State', state: s }]);
  });

  it('asks the phone for content', () => {
    receiver.requestContent('9');
    expect(messages()).toEqual([{ type: 'NeedsContent', tabId: '9' }]);
  });

  it('keeps an opened tab pending until its view applies it', () => {
    phoneSends({ type: 'OpenTab', tabId: '5', transpose: 2 });
    const open = receiver.pendingOpen!;
    expect(open).toEqual({ type: 'OpenTab', tabId: '5', transpose: 2 });
    receiver.openApplied({ type: 'OpenTab', tabId: '6' });
    expect(receiver.pendingOpen).toBe(open);
    receiver.openApplied(open);
    expect(receiver.pendingOpen).toBeNull();
    phoneSends({ type: 'OpenTab', tabId: '5', transpose: 2 });
    phoneSends({ type: 'Stop' });
    expect(receiver.pendingOpen).toBeNull();
  });

  it("tags the TV's reports with the phone's session until it stops", () => {
    // from a phone app that doesn't say
    phoneSends({ type: 'OpenTab', tabId: '5' });
    expect(tags).toEqual([]);
    phoneSends({ type: 'OpenTab', tabId: '5', session: 'abc' });
    expect(tags).toEqual(['abc']);
    expect(receiver.sessionId).toBe('abc');
    // a new session replaces it
    phoneSends({ type: 'OpenTab', tabId: '6', session: 'def' });
    expect(tags).toEqual(['abc', 'def']);
    phoneSends({ type: 'Stop' });
    expect(tags).toEqual(['abc', 'def', null]);
    expect(receiver.sessionId).toBeNull();
  });

  it('counts a phone as casting while connected until it says stop', () => {
    expect(receiver.phoneConnected).toBe(false);
    receiver.senderConnected();
    expect(receiver.phoneConnected).toBe(true);
    phoneSends({ type: 'Stop' });
    expect(receiver.phoneConnected).toBe(false);
    phoneSends({ type: 'OpenTab', tabId: '5' });
    expect(receiver.phoneConnected).toBe(true);
    // the phone went away without saying stop
    receiver.senderDisconnected();
    expect(receiver.phoneConnected).toBe(false);
  });
});
