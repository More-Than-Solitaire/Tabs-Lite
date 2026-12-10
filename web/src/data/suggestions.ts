import { cleanQuery, filterSuggestions } from '../model/search';

/** UG only accepts this many characters; longer queries are filtered here, like the Android app. */
const MAX_QUERY_LENGTH = 5;
const cache = new Map<string, Promise<string[]>>();

/** Type-ahead suggestions from ultimate-guitar.com (the one UG endpoint that allows browser CORS). */
export async function fetchSuggestions(text: string): Promise<string[]> {
  const q = cleanQuery(text).toLowerCase();
  if (q.length < 2) return [];
  const key = q.slice(0, MAX_QUERY_LENGTH);
  let request = cache.get(key);
  if (!request) {
    request = fetch(`https://api.ultimate-guitar.com/api/v1/tab/suggestion?q=${encodeURIComponent(key)}`)
      .then((r) => (r.ok ? r.json() : { suggestions: [] }))
      .then((body: { suggestions?: unknown }) =>
        Array.isArray(body.suggestions) ? body.suggestions.filter((s): s is string => typeof s === 'string') : [],
      )
      .catch(() => {
        cache.delete(key);
        return [];
      });
    cache.set(key, request);
  }
  return filterSuggestions(await request, q);
}
