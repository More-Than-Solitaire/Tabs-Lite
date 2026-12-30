import { useState } from 'preact/hooks';
import { taggedSongs } from '../../model/savedSearch';
import { tabsWithTags, type SearchDefinition } from '../../model/searchDefinition';
import { useTags, useTagsByTab } from '../../store/tags';
import { SavedTabRow } from './SongList';
import { useTabsById, type KnownTabs } from './useTabsById';

/** The user's songs that a search for tags finds, by name. They come from this device, so it also works offline. */
export function TaggedSongs({ definition: { query, kinds, tags: tagIds } }: { definition: SearchDefinition }) {
  const tags = useTags();
  const byTab = useTagsByTab();
  const ids = [...(tabsWithTags(tags, tagIds) ?? [])];
  const { tabs, loading, failed } = useTabsById(ids, 'search.tagged', useState<KnownTabs>(null));

  if (!tabs && loading) return null;
  const songs = taggedSongs(ids.flatMap((id) => tabs?.get(id) ?? []), query, kinds);
  return (
    <>
      {failed && <p class="status error">Couldn't load some of the songs. Check your connection.</p>}
      {!songs.length && !failed && <p class="status">None of your tagged songs match.</p>}
      <ul class="song-list entry-list">
        {songs.map((tab) => (
          <SavedTabRow key={tab.id} tabId={tab.id} tab={tab} tags={byTab.get(tab.id)} />
        ))}
      </ul>
    </>
  );
}
