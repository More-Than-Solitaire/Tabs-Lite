import { useEffect } from 'preact/hooks';
import { useAccount } from '../account/account';
import { FEATURES } from './AboutPage';
import { isAndroid, openInAppUrl, PLAY_STORE_URL } from './components/AppBanner';

/** The landing page: finding tabs happens in the Android app, so this points people to it. */
export function HomePage() {
  const account = useAccount();
  const signedIn = account.ready && !!account.user;

  useEffect(() => {
    document.title = 'Tabs Lite: guitar tabs and chords';
  }, []);

  return (
    <div class="home">
      <section class="hero">
        <div class="hero-title">
          <img src="/icon.png" alt="" width="64" height="64" />
          <div>
            <h1>Tabs Lite</h1>
            <p class="tagline">Guitar tabs and chords for any song, in any key. Free, with no ads.</p>
          </div>
        </div>
        <p class="hero-text">Search over a million tabs, save your favorites and build setlists in the Android app.</p>
        <div class="hero-actions">
          {/* on Android, opens the app if it's installed and the Play Store otherwise */}
          <a class="button primary large" href={isAndroid() ? openInAppUrl('/') : PLAY_STORE_URL}>
            Get it on Google Play
          </a>
          {account.ready &&
            (signedIn ? (
              <a class="button small" href="/account">
                Account
              </a>
            ) : (
              <a class="button small" href="/sign-in">
                Sign in / Sign up
              </a>
            ))}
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

      <p class="home-contribute">
        Missing a song, or know a better version? <a href="/create">Contribute a tab</a>.
      </p>
    </div>
  );
}
