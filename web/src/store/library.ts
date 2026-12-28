import { emptyLibrary, parseLibrary } from '../model/playlists';
import { stored } from './stored';

/** Favorites and playlists on this browser */
export const {
  get: getLibrary,
  update: updateLibrary,
  reload: reloadLibrary,
  subscribe: subscribeLibrary,
  use: useLibrary,
} = stored('tabslite:library', parseLibrary, emptyLibrary);
