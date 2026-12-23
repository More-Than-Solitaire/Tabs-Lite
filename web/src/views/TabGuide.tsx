import type { ComponentChildren } from 'preact';
import { useState } from 'preact/hooks';
import { useTitle } from './components/useTitle';

/** One page of the guide: a picture that says the same as the words under it */
interface GuidePage {
  title: string;
  text: string[];
  picture: ComponentChildren;
}

/** The guide to writing tabs. The app's `tab_guide_` strings say the same: change both together. */
const PAGES: GuidePage[] = [
  {
    title: 'Add a chord',
    text: ['Place the cursor before a word, then pick a chord from the bar below.'],
    picture: (
      <>
        <pre>
          <b>G{'       '}C</b>
          {'\nAmazing '}
          <span class="guide-cursor" />
          grace
        </pre>
        <div class="guide-chips">
          <span>G</span>
          <span class="picked">C</span>
          <span>+ Chord</span>
        </div>
      </>
    ),
  },
  {
    title: 'Only the music',
    text: ['Notes and links go in the description.', 'Write the whole tab, or say which part it is.'],
    picture: (
      <ul>
        <li class="yes">Chords, lyrics, tablature</li>
        <li class="no">Credits, ads, links</li>
      </ul>
    ),
  },
  {
    title: 'Ready to share?',
    text: ['Turn off Keep private, and moderators will review it.'],
    picture: (
      <div class="guide-switch">
        <span>🔒 Keep private</span>
        <span class="guide-toggle" />
      </div>
    ),
  },
];

function GuideCard({ page }: { page: GuidePage }) {
  return (
    <section class="guide-card">
      <div class="guide-picture" aria-hidden="true">
        {page.picture}
      </div>
      <h2>{page.title}</h2>
      {page.text.map((sentence) => (
        <p key={sentence}>{sentence}</p>
      ))}
    </section>
  );
}

/** The guide a page at a time, for a dialog; `onDone` is called from its last page */
export function TabGuidePages({ onDone }: { onDone: () => void }) {
  const [current, setCurrent] = useState(0);
  const last = current === PAGES.length - 1;
  return (
    <div class="guide-pages">
      <div aria-live="polite">
        <GuideCard page={PAGES[current]} />
      </div>
      <div class="guide-footer">
        <span class="guide-dots" role="img" aria-label={`Page ${current + 1} of ${PAGES.length}`}>
          {PAGES.map((page, i) => (
            <span key={page.title} class={i === current ? 'current' : undefined} />
          ))}
        </span>
        {current > 0 && (
          <button type="button" onClick={() => setCurrent(current - 1)}>
            Back
          </button>
        )}
        <button type="button" class="primary" onClick={() => (last ? onDone() : setCurrent(current + 1))}>
          {last ? 'Start writing' : 'Next'}
        </button>
      </div>
    </div>
  );
}

/** The guide at `/guide`, with every page at once */
export function TabGuidePage() {
  useTitle('Writing a tab');
  return (
    <article>
      <h1>Writing a tab</h1>
      <div class="guide-grid">
        {PAGES.map((page) => (
          <GuideCard key={page.title} page={page} />
        ))}
      </div>
    </article>
  );
}
