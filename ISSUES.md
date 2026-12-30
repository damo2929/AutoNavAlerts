# Outstanding issues

What is known to be wrong, undecided, unverified or unbuilt, as of 2026-12-30. Each line says where the detail lives (DESIGN.md §16 rows, CHECKPOINT.md sections, TESTING.md rows). Fixed items move to CHANGELOG.md; this file only lists what is still open.

## 1. Bugs seen, not yet explained or fixed

| # | What | Where it stands | Detail |
|---|---|---|---|
| B1 | **The Navigation SDK dropped its own guidance camera** on a long bench drive: the map froze and the car drove off the top, with nothing of ours in the logs | Covered by the follow watchdog, which now re-follows within ~10 s in guidance; the cause is unknown. A screenshot monitor (`followmon.py`) runs on the bench to timestamp the next drop | CHECKPOINT §4f; DESIGN §8 "Follow watchdog" |
| B2 | **Route cleared on drive-off** (first real-car drive, XPENG G6, 2026-10-12): a route set while parked cleared within seconds of moving | Candidates designed and logged (`Guidance stop caller=`); needs a real-car drive with the logs to confirm which | DESIGN §16 row 22 |
| B3 | **"That should have said Gatso variable"** (owner, 2026-10-23): the spoken category for a variable-limit Gatso | Not looked at | CHECKPOINT §4f |
| B4 | The fork test in the limit-change walk keys on OSM drawing direction, so a two-way branch drawn towards the junction isn't seen as a fork and its limit can be announced | Needs a oneway flag in the limit file (data rebuild) and a purely geometric test; owner's call | DESIGN §16 row 28; goes with the OpenStreetMap code on `mapbox-navigation`, §19.6c |
| B6 | Restoring a settings backup saves a new PGW login but doesn't call `PgwClient.forgetSession()`, so in a running process the old login's in-memory session cookies survive until restart (the Cameras tab's own Save does call it) | Found by the comment pass, 2026-10-24; `SettingsBackup.restore` | DESIGN §13.4, §6.1 |
| B7 | `SettingsStore.updatePgw` reads then writes instead of one DataStore transaction, so two concurrent writers could lose a change; harmless today (unique work) | Found by the comment pass, 2026-10-24 | DESIGN §6.2 |
| B10 | `KmlImporter` takes a folder's name from anywhere inside the folder, so a `<Folder>` without its own `<name>` (or with it after its placemarks) gets the first placemark's name as the category | Found by `KmlGpxImporterTest`, 2026-10-25; not pinned | DESIGN §5.4 |
| B11 | `PgwOv2.categoryName("tpMOBILE")` (a temporary pending mobile name such as `N-tpMOBILE:1`) gives "Tpmobile" instead of "Temporary Pending mobile site (roadworks)"; PGW probably never sends it | Found by `PgwOv2MoreTest`, 2026-10-25; not pinned | DESIGN §5.2a |
| B12 | A contact address of only spaces and line breaks is shown as "," (line breaks become commas before the blank check), where §8.3 says blank addresses are skipped | Found by `ContactsSourceTest`, 2026-10-25; pinned as built | DESIGN §8.3 |
| B5 | After Google's X the SDK moves its camera a moment later; the settle re-follows and the watchdog put it back, with one `watchdog miss` logged each time | Pre-existing, self-healing; no visible jump since the settle re-follows | DESIGN §8 "Ending (or starting) a route keeps the view" |
| B15 | **Limit drops not announced** in free drive: 60→30 and 50→30 with no `limitAhead` line at all; also a lower limit announced that didn't come, and said again later | Not traced; the fork rule or a gap in the OSM pieces are the first places to look | DESIGN §8.4a; goes with the OpenStreetMap code on `mapbox-navigation`, §19.6c |
| B17 | **The panel showed 60 on a road OpenStreetMap has at 50**, from a pending mobile site's own limit, which ranks above OSM | Owner's call: should an unverified site's limit beat OSM's? | DESIGN §8.4 |
| B21 | **Average-speed cameras imported by hand never open a zone**: only downloaded sets get the zone role (`PoiRepository.storeImport`), though the Cameras tab offers the import as cameras | Same check; owner's call | DESIGN §11 step 8, §13 item 8 |
| B22 | **More can open scrolled down** on the MG's screen size, so POI layers is out of sight above | Seen on the bench, 2026-12-27; Android Auto seems to keep the list's place; not traced | DESIGN §8 |
| B23 | **A low bridge is drawn as a speed sign** when its set has no picture of its own: a 13 ft bridge shows "13" in a red ring | Seen with made-up bridges, 2026-12-27; not checked with a real download, which brings its own icons | DESIGN §6.5, §5.2a |
| B24 | `SearchAndContactsScreenTest.submitShowsSearchingThenNoResultsForTheText` can fail on a busy machine: the search ends before "Searching…" is read | The test's timing, not the app; passed on every later run | DESIGN §15.1 |
| B25 | **The copyright row's position is in the installed OV2 camera list twice**, though the importer is meant to skip that row | Seen on 24.101, 2026-12-27; not traced. Possibly real entries PGW puts there; no alert is known from it | DESIGN §5.2, §5.2a |
| B26 | **No voice on /e/OS**: its speech engine, eSpeak, unpacks its voices the first time it is used, and the app looked once, too early | Fixed 2026-12-30: it looks again after 5 s and speaks. Heard only through the log so far, not by ear or in a car | DESIGN §12.3, §19 |
| B27 | **A side-road camera within 50 m of the junction can alert early**, if it also faces our way | Kept on purpose: cameras aren't always plotted on their road | DESIGN §19.6a |
| B28 | **Forget login sits where Save and test was**, with no question first, so a second tap loses the PocketGPSWorld login | Seen 2026-12-30; ask first? | DESIGN §13 |
| B29 | **A traffic report isn't confirmed.** Mapbox takes it without saying whether it arrived, and an ad blocker or a network that blocks `events.mapbox.com` stops it | The app says "Passed to Mapbox", not "Reported" (2026-12-30) | DESIGN §19.5b |
| B30 | **Satellite can come up with roads but no pictures**: Mapbox answered 429 "Too Many Requests" to 87 picture requests in two minutes on the bench | Which of its limits this is isn't known; the car screen says nothing when it happens (2026-12-30) | DESIGN §19.5 |
| B31 | **At a junction the passing alert for a camera just round the corner comes late** (34 m before it at 30 mph, 80 m past a right-angle bend) | The camera only counts once we have turned in; to be measured at a real turning speed | DESIGN §19.6a; TESTING A17 |
| B32 | **Mapbox's logo is missing on the car map on /e/OS 16**: the "© Mapbox © OpenStreetMap" text shows, with an empty space where the logo goes. It shows on Google's Android 16 | Not looked into. Mapbox's terms require the logo | DESIGN §19.5a |

On `mapbox-navigation`, B1, B5, L1, L2, L5 and L8 are about Google's SDK and no longer apply. B4 and B15 matter only where the OpenStreetMap limits are still used.

## 2. Waiting on the owner's decision

**Every decision left open by the Google Maps build is null and void on this branch** (owner, 2026-12-30: "note in the mapbox version all outstanding decisions from the googlemaps build are null and void"). D1 to D10 are gone from this list, and "owner's call" on a bug from that build (B4, B17, B21) no longer waits for an answer: the bug stays listed as a bug. What the owner had already decided, the hard rules included, still stands. `main` keeps its own list.

| # | Question | Detail |
|---|---|---|
| D11 | **Mapbox's licence for in-vehicle apps**, needed before anyone else uses this branch, and its terms on keeping search results and addresses (our recents) | DESIGN §19.3, §8.2 |

## 3. Not yet verified

### On the bench (Desktop Head Unit)

| # | What | Detail |
|---|---|---|
| V0 | **The Mapbox branch as a whole:** the full TESTING §6 list; a route really going round a low bridge; every route option on a real route; sending a traffic report (only from a real drive); the release APK's size against 50 MB | DESIGN §19; TESTING §6 |
| V1 | **Passing alert at least 5 s before the camera** (owner, 2026-12-26; the 3 s one came 2.0 to 2.6 s before on real drives) on a real pass: `stage PASSING … d=` divided by `spd=` should be 5.0 to 6.0, and the voice should end before the camera | DESIGN §11.1; TESTING A1 |
| V2 | No-shake burst (U2) after tonight's view changes, on the road map while parked | TESTING U2 |
| V3 | The in-car checklist rows not yet ticked: media ducking and split screen, one-tap camera report, car speed and car GPS from the DHU sensors, recents delete, swipe-to-delete and the set editor rename | CHECKPOINT §4; TESTING §6 |
| V4 | A fresh install with no key: the car screen asks for the key, no crash; terms accepted once survive an update | TESTING S5, S6; CHECKPOINT §4 items 1–2 |
| V5 | **The reuse pass of 2026-10-25 on the car screen** (the three right-hand buttons now share a `MapButton` base; the car templates are built through `CarUi` helpers; `MapSurface` overlays laid out through `updateLayoutParams`): DHU screenshots in free drive and guidance, day and night (U1), taps on each button logged `tap x,y hit=…`, the More-screen burst (U2), and the `wrong-way`/`bend-camera` scenarios. Not run: the PC used had no Android Auto on its emulator (the stub only) and no Maps key; the phone tabs were compared instead | TESTING U1, U2, A17, A18 |
| V6 | **The reduction pass and test seams of 2026-10-25 on the car screen**: the car screens now built through `LoadingListScreen`, `CarUi.row/contactRow/alert` and typed against `CarScreenHost`; MapSurface's first margin computation in `attach` dropped (argued dead) and the incident stub removed; NavSession's marker collector on `MarkerState`; PoiMarkerLayer through its `MarkerMap` adapter; the route state as one `RouteView`. Needs U1 day/night screenshots in free drive and guidance, a tap on each right-hand button, the U2 burst on More, `wrong-way`/`bend-camera`, an upgrade install over the previous APK (migrations), and one look at the release build's `sdkControls off=[…]` line. Not run: no phone or emulator with Android Auto on this PC | TESTING U1, U2, A17, A18 |

### In the car (real drive)

| # | What | Detail |
|---|---|---|
| C1 | Everything in TESTING §6.12 (the real-car protocol): the first drive's bugs (DESIGN §16 rows 22, 24, 25) were designed and built but not yet driven again | TESTING §6.12 |
| C2 | **The XPENG's car-screen size** (17 in): the `Map surface W×H dpi=` line from its next log. The MG's is known: 1920×720 at 240 dpi | DESIGN §1.3; CHECKPOINT §4n |
| C5 | **The right-hand-drive centring fix in the owner's car** (bench only so far): split at the start, and opened and closed during a route | DESIGN §8; TESTING U13 |
| C6 | **versionCode 6 in the MG**: the last alert finished before the camera, and POI layers opening when parked (a car that never reports being parked would keep it shut) | DESIGN §8, §11.1; TESTING A14 |
| C3 | Phone GPS at the phone's own rate (1 Hz asked, faster accepted) on the owner's phone: the More → GPS row's actual rate | DESIGN §10.2; TESTING X7 |
| C4 | Phone Reports tab: Review and **Send** submits a real report to PocketGPSWorld, so only deliberately | CHECKPOINT §4 item 5 |

## 4. Known limits of the platform (nothing to fix on our side yet)

| # | What | Detail |
|---|---|---|
| L1 | Live incident reporting (crashes, police, roadworks) is not offered to apps on Android Auto; the SDK APIs exist on `NavigationView` only. A quarterly GitHub Actions check watches for it; the in-app reflection stub was removed 2026-10-25 (owner), so support is built back by hand when it comes | DESIGN §16 row 21 |
| L2 | The SDK's own on-map controls are dead on Android Auto (no touch reaches the SDK view); turned off, ours instead | DESIGN §16 row 23 |
| L3 | OPPO/ColorOS drops the app's logcat on the owner's phone; evidence comes from the two file logs and the drive recorder | DESIGN §16 row 25 |
| L4 | The cluster shows only the trip's turn card, never a map, and only on cars that support cluster navigation | DESIGN §16 row 26 |
| L5 | Navigation SDK access needs Google's approval and is billed per trip; Places autocomplete is billed per session | DESIGN §16 rows 1, 12 |
| L6 | Google Maps recents: no live API; our own recents and Maps shares are always current | DESIGN §16 rows 13, 14 |
| L7 | Android Auto 18.0 often sends no visible/stable area on a new connection, so the car can't be centred from the host's report; Google [572988456](https://issuetracker.google.com/issues/572988456) (fixed in Android Auto 18.1; ours, [575926521](https://issuetracker.google.com/issues/575926521), is its duplicate). Watched weekly | DESIGN §8, §16 row 21 |
| L8 | Navigation SDK 8.0.0 deprecated `followMyLocation(int, FollowMyLocationOptions)` with no replacement, so the follow zoom can't be set without a deprecated call; free drive then follows at 18, where the road map draws no traffic. Reported 2026-10-28: [578578614](https://issuetracker.google.com/issues/578578614). Watched weekly | DESIGN §8, §16 row 21 |
| L9 | **When our map is the smaller half of the screen, the first tap on it only makes it the bigger half**: Android Auto keeps that tap, so our buttons work from the second one. The 3 dots are its own and work at once. Seen at 800×480 beside the music card and at the MG's size beside another app; with the map as the bigger half every tap works | DESIGN §8 "Action strip" |

## 5. Not yet built

| # | What | Detail |
|---|---|---|
| N1 | Home Assistant people finder (consent, freshness, HA reachability from the car) | DESIGN §17; §16 rows 15–17 |
| N2 | EV chargers (Electroverse has no public API; Places + Open Charge Map and a hand-off meanwhile) | DESIGN §18; §16 row 20 |
| N10 | **Mapbox EV charge finder and EV routing** (branch `mapbox-navigation`): add as soon as they are usable on the free tier (owner, 2026-12-30). Private preview for now; check at each Mapbox SDK update | DESIGN §19.6b |
| N12 | **Mapbox's own speed cameras**, merged with PocketGPSWorld's (owner, 2026-12-30). Waiting on Mapbox: how to get the road camera modules, free tier, UK coverage, camera direction | DESIGN §19.6d |
| N11 | **Charging zones** from PocketGPSWorld (clean air, low emission, London Congestion Charge): download, copyright row skipped, one warning per zone. The logged-in page's category names still to be read | DESIGN §6.6 |
| N3 | PGW automation hardening: terms, site changes, captcha (`PgwConfig`, manual import fallback) | DESIGN §16 row 6 |
| N9 | **Car screens designed richer than built** (DESIGN §8, §8.2, §8.4, as-built notes dated 2026-10-24): Recents as a place list with markers, distance and origin badge, delete with Undo; a Favourite action on place detail; a results list with map markers; a per-set alerts toggle on POI layers; the speed pill's amber/red thresholds as settings; RadarDroid/Nokia importers (§5.3) | DESIGN §8, §8.2, §8.4, §5.3 |
| N8 | **Heads-up alert notification extras** designed in DESIGN §12.2 but not built: a content intent that opens our car screen and a Mute action; the notification id is `20_000 + poi.id % 10_000`, so two POIs exactly 10,000 ids apart would share one | DESIGN §12.2 |
| N7 | **Phone app items designed in DESIGN §13 but not built**: the set editor's category list, 50-POI map preview and re-import/export actions (item 5); default stage modes for new sets (item 9); the Places card (item 10: Google Maps import, Data Portability sync, hidden places); the speech record ring on the phone's Diagnostics (it is on the car's More → Alerts) | DESIGN §13 |
| N6 | **POI alerts on the driver's screen (cluster)**: designed in DESIGN §12.4 (the alert as an 8 s `Step` in the `Trip`), not built; `TripPublisher` sends the route's steps only | DESIGN §12.4 |
| N5 | Google Play **internal testing** is live (2026-10-24, release 1 `0.0.2-2026-10-24`). Release 2 (version code 2, native debug symbols) published without the Console warning. Not yet verified: installing it from Play on the owner's phone (the phone's Play Store gave a 404 right after the invite was accepted; expected to be propagation), and that Android Auto then keeps it in **Customise Launcher** across a reboot | DESIGN §1.3 Distribution, §13.3 "Google Play", §16 row 10 |
