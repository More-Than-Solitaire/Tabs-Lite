import { useState } from 'preact/hooks';
import { displayChord, type ChordNotation } from '../../model/chord';
import { isSameKey, type KeyChoice, type KeyChoices } from '../../model/keyChoices';
import { MenuPicker } from './MenuPicker';

/** The most of a key's chords its row shows; the first are the most played */
const MOST_CHORDS = 8;

/** What the key under a tab's title says, and what its menu of keys does */
export interface KeyPickerState {
  keys: KeyChoices;
  /** The key as the tab's author spelled it (Db), whatever the sharps or flats setting, or blank */
  writtenKey: string;
  /** Whether there's a menu: easy shapes are only known for a guitar in standard tuning */
  canChoose: boolean;
  /** Whether the chords are for an instrument a capo goes on */
  showCapo: boolean;
  /** How key and chord names are written */
  notation: ChordNotation;
  /** The user picked the key this many half steps from how the tab is written */
  onKeyChosen: (transpose: number) => void;
}

/** `halfSteps` with a plus if it's up, as the transpose buttons show it. */
export function signed(halfSteps: number): string {
  return halfSteps > 0 ? `+${halfSteps}` : `${halfSteps}`;
}

/** Which capo makes a tab sound in its original key: `capo` is its fret, or 0 for none, and `original` the key's name if it's known. */
export function capoForOriginalKey(capo: number, original?: string): string {
  if (capo === 0) return 'No capo for original key';
  return original ? `Capo ${capo} for ${original}` : `Capo ${capo} for original key`;
}

/** The name of `choice`'s key as it's shown, or blank if the tab doesn't say its key. */
function keyName({ keys, writtenKey, notation }: KeyPickerState, choice: KeyChoice): string {
  return displayChord(choice === keys.written ? writtenKey : choice.key, notation);
}

/** `capoForOriginalKey` of `choice`, which names the key unless the tab's own capo leaves unclear what its key means. */
function capoFor(state: KeyPickerState, choice: KeyChoice): string {
  const { written } = state.keys;
  return capoForOriginalKey(choice.capo, written.capo === 0 ? keyName(state, written) : undefined);
}

/**
 * The key a tab is shown in, its capo (the tab's own, or once transposed the one for its original key) and its easiest
 * key while it's as written, like the app's. It opens a menu of the keys to choose from, or on phones a sheet.
 */
export function KeyPicker({ state, phone }: { state: KeyPickerState; phone: boolean }) {
  const { keys, canChoose, showCapo, onKeyChosen } = state;
  const easiest = canChoose && !keys.isTransposed ? keys.easier[0] : undefined;
  const key = keyName(state, keys.current);
  const summary = [
    key && `Key: ${key}`,
    keys.isTransposed ? showCapo && capoFor(state, keys.current) : keys.written.capo > 0 && `Capo ${keys.written.capo}`,
  ]
    .filter(Boolean)
    .join(' · ');
  if (!canChoose) return summary ? <span class="key-summary">{summary}</span> : null;
  return (
    <MenuPicker
      title="Choose a key"
      hint="Choose another key"
      class="key-button"
      phone={phone}
      label={
        <span>
          {summary || (!easiest && 'Other keys')}
          {easiest && (
            <span class="key-easier">
              {summary && ' · '}Easier: {keyName(state, easiest) || signed(easiest.transpose)}
            </span>
          )}
        </span>
      }
    >
      {(close) => (
        <KeyOptions
          state={state}
          onChoose={(choice) => {
            close();
            onKeyChosen(choice.transpose);
          }}
        />
      )}
    </MenuPicker>
  );
}

/** The keys to choose from, with the one shown marked, and a button that adds the rest of the twelve keys below them. */
function KeyOptions({ state, onChoose }: { state: KeyPickerState; onChoose: (choice: KeyChoice) => void }) {
  const { keys } = state;
  const [showAll, setShowAll] = useState(false);
  const options = (choices: KeyChoice[]) => (
    <ul class="version-options">
      {choices.map((choice) => (
        <li key={choice.transpose}>
          <button
            type="button"
            class="version-option"
            aria-current={isSameKey(choice, keys.current) ? 'true' : undefined}
            onClick={() => onChoose(choice)}
          >
            <KeyOption state={state} choice={choice} />
          </button>
        </li>
      ))}
    </ul>
  );
  return (
    <div>
      {options(keys.all)}
      {keys.easier.length === 0 && <p class="hint key-note">No other key is clearly easier on guitar</p>}
      {showAll && options(keys.every.filter((choice) => !keys.all.some((listed) => isSameKey(listed, choice))))}
      <button type="button" class="version-option key-show-all" aria-expanded={showAll} onClick={() => setShowAll(!showAll)}>
        {showAll ? 'Show fewer keys' : 'Show all keys'}
      </button>
    </div>
  );
}

/** What the menu says about `choice`: the key, its chords with the harder ones outlined, and the capo for the original key. */
function KeyOption({ state, choice }: { state: KeyPickerState; choice: KeyChoice }) {
  const { keys, notation } = state;
  const isWritten = choice === keys.written;
  const key = keyName(state, choice);
  const steps = signed(choice.transpose);
  const title = isWritten ? (key ? `Key of ${key}, as written` : 'As written') : key ? `Key of ${key} (${steps})` : `Transpose ${steps}`;
  const harder = choice.harderChords;
  const capo = isWritten ? (choice.capo > 0 ? `Capo ${choice.capo}` : '') : capoFor(state, choice);
  return (
    <span class="version-text">
      <span class="version-title">{title}</span>
      <span class="key-chords">
        {choice.chords.slice(0, MOST_CHORDS).map((chord) => (
          <span key={chord} class={harder.includes(chord) ? 'key-chord harder' : 'key-chord'}>
            {displayChord(chord, notation)}{' '}
          </span>
        ))}
        {choice.chords.length > MOST_CHORDS && <span aria-hidden="true">…</span>}
      </span>
      <small>
        {harder.length === 0
          ? 'All easy chords'
          : `Harder: ${harder.slice(0, MOST_CHORDS).map((chord) => displayChord(chord, notation)).join(', ')}${harder.length > MOST_CHORDS ? '…' : ''}`}
      </small>
      {capo && <small>{capo}</small>}
    </span>
  );
}
