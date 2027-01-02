import type { RefObject } from 'preact';
import { useEffect, useLayoutEffect, useRef, useState } from 'preact/hooks';
import { getAccount } from '../../account/account';
import * as audio from '../../audio/chordAudio';
import { ChordFollowSession, type CalibrationOutcome, type CalibrationState, type FollowSessionState } from '../../audio/chordFollowSession';
import { sendCalibrationReport, sendSessionReport } from '../../data/chordFollowReports';
import { displayChord, type ChordNotation } from '../../model/chord';
import { MIN_CHORD_CHANGES } from '../../model/chordCalibrator';
import type { ChordFollowTab } from '../../model/chordFollowReport';
import { eventAt, nextDifferentChord, type ChordSequence } from '../../model/chordSequence';
import { useBackToClose } from '../../router';
import { reportError } from '../../sentry';
import { loadPreferences, updatePreferences } from '../../store/settings';
import { FollowScroller } from './followScroller';
import { showSnackbar } from './Snackbar';
import { useLongPress } from './useLongPress';

const OUTCOMES: Record<CalibrationOutcome, string> = {
  improved: 'Chord following is now tuned to your playing.',
  notBetter: "Calibrating didn't improve chord following, so nothing changed.",
  tooShort: 'Not enough playing was heard to calibrate. Try again, playing a bit longer.',
};

/** Taps on the song while following, which move the position */
export interface SmartScrollTaps {
  /** The chord at this index was tapped */
  chord: (eventIndex: number) => void;
  /** Something else was, perhaps the words near a chord */
  text: (event: MouseEvent) => void;
}

/** What `SmartScroll` needs of the tab page */
export interface SmartScrollProps {
  article: RefObject<HTMLElement | null>;
  /** What sticks to the top of the screen */
  sticky: RefObject<HTMLElement | null>;
  /** Changes when the article is another element */
  layout: unknown;
  sequence: ChordSequence;
  /** The tab's capo fret, 0 for none */
  capo: number;
  /** The tab `sequence` is of, as shown, for what's sent about how following went */
  tab: ChordFollowTab;
  /** Whether to follow now: the microphone is off otherwise */
  active: boolean;
  notation: ChordNotation;
  /** Set to what takes taps while following, and null otherwise */
  taps: RefObject<SmartScrollTaps | null>;
  /** How following goes, or null while it isn't, and whether the calibration panel is open */
  onStatus: (status: FollowSessionState['status'], calibrating: boolean) => void;
  /** Opens the chart of a chord held, with the one the tab has there if it's simplified */
  onChart: (chord: string, original?: string) => void;
  /** Stops autoscroll, as the page is hidden or a call took the microphone */
  onPause: () => void;
  /** Chords can't be followed until the user picks that again: the microphone was refused or failed */
  onUnavailable: () => void;
}

/**
 * Smart Scroll on the tab page: follows the chords played, marks the one being played and keeps it in view, and calibrates that in
 * a panel. It's in a chunk of its own, loaded once someone uses it.
 */
