# Outstanding issues

What is known to be wrong, undecided, unverified or unbuilt in the **Mapbox version**, checked against the code on 2026-12-30. Each line says where the detail lives. Fixed items move to CHANGELOG.md.

The Google version's own list is at [commit a844f27](https://github.com/damo2929/AutoNavAlerts/blob/a844f27/ISSUES.md). Numbers are kept from it, so a gap means an item was fixed or was only about Google's SDK (B1, B5, L1, L2, L5, L6, L8).

## 1. Bugs

### On the car screen and in the alerts

| # | What | Where it stands | Detail |
|---|---|---|---|
| B27 | **A side-road camera within 50 m of the junction can alert early**, if it also faces our way | Kept on purpose: cameras aren't always plotted on their road | DESIGN §19.6a |
| B31 | **At a junction the passing alert for a camera just round the corner comes late** (34 m before it at 30 mph, 80 m past a right-angle bend) | The camera only counts once we have turned in; to be measured at a real turning speed | DESIGN §19.6a; TESTING A17 |
| B30 | **Satellite can come up with roads but no pictures**: Mapbox answered 429 "Too Many Requests" to 87 picture requests in two minutes on the bench | Which of its limits this is isn't known; the car screen says nothing when it happens (2026-12-30). The same evening there were no pictures in three tries over about 6 minutes, with 429 in the log, so waiting a few minutes doesn't clear it | DESIGN §19.5 |
| B36 | **The report page on the phone is badly laid out**: "W 10 m" wraps onto three lines at the edge, and there is a large gap under the types | Seen taking the manual's pictures, 2026-12-30, 1080 px wide | DESIGN §8.5 |
| B29 | **A traffic report isn't confirmed.** Mapbox takes it without saying whether it arrived, and an ad blocker or a network that blocks `events.mapbox.com` stops it. The bench's own network does | The app says "Passed to Mapbox", not "Reported" (2026-12-30) | DESIGN §19.5b |
| B21 | **Average-speed cameras imported by hand never open a zone**: only downloaded sets get the zone role (`PoiRepository.storeImport`), though the Cameras tab offers the import as cameras | Still so in the code, 2026-12-30 | DESIGN §11 step 8, §13 item 8 |
| B22 | **More can open scrolled down** on the MG's screen size, so POI layers is out of sight above | Seen on the bench, 2026-12-27; Android Auto seems to keep the list's place; not traced | DESIGN §8 |
| B23 | **A low bridge is drawn as a speed sign** when its set has no picture of its own: a 13 ft bridge shows "13" in a red ring | Seen with made-up bridges, 2026-12-27; not checked with a real download, which brings its own icons | DESIGN §6.5, §5.2a |
| B3 | **"That should have said Gatso variable"** (owner, 2026-10-23): the spoken category for a variable-limit Gatso | Not looked at | DESIGN §7.2 |
| B4 | The fork test in the limit-change walk keys on OSM drawing direction, so a two-way branch drawn towards the junction isn't seen as a fork and its limit can be announced | Needs a oneway flag in the limit file (data rebuild) and a purely geometric test | DESIGN §16 row 28; only where Mapbox has no limit; goes with the OpenStreetMap code, §19.6c |
| B15 | **Limit drops not announced** in free drive: 60→30 and 50→30 with no `limitAhead` line at all; also a lower limit announced that didn't come, and said again later | Not traced; the fork rule or a gap in the OSM pieces are the first places to look | DESIGN §8.4a; only where Mapbox has no limit; goes with the OpenStreetMap code, §19.6c |
| B2 | **Route cleared on drive-off** (first real-car drive, XPENG G6, 2026-10-12, Google version) | Two of its three suspected causes went with Google. The third, Android Auto stopping navigation by itself, can still happen. Watch for `Guidance stop caller=HOST` on the first drive | DESIGN §9.3 |

### On the phone and in the data

