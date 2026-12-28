import { useEffect, useState } from 'preact/hooks';
import { fetchTabs } from '../../data/tabs';
import { taggedSongs } from '../../model/savedSearch';
import type { Tab } from '../../model/tab';
import { reportError } from '../../sentry';
import { useTags, useTagsByTab } from '../../store/tags';
import { SavedTabRow } from './SongList';

/** The user's songs that have every one of the tags `tagIds` and match `query`, by name. They come from this device, so it also works offline. */
export function TaggedSongs({ query, tagIds }: { query: string; tagIds: readonly string[] }) {
  const tags = useTags();
  const byTab = useTagsByTab();
  const [first, ...others] = tags.filter((t) => tagIds.includes(t.id)).map((t) => new Set(t.entries.map((e) => e.tabId)));
  const ids = [...(first ?? [])].filter((id) => others.every((tabIds) => tabIds.has(id)));
  const [tabs, setTabs] = useState<ReadonlyMap<string, Tab> | null>(null);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    let cancelled = false;
    const show = (found: Map<string, Tab>) => void (!cancelled && setTabs(found));
    setFailed(false);
    fetchTabs(ids, show).then(show, (e) => {
      reportError(e, 'search.tagged');
      if (!cancelled) setFailed(true);
    });
    return () => {
      cancelled = true;
    };
  }, [ids.join()]);

  if (!tabs && !failed) return null;
  const songs = taggedSongs(ids.flatMap((id) => tabs?.get(id) ?? []), query);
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
