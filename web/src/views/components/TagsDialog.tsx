import { useEffect, useRef, useState } from 'preact/hooks';
import { byName, changeTags, cleanTagName, deleteTag, findTag, MAX_TAG_NAME_LENGTH, tagKey, updateTag, type NewTag, type SongTag } from '../../model/tags';
import { suggestTagColor } from '../../model/tagColors';
import { countMetric } from '../../sentry';
import { replaceTags } from '../../model/searchDefinition';
import { updateSavedSearches } from '../../store/savedSearches';
import { getTags, updateTags, useTags } from '../../store/tags';
import { tagUrl } from '../routes';
import { songCount } from '../text';
import { askToConfirm } from './ConfirmDialog';
import { Icon } from './Icon';
import { Modal } from './Modal';
import { showSnackbar } from './Snackbar';
import { TagCheckChip, TagColorPicker, TagLabel } from './TagChips';

/** What tags are, where there are none yet */
const ABOUT_TAGS = 'Tags are your own labels for songs, like Campfire or Easy. You can filter Favorites by them, and find all songs with a tag.';

/**
 * The user's tags as chips to pick, checked if the songs `tabIds` have them, under a field that finds a tag or names a new one, which its plus
 * button makes. Nothing changes until
 * Done, after which `onChanged` is called. A dash left alone stays as it is. `from` is where it was opened, for metrics.
 */
export function TagsDialog({ tabIds, from, onChanged, onClose }: { tabIds: readonly string[]; from: 'tab' | 'selection'; onChanged?: () => void; onClose: () => void }) {
  const tags = byName(useTags());
  /** What the user ticked and unticked, by the tag's ID */
  const [changes, setChanges] = useState<ReadonlyMap<string, boolean>>(new Map());
  /** New tags, which are only made with Done */
  const [created, setCreated] = useState<readonly Required<NewTag>[]>([]);
  /** The new tag that's being given a color */
  const [naming, setNaming] = useState<Required<NewTag> | null>(null);
  const [text, setText] = useState('');
  const [managing, setManaging] = useState(false);
  const field = useRef<HTMLInputElement>(null);
  // a dialog that's still opening moves focus itself, so it waits for that
  useEffect(() => void (!tags.length && setTimeout(() => field.current?.focus())), []);

  const ids = new Set(tabIds);
  /** How many of the songs have `tag` */
  const countWith = (tag: SongTag) => tag.entries.filter((e) => ids.has(e.tabId)).length;
  const key = tagKey(text);
  /** The tag whose whole name was typed, which means it as much as a tap on it */
  const named = key ? findTag(tags, text) : undefined;
  const newName = key && !named && !created.some((t) => tagKey(t.name) === key) ? cleanTagName(text) : null;

  const suggest = (name: string) => ({ name, color: suggestTagColor([...tags, ...created].map((t) => t.color)) });
  const found = tags.filter((t) => tagKey(t.name).includes(key));
  const tick = (tag: SongTag, checked: boolean) => {
    setChanges(new Map(changes).set(tag.id, checked));
    setText('');
  };

  const done = () => {
    const wanted = new Map(changes);
    if (named) wanted.set(named.id, true);
    const add = tags.filter((t) => wanted.get(t.id) === true && countWith(t) < ids.size).map((t) => t.id);
    const remove = tags.filter((t) => wanted.get(t.id) === false && countWith(t) > 0).map((t) => t.id);
    // a name still in the field was typed to be added
    const create = [...created, ...(newName ? [suggest(newName)] : [])];
    onClose();
    if (!add.length && !remove.length && !create.length) return;
    let hadRoom = true;
    updateTags((all) => {
      const changed = changeTags(all, tabIds, { add, remove, create });
      hadRoom = changed.hadRoom;
      return changed.tags;
    });
    countMetric('tags.changed', { from, song_count: ids.size, added: add.length, removed: remove.length, created: create.length });
    onChanged?.();
    showSnackbar(hadRoom ? 'Tags updated' : 'You have too many tags to add all of these');
  };

  if (managing) return <ManageTagsDialog onClose={() => setManaging(false)} />;
  if (naming)
    return (
      <NewTagDialog
        tag={naming}
        onCreate={(color) => {
          setCreated([...created, { ...naming, color }]);
          setText('');
          setNaming(null);
        }}
        onClose={() => setNaming(null)}
      />
    );
  return (
    <Modal
      title="Tags"
      titleAction={
        tags.length > 0 && (
          <button type="button" class="link-button" onClick={() => setManaging(true)}>
            Manage tags
          </button>
        )
      }
      onClose={onClose}
    >
      <form
        class="checklist"
        onSubmit={(e) => {
          e.preventDefault();
          done();
        }}
      >
        <div class="tag-field">
          <input
            ref={field}
            type="text"
            aria-label="Find or create a tag"
            placeholder="Find or create a tag"
            value={text}
            maxLength={MAX_TAG_NAME_LENGTH}
            autoComplete="off"
            onInput={(e) => setText(e.currentTarget.value)}
            onKeyDown={(e) => {
              // the keyboard's button does what a tap on the plus or the chip would, to type another
              if (e.key !== 'Enter' || e.isComposing || !text.trim()) return;
              e.preventDefault();
              if (newName) setNaming(suggest(newName));
              else if (named) tick(named, true);
              else setText('');
            }}
          />
          <button type="button" class="icon-button" aria-label="New tag" title="New tag" disabled={!newName} onClick={() => newName && setNaming(suggest(newName))}>
            <Icon name="add" />
          </button>
        </div>
        <div class="tag-checks">
          {created.map((tag) => (
            <TagCheckChip key={`new:${tag.name}`} {...tag} checked onChange={() => setCreated(created.filter((t) => t !== tag))} />
          ))}
          {found.map((tag) => {
            const count = countWith(tag);
            const change = changes.get(tag.id);
            return (
              <TagCheckChip
                key={tag.id}
                name={tag.name}
                color={tag.color}
                checked={change ?? count === ids.size}
                some={change === undefined && count > 0 && count < ids.size}
                onChange={(checked) => tick(tag, checked)}
              />
            );
          })}
        </div>
        {newName && !found.length && <p class="hint">Press + to make a tag called “{newName}”.</p>}
        {!tags.length && !created.length && !newName && <p class="hint">{ABOUT_TAGS}</p>}
        <div class="actions checklist-actions">
          <button type="button" onClick={onClose}>
            Cancel
          </button>
          <button type="submit" class="primary">
            Done
          </button>
        </div>
      </form>
    </Modal>
  );
}

