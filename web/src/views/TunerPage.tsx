import { useEffect, useRef, useState } from 'preact/hooks';
import { useAccount } from '../account/account';
import { onProFeatureUsed } from '../account/sponsorship';
import { listen, playTone, stopTone, TONE_IGNORE_MS, type Listener } from '../audio/tunerAudio';
import { PitchTracker, windowSizeFor, type PitchResult, type TunerReading } from '../model/pitch';
import {
  A4_MIDI,
  DEFAULT_A4_HZ,
  freeFallback,
  frequency,
  INSTRUMENT_IDS,
  INSTRUMENTS,
  isAvailable,
  MAX_A4_HZ,
  MIN_A4_HZ,
  nameWithOctave,
  presetById,
  presetsFor,
  formatCents,
  GUITAR_STANDARD,
  TUNER_MODES,
  type Tuning,
  type TunerInstrument,
  type TunerMode,
} from '../model/tuner';
import { displayChord, type ChordNotation } from '../model/chord';
import { noteName } from '../model/pianoChord';
import { usePreferences } from '../store/settings';
import { isIosApp, runsAsApp } from '../store/install';
import {
  clampA4,
  customTunings,
  hasUsedMicrophone,
  rememberMicrophone,
  updateTunerSettings,
  useTunerSettings,
  withCustomTuning,
  withoutCustomTuning,
} from '../store/tuner';
import { Modal } from './components/Modal';
import { ProBadge } from './components/ProBadge';
import { useLongPress } from './components/useLongPress';
import { useTitle } from './components/useTitle';
import { useWakeLock } from './components/useWakeLock';
import { proFeatureInUse } from '../account/proMetrics';

/** About 3 seconds of readings. */
const TRAIL_LENGTH = 140;
const AUTO_ADVANCE_DELAY_MS = 800;
/** How far off (in cents) a note is drawn fully in the out-of-tune color. */
const FULL_OFF_CENTS = 30;

type MicState = 'idle' | 'starting' | 'listening' | 'interrupted' | 'denied' | 'error' | 'unsupported';

/** The Pro feature that using `tuning` is, or null if it needs none */
const tuningFeature = (tuning: Tuning) => (isAvailable(tuning, false) ? null : tuning.isCustom ? 'custom_tuning' : 'tuner_tuning');

