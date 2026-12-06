import { render } from 'preact';
import './style.css';
import { TabPage } from './views/TabPage';
import { AppBanner } from './views/components/AppBanner';

function App() {
  const tabMatch = location.pathname.match(/^\/tab\/([^/]+)\/?$/);
  if (tabMatch) return <TabPage tabId={decodeURIComponent(tabMatch[1])} />;

  return (
    <section class="home">
      <h1>Tabs Lite</h1>
      <p>Open a shared tab link, or try an example:</p>
      <p>
        <a href="/tab/7567-1052518">Wonderwall by Oasis</a>
      </p>
      <p class="get-app">
        <a href="https://play.google.com/store/apps/details?id=com.gbros.tabslite">Get Tabs Lite for Android</a>
      </p>
    </section>
  );
}

render(
  <>
    <AppBanner />
    <main>
      <App />
    </main>
  </>,
  document.getElementById('root')!,
);
