import type { ComponentChildren } from 'preact';
import { useState } from 'preact/hooks';
import { displayChord, type ChordNotation } from '../../model/chord';
import { isEqualKey, keyNote, raiseKey, relativeKey, soundingKey, type KeyCalculator, type MusicalKey } from '../../model/keyCalculator';
import { mod12 } from '../../model/noteNames';
import { Icon } from './Icon';
import { capoForOriginalKey, signed } from './KeyPicker';
import { Modal } from './Modal';

/** The most chords listed, the most played ones */
const MOST_CHORDS_LISTED = 8;
/** The highest fret the calculator's capo goes on, unless the tab's own is higher; the next is the same key as no capo */
const HIGHEST_CAPO = 11;

/**
 * Works out which key the tab is played and heard in, like the app's key calculator. Its transposition is the tab's, but
 * the capo is only to try: the tab keeps its own.
 */
export function KeyCalculatorDialog({
  calculator,
  writtenKey,
  notation,
  onTranspose,
  onClose,
}: {
  calculator: KeyCalculator;
  /** The key as the tab's author spelled it (Db), whatever the sharps or flats setting, or blank */
  writtenKey: string;
  notation: ChordNotation;
  /** Transposes the tab */
  onTranspose: (change: (current: number) => number) => void;
  onClose: () => void;
}) {
  const { written, writtenChordsKey, tabCapo, chords, chordsKeys, shapes } = calculator;
  const [capo, setCapo] = useState(tabCapo);
  const name = (key: MusicalKey, useFlats = calculator.useFlats) => `${displayChord(keyNote(key, useFlats), notation)} ${key.isMinor ? 'minor' : 'major'}`;
  const writtenName = written && name(written, /^.[b♭]/.test(writtenKey));
  const best = chordsKeys[0];
  const original = calculator.capoForOriginalKey;

  return (
    <Modal title="Key calculator" class="clear-sheet" onClose={onClose}>
      <div class="key-calculator">
        {calculator.isWrittenKeyWrong && writtenChordsKey && (
          <div class="key-wrong">
            <Icon name="warning" />
            <div>
              <strong>The key on this tab looks wrong</strong>
              <p>
                The tab says {writtenName}, but its chords as written fit {name(writtenChordsKey)}
                {tabCapo > 0 && `, or ${name(raiseKey(writtenChordsKey, tabCapo))} with its capo on fret ${tabCapo}`}. The keys below come from
                the chords.
              </p>
            </div>
          </div>
        )}

        <dl class="key-facts">
          <Fact name="Key on the tab">{writtenName ?? 'Not given'}</Fact>
          {chords.length === 0 && calculator.transpose !== 0 && <Fact name="Transposed by">{signed(calculator.transpose)}</Fact>}
          {chords.length > 0 && (
            <>
              <Fact name="Chords">
                {chords.slice(0, MOST_CHORDS_LISTED).map((chord) => displayChord(chord, notation)).join(', ')}
                {chords.length > MOST_CHORDS_LISTED && ' …'}
              </Fact>
              <Fact name="Chords fit">{chordsKeys.map((key) => name(key)).join(' or ')}</Fact>
            </>
          )}
        </dl>
        {!best ? (
          <p class="hint">This tab has no chords to check its key against.</p>
        ) : calculator.isGuess ? (
          <p class="hint">With so few chords, the key is a guess.</p>
        ) : (
          isEqualKey(best, relativeKey(shapes)) && (
            <p class="hint">
              {name(shapes)} and {name(best)} use the same notes, so the same chords fit both.
            </p>
          )
        )}

        {chords.length > 0 && (
          <Stepper
            name="Transposed by"
            value={signed(calculator.transpose)}
            hint="This changes the chords on the tab too."
            lowerLabel="Transpose down"
            raiseLabel="Transpose up"
            onLower={() => onTranspose((t) => t - 1)}
            onRaise={() => onTranspose((t) => t + 1)}
          />
        )}
        <Stepper
          name="Capo"
          value={capo === 0 ? 'No capo' : `Capo ${capo}`}
          hint="Try any fret. The tab keeps its own capo."
          lowerLabel="Lower capo"
          raiseLabel="Raise capo"
          onLower={capo > 0 ? () => setCapo((c) => c - 1) : null}
          onRaise={capo < Math.max(HIGHEST_CAPO, tabCapo) ? () => setCapo((c) => c + 1) : null}
        />

        {/* a status, so a screen reader says the new key as the capo moves */}
        <div class="key-result" role="status">
          <div class="key-result-keys">
            <p>
              <span>You play the chords of</span> <strong>{name(shapes)}</strong>
            </p>
            <p>
              <span>It sounds in</span> <strong>{name(soundingKey(calculator, capo))}</strong>
            </p>
          </div>
          <p>{mod12(capo - original) === 0 ? "This is the tab's original key" : capoForOriginalKey(original)}</p>
        </div>
      </div>
    </Modal>
  );
}

/** What's known about the tab: its name and, across from it, what it is. */
function Fact({ name, children }: { name: string; children: ComponentChildren }) {
  return (
    <div>
      <dt>{name}</dt>
      <dd>{children}</dd>
    </div>
  );
}

/** A value between buttons that lower and raise it, with a hint below; a null `onLower` or `onRaise` is as far as it goes. */
function Stepper({
  name,
  value,
  hint,
  lowerLabel,
  raiseLabel,
  onLower,
  onRaise,
}: {
  name: string;
  value: string;
  hint: string;
  lowerLabel: string;
  raiseLabel: string;
  onLower: (() => void) | null;
  onRaise: (() => void) | null;
}) {
  return (
    <div class="key-stepper">
      <div role="group" aria-label={name}>
        <strong>{name}</strong>
        {/* not `disabled` at the ends, which would take the keyboard's place away */}
        <button type="button" aria-label={lowerLabel} aria-disabled={!onLower} onClick={() => onLower?.()}>
          −
        </button>
        <output>{value}</output>
        <button type="button" aria-label={raiseLabel} aria-disabled={!onRaise} onClick={() => onRaise?.()}>
          +
        </button>
      </div>
      <p class="hint">{hint}</p>
    </div>
  );
}
