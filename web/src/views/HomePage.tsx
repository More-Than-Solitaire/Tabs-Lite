import { useEffect, useMemo, useState } from 'preact/hooks';
import { useAccount } from '../account/account';
import { fetchPopularSongs, type Song } from '../data/songs';
import { fetchTabs, type Tab } from '../data/tabs';
import type { Playlist } from '../model/playlists';
import { useLibrary } from '../store/library';
import { SearchBox } from './components/SearchBox';
import { SongList } from './components/SongList';

const PLAY_STORE_URL = 'https://play.google.com/store/apps/details?id=com.gbros.tabslite';
const RECENT_FAVORITES = 8;

/** `icon` is a Material icon path on a 24×24 grid. */
const FEATURES: { icon: string; title: string; text: string; href?: string; link?: string }[] = [
  { icon: 'M15.5 14h-.79l-.28-.27A6.471 6.471 0 0 0 16 9.5 6.5 6.5 0 1 0 9.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z', title: 'Over a million tabs', text: 'Chords and tabs for songs and artists, with every version rated by players.' },
  { icon: 'M16 17.01V10h-2v7.01h-3L15 21l4-3.99h-3zM9 3L5 6.99h3V14h2V6.99h3L9 3z', title: 'Any key', text: 'Transpose with a tap, switch sharps and flats, and see fingerings for guitar, ukulele and piano.' },
  { icon: 'M16 13h-3V3h-2v10H8l4 4 4-4zM4 19v2h16v-2H4z', title: 'Hands-free', text: 'Autoscroll at your own speed and make the text as big as you need it.' },
  { icon: 'M12 17.27L18.18 21l-1.64-7.03L22 9.24l-7.19-.61L12 2 9.19 8.63 2 9.24l5.46 4.73L5.82 21z', title: 'Favorites and playlists', text: 'Save songs and build setlists with each song in the key you play it in.', href: '/playlists', link: 'Your playlists' },
  { icon: 'M3 17v2h6v-2H3zM3 5v2h10V5H3zm10 16v-2h8v-2h-8v-2h-2v6h2zM7 9v2H3v2h4v2h2V9H7zm14 4v-2H11v2h10zm-6-4h2V7h4V5h-4V3h-2v6z', title: 'Tuner', text: 'Tune guitar, bass, ukulele and more with your microphone, or play a reference tone.', href: '/tuner', link: 'Open the tuner' },
  { icon: 'M12 4V1L8 5l4 4V6c3.31 0 6 2.69 6 6 0 1.01-.25 1.97-.7 2.8l1.46 1.46A7.93 7.93 0 0 0 20 12c0-4.42-3.58-8-8-8zm0 14c-3.31 0-6-2.69-6-6 0-1.01.25-1.97.7-2.8L5.24 7.74A7.93 7.93 0 0 0 4 12c0 4.42 3.58 8 8 8v3l4-4-4-4v3z', title: 'Tabs Lite Plus', text: 'Sync favorites and playlists with the Android app, share playlists with a link, and use a page-turner pedal.', href: '/account', link: 'Learn more' },
];

export function HomePage() {
  const account = useAccount();
  const library = useLibrary();
  const signedIn = account.ready && !!account.user;
  const hasLibrary = library.favorites.entries.length > 0 || library.playlists.length > 0;

  useEffect(() => {
    document.title = 'Tabs Lite: guitar tabs and chords';
  }, []);

  return (
    <div class="home">
      <section class={`hero${signedIn ? ' compact' : ''}`}>
        <div class="hero-title">
          <img src="/icon.png" alt="" width="64" height="64" />
          <div>
            <h1>Tabs Lite</h1>
            <p class="tagline">{signedIn ? 'What are you playing today?' : 'Guitar tabs and chords for any song, in any key. Free, with no ads.'}</p>
          </div>
        </div>
        <SearchBox autoFocus large />
      </section>

      {signedIn && hasLibrary ? (
        <YourLibrary />
      ) : (
        <>
          {!signedIn && account.ready && <Features />}
          <PopularSongs />
        </>
      )}

      <section class="get-app">
        <img src="/icon.png" alt="" width="48" height="48" />
        <div>
          <h2>Take it offline</h2>
          <p>The Android app keeps your favorites and playlists on your phone, so they work without a connection.</p>
        </div>
        <a class="button primary" href={PLAY_STORE_URL}>
          Get it on Google Play
        </a>
      </section>
    </div>
  );
}

