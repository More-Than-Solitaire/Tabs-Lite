import { useEffect, useState } from 'preact/hooks';
import { fetchPopularSongs, type Song } from '../data/songs';
import { SearchBox } from './components/SearchBox';
import { SongList } from './components/SongList';

export function HomePage() {
  const [popular, setPopular] = useState<Song[] | 'error' | null>(null);

  useEffect(() => {
    document.title = 'Tabs Lite';
    fetchPopularSongs().then(setPopular, (e) => {
      console.error(e);
      setPopular('error');
    });
  }, []);

  return (
    <section class="home">
      <h1>Tabs Lite</h1>
      <SearchBox autoFocus />
      <h2>Popular songs</h2>
      {popular === null && <p class="status">Loading…</p>}
      {popular === 'error' && <p class="status error">Couldn't load popular songs.</p>}
      {Array.isArray(popular) && <SongList songs={popular} />}
      <p class="create-song-link">
        Know a song that’s missing? <a href="/create">Create a tab</a>
      </p>
      <p class="get-app">
        <a href="https://play.google.com/store/apps/details?id=com.gbros.tabslite">Get Tabs Lite for Android</a>
      </p>
    </section>
  );
}
