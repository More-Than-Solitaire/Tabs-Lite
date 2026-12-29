import type { ComponentChildren } from 'preact';
import { useState } from 'preact/hooks';
import {
  DIFFICULTIES,
  DIFFICULTY_TEXT,
  isTabsKind,
  kindType,
  MAX_CAPO,
  MAX_DESCRIPTION_LENGTH,
  MAX_SUMMARY_LENGTH,
  tuningLabel,
  type Difficulty,
  type NewTabFields,
  type NewTabKind,
} from '../../model/newTab';
import { capitalize } from '../text';
import { Icon } from './Icon';
import { Modal } from './Modal';
import { TablatureInstrumentPicker } from './TablatureInstrumentPicker';

/** A detail of the tab that opens in a dialog of its own, from its chip above the editor (the app's `TabDetail`) */
export type Detail = 'song' | 'summary' | 'type' | 'difficulty' | 'tuning' | 'capo' | 'description';

/** Everything about a tab but its content, which the editor holds */
export type Details = Omit<NewTabFields, 'content'>;

/** `capo` as a fret a tab can have */
export const toCapo = (capo: number) => Math.min(MAX_CAPO, Math.max(0, Math.trunc(capo)));

/** What a chip or list says for `capo` */
export const capoText = (capo: number) => (capo === 0 ? 'none' : String(capo));

/** A chip for a detail of the tab, marked once the user has tried to submit without it */
export function DetailChip({ needsAttention = false, onClick, children }: { needsAttention?: boolean; onClick: () => void; children: ComponentChildren }) {
  return (
    <button type="button" class={`detail-chip${needsAttention ? ' needs-attention' : ''}`} onClick={onClick}>
      {needsAttention && <span aria-hidden="true">⚠ </span>}
      {children}
    </button>
  );
}

/** The title and explanation of each detail's dialog */
const DETAIL_TEXT: Record<Exclude<Detail, 'song'>, { title: string; hint: string }> = {
  type: { title: 'Type', hint: 'Chords above the lyrics, or tablature. For tablature, also pick the instrument it’s for.' },
  difficulty: { title: 'Difficulty', hint: 'How hard this version is to play, so players can find one at their level.' },
  tuning: { title: 'Tuning', hint: 'How the strings are tuned for this version, from the lowest string to the highest.' },
  capo: { title: 'Capo', hint: 'The fret the capo goes on. Write the chord shapes you play with the capo on.' },
  description: { title: 'Description', hint: 'What makes this version different than other versions of this song?' },
  summary: { title: 'What did you change?', hint: 'Optional. Helps moderators review your fix.' },
};

