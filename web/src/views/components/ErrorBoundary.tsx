import type { ComponentChildren } from 'preact';
import { useErrorBoundary } from 'preact/hooks';
import { reportError } from '../../sentry';

/**
 * Shows a short message instead of a blank page when rendering the page throws, and reports it.
 * Keyed by the page's path, so going to another page tries again.
 */
export function ErrorBoundary({ children }: { children: ComponentChildren }) {
  const [error, reset] = useErrorBoundary((e: unknown) => reportError(e, 'page.render'));
  if (!error) return <>{children}</>;
  return (
    <div role="alert">
      <p class="status error">Something went wrong, so this page couldn’t be shown.</p>
      <p class="status">
        <button type="button" onClick={() => location.reload()}>
          Reload
        </button>{' '}
        <button type="button" onClick={reset}>
          Try again
        </button>
      </p>
    </div>
  );
}