/** Asks for the color of the new `tag`, starting with the one it has */
function NewTagDialog({ tag, onCreate, onClose }: { tag: Required<NewTag>; onCreate: (color: string) => void; onClose: () => void }) {
  const [color, setColor] = useState(tag.color);
  return (
    <Modal title="New tag" onClose={onClose}>
      <form
        class="checklist"
        onSubmit={(e) => {
          e.preventDefault();
          onCreate(color);
        }}
      >
        <div>
          <TagLabel color={color}>{tag.name}</TagLabel>
        </div>
        <TagColorPicker color={color} onPick={setColor} />
        <div class="actions checklist-actions">
          <button type="button" onClick={onClose}>
            Cancel
          </button>
          <button type="submit" class="primary">
            Create
          </button>
        </div>
      </form>
    </Modal>
  );
}

/** The user's tags with how many songs each has, which it opens, and buttons to change and delete it */
export function ManageTagsDialog({ onClose }: { onClose: () => void }) {
  const tags = byName(useTags());
  const [editing, setEditing] = useState<SongTag | null>(null);

  const remove = async (tag: SongTag) => {
    const sure = await askToConfirm({ title: `Delete “${tag.name}”?`, text: 'The tag is removed from all your songs. The songs stay.', action: 'Delete tag', cancel: 'Keep it', danger: true });
    if (!sure) return;
    updateTags((all) => deleteTag(all, tag.id));
    countMetric('tags.managed', { action: 'delete' });
  };

  if (editing) return <EditTagDialog tag={editing} onClose={() => setEditing(null)} />;
  return (
    <Modal title="Manage tags" onClose={onClose}>
      {!tags.length && <p class="hint">{ABOUT_TAGS}</p>}
      <ul class="tag-list">
        {tags.map((tag) => (
          <li key={tag.id}>
            <a href={tagUrl(tag.id)}>
              <TagLabel color={tag.color}>{tag.name}</TagLabel>
              <small>{songCount(tag.entries.length)}</small>
            </a>
            <button type="button" class="icon-button" aria-label={`Edit ${tag.name}`} title="Edit" onClick={() => setEditing(tag)}>
              <Icon name="edit" />
            </button>
            <button type="button" class="icon-button" aria-label={`Delete ${tag.name}`} title="Delete" onClick={() => void remove(tag)}>
              <Icon name="delete" />
            </button>
          </li>
        ))}
      </ul>
      <div class="actions checklist-actions">
        <button type="button" class="primary" onClick={onClose}>
          Done
        </button>
      </div>
    </Modal>
  );
}

/** Asks for the name and color of `tag`; if there's already another tag of that name, it offers to combine them instead */
function EditTagDialog({ tag, onClose }: { tag: SongTag; onClose: () => void }) {
  const [name, setName] = useState(tag.name);
  const [color, setColor] = useState(tag.color);
  const field = useRef<HTMLInputElement>(null);
  useEffect(() => void setTimeout(() => field.current?.focus()), []);
  const target = findTag(useTags(), name, tag.id);
  const clean = cleanTagName(name);
  return (
    <Modal title="Edit tag" onClose={onClose}>
      <form
        class="checklist"
        onSubmit={(e) => {
          e.preventDefault();
          const mergesInto = clean ? findTag(getTags(), name, tag.id) : undefined;
          countMetric('tags.managed', { action: mergesInto ? 'merge' : clean !== tag.name ? 'rename' : 'color' });
          updateTags((all) => updateTag(all, tag.id, name, color));
          if (mergesInto) updateSavedSearches((all) => replaceTags(all, { [tag.id]: mergesInto.id }));
          onClose();
        }}
      >
        <input ref={field} type="text" aria-label="Name" value={name} maxLength={MAX_TAG_NAME_LENGTH} autoComplete="off" onInput={(e) => setName(e.currentTarget.value)} />
        <div>
          {/* the other tag's color is the one that stays, so there's none to choose */}
          <TagLabel color={target ? target.color : color}>{target ? target.name : clean || tag.name}</TagLabel>
        </div>
        {!target && <TagColorPicker color={color} onPick={setColor} />}
        <p class="hint" aria-live="polite">
          {target && `You already have a tag called “${target.name}”. Combine them into one tag? It will be on the songs of both.`}
        </p>
        <div class="actions checklist-actions">
          <button type="button" onClick={onClose}>
            Cancel
          </button>
          <button type="submit" class="primary" disabled={!clean || (clean === tag.name && color === tag.color)}>
            {target ? 'Combine tags' : 'Save'}
          </button>
        </div>
      </form>
    </Modal>
  );
}
