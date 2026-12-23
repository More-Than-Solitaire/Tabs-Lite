import { useEffect, useState } from 'preact/hooks';
import { reportError } from '../sentry';
import { scrollToAnchor } from '../router';
import { useTitle } from './components/useTitle';

/** Static pages of text, by their path: most are carried over from the old GitHub Pages site (`docs/`). */
const PAGES = {
  privacy: { title: 'Privacy policy', heading: null, load: () => import('../content/privacy.md?raw') },
  'delete-account': { title: 'Delete your account', heading: null, load: () => import('../content/delete-account.md?raw') },
  acknowledgements: { title: 'Acknowledgements', heading: 'Acknowledgements', load: () => import('../content/acknowledgements.md?raw') },
  dmca: { title: 'Copyright and DMCA policy', heading: 'Copyright and DMCA policy', load: () => import('../content/dmca.md?raw') },
  guide: { title: 'Writing a tab', heading: 'Writing a tab', load: () => import('../content/guide.md?raw') },
} as const;

export type ContentPageId = keyof typeof PAGES;

/** Maps a path such as `/Privacy.html` or `/delete-account/` to its page, ignoring case. */
export function contentPageFor(path: string): ContentPageId | null {
  const name = path.toLowerCase().replace(/^\/|\/$/g, '').replace(/\.html$/, '');
  // Not Object.hasOwn, which Chrome before 93 lacks (Sentry WEB-5); `in` would match `constructor`
  return Object.prototype.hasOwnProperty.call(PAGES, name) ? (name as ContentPageId) : null;
}

/** The page's text without its heading, for a page of its own or a dialog; `onShown` is called once it's there */
export function ContentText({ page, onShown }: { page: ContentPageId; onShown?: () => void }) {
  const { load } = PAGES[page];
  const [html, setHtml] = useState<string | 'error' | null>(null);

  useEffect(() => {
    // marked and the page text load only when a content page is opened
    Promise.all([load(), import('marked')]).then(
      ([content, { marked }]) => setHtml(marked.parse(content.default, { async: false })),
      (e) => {
        reportError(e, 'content.load');
        setHtml('error');
      },
    );
  }, [page]);

  useEffect(() => {
    if (html !== null) onShown?.();
  }, [html]);

  if (html === null) return <p class="status">Loading…</p>;
  if (html === 'error') return <p class="status error">Couldn't load this page.</p>;
  return <div class={`${page}-text`} dangerouslySetInnerHTML={{ __html: html }} />;
}

/** A static page, with its heading if its text has none of its own */
export function ContentPage({ page }: { page: ContentPageId }) {
  const { title, heading } = PAGES[page];
  useTitle(title);
  return (
    <article class="content-page">
      {heading && <h1>{heading}</h1>}
      {/* the router scrolls to the top on navigation; jump to the anchor once the text is there */}
      <ContentText page={page} onShown={() => scrollToAnchor(location.hash)} />
    </article>
  );
}
