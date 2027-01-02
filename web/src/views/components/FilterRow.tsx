import type { RefObject } from 'preact';
import { useEffect, useLayoutEffect, useRef, useState } from 'preact/hooks';
import { TEXT_BUTTONS, typeButton, type TextButton } from '../../model/searchText';
import { countMetric } from '../../sentry';
import { Icon } from './Icon';
import { tagStyle } from './TagChips';

/** A value to pick in a group */
export interface FilterRowValue {
  key: string;
  label: string;
  picked: boolean;
  onClick: () => void;
  /** The color of its chip, if it's a tag */
  color?: string;
}

/** A button of the row that opens a group's values */
export interface FilterRowGroup {
  label: string;
  values: FilterRowValue[];
  /** Whether it's shown as filtering anything; if any value is picked unless given */
  active?: boolean;
  /** A button after its values */
  action?: { label: string; onClick: () => void };
}

/** Keeps focus in the field a button is for, so a phone's keyboard stays open */
const keepFocus = (e: MouseEvent) => e.preventDefault();

/**
 * One row to filter songs with: `groups`, of which a tap swaps the row for the group's values, and with `onTextButton`, buttons that
 * type search syntax into the field. On phones it's at the bottom of the screen, above the keyboard (see the stylesheet).
 */
export function FilterRow({
  groups,
  onTextButton,
  onMoreFilters,
}: {
  groups: FilterRowGroup[];
  onTextButton?: (button: TextButton) => void;
  /** Gets the groups that aren't there yet; left out if they all are */
  onMoreFilters?: () => void;
}) {
  const [openLabel, setOpenLabel] = useState<string | null>(null);
  const open = groups.find((g) => g.label === openLabel);
  const row = useRef<HTMLDivElement>(null);
  const moved = useRef(false);
  const show = (label: string | null) => {
    moved.current = row.current?.contains(document.activeElement) ?? false;
    setOpenLabel(label);
  };
  // the button that had focus is gone, so it goes to the first one that took its place
  useEffect(() => {
    if (moved.current) row.current?.querySelector('button')?.focus();
    moved.current = false;
    row.current?.scrollTo?.({ left: 0 });
  }, [openLabel]);

  return (
    <div
      ref={row}
      class="filter-row"
      role="group"
      aria-label={open ? open.label : 'Filters'}
      onMouseDown={keepFocus}
      onKeyDown={(e) => {
        if (e.key !== 'Escape' || !open) return;
        e.preventDefault();
        e.stopPropagation();
        show(null);
      }}
    >
      {open ? (
        <>
          <button type="button" class="filter-back icon-button" aria-label="Back to all filters" onClick={() => show(null)}>
            <Icon name="back" />
          </button>
          {open.values.map((v) => (
            <button key={v.key} type="button" class={v.color && 'tag-colors'} style={v.color ? tagStyle(v.color) : undefined} aria-pressed={v.picked} onClick={v.onClick}>
              {v.label}
            </button>
          ))}
          {open.action && (
            <button type="button" onClick={open.action.onClick}>
              {open.action.label}
            </button>
          )}
        </>
      ) : (
        <>
          {groups.map((g) => (
            <button key={g.label} type="button" class={(g.active ?? g.values.some((v) => v.picked)) ? 'active' : undefined} onClick={() => show(g.label)}>
              {g.label} <span aria-hidden="true">▾</span>
            </button>
          ))}
          {onMoreFilters && (
            <button type="button" onClick={onMoreFilters}>
              More filters
            </button>
          )}
          {onTextButton && (groups.length > 0 || onMoreFilters) && <span class="filter-divider" />}
          {onTextButton &&
            (Object.keys(TEXT_BUTTONS) as TextButton[]).map((button) => (
              <button key={button} type="button" onClick={() => onTextButton(button)}>
                {TEXT_BUTTONS[button]}
              </button>
            ))}
        </>
      )}
    </div>
  );
}

/** Types what `button` is for into `field`, giving the new text to `onType` and leaving the cursor where the user types on. `place` is for metrics. */
export function useTextButtons(field: RefObject<HTMLInputElement | null>, place: 'search' | 'favorites' | 'playlist' | 'shared_playlist', onType: (text: string) => void) {
  const cursor = useRef<number | null>(null);
  // before anything more can be typed
  useLayoutEffect(() => {
    if (cursor.current === null) return;
    field.current?.focus();
    field.current?.setSelectionRange(cursor.current, cursor.current);
    cursor.current = null;
  });
  return (button: TextButton) => {
    const input = field.current;
    if (!input) return;
    countMetric('search.text_button.used', { place, button });
    const typed = typeButton(button, input.value, input.selectionStart ?? input.value.length, input.selectionEnd ?? input.value.length);
    cursor.current = typed.cursor;
    onType(typed.text);
  };
}
