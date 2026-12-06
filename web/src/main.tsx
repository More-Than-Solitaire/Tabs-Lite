import { render } from 'preact';
import './style.css';
import { interceptLinks, useLocation } from './router';
import { HomePage } from './views/HomePage';
import { SearchPage } from './views/SearchPage';
import { SongPage } from './views/SongPage';
import { TabPage } from './views/TabPage';
import { AppBanner } from './views/components/AppBanner';

function App() {
  const url = useLocation();
  const path = url.pathname;

  const tab = path.match(/^\/tab\/([^/]+)\/?$/);
  if (tab) return <TabPage key={tab[1]} tabId={decodeURIComponent(tab[1])} />;

  const song = path.match(/^\/song\/([^/]+)\/?$/);
  if (song) return <SongPage key={song[1]} songId={decodeURIComponent(song[1])} />;

  if (/^\/search\/?$/.test(path)) return <SearchPage query={url.searchParams.get('q') ?? ''} />;

  return <HomePage />;
}

function Header() {
  return (
    <header class="site-header">
      <a href="/" class="site-name">
        Tabs Lite
      </a>
    </header>
  );
}

interceptLinks();

render(
  <>
    <AppBanner />
    <Header />
    <main>
      <App />
    </main>
  </>,
  document.getElementById('root')!,
);
