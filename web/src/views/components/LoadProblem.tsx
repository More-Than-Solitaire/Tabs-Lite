import type { ComponentChildren } from 'preact';

/** Shown in place of something that couldn't be loaded: `children` says what, with a button to try again. */
export function LoadProblem({ children, onRetry }: { children: ComponentChildren; onRetry: () => void }) {
  return (
    <div class="load-problem" role="alert">
      <p class="status error">{children}</p>
      <button type="button" onClick={onRetry}>
        Try again
      </button>
    </div>
  );
}
