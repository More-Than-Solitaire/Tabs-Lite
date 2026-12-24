import { useMemo } from 'preact/hooks';
import { diffLines, type DiffPart, type DiffRow } from '../../model/tabDiff';

const SIGN = { same: ' ', removed: '−', added: '+' } as const;
/** What screen readers say before a line, which others see from its color and sign */
const SPOKEN = { same: '', removed: 'Removed: ', added: 'Added: ' } as const;

/** The lines that differ between two versions of a tab's content or description, with chords as they're named. */
export function TabDiff({ before, after }: { before: string; after: string }) {
  const rows = useMemo(() => diffLines(before, after), [before, after]);
  if (rows.length === 0) return <p class="status">No changes here.</p>;
  return (
    <div class="tab-diff">
      {rows.map((row, i) => (
        <Row key={i} row={row} />
      ))}
    </div>
  );
}

function Row({ row }: { row: DiffRow }) {
  if (row.kind === 'gap') return <div class="diff-gap">{row.lines === 1 ? '1 line the same' : `${row.lines} lines the same`}</div>;
  return (
    <div class={`diff-line ${row.kind}`}>
      <span class="diff-sign" aria-hidden="true">
        {SIGN[row.kind]}
      </span>
      <span class="diff-text">
        {SPOKEN[row.kind] && <span class="visually-hidden">{SPOKEN[row.kind]}</span>}
        {row.parts.map((part, i) => (
          <Part key={i} part={part} marked={part.changed && row.kind !== 'same'} />
        ))}
      </span>
    </div>
  );
}

function Part({ part, marked }: { part: DiffPart; marked: boolean }) {
  const text = part.isChord ? <span class="diff-chord">{part.text}</span> : part.text;
  return marked ? <mark>{text}</mark> : <>{text}</>;
}