export function SmartScroll(props: SmartScrollProps) {
  const { article, layout, sequence, capo, active, notation, taps } = props;
  const latest = useRef(props);
  latest.current = props;
  const [state, setState] = useState<FollowSessionState>({ eventIndex: null, status: null, calibration: null });
  const scroller = useRef<FollowScroller | null>(null);
  const [session] = useState(
    () =>
      new ChordFollowSession({
        audio,
        calibration: () => loadPreferences().chordFollowCalibration,
        saveCalibration: (chordFollowCalibration) => void updatePreferences({ chordFollowCalibration }),
        onState: setState,
        onStruggling: () => dismissOnLeaving('Chord following not working well?', { label: 'Calibrate', run: () => session.startCalibration() }),
        onCalibrated: (outcome) => showSnackbar(OUTCOMES[outcome]),
        onFailure: (failure) => {
          showSnackbar(
            failure === 'refused' ? 'To follow the chords you play, allow Tabs Lite to use the microphone.' : "Couldn't use the microphone to follow chords.",
          );
          // after a call the microphone works again, so following is only paused
          if (failure === 'interrupted') latest.current.onPause();
          else latest.current.onUnavailable();
        },
        tab: () => latest.current.tab,
        instrument: () => loadPreferences().instrument,
        isSignedIn: () => getAccount().user !== null,
        sendSession: (report) => void sendSessionReport(report),
        sendCalibration: (report) => void sendCalibrationReport(report),
        onError: (e) => reportError(e, 'tab.chord_follow.calibrate'),
        now: () => performance.now(),
      }),
  );
  /** Takes away the offer to calibrate, which is only for while this tab is followed */
  const dismissOffer = useRef<(() => void) | null>(null);
  /** Shows a message that goes away once following stops */
  const dismissOnLeaving = (...message: Parameters<typeof showSnackbar>) => void (dismissOffer.current = showSnackbar(...message));

  useEffect(() => () => session.close(), []);

  // before the effect that starts following, which asks it where the page is
  useEffect(() => {
    const page = article.current;
    if (!active || !page) return;
    const started = new FollowScroller({
      article: page,
      sticky: () => latest.current.sticky.current,
      sequence: () => latest.current.sequence,
      onPosition: (index) => session.setPosition(index, 'Scrolled'),
      onLastVisible: (index) => session.setLastVisible(index),
    });
    scroller.current = started;
    return () => {
      started.stop();
      scroller.current = null;
    };
  }, [active, layout]);

  /** Whether it was following already, and the chords changed */
  const goingOn = useRef(false);
  useEffect(() => {
    if (!active) return;
    session.start(sequence, capo, goingOn.current ? null : (scroller.current?.readingChord() ?? null));
    goingOn.current = true;
  }, [active, sequence, capo]);
  useEffect(() => {
    if (!active) return;
    return () => {
      goingOn.current = false;
      dismissOffer.current?.();
      session.stop();
    };
  }, [active]);

  const { eventIndex, status, calibration } = state;
  useEffect(() => {
    if (eventIndex !== null) scroller.current?.show(eventIndex);
  }, [eventIndex, sequence, layout]);
  const calibrating = calibration !== null;
  useLayoutEffect(() => latest.current.onStatus(status, calibrating), [status, calibrating]);

  // the microphone is never on for a page nobody sees
  useEffect(() => {
    if (!active) return;
    const onVisibility = () => {
      if (document.visibilityState === 'visible') session.resumeCalibration();
      else if (!session.pauseCalibration()) latest.current.onPause();
    };
    document.addEventListener('visibilitychange', onVisibility);
    return () => document.removeEventListener('visibilitychange', onVisibility);
  }, [active]);

  useLayoutEffect(() => {
    if (!active) return;
    taps.current = {
      chord(index) {
        session.setPosition(index, 'Exact');
        if (loadPreferences().chordFollowTapTipShown || session.isCalibrating) return;
        updatePreferences({ chordFollowTapTipShown: true });
        showSnackbar('Tap a chord to follow from it. Long press a chord to see its chart.');
      },
      text(event) {
        const index = chordAtTap(event, latest.current.sequence);
        if (index !== null) session.setPosition(index, 'Near');
      },
    };
    return () => void (taps.current = null);
  }, [active]);
  useChordHolds(article, active, layout, sequence, props.onChart);

  return (
    <>
      {/* a rule rather than a class, so the song isn't drawn again with each chord, and its copies in other columns have it too */}
      {eventIndex !== null && active && (
        <style>{`@media screen { .song-columns .chord[data-event="${eventIndex}"] { border-radius: 0.2em; background: var(--primary-container); color: var(--on-primary-container); box-shadow: 0 0 0 0.15em var(--primary-container); } }`}</style>
      )}
      {calibration && (
        <CalibrationPanel
          calibration={calibration}
          sequence={sequence}
          notation={notation}
          onNext={() => session.nextChord()}
          onCancel={() => session.cancelCalibration()}
          onDone={() => void session.finishCalibration()}
        />
      )}
    </>
  );
}

/** The index of the last chord before the words tapped in the song, or the next one if their block has none before them; null for a tap elsewhere */
function chordAtTap(event: MouseEvent, sequence: ChordSequence): number | null {
  const target = event.target as Element;
  const content = target.closest('.song-column .tab-content');
  if (!content) return null;
  const blocks = [...content.querySelectorAll(':scope > .block')];
  // a tap beside the words is on the line at that height
  const tapped = caretNode(event.clientX, event.clientY);
  const place = tapped && content.contains(tapped) ? tapped : target;
  const block = blocks.findIndex((b) => b.contains(place));
  if (block < 0) return null;
  const before = [...blocks[block].querySelectorAll<HTMLElement>('[data-event]')].filter((chord) => chord.compareDocumentPosition(place) & Node.DOCUMENT_POSITION_FOLLOWING);
  const last = before[before.length - 1];
  return last ? Number(last.dataset.event) : (eventAt(sequence, block, -1, 0)?.index ?? null);
}

