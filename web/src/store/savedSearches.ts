import { parseSavedSearches, type SavedSearch } from '../model/searchDefinition';
import { storedValue } from './stored';

/** The searches the user saved, in this browser */
const searches = storedValue<SavedSearch[]>('tabslite:saved-searches', parseSavedSearches);

export const getSavedSearches = searches.get;
export const updateSavedSearches = searches.update;
export const useSavedSearches = searches.use;
