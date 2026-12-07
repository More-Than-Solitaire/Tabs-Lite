import { useEffect, useState } from 'preact/hooks';
import { fetchSuggestions } from '../../data/suggestions';
import { navigate } from '../../router';

export function searchUrl(query: string): string {
  return `/search?q=${encodeURIComponent(query.trim())}`;
}

/** Search field with UG type-ahead suggestions. Submitting opens the search page. */
export function SearchBox({ initial = '', autoFocus = false, large = false }: { initial?: string; autoFocus?: boolean; large?: boolean }) {
  const [text, setText] = useState(initial);
  const [suggestions, setSuggestions] = useState<string[]>([]);

  useEffect(() => setText(initial), [initial]);

  useEffect(() => {
    let cancelled = false;
    const timer = setTimeout(async () => {
      const result = await fetchSuggestions(text);
      if (!cancelled) setSuggestions(result);
    }, 200);
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [text]);

  const submit = (query: string) => {
    if (query.trim()) navigate(searchUrl(query));
  };

  return (
    <form
      class={`search-box${large ? ' large' : ''}`}
      role="search"
      onSubmit={(e) => {
        e.preventDefault();
        submit(text);
      }}
    >
      <svg class="search-icon" viewBox="0 0 24 24" aria-hidden="true">
        <path d="M15.5 14h-.79l-.28-.27A6.471 6.471 0 0 0 16 9.5 6.5 6.5 0 1 0 9.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z" />
      </svg>
      <input
        type="search"
        name="q"
        value={text}
        placeholder="Search songs or artists"
        aria-label="Search songs or artists"
        autoComplete="off"
        autoFocus={autoFocus}
        list="search-suggestions"
        onInput={(e) => {
          const value = e.currentTarget.value;
          setText(value);
          // Picking an entry from the datalist fires an input event without a keystroke.
          const inputType = (e as InputEvent).inputType;
          if ((!inputType || inputType === 'insertReplacementText') && suggestions.includes(value)) submit(value);
        }}
      />
      <datalist id="search-suggestions">
        {suggestions.map((s) => (
          <option key={s} value={s} />
        ))}
      </datalist>
      <button type="submit" class={large ? 'primary' : undefined}>
        Search
      </button>
    </form>
  );
}
