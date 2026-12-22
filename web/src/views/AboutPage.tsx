import { FeedbackButton } from './components/Feedback';
import { FeatureList } from './components/FeatureList';
import { useTitle } from './components/useTitle';
import { isAndroid, PLAY_STORE_URL, SOURCE_CODE_URL, SUPPORT_EMAIL } from './links';

/** What Tabs Lite does, who runs it, and where to get the app (`/about`). */
export function AboutPage() {
  useTitle('About');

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

      <FeatureList />

      <section>
        <h2>Contribute</h2>
        <p>
          Tabs come from players. If a song is missing or a version could be better, <a href="/create">create a tab</a>: new songs and tabs
          are reviewed before they appear in search. The app and this site are{' '}
          <a href={SOURCE_CODE_URL} target="_blank" rel="noopener noreferrer">
            open source
          </a>
          .
        </p>
      </section>

      <section>
        <h2>Who we are</h2>
        <p>
          Tabs Lite is run by More Than Solitaire, Inc, a 501(c)(3) nonprofit dedicated to software learning. Questions or problems?{' '}
          <FeedbackButton class="link-button" /> or email <a href={`mailto:${SUPPORT_EMAIL}`}>{SUPPORT_EMAIL}</a>.
        </p>
      </section>

      {isAndroid() && (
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
      )}
    </div>
  );
}
