# Backup files

The JSON file that Export backup writes and Import backup reads, on Android, iOS and the website. It isn't the system's own backup of the app (`TabsLiteBackupAgent`, `DatabaseBackup`), which copies the database.

```json
{
  "formatVersion": 1,
  "playlists": [
    { "playlistId": -1, "title": "Favorites", "description": "", "userCreated": false, "entries": [{ "tabId": "7567-1052518", "transpose": 0 }] }
  ],
  "tags": [
    { "name": "Campfire", "color": "#F76B15", "tabIds": ["7567-1052518"] }
  ],
  "savedSearches": [
    { "name": "Fireside Oasis", "query": "oasis", "kinds": ["Chords"], "tags": ["Campfire"], "recent": "played" }
  ],
  "settings": {
    "theme": "dark",
    "tabs": { "7567-1052518": { "textSize": 18.0, "autoscrollSpeed": 0.4 } }
  }
}
```

The code is `LibraryBackup` (`data/`), `PlaylistBackup`, `PlaylistFileExportType` and `SelfContainedPlaylist` (`data/playlist/`), `TagBackup` (`data/tag/`), `SavedSearchBackup` (`data/search/`), and `SettingsBackup` and `PortableSettings` (`data/`), all in `:shared`; the website's is `web/src/model/playlists.ts`, `tags.ts`, `searchDefinition.ts` and `settingsBackup.ts`.

## Rules

- Anything unknown is ignored, anything missing is left as it is on the device, and a setting with a value that isn't valid is skipped on its own. So adding a section, a setting or an option needs no new version.
- The website only has some of the settings. It leaves the others out of its files and ignores them in the app's, and keeps a tab's `textSize` within the sizes it has (10 to 28).
- `formatVersion` goes up only for a change that older versions would read wrongly. They then say that the file is from a newer version (apps up to 5.1.2 ignore it). A file without one is from before it was written, and is version 1.
- `playlists` keeps its shape: every released version reads it, and ignores what's beside it.
- `tags` are the user's own tags with the IDs of their songs' tabs, which needn't be in a playlist. Importing adds the songs to the tag of the same name (ignoring case and accents), or makes one, and never removes a tag. A new tag gets the file's `color`, any `#RRGGBB`, or one the app picks if there's none or it can't be read; a tag there already is keeps its own. Names are cut to 30 characters; one that can't be read is skipped. Apps up to 5.1.2 ignore the section.
- `savedSearches` are the searches the user saved: what was typed (`query`), the names of the kinds of tab (the usual ones if there are none: all of them for `recent`, and the ones chosen in settings otherwise), the names of tags and `recent` (`opened`, `played`, or left out for any song). `name` is only left out for a "Recently played" that was changed but not renamed; one that wasn't changed isn't in the file. Importing leaves out a search the user already has, and one with nothing left to look for. The songs that were opened and played are never in the file.
- Never rename a setting or an option, or use an old name for something else. The names are written out in `PortableSettings`, apart from the Kotlin and database ones, which can change.
- Importing a setting does what choosing it by hand does: values are checked, and those that need Tabs Lite Pro or an account are skipped without it.
- Never add account IDs, emails, tokens or purchases.

## Settings

| Name | Value |
| --- | --- |
| `theme` | `system`, `dark`, `light` |
| `fontStyle` | `monospace`, `modern` |
| `songColumns` | `one`, `two`, `three`, `auto` |
| `tabViewMode` | `default`, `lyricsOnly`, `chordMap` |
| `favoritesSort` | `dateAdded`, `name`, `artist`, `popularity`, `notPlayedRecently`, `mostPlayed` (the last two shown as `dateAdded` while `keepPlayHistory` is false) |
| `popularSort` | `newlyAdded`, `name`, `artist`, `popularity` (up to app 5.3.0 also `dateAdded`, which was the same as `popularity` and isn't restored) |
| `playlistSort` | `name`, `dateAdded`, `dateModified` |
| `searchTabTypes` | list of `chords`, `tabs`, `ukulele`, `bass`, `drums` |
| `instrument` | `guitar`, `guitar7` (Pro), `bass`, `ukulele`, `banjo`, `tenorBanjo` (Pro), `piano` |
| `chordTunings` | map from an instrument to its strings' notes (`"D A D G B E"`); all but the standard ones need Pro |
| `chordNotation` | `english`, `german`, `solfege` |
| `compactSpacing`, `fitSongOnPage`, `useFlats`, `pinChords`, `pinChordsInLandscape` | true or false |
| `chordSimplify` | object: `level` (`majors`, `majorsAndMinors`, `sevenths`, `seventhsAndBassNotes`, `asWritten`), `customize`, and the user's changes (Pro): `keep` and `simplify` (lists of kinds of chord, as `m7`), `keepBassNotes`, `keepRepeats`, `keepExtensions` |
| `pinnedChordRows`, `pinnedChordColumns` | from 1; missing until chosen |
| `autoscrollSpeed` | the slider's position, 0 to 1 |
| `autoscrollMode` | `timed`, `followChords` (needs an account) |
| `autoscrollButtonOpacity` | 0 to 1 (Pro) |
| `immersiveMode` | true (always, Pro), false (never) or `whileAutoscrolling`, which apps up to 5.2.0 skip |
| `volumeKeysSetSpeed` | true or false |
| `keepPlayHistory` | true or false |
| `pageTurner` | `off`, `autoscroll`, `page` (Pro), `line` (Pro) |
| `customTunings` | list of `id`, `instrument`, `name` and `strings` (MIDI notes) (Pro). Added to the device's own; one with the same ID is replaced |
| `tunerTuning` | the ID of a built-in or custom tuning; missing until chosen |
| `favoriteTunings` | list of the IDs of the built-in and custom tunings with a star (those that need Pro only with Pro). Added to the device's own |
| `tunerMode` | `auto`, `manual`, `chromatic` |
| `tunerA4` | 415 to 466 Hz (Pro) |
| `tunerHaptics` | true or false |
| `tabs` | map from a tab's ID to its `textSize` (sp, 6 to 42) and `autoscrollSpeed` (0 to 1) |

## Left out

- True of one device or its microphone: the chord following calibration, the Apple TVs cast to, whether the microphone was asked for, and when the app last reported use and cleared cached tabs.
- Which tabs were opened and played, and when.
- Notes on tabs: those written with an account are in it, and those written without one stay on the device until someone signs in. Also whether to stop asking to sign in to sync them.
- Hints already shown or dismissed: the volume keys tip, the chord following tap tip, Import tab's list of formats, the guide to writing tabs, what saved searches are, and the sponsors shown. Also that Recently played was added to the saved searches, which every install does itself.
- The account: the account playlists sync with, a sign-in under way, a sponsorship's name and purchase, admin mode, and old tabs to claim.
