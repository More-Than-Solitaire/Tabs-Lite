import { useEffect, useMemo, useState } from 'preact/hooks';
import { songPlays, type SongPlays } from '../../model/playHistory';
import { usesPlayHistory, type SortBy } from '../../model/sortBy';
import { playsToSortBy, sortByLatestPlays, usePlayHistory } from '../../store/playHistory';

/** The plays for a list in `sortBy`'s order: the ones it's sorted by, and the latest, to show. Null if it isn't sorted by plays. */
export function useSongPlays(sortBy: SortBy): { sorted: SongPlays; latest: SongPlays } | null {
  const history = usePlayHistory();
  const needed = usesPlayHistory(sortBy);
  const latest = useMemo(() => (needed ? songPlays(history) : null), [history, needed]);
  return latest && { sorted: playsToSortBy(latest), latest };
}

/** For a page that lists songs: on coming back to it after hours, they're sorted by the latest plays again. Call it before `useSongPlays`. */
export function useFreshPlays(): void {
  const [, redraw] = useState(() => Number(sortByLatestPlays(false)));
  useEffect(() => {
    const onShown = () => document.visibilityState === 'visible' && sortByLatestPlays(false) && redraw((n) => n + 1);
    document.addEventListener('visibilitychange', onShown);
    return () => document.removeEventListener('visibilitychange', onShown);
  }, []);
}
