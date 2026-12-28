import type { ComponentChildren } from 'preact';
import { useEffect, useRef, useState } from 'preact/hooks';
import { useBackToClose } from '../../router';
import { appendEntries, FAVORITES_ID, isFavorite, removeAdded, updatePlaylist } from '../../model/playlists';
import { isApplePlatform, selectionShortcut, TYPING_SELECTOR, type SelectionShortcut } from '../../model/shortcuts';
import { updateLibrary, useLibrary } from '../../store/library';
import { PlaylistsDialog, type SongToAdd } from './PlaylistsDialog';
import { Icon } from './Icon';
import { useLocalOnlyGuard } from './LocalOnly';
import { showSnackbar } from './Snackbar';
import { TagsDialog } from './TagsDialog';
import { useLongPress } from './useLongPress';
import { useAppLayout } from './usePhone';

/** A song in a list that songs can be picked from */
export interface SelectableSong extends SongToAdd {
  /** Tells it from the list's other rows, which can have the same tab */
  key: string;
  /** Whether it can be removed from the list it's in; Popular's can't */
  removable: boolean;
}

/** What a list needs to have its songs picked */
export interface SongSelection {
  /** Whether songs can be picked here: only in the app-like layouts */
  enabled: boolean;
  /** Whether any are picked, so a tap picks or unpicks instead of opening the song */
  selecting: boolean;
  /** Whether the song is picked */
  isSelected: (key: string) => boolean;
  /** Props for the song's row */
  rowProps: (key: string) => Record<string, unknown>;
  /** Props for the link in the row that opens the song, which is a checkbox while picking */
  linkProps: (key: string) => Record<string, unknown>;
}

/**
 * Picking songs from `songs` to add somewhere or remove together, as in the app: a long press picks one, and then a tap
 * picks more. Render `bar`, which says how many are picked and has what can be done with them. `onRemove` gets the picked
 * songs' keys.
 */
export function useSongSelection(
  songs: SelectableSong[],
  { onRemove }: { onRemove: (keys: string[]) => void },
): { selection: SongSelection; bar: ComponentChildren } {
  const enabled = useAppLayout() !== null;
  const library = useLibrary();
  const localOnly = useLocalOnlyGuard();
  const longPress = useLongPress();
  const [keys, setKeys] = useState<ReadonlySet<string>>(new Set());
  /** The dialog that's open for the picked songs */
  const [dialog, setDialog] = useState<'playlists' | 'tags' | null>(null);

  // from the list, so a song that leaves it is no longer picked, and they're added in its order
  const picked = enabled ? songs.filter((s) => keys.has(s.key)) : [];
  const selecting = picked.length > 0;
  const clear = () => {
    setKeys(new Set());
    setDialog(null);
  };
  useBackToClose(selecting, clear);

  const toggle = (key: string) =>
    setKeys((old) => {
      const next = new Set(old);
      if (!next.delete(key)) next.add(key);
      return next;
    });

  const onShortcut = useRef<(shortcut: SelectionShortcut) => boolean>(() => false);
  onShortcut.current = (shortcut) => {
    if (shortcut === 'selectAll') setKeys(new Set(songs.map((s) => s.key)));
    else if (shortcut === 'clear') clear();
    else if (picked.every((s) => s.removable)) localOnly.guard(remove);
    else return false;
    return true;
  };
  useEffect(() => {
    if (!selecting) return;
    const apple = isApplePlatform(navigator.platform);
    const onKey = (event: KeyboardEvent) => {
      if (event.defaultPrevented || event.repeat || (event.target as HTMLElement | null)?.closest(`${TYPING_SELECTOR}, dialog`)) return;
      const shortcut = selectionShortcut(event, apple);
      if (shortcut && onShortcut.current(shortcut)) event.preventDefault();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [selecting]);

  const rowProps = (key: string) => {
    if (!enabled) return {};
    return {
      ...longPress(() => toggle(key)),
      onClickCapture(e: MouseEvent) {
        if (!selecting) return;
        e.preventDefault();
        e.stopPropagation();
        toggle(key);
      },
    };
  };
  const linkProps = (key: string) => ({
    // holding a link would start dragging it, which ends the press
    draggable: enabled ? false : undefined,
    ...(selecting && {
      role: 'checkbox',
      'aria-checked': keys.has(key),
      onKeyDown(e: KeyboardEvent) {
        if (e.key !== ' ') return;
        e.preventDefault();
        toggle(key);
      },
    }),
  });

  const addToFavorites = () => {
    const now = Date.now();
    const added = picked.filter((s) => !isFavorite(library, s.tabId));
    updateLibrary((lib) => updatePlaylist(lib, FAVORITES_ID, (p) => appendEntries(p, added, true, now)));
    clear();
    showSnackbar('Added to favorites', {
      label: 'Undo',
      run: () => updateLibrary((lib) => updatePlaylist(lib, FAVORITES_ID, (p) => removeAdded(p, added.map((s) => s.tabId), now))),
    });
  };
  const remove = () => {
    const removed = picked.map((s) => s.key);
    clear();
    onRemove(removed);
  };

  const bar = (
    <>
      {selecting && (
        <div class="selection-bar" role="toolbar" aria-label="Selected songs">
          <button type="button" class="icon-button" aria-label="Clear selection" onClick={clear}>
            <Icon name="close" />
          </button>
          <strong aria-live="polite">{picked.length} selected</strong>
          {picked.some((s) => !isFavorite(library, s.tabId)) && (
            <button type="button" class="icon-button" aria-label="Add to favorites" onClick={() => localOnly.guard(addToFavorites)}>
              <Icon name="heart" />
            </button>
          )}
          <button type="button" class="icon-button" aria-label="Playlists" onClick={() => localOnly.guard(() => setDialog('playlists'))}>
            <Icon name="playlistAdd" />
          </button>
          <button type="button" class="icon-button" aria-label="Tags" onClick={() => localOnly.guard(() => setDialog('tags'))}>
            <Icon name="tag" />
          </button>
          {picked.every((s) => s.removable) && (
            <button type="button" class="icon-button" aria-label="Remove" onClick={() => localOnly.guard(remove)}>
              <Icon name="delete" />
            </button>
          )}
        </div>
      )}
      {selecting && dialog === 'playlists' && <PlaylistsDialog songs={picked} onChanged={clear} onClose={() => setDialog(null)} />}
      {selecting && dialog === 'tags' && <TagsDialog tabIds={picked.map((s) => s.tabId)} from="selection" onChanged={clear} onClose={() => setDialog(null)} />}
      {localOnly.dialog}
    </>
  );
  return { selection: { enabled, selecting, isSelected: (key) => selecting && keys.has(key), rowProps, linkProps }, bar };
}

/** At the start of a row while songs are being picked: whether this one is */
export function SelectionMark({ selected }: { selected: boolean }) {
  return (
    <span class={selected ? 'selection-mark selected' : 'selection-mark'}>
      <Icon name={selected ? 'checkCircle' : 'circle'} />
    </span>
  );
}
