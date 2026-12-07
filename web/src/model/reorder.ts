/**
 * Where a dragged list item would land: the number of other items whose vertical middle is above
 * the dragged item's middle. `middles` are the items' middles in list order, measured before the
 * drag started; `from` is the dragged item's index and `center` its current middle.
 */
export function dropIndex(middles: readonly number[], from: number, center: number): number {
  let index = 0;
  middles.forEach((middle, i) => {
    if (i !== from && middle < center) index++;
  });
  return index;
}

/**
 * How far item `i` moves out of the way while the item at `from` is dragged to `to`, as a multiple
 * of the dragged item's height: -1 (up one slot), 1 (down one slot) or 0.
 */
export function shiftFor(i: number, from: number, to: number): -1 | 0 | 1 {
  if (from < i && i <= to) return -1;
  if (to <= i && i < from) return 1;
  return 0;
}

/**
 * Stable keys for list items that may repeat (a playlist can hold the same tab twice): the id plus
 * which occurrence of it this is. Moving an item keeps its key, unless it passes a copy of itself,
 * which looks the same anyway.
 */
export function occurrenceKeys(ids: readonly string[]): string[] {
  const seen = new Map<string, number>();
  return ids.map((id) => {
    const n = seen.get(id) ?? 0;
    seen.set(id, n + 1);
    return `${id}#${n}`;
  });
}
