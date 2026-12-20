# Tabs Lite web UI: plan

A static, client-only web app on Firebase Hosting that reads the existing `tabslite` Firestore
project directly from the browser. No Cloud Functions, no server of our own.

## Why

- Share links already point at `https://tabslite.com/tab/<tabId>` (`TabViewModel.shareUrl`), but
  that URL returns **404** today, because tabslite.com is the GitHub Pages site in `docs/`. Anyone
  without the Android app gets a dead link. A web tab viewer fixes this.
- It gives desktop, iOS and tablet users a way to view tabs and playlists.

## Discovery is app-only for now (2026-12-09)

Search, browse (`/songs`, `/artists`, `/artist/:id`) and the song version list (`/song/:id`) were
removed; those paths now show the home page, which points people to the Android app. The site still
shows individual tabs, shared playlist links, contributing, the tuner and accounts. `public/robots.txt`
keeps everything but the home, About and policy pages out of search engines. Without Pro, creating
or editing a playlist or adding a favorite first warns that it's saved only in this browser
(`views/components/LocalOnly.tsx`), once per visit. The milestones below describe the site as first built.

Signed-in Pro accounts still get discovery on the web (2026-12-10): the search home page, the Search
nav item, browse, artist and song version pages, and the artist and Other versions links on tab pages.
It isn't advertised anywhere; `ProOnly` in `main.tsx` shows everyone else the home page on those paths,
so signed-out and free visitors see the site exactly as above.

## Search on Tabs Lite's own index (2026-12-19)

Search no longer runs prefix queries on `songs` or asks UG for suggestions. Like the apps, the web
uses Tabs Lite's own search over every tab, Azure AI Search with one document per song, reached only
through the backend's `publicApi` at `/api/v1` on the site's own origin (so no CORS, and the service
worker leaves `/api/` alone). `data/search.ts` calls it and `model/songSearch.ts` (tested) builds the
requests and reads the responses:

- `GET /search?q=&page=&kinds=&artist=`: 20 songs a page, each with its versions of the kinds asked
  for (`Chords,Tabs,Ukulele,Bass,Drums`, chords when omitted), most voted first; `fuzzy` when nothing
  matched exactly and these came from a typo-tolerant retry. `/search?q=&kinds=` on the site shows
  them grouped by song, with a pill per kind and "More results".
- `GET /suggest?q=`: up to 10 song or artist names for the search box as you type.
- `GET /top?kinds=`: up to 50 songs by Tabs Lite's own views in the last 30 days, then votes: the
  home page's Popular section, now shown with or without a library.
- `POST /views {songIds}`: the tab page counts a view of a public tab's song, queued and sent in
  batches of up to 20 when the page is hidden (`keepalive`), best effort. Counts are anonymous and
  stored in Azure Table Storage; the app's full edition sends them too, the foss edition never.
  Local dev builds don't send them, since `npm run dev` proxies `/api` to production.

Discovery on the web is still only for signed-in Pro accounts (`ProOnly`), as above. The create
page's song picker still searches `songs` in Firestore, since it needs songs with no versions yet.

## Private tabs and sharing with people (2026-12-10)

