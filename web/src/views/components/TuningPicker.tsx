import { useEffect, useRef, useState } from 'preact/hooks';
import { onProFeatureUsed } from '../../account/sponsorship';
import type { ChordNotation } from '../../model/chord';
import {
  INSTRUMENT_GROUPS,
  INSTRUMENT_IDS,
  INSTRUMENTS,
  isAvailable,
  MAX_CUSTOM_NAME_LENGTH,
  MAX_CUSTOM_NOTE,
  MIN_CUSTOM_NOTE,
  nameWithOctave,
  presetsFor,
  type TunerInstrument,
  type Tuning,
  tuningNotes,
} from '../../model/tuner';
import { usePreferences } from '../../store/settings';
import {
  customTunings,
  getTunerSettings,
  type TunerSettings,
  updateTunerSettings,
  useTunerSettings,
  withCustomTuning,
  withFavoriteToggled,
  withoutCustomTuning,
  withTuningRestored,
} from '../../store/tuner';
import { offerPro } from './getPro';
import { Icon } from './Icon';
import { Modal } from './Modal';

/** What a lock says to screen readers, as in the app */
const NEEDS_PRO = 'Needs Tabs Lite Pro';

/**
 * Picks the tuner's tuning, like the app's `TuningPickerScreen`: opens on the tunings of the `selected` one's instrument, where Back
 * goes to the list of instruments. Also stars tunings, and makes, edits and deletes custom ones. Pro ones have a lock without Pro.
 */
export function TuningPicker({
  selected,
  isPlus,
  onSelect,
  onPlay,
  onClose,
}: {
  /** The tuning the tuner uses */
  selected: Tuning;
  isPlus: boolean;
  /** Called with the tuning picked, which the user can use */
  onSelect: (tuning: Tuning) => void;
  /** Plays a MIDI note */
  onPlay: (midi: number) => void;
  onClose: () => void;
}) {
  const settings = useTunerSettings();
  const [{ useFlats, chordNotation: notation }] = usePreferences();
  const [instrument, setInstrument] = useState<TunerInstrument | null>(selected.instrument);
  const [editing, setEditing] = useState<Tuning | null>(null);
  /** The custom tuning deleted last, and the settings it was deleted from */
  const [deleted, setDeleted] = useState<{ tuning: Tuning; before: TunerSettings } | null>(null);
  const custom = customTunings(settings);

  // the button that opened the other page is gone, and would take the focus with it
  const list = useRef<HTMLDivElement>(null);
  const shown = useRef(instrument);
  useEffect(() => {
    if (shown.current === instrument) return;
    const from = shown.current;
    shown.current = instrument;
    list.current?.closest('dialog')?.scrollTo?.(0, 0);
    const row = from && list.current?.querySelector<HTMLElement>(`[data-instrument="${from}"]`);
    (row || list.current)?.focus({ preventScroll: !row });
  }, [instrument]);

  const showInstrument = (next: TunerInstrument | null) => {
    setDeleted(null);
    setInstrument(next);
  };
  const select = (tuning: Tuning) => {
    if (isAvailable(tuning, isPlus)) onSelect(tuning);
    else void offerPro('This tuning needs Tabs Lite Pro.', 'tuner_tuning');
  };
  const create = (forInstrument: TunerInstrument) => {
    if (!isPlus) return void offerPro('Custom tunings need Tabs Lite Pro.', 'custom_tuning');
    setEditing({ id: '', instrument: forInstrument, name: 'My tuning', strings: presetsFor(forInstrument)[0].strings, isPlus: true, isCustom: true });
  };
  const remove = (tuning: Tuning) => {
    setDeleted({ tuning, before: getTunerSettings() });
    updateTunerSettings((s) => withoutCustomTuning(s, tuning));
    list.current?.focus({ preventScroll: true }); // its button goes with it
  };

  const row = (tuning: Tuning) => {
    const isSelected = tuning.id === selected.id;
    const available = isAvailable(tuning, isPlus);
    const isFavorite = settings.favoriteTuningIds.includes(tuning.id);
    return (
      <li key={tuning.id} class="tuning-row">
        <button type="button" class="action-row" aria-current={isSelected || undefined} onClick={() => select(tuning)}>
          <RowMark isSelected={isSelected} isLocked={!available} />
          <span>
            {tuning.name}
            <small>{tuningNotes(tuning, useFlats, notation)}</small>
          </span>
        </button>
        {available && (
          <button
            type="button"
            class="icon-button favorite-star"
            aria-pressed={isFavorite}
            aria-label={`Favorite tuning: ${tuning.name}`}
            title="Favorite tuning"
            onClick={() => updateTunerSettings((s) => withFavoriteToggled(s, tuning.id))}
          >
            <Icon name={isFavorite ? 'starFilled' : 'star'} />
          </button>
        )}
        {tuning.isCustom && isPlus && (
          <button type="button" class="icon-button" aria-label={`Edit tuning: ${tuning.name}`} title="Edit tuning" onClick={() => setEditing(tuning)}>
            <Icon name="edit" />
          </button>
        )}
        {tuning.isCustom && (
          <button type="button" class="icon-button" aria-label={`Delete ${tuning.name}`} title="Delete" onClick={() => remove(tuning)}>
            <Icon name="delete" />
          </button>
        )}
      </li>
    );
  };

  return (
    <>
      <Modal
        title={instrument ? INSTRUMENTS[instrument].name : 'Choose tuning'}
        class="tuning-picker"
        onBack={instrument ? () => showInstrument(null) : undefined}
        onClose={onClose}
      >
        <div ref={list} class="tuning-lists" tabIndex={-1}>
          {instrument ? (
            <>
              <ul>{presetsFor(instrument).map(row)}</ul>
              <h3>Custom tunings</h3>
              <ul>{custom.filter((t) => t.instrument === instrument).map(row)}</ul>
              <div role="status">
                {deleted && (
                  <p class="tuning-deleted">
                    Tuning deleted
                    <button
                      type="button"
                      onClick={() => {
                        updateTunerSettings((s) => withTuningRestored(s, deleted.tuning, deleted.before));
                        setDeleted(null);
                        list.current?.focus({ preventScroll: true });
                      }}
                    >
                      Undo
                    </button>
                  </p>
                )}
              </div>
              <button type="button" class="action-row" onClick={() => create(instrument)}>
                <Icon name="add" />
                <span>Create custom tuning</span>
                {!isPlus && <Lock />}
              </button>
            </>
          ) : (
            INSTRUMENT_GROUPS.map((group) => (
              <section key={group.name}>
                <h3>{group.name}</h3>
                <ul>
                  {group.instruments.map((id) => {
                    const isCurrent = id === selected.instrument;
                    const count = presetsFor(id).length + custom.filter((t) => t.instrument === id).length;
                    return (
                      <li key={id} class="tuning-row">
                        <button type="button" class="action-row" data-instrument={id} aria-current={isCurrent || undefined} onClick={() => showInstrument(id)}>
                          <RowMark isSelected={isCurrent} isLocked={false} />
                          <span>
                            {INSTRUMENTS[id].name}
                            <small>{isCurrent ? `${selected.name} · ${tuningNotes(selected, useFlats, notation)}` : count === 1 ? '1 tuning' : `${count} tunings`}</small>
                          </span>
                          {INSTRUMENTS[id].isPlus && !isPlus && <Lock />}
                          <Icon name="forward" />
                        </button>
                      </li>
                    );
                  })}
                </ul>
              </section>
            ))
          )}
        </div>
      </Modal>
      {editing && (
        <CustomTuningEditor
          initial={editing}
          useFlats={useFlats}
          notation={notation}
          onClose={() => setEditing(null)}
          onPlay={onPlay}
          onSave={(tuning) => {
            updateTunerSettings((s) => withCustomTuning(s, tuning));
            void onProFeatureUsed('custom_tuning');
            onClose();
          }}
        />
      )}
    </>
  );
}

