/** Says that `doing` something (saving a tab, signing in) means agreeing to the terms, with a link that opens them in a new tab, so nothing being typed here is lost. */
export function TermsNotice({ doing }: { doing: string }) {
  return (
    <p class="hint">
      By {doing}, you agree to the{' '}
      <a href="/terms" target="_blank" rel="noopener">
        terms of use
      </a>
      .
    </p>
  );
}
