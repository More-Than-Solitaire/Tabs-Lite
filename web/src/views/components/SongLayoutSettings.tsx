import { MOST_COLUMNS, SONG_COLUMNS } from '../../model/songColumns';
import type { Preferences } from '../../store/settings';
import { Switch } from './Switch';

/** How songs are laid out on the screen, for every song: the rows of the app's Text and layout sheet. */
export function SongLayoutSettings({
  prefs,
  mostColumns,
  tooLongToFit,
  onChange,
}: {
  prefs: Preferences;
  /** How many columns there's room for */
  mostColumns: number;
  /** Whether fitting songs on the page doesn't work for this one */
  tooLongToFit: boolean;
  onChange: (change: Partial<Preferences>) => void;
}) {
  const fits = (columns: (typeof SONG_COLUMNS)[number]) => columns === 'Auto' || MOST_COLUMNS[columns] <= mostColumns;
  return (
    <>
      <div class="setting-row">
        <span>
          Columns
          {!SONG_COLUMNS.every(fits) && <small>More columns fit on a wider screen</small>}
        </span>
        <div class="group" role="group" aria-label="Columns">
          {SONG_COLUMNS.map((columns) => (
            <button
              key={columns}
              type="button"
              aria-pressed={prefs.songColumns === columns}
              disabled={!fits(columns)}
              onClick={() => onChange({ songColumns: columns })}
            >
              {columns === 'Auto' ? 'Auto' : MOST_COLUMNS[columns]}
            </button>
          ))}
        </div>
      </div>
      <label class="setting-row">
        <span>
          Fit song on page
          <small>{tooLongToFit ? 'This song is too long to fit on the page' : 'Sizes each song to show all of it. Zooming turns this off.'}</small>
        </span>
        <Switch checked={prefs.fitSongOnPage} onChange={(fitSongOnPage) => onChange({ fitSongOnPage })} />
      </label>
      <div class="setting-row">
        <span>Spacing</span>
        <div class="group" role="group" aria-label="Spacing">
          <button type="button" aria-pressed={!prefs.compactSpacing} onClick={() => onChange({ compactSpacing: false })}>
            Normal
          </button>
          <button type="button" aria-pressed={prefs.compactSpacing} onClick={() => onChange({ compactSpacing: true })}>
            Compact
          </button>
        </div>
      </div>
      <label class="setting-row">
        <span>Monospace font</span>
        <Switch checked={prefs.fontStyle === 'monospace'} onChange={(on) => onChange({ fontStyle: on ? 'monospace' : 'modern' })} />
      </label>
    </>
  );
}
