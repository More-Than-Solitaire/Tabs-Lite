import { artistSongsPages } from '../data/search';
import { LoadProblem } from './components/LoadProblem';
import { NotFound } from './components/NotFound';
import { PagedList, usePager } from './components/PagedList';
import { ListPagePlaceholder } from './components/Placeholders';
import { SongResults } from './components/SongResults';
import { useTitle } from './components/useTitle';

/** An artist's songs, most voted first, like the app's artist song list. */
export function ArtistPage({ artistId }: { artistId: string }) {
  const list = usePager(() => artistSongsPages(artistId), 'artist.load');
  const { items: songs } = list;
  const artistName = songs[0]?.artistName;
  useTitle(artistName || null);

  if (list.loading && songs.length === 0) return <ListPagePlaceholder />;
  if (list.error && songs.length === 0) return <LoadProblem onRetry={list.more}>Couldn't load this artist. Check your connection and try again.</LoadProblem>;
  if (list.done && songs.length === 0) return <NotFound title="No songs were found for this artist" />;
  return (
    <section>
      <h1>{artistName || 'Artist'}</h1>
      <PagedList list={list} render={(shown) => <SongResults songs={shown} showArtist={false} />} />
    </section>
  );
}
