import { useEffect, useState } from 'preact/hooks';
import { reportError } from '../sentry';
import { scrollToAnchor } from '../router';
import { useTitle } from './components/useTitle';

/** Static pages carried over from the old GitHub Pages site (`docs/`). */
const PAGES = {
  privacy: { title: 'Privacy policy', heading: null, load: () => import('../content/privacy.md?raw') },
  'delete-account': { title: 'Delete your account', heading: null, load: () => import('../content/delete-account.md?raw') },
  acknowledgements: { title: 'Acknowledgements', heading: 'Acknowledgements', load: () => import('../content/acknowledgements.md?raw') },
  dmca: { title: 'Copyright and DMCA policy', heading: 'Copyright and DMCA policy', load: () => import('../content/dmca.md?raw') },
  terms: { title: 'Terms of use', heading: 'Terms of use', load: () => import('../content/terms.md?raw') },
} as const;

export type ContentPageId = keyof typeof PAGES;

/** Maps a path such as `/Privacy.html` or `/delete-account/` to its page, ignoring case. */
export function contentPageFor(path: string): ContentPageId | null {
  const name = path.toLowerCase().replace(/^\/|\/$/g, '').replace(/\.html$/, '');
  // Not Object.hasOwn, which Chrome before 93 lacks (Sentry WEB-5); `in` would match `constructor`
  return Object.prototype.hasOwnProperty.call(PAGES, name) ? (name as ContentPageId) : null;
}

export function ContentPage({ page }: { page: ContentPageId }) {
  const { title, heading, load } = PAGES[page];
  const [html, setHtml] = useState<string | 'error' | null>(null);
  useTitle(title);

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
    // the router scrolls to the top on navigation; jump to the anchor once the text is there
    if (typeof html === 'string') scrollToAnchor(location.hash);
  }, [html]);

  return (
    <article class="content-page">
      {heading && <h1>{heading}</h1>}
      {html === null && <p class="status">Loading…</p>}
      {html === 'error' && <p class="status error">Couldn't load this page.</p>}
      {typeof html === 'string' && <div dangerouslySetInnerHTML={{ __html: html }} />}
    </article>
  );
}
