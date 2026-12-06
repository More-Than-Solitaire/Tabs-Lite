import { useEffect, useState } from 'preact/hooks';
import { fetchSuggestions } from '../../data/suggestions';
import { navigate } from '../../router';

export function searchUrl(query: string): string {
  return `/search?q=${encodeURIComponent(query.trim())}`;
}

/** Search field with UG type-ahead suggestions. Submitting opens the search page. */
export function SearchBox({ initial = '', autoFocus = false }: { initial?: string; autoFocus?: boolean }) {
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
      class="search-box"
      role="search"
      onSubmit={(e) => {
        e.preventDefault();
        submit(text);
      }}
    >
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
      <button type="submit">Search</button>
    </form>
  );
}
