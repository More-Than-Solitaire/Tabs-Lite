import { useEffect } from 'preact/hooks';

export const PLAY_STORE_URL = 'https://play.google.com/store/apps/details?id=com.gbros.tabslite';

/** `icon` is a Material icon path on a 24×24 grid. */
export const FEATURES: { icon: string; title: string; text: string; href?: string; link?: string }[] = [
  { icon: 'M15.5 14h-.79l-.28-.27A6.471 6.471 0 0 0 16 9.5 6.5 6.5 0 1 0 9.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z', title: 'Over a million tabs', text: 'Chords and tabs for songs and artists, with every version rated by players.' },
  { icon: 'M16 17.01V10h-2v7.01h-3L15 21l4-3.99h-3zM9 3L5 6.99h3V14h2V6.99h3L9 3z', title: 'Any key', text: 'Transpose with a tap, switch sharps and flats, and see fingerings for guitar, ukulele, banjo and piano.' },
  { icon: 'M16 13h-3V3h-2v10H8l4 4 4-4zM4 19v2h16v-2H4z', title: 'Hands-free', text: 'Autoscroll at your own speed and make the text as big as you need it.' },
  { icon: 'M12 17.27L18.18 21l-1.64-7.03L22 9.24l-7.19-.61L12 2 9.19 8.63 2 9.24l5.46 4.73L5.82 21z', title: 'Favorites and playlists', text: 'Save songs and build setlists with each song in the key you play it in.', href: '/playlists', link: 'Your playlists' },
  { icon: 'M3 17v2h6v-2H3zM3 5v2h10V5H3zm10 16v-2h8v-2h-8v-2h-2v6h2zM7 9v2H3v2h4v2h2V9H7zm14 4v-2H11v2h10zm-6-4h2V7h4V5h-4V3h-2v6z', title: 'Tuner', text: 'Tune guitar, bass, ukulele and more with your microphone, or play a reference tone.', href: '/tuner', link: 'Open the tuner' },
  { icon: 'M12 4V1L8 5l4 4V6c3.31 0 6 2.69 6 6 0 1.01-.25 1.97-.7 2.8l1.46 1.46A7.93 7.93 0 0 0 20 12c0-4.42-3.58-8-8-8zm0 14c-3.31 0-6-2.69-6-6 0-1.01.25-1.97.7-2.8L5.24 7.74A7.93 7.93 0 0 0 4 12c0 4.42 3.58 8 8 8v3l4-4-4-4v3z', title: 'Tabs Lite Pro', text: 'Sync favorites and playlists with the Android app, share playlists with a link, and use a page-turner pedal.', href: '/account', link: 'Learn more' },
];

/** What Tabs Lite does, who runs it, and where to get the app (`/about`). */
export function AboutPage() {
  useEffect(() => {
    document.title = 'About · Tabs Lite';
  }, []);

  return (
    <div class="about">
      <section class="hero">
        <div class="hero-title">
          <img src="/icon.png" alt="" width="64" height="64" />
          <div>
            <h1>About Tabs Lite</h1>
            <p class="tagline">Guitar tabs and chords for any song, in any key. Free, open source, with no ads.</p>
          </div>
        </div>
      </section>

      <section class="features" aria-labelledby="features-heading">
        <h2 id="features-heading">What you can do</h2>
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

      <section>
        <h2>Contribute</h2>
        <p>
          Tabs come from players. If a song is missing or a version could be better, <a href="/create">create a tab</a>: new songs and tabs
          are reviewed before they appear in search. The app and this site are{' '}
          <a href="https://github.com/More-Than-Solitaire/Tabs-Lite" target="_blank" rel="noopener noreferrer">
            open source
          </a>
          .
        </p>
      </section>

      <section>
        <h2>Who we are</h2>
        <p>
          Tabs Lite is run by More Than Solitaire, Inc, a 501(c)(3) nonprofit dedicated to software learning. Questions or problems? Email{' '}
          <a href="mailto:support@tabslite.com">support@tabslite.com</a>.
        </p>
      </section>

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