| # | What | Where it stands | Detail |
|---|---|---|---|
| B28 | **Forget login sits where Save and test was**, with no question first, so a second tap loses the PocketGPSWorld login | Seen 2026-12-30; ask first? | DESIGN §13 |
| B6 | Restoring a settings backup saves a new PGW login but doesn't call `PgwClient.forgetSession()`, so in a running process the old login's in-memory session cookies survive until restart (the Cameras tab's own Save does call it) | Found by the comment pass, 2026-10-24; `SettingsBackup.restore` | DESIGN §13.4, §6.1 |
| B7 | `SettingsStore.updatePgw` reads then writes instead of one DataStore transaction, so two concurrent writers could lose a change; harmless today (unique work) | Found by the comment pass, 2026-10-24 | DESIGN §6.2 |
| B10 | `KmlImporter` takes a folder's name from anywhere inside the folder, so a `<Folder>` without its own `<name>` (or with it after its placemarks) gets the first placemark's name as the category | Found by `KmlGpxImporterTest`, 2026-10-25; not pinned | DESIGN §5.4 |
| B11 | `PgwOv2.categoryName("tpMOBILE")` (a temporary pending mobile name such as `N-tpMOBILE:1`) gives "Tpmobile" instead of "Temporary Pending mobile site (roadworks)"; PGW probably never sends it | Found by `PgwOv2MoreTest`, 2026-10-25; not pinned | DESIGN §5.2a |
| B12 | A contact address of only spaces and line breaks is shown as "," (line breaks become commas before the blank check), where §8.3 says blank addresses are skipped | Found by `ContactsSourceTest`, 2026-10-25; pinned as built | DESIGN §8.3 |
| B25 | **The copyright row's position is in the installed OV2 camera list twice**, though the importer is meant to skip that row | Seen on 24.101, 2026-12-27; not traced. Possibly real entries PGW puts there; no alert is known from it | DESIGN §5.2, §5.2a |
| B24 | `SearchAndContactsScreenTest.submitShowsSearchingThenNoResultsForTheText` can fail on a busy machine: the search ends before "Searching…" is read | The test's timing, not the app; passed on every later run | DESIGN §15.1 |

### In the project

| # | What | Where it stands | Detail |
|---|---|---|---|
| B35 | **About 20 comments in the code still speak of Google's Navigation SDK**, its voice or the Maps key (`DirectionsSpeaker`, `AdaptiveLocationSource`, `RoutePreviewScreen` and others) | Words only; found 2026-12-30 while checking the md files | AGENTS §4 |
| B33 | **The two scheduled GitHub checks still watch Google's SDK** (`nav-sdk-feature-watch.yml`, `google-issue-watch.yml`) and could open issues about it | Of no use to this version. The second also watches an Android Auto fault (L7) | DESIGN §15.6 |

## 2. Waiting on the owner's decision

Every decision left open by the Google Maps build is null and void (owner, 2026-12-30). What the owner had already decided, the hard rules included, still stands.

| # | Question | Detail |
|---|---|---|
| D11 | **Mapbox's licence for in-vehicle apps**, needed before anyone else uses this version, and its terms on keeping search results and addresses (our recents) | DESIGN §19.3, §8.2 |
| D12 | **When should the speed change colour?** It turns red as soon as it is over the limit. The Google version went amber from 5% over and red from 10%; Mapbox's panel was built with the one step and nobody asked | DESIGN §8.4 |

## 3. Not yet verified

### On the bench (Desktop Head Unit)

| # | What | Detail |
|---|---|---|
| V0 | **The full TESTING §6 list on this version.** Done so far, 2026-12-30: the scripted drives `wrong-way`, `bend-camera`, `two-cameras`, `crawl`, `parked-then-go` and `turn-in`; the buttons at three sizes, day and night; capturing a camera with Undo at 1080p; Search opening | TESTING §6 |
| V2 | **The no-shake burst (U2)** after the changes of 2026-12-30, on the map and on More | TESTING U2 |
| V7 | **A route really going round a low bridge**, and every route option on a real route | DESIGN §19.6 |
| V8 | Capturing a camera at 800×480 and at the MG's size | TESTING R1 |
| V9 | `two-cameras` muted, and with a direction being spoken | TESTING A27 |
| V10 | `handover` between the car's GPS and the phone's | TESTING C7 |
| V11 | **Mapbox's limits against OpenStreetMap's**, logged side by side, before the OpenStreetMap code goes | DESIGN §19.6c |
| V12 | Whether a traffic report can be sent at all: only from a real drive, never a pretend one | DESIGN §19.5b |
| V13 | **The release build**: 49.99 MB on 2026-12-30 (versionCode 7), just under the 50 MB rule; to be measured again before a release, and never run on a phone | DESIGN §14 |
| V14 | AARE, the replacement for Google's Android Auto app. A release build refuses it until its certificate is added to `NavCarAppService` | DESIGN §19.8 |

### In the car or on a real phone

| # | What | Detail |
|---|---|---|
| C0 | **This version has never been in a real car**, nor on a real phone without Google | TESTING §6.12; docs/INSTALLATION.md §4 |
| V1 | **Passing alert at least 5 s before the camera** (owner, 2026-12-26) on a real pass: `stage PASSING … d=` divided by `spd=` should be 5.0 to 6.0, and the voice should end before the camera | DESIGN §11.1; TESTING A1 |
| C2 | **The XPENG's car-screen size** (17 in): the `Map surface W×H dpi=` line from its next log. The MG's is known: 1920×720 at 240 dpi | DESIGN §1.3 |
| C5 | **The right-hand-drive centring fix in the owner's car** (bench only so far): split at the start, and opened and closed during a route | DESIGN §8; TESTING U13 |
| C6 | **POI layers opening when parked** in the MG: a car that never reports being parked would keep it shut | DESIGN §8 |
| C3 | Phone GPS at the phone's own rate (1 Hz asked, faster accepted) on the owner's phone: the More → GPS row's actual rate | DESIGN §10.2; TESTING X7 |
| C4 | Phone Reports tab: Review and **Send** submits a real report to PocketGPSWorld, so only deliberately | DESIGN §8.5 |
| C7 | The voice on /e/OS by ear: so far only the log says it speaks | DESIGN §12.3 |

## 4. Known limits of the platform (nothing to fix on our side yet)

| # | What | Detail |
|---|---|---|
| L10 | **Android Auto needs the Google app, Google Maps and Google's speech app** on the phone before it starts, also on a phone without Google | docs/INSTALLATION.md §4; TESTING §3.2 |
| L9 | **When our map is the smaller half of the screen, the first tap on it only makes it the bigger half**: Android Auto keeps that tap, so our buttons work from the second one. The 3 dots are its own and work at once. Seen at 800×480 beside the music card and at the MG's size beside another app; with the map as the bigger half every tap works | DESIGN §8 |
| L3 | OPPO/ColorOS drops the app's logcat on the owner's phone; evidence comes from the two file logs and the drive recorder | DESIGN §15.5 |
| L4 | The cluster shows only the trip's turn card, never a map, and only on cars that support cluster navigation | DESIGN §12.4 |
| L7 | Android Auto 18.0 often sends no visible/stable area on a new connection, so the car can't be centred from the host's report; Google [572988456](https://issuetracker.google.com/issues/572988456) (fixed in Android Auto 18.1; ours, [575926521](https://issuetracker.google.com/issues/575926521), is its duplicate). Watched weekly | DESIGN §8 |
| L11 | **Mapbox has no spending cap**, so a user's own account can be billed past the free amount | DESIGN §19.3 |
| L12 | Mapbox's terms ask for turn cards of its own on the map, and Google Play's car rules ask for them in Android Auto's card. This version can't pass a public Play review as it is | DESIGN §19.5a |

## 5. Not yet built

| # | What | Detail |
|---|---|---|
| N10 | **Mapbox EV charge finder and EV routing**: add as soon as they are usable on the free tier (owner, 2026-12-30). Private preview for now; check at each Mapbox SDK update | DESIGN §19.6b |
| N12 | **Mapbox's own speed cameras**, merged with PocketGPSWorld's (owner, 2026-12-30). Waiting on Mapbox: how to get the road camera modules, free tier, UK coverage, camera direction | DESIGN §19.6d |
| N11 | **Charging zones** from PocketGPSWorld (clean air, low emission, London Congestion Charge): download, copyright row skipped, one warning per zone. The logged-in page's category names still to be read | DESIGN §6.6 |
| N1 | Home Assistant people finder (consent, freshness, HA reachability from the car) | DESIGN §17 |
| N2 | EV chargers (Electroverse has no public API; a charger data provider that needs no Google is still to be chosen) | DESIGN §18 |
| N3 | PGW automation hardening: terms, site changes, captcha (`PgwConfig`, manual import fallback) | DESIGN §6.4 |
| N9 | **Car screens designed richer than built**: recents with distance and Undo on delete; a Favourite action; search results with map markers; a per-set alerts toggle on POI layers; the speed's amber and red thresholds as settings; RadarDroid/Nokia importers (§5.3) | DESIGN §8, §8.2, §8.4, §5.3 |
| N8 | **Heads-up alert notification extras** designed in DESIGN §12.2 but not built: a content intent that opens our car screen and a Mute action; the notification id is `20_000 + poi.id % 10_000`, so two POIs exactly 10,000 ids apart would share one | DESIGN §12.2 |
| N7 | **Phone app items designed but not built**: the set editor's category list, 50-POI map preview and re-import/export actions; default stage modes for new sets; a Places page; the speech record ring on the phone's Diagnostics (it is on the car's More → Alerts) | DESIGN §13 |
| N6 | **POI alerts on the driver's screen (cluster)**: designed in DESIGN §12.4 (the alert as an 8 s `Step` in the `Trip`), not built; `TripPublisher` sends the route's steps only | DESIGN §12.4 |
| N5 | **A release of this version.** Google Play internal testing and GitHub Releases still have the Google version, 0.1.0-2026-12-27. The bundle for versionCode 7 is built and not uploaded | DESIGN §13.3 |
