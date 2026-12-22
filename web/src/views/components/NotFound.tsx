import type { ComponentChildren } from 'preact';
import { useAccount } from '../../account/account';

/** Shown when a page's tab, song or artist isn't there: `title` says so, `children` why, with links to carry on from. */
export function NotFound({ title, children }: { title: string; children?: ComponentChildren }) {
  const { isPlus } = useAccount();
  return (
    <section class="not-found">
      <h1>{title}</h1>
      {children && <p class="status">{children}</p>}
      <div class="actions">
        <a class="button primary" href="/">
          {/* only Pro accounts have search, on their home page */}
          {isPlus ? 'Search for a song' : 'Go to the home page'}
        </a>
        <a class="button" href="/favorites">
          Your favorites
        </a>
      </div>
    </section>
  );
}
