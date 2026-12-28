import { useTagNames } from '../../store/tags';
import { Icon } from './Icon';

/** The names of the user's tags on a song, on a quiet line of its row; nothing if there are none */
export function TagNames({ names }: { names: readonly string[] | undefined }) {
  if (!names?.length) return null;
  return (
    <span class="song-tags">
      <Icon name="tag" />
      <span class="visually-hidden">Tags: </span>
      {names.join(', ')}
    </span>
  );
}

/** The user's tags on the tab, which open to change them; nothing if it has none */
export function TabTags({ tabId, onClick }: { tabId: string; onClick: () => void }) {
  const names = useTagNames().get(tabId);
  if (!names) return null;
  return (
    <button type="button" class="tab-tags" aria-haspopup="dialog" title="Change tags" onClick={onClick}>
      <TagNames names={names} />
    </button>
  );
}