function Features() {
  return (
    <section class="features" aria-labelledby="features-heading">
      <h2 id="features-heading" class="visually-hidden">
        Features
      </h2>
      <ul>
        {FEATURES.map((f) => (
          <li key={f.title} class="feature">
            <svg class="feature-icon" viewBox="0 0 24 24" aria-hidden="true">
              <path d={f.icon} />
            </svg>
            <h3>{f.title}</h3>
            <p>{f.text}</p>
            {f.href && <a href={f.href}>{f.link} →</a>}
          </li>
        ))}
      </ul>
    </section>
  );
}

function PopularSongs() {
  const [popular, setPopular] = useState<Song[] | 'error' | null>(null);

  useEffect(() => {
    fetchPopularSongs().then(setPopular, (e) => {
      console.error(e);
      setPopular('error');
    });
  }, []);

  return (
    <section>
      <h2>Popular songs</h2>
      {popular === null && <p class="status">Loading…</p>}
      {popular === 'error' && <p class="status error">Couldn't load popular songs.</p>}
      {Array.isArray(popular) && <SongList songs={popular} />}
    </section>
  );
}

/** Signed in: recent favorites and playlists instead of the feature tour. */
function YourLibrary() {
  const library = useLibrary();
  const recent = useMemo(
    () => [...library.favorites.entries].sort((a, b) => b.dateAdded - a.dateAdded).slice(0, RECENT_FAVORITES),
    [library.favorites],
  );
  const [tabs, setTabs] = useState<Map<string, Tab> | null>(null);
  const idKey = recent.map((e) => e.tabId).join(',');

  useEffect(() => {
    let cancelled = false;
    fetchTabs(recent.map((e) => e.tabId)).then(
      (result) => !cancelled && setTabs(result),
      (e) => {
        console.error(e);
        if (!cancelled) setTabs(new Map());
      },
    );
    return () => {
      cancelled = true;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [idKey]);

  return (
    <>
      {recent.length > 0 && (
        <section>
          <div class="section-title">
            <h2>Recent favorites</h2>
            <a href="/favorites">All {library.favorites.entries.length} →</a>
          </div>
          <ul class="song-list">
            {recent.map((entry) => {
              const tab = tabs?.get(entry.tabId);
              return (
                <li key={entry.tabId}>
                  <a href={`/tab/${encodeURIComponent(entry.tabId)}`}>
                    <span class="song-name">{tab?.songName ?? (tabs ? entry.tabId : 'Loading…')}</span>
                    {tab && <span class="song-artist">{tab.artistName}</span>}
                  </a>
                  {tab && <span class="song-meta">{tab.type}</span>}
                </li>
              );
            })}
          </ul>
        </section>
      )}

      {library.playlists.length > 0 && (
        <section>
          <div class="section-title">
            <h2>Your playlists</h2>
            <a href="/playlists">All playlists →</a>
          </div>
          <ul class="playlist-cards">
            {[...library.playlists]
              .sort((a, b) => b.dateModified - a.dateModified)
              .map((p) => (
                <PlaylistCard key={p.id} playlist={p} />
              ))}
          </ul>
        </section>
      )}
    </>
  );
}

function PlaylistCard({ playlist }: { playlist: Playlist }) {
  const count = playlist.entries.length;
  return (
    <li>
      <a class="playlist-card" href={`/playlist/${encodeURIComponent(playlist.id)}`}>
        <span class="playlist-title">{playlist.title || 'Untitled playlist'}</span>
        {playlist.description && <span class="playlist-description">{playlist.description}</span>}
        <span class="song-meta">{count === 1 ? '1 song' : `${count} songs`}</span>
      </a>
    </li>
  );
}
