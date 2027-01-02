import type { ComponentChildren, FunctionComponent } from 'preact';
import { useEffect, useMemo, useRef, useState } from 'preact/hooks';
import { returnAfterSignIn } from '../../account/account';
import type { ChordFollowState } from '../../model/chordFollower';
import { chordSequence, withEvents } from '../../model/chordSequence';
import type { ContentBlock } from '../../model/tabContent';
import { navigate } from '../../router';
import { reportError } from '../../sentry';
import { updatePreferences, usePreferences, type AutoscrollMode } from '../../store/settings';
import { askToConfirm } from './ConfirmDialog';
import { Icon } from './Icon';
import type { SmartScrollProps, SmartScrollTaps } from './SmartScroll';
import { showSnackbar } from './Snackbar';

/** Tabs with fewer chords than this aren't worth following along with, as in the app */
const MIN_CHORDS_TO_FOLLOW = 4;

/** Whether this browser can listen to the chords played */
export const canListen = (): boolean => typeof navigator.mediaDevices?.getUserMedia === 'function' && typeof AudioWorkletNode === 'function';

/** Saves the autoscroll mode. Following chords needs an account, so signed out it asks to sign in first, and is on once they have. */
export async function chooseAutoscrollMode(mode: AutoscrollMode, isSignedIn: boolean): Promise<void> {
  if (mode === 'FollowChords' && !isSignedIn) {
    if (!(await askToConfirm({ title: 'Smart Scroll', text: 'Create a free account to use Smart Scroll.', action: 'Sign in' }))) return;
    returnAfterSignIn(location.pathname + location.search);
    navigate('/account');
  }
  updatePreferences({ autoscrollMode: mode });
}

/** `blocks`' chords in playing order, and the blocks with each chord's place in it */
export function useChordSequence(blocks: ContentBlock[]) {
  return useMemo(() => {
    const sequence = chordSequence(blocks);
    return { sequence, blocks: withEvents(blocks, sequence) };
  }, [blocks]);
}

/** Smart Scroll for the tab page */
export interface SmartScrollState {
  /** Whether autoscroll follows the chords when it runs, rather than moving at a set speed */
  follows: boolean;
  /** Whether it follows them now, so that taps on the song move the position */
  active: boolean;
  /** Whether the calibration panel is open */
  calibrating: boolean;
  /** Chooses between following and a set speed, or null where this tab can't be followed */
  modeToggle: ComponentChildren;
  /** What `status` is in words, for where the speed slider is otherwise; null while not following */
  statusText: string | null;
  /** Takes a tap on a chord while following, by its place in the sequence. Returns whether it did. */
  onChordTap: (eventIndex: number | undefined) => boolean;
  /** Takes a tap on the song that wasn't on a chord */
  onTextTap: (event: MouseEvent) => void;
  /** Has to be on the page */
  element: ComponentChildren;
}

const STATUS_TEXT: Record<ChordFollowState['status'], string> = { Listening: 'Listening', Following: 'Following', Lost: 'Lost your place' };

/** Follows the chords played while the tab page autoscrolls (`scrolling`), if that's chosen and possible. `offered` is whether this tab can be followed here, by someone signed in. */
export function useSmartScroll({
  offered,
  isSignedIn,
  scrolling,
  ...props
}: {
  offered: boolean;
  isSignedIn: boolean;
  scrolling: boolean;
} & Omit<SmartScrollProps, 'active' | 'taps' | 'onStatus' | 'onUnavailable'>): SmartScrollState {
  const [{ autoscrollMode }] = usePreferences();
  /** Whether the microphone was refused or failed, which leaves autoscroll at a set speed until following is picked again */
  const [unavailable, setUnavailable] = useState(false);
  const [Loaded, setLoaded] = useState<FunctionComponent<SmartScrollProps> | null>(null);
  const [status, setStatus] = useState<ChordFollowState['status'] | null>(null);
  const [calibrating, setCalibrating] = useState(false);
  const taps = useRef<SmartScrollTaps | null>(null);
  const canFollow = offered && isSignedIn && props.sequence.events.length >= MIN_CHORDS_TO_FOLLOW && canListen();
  const follows = canFollow && autoscrollMode === 'FollowChords' && !unavailable;

  // as the tab opens, so that autoscroll's button starts it while the browser still counts the tap
  useEffect(() => {
    if (!follows || Loaded) return;
    let cancelled = false;
    import('./SmartScroll').then(
      ({ SmartScroll }) => cancelled || setLoaded(() => SmartScroll),
      (e: unknown) => {
        if (cancelled) return;
        if (navigator.onLine) reportError(e, 'tab.chord_follow.load');
        setUnavailable(true);
        showSnackbar("Couldn't load Smart Scroll. Check your connection and try again.");
      },
    );
    return () => void (cancelled = true);
  }, [follows, Loaded]);

  const choose = (mode: AutoscrollMode) => {
    setUnavailable(false);
    void chooseAutoscrollMode(mode, isSignedIn);
  };
  const active = follows && scrolling;
  const shown = !active ? null : STATUS_TEXT[status ?? 'Listening'];
  return {
    follows,
    active,
    calibrating: active && calibrating,
    statusText: shown,
    modeToggle: offered && props.sequence.events.length >= MIN_CHORDS_TO_FOLLOW && canListen() && (
      <div class="scroll-mode" role="group" aria-label="Autoscroll">
        {/* the button's name says it too */}
        <small aria-hidden="true">Beta</small>
        <button
          type="button"
          class="icon-button"
          aria-pressed={follows}
          aria-label="Follow the chords you play (beta)"
          aria-description={shown ?? undefined}
          title="Follow the chords you play (beta)"
          data-searching={active && status !== 'Following' ? '' : undefined}
          onClick={() => choose('FollowChords')}
        >
          <Icon name="microphone" />
        </button>
        <button type="button" class="icon-button" aria-pressed={!follows} aria-label="Scroll at a set speed" title="Scroll at a set speed" onClick={() => choose('Timed')}>
          <Icon name="speed" />
        </button>
      </div>
    ),
    onChordTap(eventIndex) {
      if (eventIndex === undefined || !taps.current) return false;
      taps.current.chord(eventIndex);
      return true;
    },
    onTextTap: (event) => taps.current?.text(event),
    element: Loaded && (
      <Loaded
        {...props}
        active={active}
        taps={taps}
        onStatus={(next, isCalibrating) => {
          setStatus(next);
          setCalibrating(isCalibrating);
        }}
        onUnavailable={() => setUnavailable(true)}
      />
    ),
  };
}
