import type { Diagram } from '../../model/chordDiagram';

const STRING_GAP = 22;
const FRET_GAP = 28;
const LEFT = 36; // room for the fret numbers
const TOP = 26; // room for open/muted markers
const STRING_NAMES = 22; // room for the strings' names
const DOT_R = 9;

/**
 * SVG chord diagram: strings run top to bottom, lowest string on the left, with a number beside every fret, like the
 * app's. `small` is for a row of them: bigger numbers for its size.
 */
export function ChordDiagram({
  diagram,
  label,
  stringNames,
  fingers = true,
  small = false,
}: {
  diagram: Diagram;
  label: string;
  /** The names to put under the strings, leftmost first; none without it */
  stringNames?: string[];
  /** Whether the notes have the number of the finger that plays them */
  fingers?: boolean;
  small?: boolean;
}) {
  const { strings, firstFret, fretCount } = diagram;
  const width = LEFT + (strings - 1) * STRING_GAP + 20;
  const height = TOP + fretCount * FRET_GAP + (stringNames ? STRING_NAMES : 10);
  const x = (s: number) => LEFT + s * STRING_GAP;
  // center of the space for a fret, relative to the first fret shown
  const y = (fret: number) => TOP + (fret - firstFret + 0.5) * FRET_GAP;
  const bottom = TOP + fretCount * FRET_GAP;

  return (
    <svg class={small ? 'chord-diagram small' : 'chord-diagram'} viewBox={`0 0 ${width} ${height}`} role="img" aria-label={label}>
      {/* frets */}
      {Array.from({ length: fretCount + 1 }, (_, i) => (
        <line
          key={`f${i}`}
          x1={x(0)}
          x2={x(strings - 1)}
          y1={TOP + i * FRET_GAP}
          y2={TOP + i * FRET_GAP}
          stroke="currentColor"
          stroke-width={i === 0 && firstFret === 1 ? 5 : 1}
        />
      ))}
      {/* strings */}
      {Array.from({ length: strings }, (_, s) => (
        <line key={`s${s}`} x1={x(s)} x2={x(s)} y1={TOP} y2={bottom} stroke="currentColor" stroke-width={1} />
      ))}
      {Array.from({ length: fretCount }, (_, i) => firstFret + i).map((fret) => (
        <text key={`n${fret}`} x={LEFT - 13} y={y(fret) + 5} text-anchor="end" class="fret-number">
          {fret}
        </text>
      ))}
      {stringNames?.map((name, s) => (
        <text key={`t${s}`} x={x(s)} y={bottom + 17} text-anchor="middle" class="string-name">
          {name}
        </text>
      ))}
      {diagram.open.map((s) => (
        <text key={`o${s}`} x={x(s)} y={TOP - 7} text-anchor="middle" class="string-mark">
          O
        </text>
      ))}
      {diagram.muted.map((s) => (
        <text key={`m${s}`} x={x(s)} y={TOP - 7} text-anchor="middle" class="string-mark">
          X
        </text>
      ))}
      {diagram.barres.map((b, i) => (
        <g key={`b${i}`}>
          <rect
            x={x(b.from) - DOT_R}
            y={y(b.fret) - DOT_R}
            width={x(b.to) - x(b.from) + 2 * DOT_R}
            height={2 * DOT_R}
            rx={DOT_R}
            class="dot"
          />
          {fingers && b.finger > 0 && (
            <text x={(x(b.from) + x(b.to)) / 2} y={y(b.fret) + 4} text-anchor="middle" class="finger">
              {b.finger}
            </text>
          )}
        </g>
      ))}
      {diagram.dots.map((d) => (
        <g key={`d${d.string}`}>
          <circle cx={x(d.string)} cy={y(d.fret)} r={DOT_R} class="dot" />
          {fingers && d.finger > 0 && (
            <text x={x(d.string)} y={y(d.fret) + 4} text-anchor="middle" class="finger">
              {d.finger}
            </text>
          )}
        </g>
      ))}
    </svg>
  );
}