/** A lock on something that needs Pro, which screen readers say */
function Lock() {
  return (
    <>
      <Icon name="lock" />
      <span class="visually-hidden">{NEEDS_PRO}</span>
    </>
  );
}

/** What's before a row: a check if it's selected, else a lock if it's locked, else as much room */
function RowMark({ isSelected, isLocked }: { isSelected: boolean; isLocked: boolean }) {
  return <span class="row-mark">{isSelected ? <Icon name="check" /> : isLocked && <Lock />}</span>;
}

/** The dialog that makes a custom tuning, or changes the one `initial` is (a new one has a blank ID) */
function CustomTuningEditor({
  initial,
  useFlats,
  notation,
  onClose,
  onSave,
  onPlay,
}: {
  initial: Tuning;
  useFlats: boolean;
  notation: ChordNotation;
  onClose: () => void;
  onSave: (t: Tuning) => void;
  /** Plays a string's note */
  onPlay: (midi: number) => void;
}) {
  const [name, setName] = useState(initial.name);
  const [instrument, setInstrument] = useState<TunerInstrument>(initial.instrument);
  const [strings, setStrings] = useState<number[]>(initial.strings);

  const changeInstrument = (next: TunerInstrument) => {
    setInstrument(next);
    setStrings([...presetsFor(next)[0].strings]);
  };
  const shift = (i: number, by: number) => setStrings(strings.map((m, j) => (j === i ? m + by : m)));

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
          <input type="text" value={name} maxLength={MAX_CUSTOM_NAME_LENGTH} onInput={(e) => setName(e.currentTarget.value)} />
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
              <button type="button" aria-label={`Lower string ${i + 1}`} disabled={midi <= MIN_CUSTOM_NOTE} onClick={() => shift(i, -1)}>
                −
              </button>
              <button type="button" class="string-note" title="Play" onClick={() => onPlay(midi)}>
                {nameWithOctave(midi, useFlats, notation)}
              </button>
              <button type="button" aria-label={`Raise string ${i + 1}`} disabled={midi >= MAX_CUSTOM_NOTE} onClick={() => shift(i, 1)}>
                +
              </button>
            </li>
          ))}
        </ol>
        <div class="actions">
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
