import { addRecentSearch, parseRecentSearches } from '../model/search';

/** The last few searches on this browser, in localStorage, shown when the search box is empty. */
const KEY = 'tabslite:recent-searches';

export function getRecentSearches(): string[] {
  try {
    return parseRecentSearches(JSON.parse(localStorage.getItem(KEY) ?? '[]'));
  } catch {
    return [];
  }
}

function save(recent: string[]): string[] {
  try {
    if (recent.length) localStorage.setItem(KEY, JSON.stringify(recent));
    else localStorage.removeItem(KEY);
  } catch {
    // storage full or disabled: recent searches just aren't kept
  }
  return recent;
}

export function rememberSearch(query: string): string[] {
  return save(addRecentSearch(getRecentSearches(), query));
}

export function forgetSearch(query: string): string[] {
  return save(getRecentSearches().filter((r) => r !== query));
}

export function clearRecentSearches(): string[] {
  return save([]);
}
