import { useMemo } from 'preact/hooks';
import { namesByTab, parseTags, type SongTag } from '../model/tags';
import { stored } from './stored';

/** The user's own tags for songs, on this browser */
export const {
  get: getTags,
  update: updateTags,
  reload: reloadTags,
  subscribe: subscribeTags,
  use: useTags,
} = stored<readonly SongTag[]>('tabslite:tags', parseTags, () => []);

/** The names of the tags on each tagged tab, by its ID, for a component to follow */
export function useTagNames(): ReadonlyMap<string, readonly string[]> {
  const tags = useTags();
  return useMemo(() => namesByTab(tags), [tags]);
}
