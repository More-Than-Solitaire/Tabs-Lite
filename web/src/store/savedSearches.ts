import { parseSavedSearches, recentlyPlayed, type SavedSearch } from '../model/searchDefinition';
import { stored } from './stored';

/** The searches the user saved, in this browser */
export const {
  get: getSavedSearches,
  update: updateSavedSearches,
  reload: reloadSavedSearches,
  subscribe: subscribeSavedSearches,
  use: useSavedSearches,
} = stored<SavedSearch[]>('tabslite:saved-searches', parseSavedSearches, () => [recentlyPlayed()]);