export function TunerPage() {
  const { isPlus } = useAccount(true);
  const settings = useTunerSettings();
  const [{ useFlats, chordNotation: notation }] = usePreferences();

  const custom = customTunings(settings);
  const saved = presetById(settings.tuningId) ?? custom.find((t) => t.id === settings.tuningId) ?? GUITAR_STANDARD;
  const tuning = isAvailable(saved, isPlus) ? saved : freeFallback(saved);
  const a4Hz = isPlus ? settings.a4Hz : DEFAULT_A4_HZ;
  const mode = settings.mode;

  const [mic, setMic] = useState<MicState>(() => (typeof navigator.mediaDevices?.getUserMedia === 'function' ? 'idle' : 'unsupported'));
  const [reading, setReading] = useState<TunerReading | null>(null);
  const [trail, setTrail] = useState<(number | null)[]>([]);
  const [selectedString, setSelectedString] = useState(0);
  const [tuned, setTuned] = useState<Set<number>>(new Set());
  const [editing, setEditing] = useState<Tuning | null>(null);

  const tracker = useRef(new PitchTracker()).current;
  const listener = useRef<Listener | null>(null);
  const unmounted = useRef(false);
  const ignoreUntil = useRef(0);
  const advanceTimer = useRef<number | undefined>(undefined);
  // the frame callback runs outside render, so it reads the latest state through refs
  const state = useRef({ mode, tuning, tuned });
  state.current.mode = mode;
  state.current.tuning = tuning;
  state.current.tuned = tuned;

  const longPress = useLongPress();

  useTitle('Tuner');
  useWakeLock();
  useEffect(() => {
    unmounted.current = false;
    return () => {
      unmounted.current = true;
      listener.current?.stop();
      stopTone();
      window.clearTimeout(advanceTimer.current);
    };
  }, []);

  tracker.mode = mode;
  tracker.a4Hz = a4Hz;
  tracker.selectedString = selectedString;
  const stringsKey = tuning.strings.join(',');
  useEffect(() => {
    tracker.strings = tuning.strings;
    setTuned(new Set());
    if (selectedString >= tuning.strings.length) setSelectedString(0);
    // a bass tuning needs a longer window: restart if we're listening
    if (listener.current) void start();
  }, [stringsKey]);

  // tuning with something Pro, chosen now or on an earlier visit
  useEffect(() => {
    if (mic !== 'listening' || !isPlus) return;
    const feature = tuningFeature(tuning);
    if (feature) proFeatureInUse(feature);
    if (a4Hz !== DEFAULT_A4_HZ) proFeatureInUse('reference_pitch');
  }, [mic, isPlus, tuning.id, a4Hz]);

  // stop the microphone while the tab is hidden, and go on when it's back, like the app does
  const pausedByHiding = useRef(false);
  useEffect(() => {
    const onVisibility = () => {
      if (document.hidden) {
        if (!listener.current) return;
        stop('idle');
        pausedByHiding.current = true;
      } else if (pausedByHiding.current) {
        pausedByHiding.current = false;
        void start(true);
      }
    };
    document.addEventListener('visibilitychange', onVisibility);
    return () => document.removeEventListener('visibilitychange', onVisibility);
  }, []);

  // the installed app's tuner listens as it opens, once it has been allowed to; iOS may ask again after a restart
  useEffect(() => {
    if (runsAsApp() && hasUsedMicrophone() && mic === 'idle') void start(true);
  }, []);

  function onFrame(result: PitchResult | null, now: number) {
    const next = tracker.process(now < ignoreUntil.current ? null : result, now);
    setReading(next);
    setTrail((trail) => [...trail, next ? next.cents : null].slice(-TRAIL_LENGTH));

    const index = next?.stringIndex;
    if (next?.inTune && index != null && !state.current.tuned.has(index)) {
      const updated = new Set(state.current.tuned).add(index);
      state.current.tuned = updated;
      setTuned(updated);
      if (state.current.mode === 'Manual') advanceFrom(index, updated);
    }
  }

  function advanceFrom(index: number, done: Set<number>) {
    const count = state.current.tuning.strings.length;
    for (let step = 1; step < count; step++) {
      const candidate = (index + step) % count;
      if (!done.has(candidate)) {
        window.clearTimeout(advanceTimer.current);
        advanceTimer.current = window.setTimeout(() => setSelectedString(candidate), AUTO_ADVANCE_DELAY_MS);
        return;
      }
    }
  }

  /** Starts listening. `byItself` is without a tap, when failing only leaves the button to start it. */
  async function start(byItself = false) {
    listener.current?.stop();
    listener.current = null;
    pausedByHiding.current = false;
    setMic('starting');
    try {
      const started = await listen(windowSizeFor(state.current.tuning.strings), onFrame, () => {
        stop('interrupted');
        // a call or Siri may cover the app, and then it goes on once they're gone
        pausedByHiding.current = true;
      });
      if (document.hidden) {
        // left before it had started
        started.stop();
        pausedByHiding.current = true;
        setMic('idle');
        return;
      }
      if (unmounted.current) {
        // the page was left while the permission prompt was open: don't keep the microphone running
        started.stop();
        return;
      }
      listener.current = started;
      setMic('listening');
      rememberMicrophone(true);
    } catch (e) {
      const name = (e as { name?: string }).name;
      // refused: it mustn't ask each time the tuner opens
      if (name === 'NotAllowedError') rememberMicrophone(false);
      setMic(byItself ? 'idle' : name === 'NotAllowedError' || name === 'SecurityError' ? 'denied' : 'error');
    }
  }

  function stop(next: MicState = 'idle') {
    listener.current?.stop();
    listener.current = null;
    tracker.reset();
    setReading(null);
    setMic(next);
  }

  const setMode = (m: TunerMode) => updateTunerSettings((s) => ({ ...s, mode: m }));

  function selectString(index: number) {
    window.clearTimeout(advanceTimer.current);
    setSelectedString(index);
    if (mode !== 'Manual') setMode('Manual');
  }

  function playReference(index?: number) {
    const i = index ?? (mode === 'Manual' ? selectedString : reading?.stringIndex ?? null);
    let midi: number;
    if (i != null && i < tuning.strings.length) midi = tuning.strings[i];
    else if (mode === 'Chromatic') midi = reading?.targetMidi ?? A4_MIDI;
    else midi = tuning.strings[Math.min(selectedString, tuning.strings.length - 1)];
    playTone(frequency(midi, a4Hz));
    // don't let the microphone hear the reference tone
    ignoreUntil.current = performance.now() + TONE_IGNORE_MS;
    tracker.reset();
    setReading(null);
  }

  const allTuned = mode !== 'Chromatic' && tuned.size > 0 && tuning.strings.every((_, i) => tuned.has(i));
  const status = statusText(reading, allTuned, mic);
  const color = tuningColor(reading?.cents);

  return (
    <section class="tuner">
      <h1>Tuner</h1>

      <div class="tuner-controls">
        <label>
          <span class="visually-hidden">Tuning</span>
          <select
            value={tuning.id}
            onChange={(e) => {
              const tuningId = e.currentTarget.value;
              updateTunerSettings((s) => ({ ...s, tuningId }));
              const chosen = [...INSTRUMENT_IDS.flatMap(presetsFor), ...custom].find((t) => t.id === tuningId);
              const feature = chosen && tuningFeature(chosen);
              if (feature) void onProFeatureUsed(feature);
            }}
          >
            {INSTRUMENT_IDS.map((instrument) => (
              <optgroup key={instrument} label={INSTRUMENTS[instrument].name + (INSTRUMENTS[instrument].isPlus && !isPlus ? ' (Pro)' : '')}>
                {presetsFor(instrument).map((t) => (
                  <option key={t.id} value={t.id} disabled={!isAvailable(t, isPlus)}>
                    {INSTRUMENTS[instrument].name} · {t.name} ({t.strings.map((m) => displayChord(noteName(m, useFlats), notation)).join(' ')})
                    {!isAvailable(t, isPlus) ? ' · Pro' : ''}
                  </option>
                ))}
              </optgroup>
            ))}
            {custom.length > 0 && (
              <optgroup label="Custom tunings">
                {custom.map((t) => (
                  <option key={t.id} value={t.id} disabled={!isPlus}>
                    {INSTRUMENTS[t.instrument].name} · {t.name}
                  </option>
                ))}
              </optgroup>
            )}
          </select>
        </label>
        <div class="segmented" role="radiogroup" aria-label="Mode">
          {TUNER_MODES.map((m) => (
            <button key={m} type="button" role="radio" aria-checked={mode === m} onClick={() => setMode(m)}>
              {m}
            </button>
          ))}
        </div>
      </div>

      <div class="tuner-display" style={{ '--tuning-color': color }}>
        <div class={`note-bubble${reading?.inTune ? ' in-tune' : ''}`} aria-live="polite">
          {reading ? (
            <>
              <span class="note-name">{displayChord(noteName(reading.targetMidi, useFlats), notation)}</span>
              <span class="note-detail">{reading.inTune ? '✓' : formatCents(reading.cents)}</span>
            </>
          ) : (
            <span class="note-name muted">–</span>
          )}
        </div>
        <CentsMeter cents={reading?.cents ?? null} />
        <PitchTrail trail={trail} />
        <p class="tuner-status">
          {status}
          {reading && <span class="hint"> · {nameWithOctave(reading.targetMidi, useFlats, notation)} · {reading.hz.toFixed(1)} Hz</span>}
        </p>
      </div>

      {mode !== 'Chromatic' && (
        <div class="string-chips" role="group" aria-label="Strings">
          {tuning.strings.map((midi, i) => {
            const active = mode === 'Manual' ? i === selectedString : reading?.stringIndex === i;
            return (
              <button
                key={i}
                type="button"
                class={`string-chip${active ? ' active' : ''}${tuned.has(i) ? ' tuned' : ''}`}
                aria-pressed={mode === 'Manual' ? i === selectedString : undefined}
                aria-label={`String ${i + 1}, ${nameWithOctave(midi, useFlats, notation)}${tuned.has(i) ? ', tuned' : ''}`}
                onClick={() => selectString(i)}
                {...longPress(() => playReference(i))}
              >
                {displayChord(noteName(midi, useFlats), notation)}
                <small>{Math.floor(midi / 12) - 1}</small>
              </button>
            );
          })}
        </div>
      )}

      <div class="tuner-actions">
        {mic === 'listening' ? (
          <button type="button" onClick={() => stop()}>
            Stop listening
          </button>
        ) : (
          mic !== 'unsupported' && (
            <button type="button" class="primary" disabled={mic === 'starting'} onClick={() => void start()}>
              {mic === 'interrupted' ? 'Listen again' : mic === 'denied' || mic === 'error' ? 'Try the microphone again' : 'Start listening'}
            </button>
          )
        )}
        <button type="button" onClick={() => playReference()}>
          Play reference tone
        </button>
      </div>

      {mic === 'idle' && (
        <p class="hint">The tuner listens to your instrument through the microphone. Audio stays on this device and is never recorded or sent anywhere.</p>
      )}
      {mic === 'denied' && (
        <p class="status error">
          The tuner needs microphone access to hear your instrument. {isIosApp() ? 'Close Tabs Lite and open it again to be asked again.' : "Allow it in your browser's site settings."} You can still play reference tones and tune by ear.
        </p>
      )}
      {mic === 'interrupted' && <p class="status">Something else used the microphone, so the tuner stopped listening.</p>}
      {mic === 'error' && <p class="status error">Couldn't open the microphone. Another app might be using it.</p>}
      {mic === 'unsupported' && <p class="status error">This browser can't use the microphone here. You can still play reference tones and tune by ear.</p>}

      <details class="card tuner-settings">
        <summary>Tuner settings</summary>
        <label class="field">
          <span>
            Reference pitch (A4) <ProBadge isPro={isPlus} feature="reference_pitch" />
          </span>
          <span class="a4-row">
            <input
              type="number"
              min={MIN_A4_HZ}
              max={MAX_A4_HZ}
              step={0.5}
              disabled={!isPlus}
              value={a4Hz}
              onChange={(e) => {
                const a4Hz = clampA4(Number(e.currentTarget.value));
                updateTunerSettings((s) => ({ ...s, a4Hz }));
                void onProFeatureUsed('reference_pitch');
              }}
            />
            Hz
            <button type="button" disabled={!isPlus || a4Hz === DEFAULT_A4_HZ} onClick={() => updateTunerSettings((s) => ({ ...s, a4Hz: DEFAULT_A4_HZ }))}>
              Reset to 440 Hz
            </button>
          </span>
        </label>
        <div class="stack">
          <strong>
            Custom tunings <ProBadge isPro={isPlus} feature="custom_tuning" />
          </strong>
          {custom.map((t) => (
            <div key={t.id} class="custom-tuning-row">
              <span>
                {INSTRUMENTS[t.instrument].name} · {t.name} ({t.strings.map((m) => displayChord(noteName(m, useFlats), notation)).join(' ')})
              </span>
              <button type="button" disabled={!isPlus} onClick={() => setEditing(t)}>
                Edit
              </button>
            </div>
          ))}
          <button
            type="button"
            disabled={!isPlus}
            onClick={() => setEditing({ ...tuning, id: '', name: 'My tuning', isCustom: true, isPlus: true, strings: [...tuning.strings] })}
          >
            Create custom tuning
          </button>
        </div>
      </details>

      {editing && (
        <CustomTuningEditor
          initial={editing}
          useFlats={useFlats}
          notation={notation}
          onClose={() => setEditing(null)}
          onPlay={(midi) => playTone(frequency(midi, a4Hz))}
          onSave={(t) => {
            updateTunerSettings((s) => withCustomTuning(s, t));
            setEditing(null);
            void onProFeatureUsed('custom_tuning');
          }}
          onDelete={
            editing.id
              ? () => {
                  updateTunerSettings((s) => withoutCustomTuning(s, editing));
                  setEditing(null);
                }
              : undefined
          }
        />
      )}
    </section>
  );
}

function statusText(reading: TunerReading | null, allTuned: boolean, mic: MicState): string {
  if (mic !== 'listening') return mic === 'starting' ? 'Starting the microphone…' : 'Not listening';
  if (!reading && allTuned) return 'All strings tuned';
  if (!reading) return 'Play a string';
  if (reading.inTune) return 'In tune';
  if (Math.abs(reading.cents) <= 5) return 'Almost there';
  return reading.cents < 0 ? 'Tune up' : 'Tune down';
}


/** Blend from the error color (far off) to green (on pitch). */
function tuningColor(cents: number | undefined): string {
  if (cents === undefined) return 'var(--muted)';
  const pct = Math.round(Math.min(1, Math.abs(cents) / FULL_OFF_CENTS) * 100);
  return `color-mix(in srgb, var(--error) ${pct}%, var(--in-tune))`;
}

function CentsMeter({ cents }: { cents: number | null }) {
  const clamped = cents === null ? null : Math.max(-50, Math.min(50, cents));
  return (
    <div class="cents-meter" aria-hidden="true">
      <span class="cents-label">♭</span>
      <div class="cents-track">
        <div class="cents-center" />
        {clamped !== null && <div class="cents-needle" style={{ left: `${50 + clamped}%` }} />}
      </div>
      <span class="cents-label">♯</span>
    </div>
  );
}

/** Recent cents values as a line: center is in tune, left is flat, right is sharp; newest at the bottom. */
function PitchTrail({ trail }: { trail: (number | null)[] }) {
  const width = 100;
  const height = 60;
  const segments: string[] = [];
  let current: string[] = [];
  trail.forEach((c, i) => {
    if (c === null) {
      if (current.length > 1) segments.push(current.join(' '));
      current = [];
      return;
    }
    const x = width / 2 + (Math.max(-50, Math.min(50, c)) / 50) * (width / 2);
    const y = (height * (i + TRAIL_LENGTH - trail.length)) / (TRAIL_LENGTH - 1);
    current.push(`${x.toFixed(2)},${y.toFixed(2)}`);
  });
  if (current.length > 1) segments.push(current.join(' '));
  return (
    <svg class="pitch-trail" viewBox={`0 0 ${width} ${height}`} preserveAspectRatio="none" aria-hidden="true">
      <rect x={width / 2 - 3} y={0} width={6} height={height} class="in-tune-band" />
      {segments.map((points, i) => (
        <polyline key={i} points={points} vector-effect="non-scaling-stroke" />
      ))}
    </svg>
  );
}

function CustomTuningEditor({
  initial,
  useFlats,
  notation,
  onClose,
  onSave,
  onDelete,
  onPlay,
}: {
  initial: Tuning;
  useFlats: boolean;
  notation: ChordNotation;
  onClose: () => void;
  onSave: (t: Tuning) => void;
  onDelete?: () => void;
  onPlay: (midi: number) => void;
}) {
  const [name, setName] = useState(initial.name);
  const [instrument, setInstrument] = useState<TunerInstrument>(initial.instrument);
  const [strings, setStrings] = useState<number[]>(initial.strings);

  const changeInstrument = (next: TunerInstrument) => {
    setInstrument(next);
    setStrings([...presetsFor(next)[0].strings]);
  };
  const shift = (i: number, by: number) => setStrings(strings.map((m, j) => (j === i ? Math.max(12, Math.min(108, m + by)) : m)));

  return (
    <Modal title={initial.id ? 'Edit tuning' : 'New tuning'} onClose={onClose}>
      <form
        class="stack"
        onSubmit={(e) => {
          e.preventDefault();
          onSave({ ...initial, name: name.trim() || 'My tuning', instrument, strings });
        }}
      >
        <label class="field">
          Name
          <input value={name} maxLength={60} onInput={(e) => setName(e.currentTarget.value)} />
        </label>
        <label class="field">
          Instrument
          <select value={instrument} onChange={(e) => changeInstrument(e.currentTarget.value as TunerInstrument)}>
            {INSTRUMENT_IDS.map((id) => (
              <option key={id} value={id}>
                {INSTRUMENTS[id].name}
              </option>
            ))}
          </select>
        </label>
        <ol class="custom-strings">
          {strings.map((midi, i) => (
            <li key={i}>
              <button type="button" aria-label={`Lower string ${i + 1}`} onClick={() => shift(i, -1)}>
                −
              </button>
              <button type="button" class="string-note" title="Play" onClick={() => onPlay(midi)}>
                {nameWithOctave(midi, useFlats, notation)}
              </button>
              <button type="button" aria-label={`Raise string ${i + 1}`} onClick={() => shift(i, 1)}>
                +
              </button>
            </li>
          ))}
        </ol>
        <div class="actions">
          {onDelete && (
            <button type="button" class="danger" onClick={onDelete}>
              Delete
            </button>
          )}
          <button type="button" onClick={onClose}>
            Cancel
          </button>
          <button type="submit" class="primary">
            Save tuning
          </button>
        </div>
      </form>
    </Modal>
  );
}