The web side of private tabs and invite-only sharing, built to the same Firestore contract as the
app and the backend rules (see the backend README's data model):

- **Private tabs.** `tabs/{id}` with `status: 'private'`, readable by the uids in `readers` (always
  including the author). Creating any tab needs sign-in; the create page has "Keep private" (on by
  default), and new tabs go into Favorites either way, since the web has no list of your own tabs.
  Authors edit their own private or pending tab in place (`/create/tab?song=…&edit=<id>`, which
  sets `updated_at`), submit a private tab for review and take a pending one back ("Under review
  (cancel)"). Approved tabs only change through suggested fixes, as before. Private tabs can't be
  rated or get suggested fixes.
- **Fetching.** Signed in, `data/tabs.ts` asks for `id in chunk AND (status in [approved, pending] OR
  (status == private AND readers array-contains me))` in chunks of 10 (30 disjunctions). Signed out
  it's the old query in chunks of 15. If Firestore turns the combined query down (rules not live, or
  a missing index), the page falls back for the rest of the visit to the public query plus a
  separate private one. Saved copies of private (and taken-down) tabs are deleted on sign-out or
  when another account signs in (`startPrivateTabCleanup`), and when the server stops returning
  one (access removed). A saved private tab is checked with the server each time it's opened online.
- **Invites** (`model/sharing.ts`, mirrored by the app's `SharingRules`): a 32-byte secret,
  base64url, in `https://tabslite.com/{tab|playlist}/<id>?invite=<secret>`, and the ID of an
  `invites/{secret}` document under the tab or playlist, `{by, expiresAt}`, valid for 7 days
  (`INVITE_LIFETIME_MS`, the rules' `maxInviteLifetime()`). Creating an invite needs Pro. Anyone a
  tab is shared with can invite more people to it; only a playlist's owner can invite people to the
  playlist.
- **Joining** reads the invite (to say it has expired, and for `by`), then one batch per document:
  create `access/{me}` (`{uid, name, joinedAt, invite, invitedBy}` or, for a tab in a member
  playlist, `{uid, name, joinedAt, playlist}`) and add me to `readers` or `members`. The pages ask
  signed-out visitors to sign in (`returnAfterSignIn` brings them back), then for the name the owner
  sees (default: the Google display name). The joiner can't read the tab or playlist before joining,
  so the prompt doesn't show its title.
- **Playlists shared with people** (`members`, never with `visibility: link`): the owner's own
  private tabs in them get the playlist in `shared_via`, when it gets an invite and after each sync
  (`updateShares`) for playlists with members or an invite made in this browser in the last 7 days,
  so tabs added later are shared too. (Listing every playlist's invites on each sync would cost a
  read per playlist per minute.) A member's page joins the playlist's private
  tabs it can't read yet (once per visit) and shows the rest locked. Private tabs can't go in a
  playlist shared with a link, and a playlist with private tabs or members can't be shared with one.
- **Managing access.** The share dialogs list people by the names in `access` docs, with Remove.
  Removing a playlist member also removes them from the owner's tabs they joined through it.
  People a tab is shared with can remove their own access. Playlists shared with people show the
  members icon with a count; private tabs show a Private badge and the count.
- **Not yet:** a "Shared with me" list, saving your own copy of a member playlist, editing by members.
- **Release order:** the combined query is denied by the rules live before this feature, so this
  merges only after the backend rules are deployed (the fallback keeps public tabs working if not).

## What a static page can and can't reach (checked 2026-12-05)

| Data source | From a browser? | Notes |
|---|---|---|
| Firestore `tabs` (read) | Yes | Same rules as the app: queries must filter `status` to `approved`/`pending`. Tested over REST with the existing project key. |
| Firestore `songs` (read) | Yes | Unfiltered reads allowed. Prefix range on `song_name` works with the automatic single-field index. |
| Firestore `chordVariations/{guitar,bass,ukulele,banjo,tenor banjo}/{tuning}` | Yes | Same docs the app uses for chord diagrams. |
| UG `/api/v1/tab/suggestion` | Yes | Plain GET, returns `Access-Control-Allow-Origin: *`. |
| UG `/tab/search`, `/tab/explore` (top tabs), `/common/hello` | **No** | They need the `x-ug-client-id` / `x-ug-api-key` headers. Custom headers trigger a CORS preflight and UG answers `OPTIONS` with 405/406. Browsers also can't set the `User-Agent` they check. |

So **search and Top Tabs have to be rebuilt on Firestore**. Everything else maps over directly.

Search gaps to keep in mind:
- `song_name`/`artist_name` comparisons are case-sensitive and there's no lowercase or keyword field.
- A `status` + `song_name` range query on `tabs` fails with a 400 (missing composite index). The
  same range on `songs` works.

## Scope

### MVP (phase 1)
1. **Tab view** at `/tab/:tabId`, the share-link target.
   - Fetch with `where('status','in',['approved','pending']), where('id','==',tabId)`, same as the app.
   - Port `TabContent.kt`: `[tab]…[/tab]` blocks, `[ch]X[/ch]` and `{ch:X}` chords, links.
     Monospace layout with chords raised above lyrics in `[tab]` blocks.
   - Transpose up/down/reset and a sharps/flats toggle (port `Chord.transposeChord` / `useFlats`).
   - Chord diagrams on chord click. Render SVG from `chordVariations` (`frets`, `fingers`,
     `listCapos`), instrument and tuning selector (`model/chordInstruments.ts`; tenor banjo and alternate tunings need Pro), optional pinned-chords bar.
   - Font size, autoscroll with a speed slider, light/dark theme from `prefers-color-scheme`.
   - Print stylesheet (stands in for the app's PDF export).
   - "Open in app" / Play Store banner on Android.
2. **Song version list** at `/song/:songId`: `tabs` where `status=='approved' && song_id==X`,
   grouped by type and sorted by rating/votes. Links to each tab.
3. **Search** at `/search?q=`:
   - Type-ahead from the UG suggestion endpoint (CORS-safe).
   - Results: prefix queries on `songs.song_name` and `songs.artist_name`, run as typed and in
     Title Case, merged and de-duplicated. Clicking a result goes to `/song/:songId`.
4. **Favorites and playlists stored locally** (IndexedDB), with transpose per entry.
   - **Import/export in the app's existing JSON format** (`PlaylistFileExportType` /
     `SelfContainedPlaylist`: `{ playlists: [{ playlistId, title, description, userCreated, entries: [{ tabId, transpose }] }] }`,
     with the same numeric-`tabId` → `7567-` compatibility rule). Users can move playlists between
     phone and web without accounts.
   - Playlist view with previous/next navigation in the tab view.

### Later (phase 2+)
- **Better search**: add a normalized `search_terms` (lowercase tokens) array to `songs`, backfilled
  once by an admin script run locally with a service account. The Android app's `createSong` would
  write it too. Then the web uses `array-contains` for case-insensitive matching.
- **Top Tabs**: optional scheduled GitHub Action (not a Firebase function) that does the UG
  hello/MD5 handshake once a day and writes the list into a Firestore doc (e.g.
  `meta/topTabs`) or a static `top-tabs.json` in the Hosting deploy. Skip if the page shouldn't
  depend on UG at all.
- PWA: service worker and offline cache for favorited tabs. *Done:* `sw/sw.js` (built into
  `dist/sw.js` with the precache list by `vite.config.ts`) keeps the app available offline, and
  `store/offline.ts` saves tabs and chord shapes in IndexedDB. Library tabs download in the
  background (`data/offlineSync.ts`), like the app's `HomeActivity`.
- Remember zoom/autoscroll per tab (mirrors #209), and page-turner/keyboard shortcuts (mirrors #206:
  arrow keys / PageDown, which most Bluetooth pedals send).
- Create song/tab from the web. Needs a decision on write rules and abuse protection (App Check),
  so it stays out of the MVP. **Phase 1 is read-only against Firestore.**
  Done: `/create` (the editor, with the song picked in it) and `/create/tab` write pending artists,
  songs and tabs the same way the app does, under the existing rules (no App Check yet). A new
  song and artist are only written along with the tab, on submit. `/create/song?name=` (linked
  from the app's foss edition) opens the editor describing that new song. The editor's "Import
  from a file" reads ChordPro, Ultimate Guitar and plain-text tab files like the app's Import tab
  (`model/tabFile.ts`, a port of `TabFile.kt`), filling in the capo and, for a new tab, the song.

## Tech stack

- **Vite + TypeScript + Preact** (with `@preact/signals`, which maps well onto the app's
  LiveData view-state pattern). The bundle is small and it builds to plain static files.
- **`firebase/firestore/lite`**: REST-based, much smaller than full Firestore. Only
  playlist sync needs realtime listeners, so accounts that sync download the full SDK on demand
  (`src/data/livePlaylists.ts`).
- **`idb-keyval`** for local playlists, settings and a tab cache.
- **`@sentry/browser`** in a new Sentry project (e.g. `tabslite-web`), errors + tracing + logs.
- Tests: **Vitest** for the ported pure logic (content parser, transposer, chord SVG model,
  playlist import/export). Port the expected outputs from Kotlin behavior.
- Lint/format: ESLint + Prettier.

## Repo layout

```
firebase.json             # hosting (public: web/dist) + firestore rules/indexes
.firebaserc               # { "projects": { "default": "tabslite" } }
firestore.rules           # pulled from the console so rules are versioned (deploy-gated, see below)
firestore.indexes.json    # e.g. tabs(status, song_id) composite
web/
  package.json, vite.config.ts, tsconfig.json, index.html
  src/
    main.tsx, router.tsx
    firebase.ts           # initializeApp + getFirestore (lite)
    data/                 # tabs.ts, songs.ts, chords.ts, suggestions.ts  (≈ BackendConnection)
    model/                # tabContent.ts, chord.ts (transpose), playlistFile.ts
    store/                # local playlists/favorites/settings (IndexedDB)
    views/                # TabPage, SongPage, SearchPage, HomePage, PlaylistPage, components/
  test/
```

Each `views/` page owns its route the same way Android screens do. Data access stays in `data/`,
mirroring the `BackendConnection` single-network-layer rule.

`firebase.json` hosting: SPA rewrite `** → /index.html`, long-cache headers for hashed assets,
`no-cache` for `index.html`, and serve `/.well-known/assetlinks.json` unchanged.

## Firebase project setup (one-time, console)

1. Register a **Web app** in project `tabslite` to get the web config. The config is public by design.
2. Create a **separate browser API key** restricted by HTTP referrer (`tabslite.com/*`,
   `tabslite.web.app/*`, `tabslite.firebaseapp.com/*`, `localhost:*`) and limited to the
   Firestore API. Don't reuse the Android key.
3. Enable Hosting. Add the custom domain when ready (see Domains).
4. Pull the current Firestore rules and indexes into the repo (`firebase firestore:rules:get` or
   copy them from the console). Review them before any deploy so the CLI never overwrites
   console-edited rules by accident.
5. Later: App Check (reCAPTCHA Enterprise) for the web. Don't **enforce** it on Firestore until the
   Android app also ships Play Integrity App Check, or the app breaks.

## Domains

The live `tabslite.com` is GitHub Pages, and it serves `/.well-known/assetlinks.json` (App Links
verification) plus the privacy policy URL that the Play listing points at.

- **Phase 1**: ship on `tabslite.web.app` and test there.
- **Phase 2**: move `tabslite.com` to Firebase Hosting so share links resolve. Hosting then has to
  serve the existing pages at the **same URLs**: the privacy policy, Acknowledgements,
  `/.well-known/assetlinks.json`, and the account pages the app links to (`/sign-in/`, which the
  email sign-in links open, and `/delete-account`). Either build the Jekyll site in CI and copy it into `web/dist`,
  or port the two pages to static HTML in the web app. Verify App Links on a phone after the DNS
  switch.

*Done (December 2026):* `tabslite.com` points at Firebase Hosting (A record `199.36.158.100`,
certificate issued through a `_acme-challenge` TXT record before the switch), and
`www.tabslite.com` is a Hosting redirect to it (CNAME to `tabslite.web.app`). The web app serves
the old page URLs and `assetlinks.json` (identical to the `docs/` copy). `docs/CNAME` is removed so
GitHub Pages no longer claims the domain.

## CI/CD (GitHub Actions)

New `.github/workflows/web.yml`, path-filtered to `web/**`, `firebase.json`, `firestore.*`:
- PR: `npm ci`, `lint`, `typecheck`, `vitest run`, `vite build`, then deploy to a **Hosting
  preview channel** with the Firebase CLI, and comment the preview URL on the PR. Fork PRs skip
  the deploy because they get no OIDC token.
- Push to `master`: build and deploy to the `live` channel.
- No stored key: the jobs sign in with Workload Identity Federation (pool `github`, provider
  `tabs-lite`, limited to this repository) as the `web-deploy` service account, which has only
  *Firebase Hosting Admin* and *API Keys Viewer*. The repository variables `GCP_WORKLOAD_IDENTITY_PROVIDER` and
  `GCP_DEPLOY_SERVICE_ACCOUNT` name them.
- Rules/indexes deploy stays **manual** (`firebase deploy --only firestore`) at first, so a
  website change can't change database security.
- Pin action SHAs like the existing workflows. Decide whether the web job becomes a required
  check alongside format/lint/test/build.

## Milestones

0. **Spike (½ day)**: Firebase web app + key, `firebase.json`, and a bare page that renders one
   tab by ID on a preview channel. Confirm that the tab's `song_id` resolves in `songs` for UG
   imports (`7567-…`) and user-created songs, and that `tabs(status, song_id)` works without
   `type=='Chords'` (add the index if not).
   *Results:* the `/tab/:id` page works locally against production Firestore (old numeric IDs
   get the `7567-` prefix). `songs/7567-19556` resolves (UG songs have an empty `status`).
   `tabs(status=='approved', song_id==X)` works with no new index and returns every type
   (Chords, Tabs, Ukulele, Bass, Drum, Video), but adding `orderBy('rating')` needs a composite
   index, so sort on the client. The web app "TabsLite.com" is registered, its public config is
   in `web/.env`, and preview channels deploy with
   `npx firebase-tools hosting:channel:deploy <name> --expires 7d`.
1. Tab view with parser, transpose and chord diagrams, plus unit tests. *Done:* wrapping lyric
   lines, transpose and sharps/flats, chord diagrams (guitar, bass, ukulele, banjo, tenor banjo), text size, autoscroll with
   wake lock, print layout, per-tab settings in localStorage and the Android open-in-app banner.
2. Song version list and search. *Done:* home page with a search box and Popular songs
   (`songs` by `total_votes`), `/search?q=` and `/song/:songId`, plus "Other versions" and artist
   links on the tab page and History API navigation between pages.
   - Search runs small queries on `songs` in the stored spellings (as typed, Title Case, Title Case
     without apostrophes): exact `song_name`/`artist_name` ordered by votes, prefix ranges, and
     "<song> <artist>" / "<song> by <artist>" splits. Results are merged and ranked on the client.
   - The exact-match queries need two composite indexes, `songs(song_name, total_votes desc)` and
     `songs(artist_name, total_votes desc)`. Indexes now live in `firestore.indexes.json` (exported
     from the project, including the `tabs.content` exemption) and deploy with
     `firebase deploy --only firestore:indexes`. Rules are still console-managed.
   - Type-ahead uses the UG suggestion endpoint with the first five characters (UG's limit),
     filtered locally, like the app.
   - The version list loads full tab documents (Firestore lite can't select fields), capped at 100.
     Versions are sorted by a vote-weighted rating.
3. Local favorites/playlists with app-compatible import/export. *Done:* Favorites and playlists
   in localStorage (`store/library.ts`, pure logic in `model/playlists.ts`), keyed by the same
   sync IDs as the app (`favorites`, UUIDs for playlists) so account sync can reuse them. Tab page:
   favorite, add to playlist, share, previous/next through the playlist it was opened from (the
   entry's transpose applies, like the app). Playlist page: play, reorder, remove, edit, delete;
   Favorites sorts by date/name/artist. Import/export uses the app's JSON file. Settings page:
   theme, Mono/Modern font, page-turner keys (ported from `PageTurnerKeys.kt`), flats, pinned
   chords, default chord instrument and tuning. Piano chord voicings are ported from `PianoChord.kt` with its
   tests.
3b. Accounts and sync. *Done:* sign in with Google (popup) or an emailed link (`/sign-in/`,
   which also hands app-requested links to the app by intent or QR code, like `docs/sign-in.md`),
   Pro status from `entitlements/{uid}`, sign out, delete account (backend `deleteAccount`), and
   playlist sync for Pro accounts using the app's `PlaylistSync` logic (ported with its tests,
   same SHA-256 content hashes). Sync listens to the account's playlists with the full
   Firestore SDK (loaded on demand), and runs when they change and after local edits. Page-turner keys are Pro-only, as in the app. Before
   it works in production, the browser API key needs the Identity Toolkit and Token Service APIs
   added (it's limited to Firestore now), and any new Hosting domain must be an authorized domain
   in Firebase Auth.
3c. Web payments. Stripe Checkout and the customer portal through backend callables, with a
   webhook writing the `stripe` entitlement source. Hidden behind `VITE_STRIPE_ENABLED` until the
   backend side is deployed and Stripe is set up. *Backend:* `createStripeCheckout`,
   `createStripePortal`, `stripeWebhook` and `onStripeCustomerDeleted` are in the backend repo
   (PR 5 there). *Done:* the Stripe account (product "Tabs Lite Pro", $7/year), secrets and
   webhook are set up, the functions are live, and `web/.env` sets `VITE_STRIPE_ENABLED=true`.
3d. Tuner. *Done:* `/tuner` ports `PitchDetector`, `PitchTracker`, `Note` and `TuningPresets`
   with their tests. It uses Web Audio for the microphone (voice processing off) and reference
   tones, and has auto/manual/chromatic modes and custom tunings. Pro gating matches the app.
   Tuner settings stay in this browser, as the app doesn't sync them either.
3e. Artist pages (`/artist/:id`, from `songs where artist_id ==`, no index needed) and the
   app's About text in Settings.
4. CI preview/live deploys and Sentry. *Done:* `.github/workflows/web.yml` (tests and build on
   PRs; preview and live Hosting deploys through Workload Identity Federation) and
   `web/src/sentry.ts` (lazy, only with `VITE_SENTRY_DSN`, from the `WEB_SENTRY_DSN` variable).
5. Domain move for tabslite.com. *Done:* see Domains above.
6. Phase-2 items as wanted: search terms backfill, Top Tabs action, PWA, web create-tab.

## Risks

- **UG coupling**: none left on the web; search and suggestions come from Tabs Lite's own index.
- **Read costs**: public, unauthenticated reads are billed per document. Mitigations: `limit()` on
  every query, cache in IndexedDB, and long `Cache-Control` on Hosting. App Check later.
- **Search quality**: the create page's song picker still uses case-sensitive prefix queries on `songs`.
- **Content parity**: the parser must match the Android rendering. Port the Kotlin regexes
  exactly and test against fixtures like `app/src/main/assets/EvenIfFullTab.json`.