/** The dialog for changing one detail of the tab (the app's `TabDetailSheet`) */
export function DetailDialog({
  detail,
  details,
  tabKind,
  tunings: typeTunings,
  onTabKind,
  summary,
  onDetailsChange,
  onSummaryChange,
  onTuning,
  onClose,
}: {
  detail: Exclude<Detail, 'song'>;
  details: Details;
  tabKind: NewTabKind;
  /** The tunings the tab's type can have */
  tunings: { value: string; label: string }[];
  /** `done` once the choice is complete: picking Tabs still needs an instrument */
  onTabKind: (kind: NewTabKind, done: boolean) => void;
  summary: string;
  onDetailsChange: (change: Partial<Details>) => void;
  onSummaryChange: (summary: string) => void;
  onTuning: (tuning: string) => void;
  onClose: () => void;
}) {
  const { title, hint } = DETAIL_TEXT[detail];
  const { tuning, capo } = details;
  const [showDifficulties, setShowDifficulties] = useState(false);
  // a tuning the list doesn't have (from an existing tab) stays selectable
  const tunings = !tuning || typeTunings.some((t) => t.value === tuning) ? typeTunings : [...typeTunings, { value: tuning, label: tuningLabel(tuning) }];
  const done = (
    <div class="actions">
      <button type="button" class="primary" onClick={onClose}>
        Done
      </button>
    </div>
  );
  return (
    <Modal title={title} onClose={onClose}>
      <div class="detail-hint">
        <p class="hint">{hint}</p>
        {detail === 'difficulty' && (
          <button
            type="button"
            class="icon-button"
            title="What the levels mean"
            aria-label="What the levels mean"
            aria-expanded={showDifficulties}
            onClick={() => setShowDifficulties((show) => !show)}
          >
            <Icon name="info" />
          </button>
        )}
      </div>
      {detail === 'type' && (
        <>
          <Choices
            options={[
              { value: 'chords', label: 'Chords' },
              { value: 'tabs', label: 'Tabs' },
            ]}
            selected={isTabsKind(tabKind) ? 'tabs' : 'chords'}
            onSelect={(choice) => {
              if (choice === 'chords') onTabKind('chords', true);
              else if (!isTabsKind(tabKind)) onTabKind('guitarTabs', false);
            }}
          />
          {isTabsKind(tabKind) && (
            <div class="sub-choices">
              <h3>Instrument</h3>
              <TablatureInstrumentPicker kind={tabKind} type={kindType(tabKind)} tuning={tuning} onKind={(kind) => onTabKind(kind, false)} onTuning={(t) => onDetailsChange({ tuning: t })} />
              {done}
            </div>
          )}
        </>
      )}
      {detail === 'difficulty' && (
        <Choices
          options={DIFFICULTIES.map((d) => ({ value: d, label: capitalize(d), supporting: showDifficulties ? DIFFICULTY_TEXT[d] : undefined }))}
          selected={details.difficulty}
          onSelect={(difficulty) => {
            onDetailsChange({ difficulty: difficulty as Difficulty });
            onClose();
          }}
        />
      )}
      {detail === 'tuning' && (
        <Choices options={tunings.map((t) => ({ value: t.value, label: t.label, supporting: t.label === t.value ? undefined : t.value }))} selected={tuning} onSelect={onTuning} />
      )}
      {detail === 'capo' && (
        <>
          <div class="capo-stepper">
            <button type="button" aria-label="Lower the capo" disabled={capo <= 0} onClick={() => onDetailsChange({ capo: toCapo(capo - 1) })}>
              −
            </button>
            <output aria-live="polite">{capo === 0 ? 'No capo' : `Fret ${capo}`}</output>
            <button type="button" aria-label="Raise the capo" disabled={capo >= MAX_CAPO} onClick={() => onDetailsChange({ capo: toCapo(capo + 1) })}>
              +
            </button>
          </div>
          {done}
        </>
      )}
      {detail === 'description' && (
        <>
          <textarea
            class="detail-text"
            rows={5}
            value={details.versionDescription}
            maxLength={MAX_DESCRIPTION_LENGTH}
            aria-label="Description"
            autoFocus
            onInput={(e) => onDetailsChange({ versionDescription: e.currentTarget.value })}
          />
          {done}
        </>
      )}
      {detail === 'summary' && (
        <>
          <textarea
            class="detail-text"
            rows={3}
            value={summary}
            maxLength={MAX_SUMMARY_LENGTH}
            aria-label="What did you change?"
            autoFocus
            onInput={(e) => onSummaryChange(e.currentTarget.value)}
          />
          {done}
        </>
      )}
    </Modal>
  );
}

/** One of a few options, picked by clicking it */
function Choices({ options, selected, onSelect }: { options: { value: string; label: string; supporting?: string }[]; selected: string; onSelect: (value: string) => void }) {
  return (
    <div class="choices" role="radiogroup">
      {options.map((option) => (
        <button key={option.value} type="button" role="radio" aria-checked={option.value === selected} onClick={() => onSelect(option.value)}>
          <span class="choice-label">{option.label}</span>
          {option.supporting && <span class="hint">{option.supporting}</span>}
        </button>
      ))}
    </div>
  );
}
