import { isIos } from '../links';

/** `icon` is a Material icon path on a 24×24 grid. */
const FEATURES: { icon: string; title: string; text: string; href?: string; link?: string }[] = [
  { icon: 'M15.5 14h-.79l-.28-.27A6.471 6.471 0 0 0 16 9.5 6.5 6.5 0 1 0 9.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z', title: 'Over a million tabs', text: 'Chords and tabs for songs and artists, with every version rated by players.' },
  { icon: 'M16 17.01V10h-2v7.01h-3L15 21l4-3.99h-3zM9 3L5 6.99h3V14h2V6.99h3L9 3z', title: 'Any key', text: 'Transpose with a tap, switch sharps and flats, and see fingerings for guitar, bass, ukulele, banjo and piano.' },
  { icon: 'M16 13h-3V3h-2v10H8l4 4 4-4zM4 19v2h16v-2H4z', title: 'Hands-free', text: 'Autoscroll at your own speed and make the text as big as you need it.' },
  { icon: 'M12 17.27L18.18 21l-1.64-7.03L22 9.24l-7.19-.61L12 2 9.19 8.63 2 9.24l5.46 4.73L5.82 21z', title: 'Favorites and playlists', text: 'Save songs and build setlists with each song in the key you play it in.', href: '/playlists', link: 'Your playlists' },
  { icon: 'M3 17v2h6v-2H3zM3 5v2h10V5H3zm10 16v-2h8v-2h-8v-2h-2v6h2zM7 9v2H3v2h4v2h2V9H7zm14 4v-2H11v2h10zm-6-4h2V7h4V5h-4V3h-2v6z', title: 'Tuner', text: 'Tune guitar, bass, ukulele and more with your microphone, or play a reference tone.', href: '/tuner', link: 'Open the tuner' },
  { icon: 'M12 4V1L8 5l4 4V6c3.31 0 6 2.69 6 6 0 1.01-.25 1.97-.7 2.8l1.46 1.46A7.93 7.93 0 0 0 20 12c0-4.42-3.58-8-8-8zm0 14c-3.31 0-6-2.69-6-6 0-1.01.25-1.97.7-2.8L5.24 7.74A7.93 7.93 0 0 0 4 12c0 4.42 3.58 8 8 8v3l4-4-4-4v3z', title: 'Tabs Lite Pro', text: 'Sync favorites, playlists and tags with the Android app, share playlists with a link, and use a page-turner pedal.', href: '/account', link: 'Learn more' },
];

/** What the features say instead on an iPhone or iPad, by title: Pro's search is the only one there */
const IOS_TEXT: Record<string, Partial<(typeof FEATURES)[number]>> = {
  'Over a million tabs': { text: 'Search chords and tabs for songs and artists with Tabs Lite Pro, with every version rated by players.', href: '/account', link: 'Get Pro' },
  'Tabs Lite Pro': { text: 'Search every tab, sync favorites, playlists, tags and saved searches between your devices, share playlists with a link, and use a page-turner pedal.' },
};

/** The "What you can do" tour of the app's features, on the home and About pages. */
export function FeatureList() {
  const features = isIos() ? FEATURES.map((f) => ({ ...f, ...IOS_TEXT[f.title] })) : FEATURES;
  return (
    <section class="features" aria-labelledby="features-heading">
      <h2 id="features-heading">What you can do</h2>
      <ul>
        {features.map((f) => (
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
