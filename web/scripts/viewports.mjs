// Opens the built site (web/dist, from `npm run build`) at phone and tablet sizes, checks no page scrolls
// sideways or throws, and screenshots each page into viewport-screenshots/<size>/.
//   npm run build && npm run viewports
// It never reaches Firebase or Sentry: those requests are blocked, so pages that read Firestore show their
// loading or error state, which still shows how the page's frame fits.
import { mkdir, rm } from 'node:fs/promises';
import { chromium } from 'playwright';
import { preview } from 'vite';

const VIEWPORTS = [
  { name: 'phone', width: 390, height: 844, mobile: true },
  { name: 'phone-small', width: 320, height: 640, mobile: true },
  // a phone on its side, which only a touch screen counts as (tabLayout.ts)
  { name: 'phone-landscape', width: 844, height: 390, mobile: true },
  { name: 'tablet-portrait', width: 820, height: 1180 },
  { name: 'tablet-landscape', width: 1180, height: 820 },
  // a TV's browser only opens the cast page
  { name: 'tv', width: 1920, height: 1080, only: ['/cast'] },
];

const PAGES = [
  ['home', '/'],
  // signed out, search is Pro-only and shows the home page, so a tab page instead (in its error state)
  ['tab', '/tab/example'],
  ['favorites', '/favorites'],
  ['playlists', '/playlists'],
  // the one everyone starts with, with the dialog about saved searches
  ['saved-search', '/saved-search/00000000000000000000000000000001'],
  ['tuner', '/tuner'],
  ['settings', '/settings'],
  ['account', '/account'],
  // signed out, it asks to sign in
  ['responses', '/responses'],
  ['review', '/review'],
  ['tv', '/tv?code=BCDFGHJK'],
  // without Firebase it can't get a code, so it shows that it's trying again
  ['tv-cast', '/cast'],
  ['about', '/about'],
  ['privacy', '/privacy'],
  ['guide', '/guide'],
  ['create', '/create'],
  ['drafts', '/drafts'],
];

/** Hosts the check must not reach: production Firestore, Firebase Auth and Functions, and Sentry */
const BLOCKED = /googleapis\.com|firebaseio\.com|cloudfunctions\.net|sentry\.io|ingest\.[a-z.]*sentry/;

/**
 * Pages already known to scroll sideways at a size, reported as warnings rather than failures until they're
 * fixed. Remove an entry once its page fits.
 */
const KNOWN_OVERFLOW = new Set([]);

const OUT = 'viewport-screenshots';
await rm(OUT, { recursive: true, force: true });

const server = await preview({ preview: { port: 4173, strictPort: true, open: false }, logLevel: 'warn' });
const base = server.resolvedUrls.local[0].replace(/\/$/, '');
const browser = await chromium.launch();
const problems = [];
const warnings = [];
try {
  for (const viewport of VIEWPORTS) {
    await mkdir(`${OUT}/${viewport.name}`, { recursive: true });
    const context = await browser.newContext({
      viewport: { width: viewport.width, height: viewport.height },
      serviceWorkers: 'block',
      isMobile: viewport.mobile ?? false,
      hasTouch: viewport.name !== 'tablet-landscape' && viewport.name !== 'tv',
    });
    await context.route(BLOCKED, (route) => route.abort());
    for (const [name, path] of PAGES) {
      if (viewport.only && !viewport.only.includes(path)) continue;
      const page = await context.newPage();
      const errors = [];
      page.on('pageerror', (error) => errors.push(error.message));
      await page.goto(base + path, { waitUntil: 'load' });
      // let the page render what it can without the network
      await page.waitForTimeout(1500);
      const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
      const where = `${viewport.name} (${viewport.width}×${viewport.height}) ${path}`;
      if (overflow > 0) {
        const message = `${where}: scrolls sideways by ${overflow}px`;
        if (KNOWN_OVERFLOW.has(`${viewport.name} ${path}`)) warnings.push(message);
        else problems.push(message);
      }
      for (const error of errors) problems.push(`${where}: ${error}`);
      await page.screenshot({ path: `${OUT}/${viewport.name}/${name}.png`, fullPage: true });
      await page.close();
    }
    await context.close();
  }
} finally {
  await browser.close();
  await new Promise((resolve) => server.httpServer.close(resolve));
}

for (const warning of warnings) console.warn(`warning (known): ${warning}`);
if (problems.length) {
  console.error(problems.join('\n'));
  process.exit(1);
}
const checked = VIEWPORTS.reduce((n, v) => n + (v.only ? v.only.length : PAGES.length), 0);
console.log(`${checked} pages fit their viewports; screenshots in web/${OUT}/`);
