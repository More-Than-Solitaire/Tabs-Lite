# Usage metrics

The app (`UsageMetrics` in `:shared`) and the website (`web/src/usage.ts`, `web/src/sentry.ts`) send anonymous usage metrics to Sentry: counts and values with attributes, never search queries, names, emails, account IDs or which tabs someone views. The privacy policy (`web/src/content/privacy.md`, `docs/Privacy.md`) lists what's sent; update it when this changes.

Each platform is its own Sentry project (`android`, `web`, `ios`), so group by `project` to compare platforms. iOS sends the metrics of the shared code it runs, through `SentryMetricsSink` in `ios/TabsLite/Platform/SentryServices.swift`: `app.active` and the `library.*` stats (from `AppContainer`), and the screens' metrics as each SwiftUI screen moves onto its shared ViewModel. Screen views, home pages and search bar metrics are recorded by the Android UI (and the website's), so iOS needs its own calls for those.

## Querying

In Sentry, open Explore → Metrics, or use the Sentry MCP `search_metrics` tool. Filter with `metric.name:<name>` plus attributes. String attributes filter as `source:search`; boolean and number attributes need their type, as in `tags[in_playlist,boolean]:true` or `tags[page,number]:1`. Useful aggregates:

- `count(value)`: the number of samples (for counts, the number of times it happened)
- `avg(value)`, `p50(value)`, `sum(value)`: for distributions
- `count_unique(user.id)`: distinct installs. Only Android sets `user.id` (Sentry's anonymous installation ID); the website doesn't, so for cross-platform numbers use `app.active` below.

Android also adds `screen.class`, `orientation` and window size to every sample, and the tab display metrics add the zoom and autoscroll values.

## Answers

| Question | Query |
| --- | --- |
| Monthly active users per platform | `metric.name:app.active period:month`, `count(value)` grouped by `project`, over one calendar month (UTC). Each install sends one `period:month` sample the first time it's used in a month. Daily: `period:day`. Android only: `count_unique(user.id)` over any metric. |
| Tabs opened | `metric.name:tab.opened outcome:success`, `count(value)`. Group by `source` for where they were opened from (`search`, `favorites`, `popular`, `playlist`, `playlist_navigation`, `shared_playlist`, `version`, `created`, `remote` (opened on a TV from the phone, Cast), `cast_bar` (back to the remote from the bar shown while casting), `link`; the website also has `browse` and `other`). |
| Share of users on each setting | `metric.name:app.active period:month`, `count(value)` grouped by a `setting.*` attribute (e.g. `setting.theme`, `setting.instrument`, `setting.chord_notation`, `setting.autoscroll_mode`, `setting.page_turner_mode`, `setting.font_style`), divided by the month's total. Also `signed_in` and `pro`. |
| Playlists per user | `metric.name:library.playlists`, `avg(value)` (one sample per install per month; Favorites isn't counted). |
| Tabs per playlist | `metric.name:library.playlist.tabs kind:playlist`, `avg(value)` (one sample per playlist per month). `kind:favorites` for Favorites. |
| Playlists with descriptions | `metric.name:library.playlist.tabs kind:playlist`, `count(value)` grouped by `has_description`. Per user: `library.playlists_with_description`. |
| How often the Popular page is used | `metric.name:home.page.viewed page:popular`, `count(value)` (Android home screen pages, when shown or switched to), and `metric.name:tab.opened source:popular` for tabs opened from it. |
| How often search is used | `metric.name:search.submitted` (searches from a search bar, by `via`: `typed`, `suggestion`) and `metric.name:search.performed` (results screens opened, by `kind`). Per user: divide by `app.active`. `search.page.requested` counts backend requests. |
| Search finding a tab already in a playlist | `metric.name:tab.opened source:search`, `count(value)` grouped by `in_playlist`, `in_favorites` or `in_library`. Also `metric.name:search.tab_suggestion.opened`: the search bar suggesting a saved tab, by `in_playlist`. |
| Search finding a tab saved on the device | `metric.name:tab.opened source:search`, grouped by `cached` (its content was already downloaded). |
| Share of users who rate tabs | Android: `count_unique(user.id)` of `metric.name:tab.rating.stars` divided by `count_unique(user.id)` of `metric.name:app.active` over the same period. Rating needs sign-in, so compare with `app.active` where `tags[signed_in,boolean]:true`. |
| Other rating stats | `metric.name:tab.rating.stars`: `count(value)` is ratings and `avg(value)` the average stars; group by `change` (`new`, `changed`, `same`), `tab_votes` (how many ratings the tab already had), `seconds_viewed` (how long the tab was open first), `source`, `outcome`. Per tab view: `metric.name:tab.session.seconds tags[can_rate,boolean]:true` grouped by `rated`. |

## Metrics

Engagement:

- `app.active` (count): first use in a UTC day or month (`period`), with `signed_in`, `pro` and the `setting.*` attributes. The website adds `installed` (opened as an installed app).
- `library.playlists`, `library.playlists_with_description`, `library.playlist_tabs`, `library.favorites`, `library.downloaded_tabs` (distributions, monthly; the website has no `downloaded_tabs`).
- `library.playlist.tabs` (distribution, monthly): one per playlist, with `kind` and `has_description`.
- `screen.viewed` (count): a screen was shown, by `screen` (Android route names like `SearchRoute`; website route names like `/tab/:id`).
- `home.page.viewed` (count): Android home screen page (`favorites`, `popular`, `playlists`).
- `tab.opened` (count): once per tab screen, with `source`, `cached`, `in_favorites`, `in_playlist`, `in_library`, `outcome`, and `tab_type` on Android.
- `tab.session.seconds` (distribution, Android): how long a tab that loaded was open, with the `tab.opened` attributes and `autoscroll_used`, `zoom_changed`, `transposed`, `can_rate`, `rated`.
- `tab.rating.stars` (distribution): a rating, with `change`, `previous_stars`, `tab_votes`, `outcome`, and `seconds_viewed` and `source` on Android.
- `search.submitted` (count, `via`), `search.performed` (count, `kind`), `search.tab_suggestion.opened` (count, Android, `in_playlist`, `in_favorites`).
- `playlist.created` (`from`, `has_description`), `playlist.tabs_added` (`from`, `tab_count`), `playlist.description_changed` (`has_description`), `favorite.toggled` (`added`): counts, Android.

Display settings: `tab.zoom.font_size_sp`, `tab.autoscroll.delay_ms` (left out with the slider at the bottom, which stops scrolling: `tab.autoscroll.stopped` instead), `tab.autoscroll.started`, `tab.autoscroll.mode_changed`, `tab.use_flats.toggled`, `tab.chord_follow.seconds`, `tab.chord_follow.calibration_offered` (chord following couldn't tell where the player was, so calibrating was offered), `tab.chord_follow.calibrated` (with `outcome`: improved, not_better, too_short or cancelled, and `accuracy_before`/`accuracy_after` in percent; the full results go to Firestore's `chordFollowCalibrations`), and when listening stops after 30 s or more of sound, signed-in users' sessions (drop reasons, time to find the key, time following, lost and struggling, the player's corrections, the position trace and pitch range) go to Firestore's `chordFollowSessions`, not to Sentry, `tab.session.font_size_sp`, `tab.session.autoscroll_delay_ms`.

Tuner: `tuner.session.started`, `tuner.session.duration_ms`, `tuner.session.strings_tuned`, `tuner.permission`, `tuner.custom_tuning.saved`, `tuner.reference_tone.played`.

Reliability (with `outcome`: `success`, `offline`, `unavailable`, `cancelled`, `error`, and for `pro.purchase` also `pending`, a purchase that's paid later and counts as `success` once it completes): `tab.load.duration_ms` (also with the `tab.opened` attributes), `playlist.sync`, `account.sign_in`, `pro.purchase`, `export`, `playlist.import`, `feedback.send`, `cast.session` (a phone connecting to a TV), `cast.tab` (the TV opening the tab the phone asked for; `unavailable` is a TV without the app, or a private tab too long to send), `tab.join`, `playlist.join`, `search.page.requested`, `search.suggestions.requested`.
