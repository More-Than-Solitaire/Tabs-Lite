/** What reloading a tab put back to its default, with what it was before; null if it was the default already (the app's `ReloadReset`) */
export interface ReloadReset {
  fontSize: number | null;
  autoscrollSpeed: number | null;
  transpose: number | null;
}

/** What to say once a tab reloaded, or null for `reset` if it changed nothing of the user's. */
export function reloadMessage(reset: ReloadReset | null): string {
  const names = [reset?.fontSize != null && 'zoom', reset?.autoscrollSpeed != null && 'autoscroll speed', reset?.transpose != null && 'transposition'].filter(Boolean);
  if (names.length === 0) return 'Tab reloaded';
  const last = names.pop();
  return `Reloading reset your saved ${names.length > 0 ? `${names.join(', ')} and ` : ''}${last}.`;
}