/** The text at this point of the screen, or null where there's none or the browser can't tell */
function caretNode(x: number, y: number): Node | null {
  if ('caretPositionFromPoint' in document) return document.caretPositionFromPoint(x, y)?.offsetNode ?? null;
  // Safari before 18.4
  return (document as { caretRangeFromPoint?: (x: number, y: number) => Range | null }).caretRangeFromPoint?.(x, y)?.startContainer ?? null;
}

/** While `active`, opens the chart of a chord that's held, as a tap follows from it. */
function useChordHolds(article: RefObject<HTMLElement | null>, active: boolean, layout: unknown, sequence: ChordSequence, onChart: SmartScrollProps['onChart']) {
  const longPress = useLongPress();
  const latest = useRef({ sequence, onChart });
  latest.current = { sequence, onChart };
  useEffect(() => {
    const page = article.current;
    if (!active || !page) return;
    let held: HTMLElement | null = null;
    const press = longPress(() => {
      const event = latest.current.sequence.events[Number(held?.dataset.event)];
      if (event) latest.current.onChart(event.name, held?.dataset.original);
    });
    const listening = new AbortController();
    const { signal } = listening;
    /** Calls `handle` for what happens to a chord */
    const onChord = <E extends Event>(handle: (e: E) => void) => (e: E) => {
      const chord = (e.target as Element).closest<HTMLElement>('.song-columns .chord[data-event]');
      if (!chord) return;
      held = chord;
      handle(e);
    };
    page.addEventListener('pointerdown', onChord(press.onPointerDown), { signal });
    page.addEventListener('contextmenu', onChord(press.onContextMenu), { signal });
    page.addEventListener('pointermove', press.onPointerMove, { signal });
    page.addEventListener('pointerup', press.onPointerUp, { signal });
    page.addEventListener('pointercancel', press.onPointerCancel, { signal });
    page.addEventListener('pointerleave', press.onPointerLeave, { signal });
    return () => listening.abort();
  }, [active, layout]);
}

/**
 * The panel over the bottom of the tab while calibrating, in place of the autoscroll button: how to calibrate, how far along it is
 * and the Next chord button. Back cancels rather than leaving the tab.
 */
function CalibrationPanel({
  calibration: { eventIndex, chordChanges, canFinish, fitting },
  sequence,
  notation,
  onNext,
  onCancel,
  onDone,
}: {
  calibration: CalibrationState;
  sequence: ChordSequence;
  notation: ChordNotation;
  onNext: () => void;
  onCancel: () => void;
  onDone: () => void;
}) {
  const next = nextDifferentChord(sequence, eventIndex);
  const nextButton = useRef<HTMLButtonElement>(null);
  useBackToClose(!fitting, onCancel);
  useEffect(() => nextButton.current?.focus({ preventScroll: true }), []);
  const name = (index: number) => displayChord(sequence.events[index]?.name ?? '', notation);
  return (
    // not modal: the song behind it is what's played, and its chords can be tapped
    <dialog open class="calibration-panel" aria-labelledby="calibration-title">
      <h2 id="calibration-title">Calibrating chord following</h2>
      {fitting ? (
        <>
          <p role="status">Tuning to your playing…</p>
          <progress aria-labelledby="calibration-title" />
        </>
      ) : (
        <>
          <p class="calibration-chords" aria-live="polite">
            <strong>Now: {name(eventIndex)}</strong> <span>{next === null ? 'Last chord' : `Next: ${name(next)}`}</span>
          </p>
          <p>Play from the highlighted chord. Tap Next chord each time you move on to the next one.</p>
          {/* only until the player starts, so the panel then covers less of the song */}
          {chordChanges === 0 && (
            <p class="hint">
              Play the way you usually do, strumming or picking, with the phone where it sits when you play and the room as quiet as you can. Tap right as you change
              chord, and play through every chord in the song if you can.
            </p>
          )}
          <p class="hint">
            {canFinish ? "Tap Done when you're ready, or keep playing to tune it more." : `Chord changes: ${chordChanges} of ${MIN_CHORD_CHANGES}`}
          </p>
          <button ref={nextButton} type="button" class="primary next-chord" disabled={next === null} onClick={onNext}>
            Next chord
          </button>
          <div class="actions">
            <button type="button" onClick={onCancel}>
              Cancel
            </button>
            <button type="button" disabled={!canFinish} onClick={onDone}>
              Done
            </button>
          </div>
        </>
      )}
    </dialog>
  );
}
