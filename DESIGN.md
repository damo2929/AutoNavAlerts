# AutoNavAlerts — Design

> Status: **in use**. The app is built and in testing (Appendix B); this is the specification the code must match. Any design change is made here first.
>
> **This describes the Mapbox version** (owner, 2026-12-30). The Google version it replaces, with its own copy of this document, is at commit `a844f27`. Where a dated note below tells what was seen on Google's SDK, it is kept for the reason behind a rule, and says so.

---

## 1. Goals, non-goals, decisions, prerequisites

### 1.1 Goals
- An Android Auto navigation app that can be **the navigation app on the head unit**:
  - Mapbox map, traffic, place search, route preview with alternatives, and turn-by-turn guidance with lane info, voice and the cluster/HUD.
- A **generic POI alert system**:
  - Any POI file can be imported.
  - Each import set has its own icon and spoken alert text.
  - Alerts check direction, so only POIs facing your direction of travel fire.
  - PocketGPSWorld (PGW) speed cameras are the first source, synced automatically.
- POI alerts go out **the same way as nav instructions**:
  - navigation-guidance audio that lowers the media volume
  - a navigation heads-up card
  - the cluster
- **Lives alongside media**: Android Auto's split-screen layout shows the media card next to our map, and our alerts and turn info still appear when media is full screen.
- **Uses as little power as it can** while taking the GPS at the rate the phone offers, never forcing a faster one (owner, 2026-10-24, §10.2).
- **Navigate to contacts**: drive to any postal address saved in the phone's contacts (§8.3).
- **Speed and speed limit on screen at all times**: your current speed next to the road's speed limit. The speed turns red when you're over the limit (§8.4).
- **People finder (Home Assistant)**: navigate to the live location of people tracked in your Home Assistant, such as a child or a relative living with dementia. The route updates as they move (§17).

### 1.2 Non-goals (v1)
- Full navigation UI on the phone. The phone is for settings and import only.
- Android Automotive OS (built-in car systems, as opposed to phone projection). The design doesn't rule it out but isn't aimed at it.
- Downloading whole regions or countries of map for use offline. The map and roads around the car, along the route and around its end **are** kept on the phone, so a drive goes on without signal (§19.5c; owner, 2026-12-30).
- Public Google Play publication (store listing, review, open or production tracks). Distribution is Play's **internal testing track** since 2026-10-24 (§1.3 Distribution, §13.3 "Google Play"); the ADB sideload is the developer path.
- Sharing POI data between users. Each user brings their own data, as PGW licensing requires.

### 1.3 Decisions made
| Topic | Decision | Reason |
|---|---|---|
| Build stamp | `BuildConfig.GIT_COMMIT` = `git rev-parse --short=9 HEAD`, plus `-dirty` when the working tree has changes, set at configure time with `providers.exec` (configuration-cache safe); shown as "Build <commit> (debug)" in Settings → About (owner, 2026-10-12) | So a phone can be matched to a commit |
| Diagnostics | **Two always-on debug logs** on the phone (`debug-nav.log`: route, map, navigation; `alert-debug.log`: alerts and what was done at each camera), written in **15-second batches**, plus an opt-in drive recorder (§15.5) (owner, 2026-10-12). **One switch turns all of it off and on** (owner, 2026-12-30: "diagnostics should also have an on off toggle that disable and enables diagnostics"); on to begin with | The owner's phone drops app logcat, and the first real drive left no evidence of what went wrong. Tiny by rate rules and a size cap |
| Licence | **Apache License 2.0** (`LICENSE`, `NOTICE`, SPDX header in each source file) | Open-source licence chosen by the owner. PGW data is never part of the project (§6.4). |
| Language | Kotlin only | Car App Library and the Mapbox SDKs are JVM-only. A cross-platform engine adds power drain. |
| Map/routing/search | Mapbox Navigation and Maps SDKs with each user's own token, no Google Play services (owner, 2026-12-30; §19) | To run on a degoogled phone with microG |
| POI data | Generic framework. **PGW is the only automatic source** (RSS-triggered sync). **Free and other POI files are loaded by hand only**, with no automatic fetching or URL subscriptions. | Not limited to speed cameras; you decide when third-party data changes |
| PGW format | **TomTom OV2 only** (owner, 2026-12-30; iGO dropped) | Carries direction, camera make and PGW id (§5.2, §5.2a) |
| Low bridges | PocketGPSWorld Premium POIs, one OV2 per signed height (separate files, like the cameras), downloaded only with a button; alert only when lower than the vehicle height (+3 in), same three stages as cameras (owner, 2026-11-01; §6.5) | Heights come from the file names; no new template word; a manual download means the member's login is used only when they press it |
| Charging zones | Seven of our own, built only from the outlines Transport for London and the councils publish under the Open Government Licence; no PocketGPSWorld data; one warning per zone per approach (owner, 2026-12-31; §6.6) | Mapbox has no such zones, and a zone is either wholly one source or another, never mixed. No ULEZ yet, and the app says so |
| Distribution | **Google Play internal testing track** (owner, 2026-10-24; live that day; current release versionCode 10 = `0.2.1-2026-12-31`, published with native debug symbols). Play App Signing with the **shared key** as the app signing key, so existing installs can be updated. The Mapbox version is there since 2026-12-31. Testers join by the opt-in link in docs/INSTALLATION.md once their Google account is on the tester list; no Play review. The ADB sideload (`adb install -r -i com.android.vending`, Android Auto developer mode) stays as the **developer and bench path**. Rules in §13.3 "Google Play". | Google's testing guide: Android Auto's "Unknown sources" setting "doesn't apply to apps built using the Android for Cars App Library"; such apps "must install from a trusted source such as Google Play", and the internal test track or internal app sharing do that "without going through the Google Play review process" (developer.android.com/training/cars/testing). On the owner's phone the sideloaded app runs on a head unit but is never kept in Android Auto's Customise Launcher list across a reboot (§16 row 10). |
| Phone UI | Settings, import and editing only | All driving use happens on the car screen |
| People finder | Home Assistant REST + WebSocket API, `person.*` / `device_tracker.*` entities, long-lived access token (v1) | HA already brings together the family's phone, tracker-tag and companion-app locations; no new tracking setup needed |
| GPS rate | Phone: **the rate the phone offers, never forced** (asked at 1 Hz, any faster fix it delivers accepted; owner, 2026-10-24, §10.2; was always 10 Hz from 2026-10-12). Car speed and car GPS: **the fastest rate the car can provide** (`UPDATE_RATE_FASTEST`, §10.6–10.7; owner, 2026-10-12) | Alerts fire at accurate distances and the map is always fresh; costs more battery when slow |
| **Camera direction (hard rule)** | A camera alerts only when it faces your direction of travel (§11 step 3). Never dropped, loosened or defaulted to "any direction" when the data gives one | Alerts for the other carriageway are wrong and noisy; set by the owner, 2026-10-12 |
| **Reuse classes (hard rule)** | **We reuse the classes we have as much as possible** (owner, 2026-12-30: "we reuse classes as much as possible to make clean esay maintainable code and use less memory and storage, as both resources are expensive"). Before a new class, timer, cache, copy of data or library, look in §3 for one that does the job or can be extended to; a new one says in its KDoc why none did. Two ways of doing one job are joined into one, and what nothing uses any more is taken out | Clean code that is easy to maintain, and less memory and storage. Separate code for speed limits is what made them late |
| **Car-map buttons (hard rule)** | All our on-screen buttons on the car map are on the **right-hand side only** (§8) | One control column on the right; set by the owner, 2026-10-12 |
| **Nothing dead, nothing twice on the car screen (hard rule)** | **Every element visible on the car screen must work, and no function is shown twice.** Anything that can't take a tap or has no job on Android Auto (a compass, a scale bar, an info button) is turned off or hidden (§8 step 6); one element per job so the screen estate is kept (the one cancel: Google's X on the host's travel-estimate card, owner 2026-10-13; **since 2026-10-27 our Stop X under the turn card**, the owner having moved the time and distance to the turn card and dropped the bottom card, §8); every UI change is checked on a DHU screenshot during guidance before it's called done | Two "stop" affordances with one dead was seen on 2026-10-13; set by the owner the same day ("nothing should be showing on the UI that doesn't function"; "not placing duplicate functionality on the display as the screen estate [is] to be maintained") |
| **Any car screen size** | Every position on the car map is worked out from the surface's own size, density and visible area, **never from one screen's pixels**, and holds from the smallest Android Auto screen (800×480) to the largest, taken as **1080p** (owner, 2026-12-26). The owner's cars: **MG: 10 in, 1920×720 at 240 dpi, right-hand drive** (measured from its log, 2026-12-26: rail on the right, map 12–1776 full width, 630–1776 beside the music panel, 12–618 as the small left part). **XPENG: 17 in, size in pixels not measured yet** (its first log's `Map surface W×H dpi=` line gives it). Unit-tested over every size to 1080p at 4 densities (`CarPlaceTest`), and on the bench at small, MG and large sizes (`tools/bench.sh car 1920x720@240`, TESTING U14) | Owner, 2026-12-26 ("the positions should work with any screen size as the XPENG has a 17in screen where the MG has a 10 inch"; "note today's screen size in the requirements as the MG screen") |
| **Right-hand drive is the default** | The app is made for the UK, where the driver sits on the right: **every layout is designed, unit-tested and bench-tested in right-hand drive first**, and the bench's head unit starts that way (`driverposition = right`, `tools/bench.sh car`). Left-hand drive must still work and is the second check (`BENCH_DRIVER=left`). Android Auto decides the side from the car, so the app has no setting for it and never assumes which side its map is on (§8 "The car centres itself", §15.3) | Owner, 2026-12-26 ("this is a UK aim app … all android auto instances will be RHD mode by default"), after the car sat 243 px left of the middle in the owner's right-hand-drive car |
| **The car centres itself, whatever the host reports (hard rule)** | **In free drive and with a route the car arrow is drawn in the horizontal middle of the map the host shows**, on every screen layout, and the app puts it back there by itself: it never depends on the host having sent the map's area, and it is checked on every fix, not only on a screenshot (§8 "The car centres itself") | Owner, 2026-10-27 ("add a hard check here to ensure the car is in the middle of the screen in free drive and route set") and 2026-12-24 ("its a hard requirement that it self centres regardless"), after the car sat 312 px right of the middle beside the media panel because Android Auto 18.0 had sent no area |
| **No shake on the car screen (hard rule)** | **A screen that is holding still must look still.** A template is re-sent (`invalidate()`) only when something the driver can see has changed; never on a timer for its own sake. The host animates every refresh, so an identical template re-sent once a second made the More screen's rows judder while the car was parked. Any live row (GPS, Alerts, a countdown) compares its lines first and invalidates only on a change, and a list with a live row has at most five rows, because the host slides a longer one (owner, 2026-12-24, §8); the same goes for any view of ours on the map (no redraw loops at a fixed rate with unchanged content). Checked with a burst of DHU screenshots: consecutive frames of a still screen must be identical | Seen on the bench by the owner on 2026-10-13 ("why is there a shake on the head unit"); owner: "make sure it's a hard requirement not to cause the shake" |
| **Speed-limit and camera alerts share one path (hard rule)** | **A change of speed limit is found, timed and spoken by what the camera alerts use** (owner, 2026-12-30: "ensure the alert/camera alter sharing is a hard requirement in the design"): the same GPS fixes, the same road ahead (`RoadAheadFeed`), the same distance rule (`AlertEngine.passingTriggerM`, the final alert's own: seconds at the current speed, never under 50 yd), set with the same slider (5–30 s); **the value is each one's own** (owner, 2026-12-30: "ensure speed limit change alerts have a settings menu in option"; then "I only want seconds") and the same speech queue (`NavTts`, `SpeechScheduler`). Neither gets a timer, a distance rule, a road or a voice of its own. What differs is only what is said, and that a limit is said once; a change known only later than that is said at once (§8.4a) | With separate paths the limits were late: 12 s at 70 mph against a camera's 20 s, and the slider didn't reach them |
| **British English (hard rule)** | **All wording is in British English, with no Americanisms** (owner, 2026-12-30): everything the app shows and says, the documents, comments, commit messages and release notes. Colour, centre, licence, metres, motorway; yards, never feet, for road distances (a vehicle's height is in feet and inches, as signed). Names we don't choose stay as they are: code from libraries (`Color`, `center`), "Apache License", OpenStreetMap's `highway`. The test phones are set to English (United Kingdom) with US English removed. `BritishEnglishTest` fails on an American word in the app | It is a British app for British roads |
| Tolls | **Avoided by default** (setting, §19.6) | The owner's choice |
| EV routing | None yet. Mapbox's is in private preview and is added once its free tier has it (owner, 2026-12-30; §19.6b). Google's energy-efficient routes went with Google | No supported source |
| Speed limits | Mapbox's for the road we are on, else a camera's, else "–" (§8.4, §19.6c). **No speed-limit download** (owner, 2026-12-30: "we should not have a speed limit download", "old files need to be removed too") | Mapbox gives the limit all the time, not only when over it |
| Spoken directions | **We speak the turn-by-turn directions** in **the phone's default TTS voice**, the same voice as the alerts; no voice setting (owner, 2026-10-23) | One voice for everything (§12.3) |
| Memory | Big data is streamed from disk, never held whole in RAM: zip entries are read when used (§5.2), a picked single file is copied to a temp file and OV2 and CSV are parsed from it record by record; KML and GPX (read as a whole document) are refused above 50 MB (2026-10-13), the speed-limit download spills to disk and lookups load only the tiles around the car (§8.4a) | The phone also runs the map, Android Auto and media |

### 1.4 Prerequisites
1. **A Mapbox account of the user's own**, logged in to in the phone app (§19.7a). Map, search and route use is billed to that account. **There is never a built-in or build-time token, and no fallback of any kind** (owner's rule): the app works only once the user has logged in.
   - **Where it lives:** `SettingsStore` keeps the token as a Keystore-encrypted secret; `mapboxToken()` returns it, or `null`. There is none in the manifest, in `local.properties` or in a resource, and local git hooks refuse a commit with one.
   - **Nothing of Mapbox's is touched before the token:** every entry point goes through `MapboxNav.applyToken()` first and does nothing when it returns false. Without one the car screen says to log in on the phone.
   - **The car screen follows the phone's set-up live** (owner, 2026-10-25: "head unit should not need to be reconnected to make it work"): logging in or out reaches the car session at once (`MapboxNav.accountChanged()`), so its "log in" card comes and goes with no reconnect.
2. An active PocketGPSWorld subscription.
3. A phone on the Play internal-testing list (§13.3 "Google Play"). For developer builds: a phone with Android Auto developer mode and "Unknown sources" enabled, and/or the Desktop Head Unit (DHU) on the dev machine.
4. *(People finder, optional)* A Home Assistant instance the phone can reach away from home (Nabu Casa Cloud, or your own HTTPS domain or VPN), with the people to find set up as `person` entities fed by the HA Companion app or another tracker. You create a long-lived access token for a HA user who can read those entities.
5. Dev machine (set up in phase 1):
   - Android SDK at `~/Android/Sdk`: platform **37.0** (compileSdk), build-tools 37, platform-tools, and the DHU (`extras/google/auto`).
   - No system JDK is needed. Gradle downloads JDK 21 itself through `gradle/gradle-daemon-jvm.properties` and the foojay toolchain resolver. Bytecode targets Java 17.
   - Versions: AGP 9.4.1 (built-in Kotlin), Kotlin 2.4.21, Gradle 9.8.1, Car App 1.8.0, Mapbox Navigation SDK 3.37.1 with Maps 11.37.1. minSdk 26, targetSdk 36.

---

## 2. System architecture

```mermaid
flowchart TB
  subgraph phoneui["Phone UI, Compose: MainActivity, PhoneScreens (§13)"]
    PS["Settings, POI sets, Cameras, Reports"]
  end
  subgraph work["WorkManager jobs"]
    FC["PgwFeedCheckWorker (daily RSS)"] --> SW["PgwSyncWorker (login, download, import)"]
    RSW["ReportSubmitWorker (phone Send only)"]
  end
  PS -- "file picked or shared" --> PR["PoiRepository: importers in :core, staging, atomic swap (§4.4, §5)"]
  SW -- "zip, one set per file" --> PR
  PR --> DB[("Room: AppDatabase (§4.1)")]
  subgraph loc["Location (§10)"]
    FLP["LocationManager GPS_PROVIDER, 1 Hz asked"] --> ALS["AdaptiveLocationSource"]
    CDS["CarDataSource: car speed and GPS, fastest rate"] --> ALS
    ALS -- "FixEstimator (:core): speed, heading" --> FIX["Fix"]
  end
  FIX --> AC["AlertCoordinator: 5×5 cell cache, stage resolution, RouteMatcher"]
  DB --> AC
  SLR -- "limitAt, where Mapbox has none" --> AC
  RAF["RoadAheadFeed: Mapbox's road ahead (§19.6a)"] -- "cameras on our road, limits" --> AC
  GC["GuidanceController: destination, preview, guidance, routes"] -- "route points ahead (RoutePolyline)" --> AC
  AC -- "AlertEngine (:core, §11)" --> AD["AlertDispatcher (§12)"]
  AD -- "CarAlertSink" --> NS
  AD -- "heads-up notification" --> NOTIF["Notification (CarAppExtender)"]
  AD --> TTS["NavTts + SpeechScheduler (:core, §12.3)"]
  DS["DirectionsSpeaker + GuidancePrompter (:core)"] --> TTS
  TTS --> ENG["TextToSpeech on the navigation audio channel"]
  subgraph sdk["Mapbox SDKs"]
    MN["MapboxNav: applyToken() first (§1.4), one MapboxNavigation"] --> TS["Trip session"]
    MLF["MapboxLocationFeed"] --> TS
    MV["MapView"]
  end
  FIX --> MLF
  TS -- "route progress" --> MT["MapboxTurns: NavInfo (§19.6)"]
  MT --> GC
  TS --> RAF
  GC --> DS
  GC --> TP["TripPublisher + TripMapper (§9.3, §12.4)"]
  subgraph carlib["Car App Library (androidx.car.app)"]
    CAS["NavCarAppService (navigation category)"] --> NS["NavSession"]
    NS --> SCR["Screens: HomeScreen, SearchScreen, RoutePreviewScreen, RecentsScreen, ContactsScreen, MoreScreen… (§8)"]
    NS --> MS["MapSurface: VirtualDisplay, Presentation"]
    MS --> MV
    MS --> OV["Mapbox's views: MapboxPanels (turn, trip, speed and limit, road name, buttons), CameraAlertView; LimitChangeMarker, RouteLine, ZoneLayer"]
    NS --> PML["PoiMarkerLayer (§8.1)"]
    TP -- "NavigationManager.updateTrip" --> HOST["Host: cluster, rail, travel-estimate card"]
  end
  carlib -- "Android Auto projection" --> HU["Head unit"]
  EL["EventLog, DriveRecorder (§15.5)"] -.-> AC
  EL -.-> NS
```

*Class names are the real ones in the source tree (§3). Dotted lines are diagnostics.*

**One fix, one alert, one sentence spoken** (the path every camera alert takes; threads in §2 "Threads"):

```mermaid
sequenceDiagram
  participant SRC as LocationManager or CarDataSource
  participant ALS as AdaptiveLocationSource
  participant FE as FixEstimator (core)
  participant AC as AlertCoordinator (alert thread)
  participant AE as AlertEngine (core)
  participant AD as AlertDispatcher
  participant NS as NavSession and CameraAlertView (main thread)
  participant TTS as NavTts and SpeechScheduler (core)
  SRC->>ALS: Location (phone at its own rate, car at the fastest rate)
  ALS->>FE: onFix(FixInput)
  FE-->>ALS: Estimate (speed, heading, accuracy, sources)
  ALS-->>AC: fixes flow emits Fix (conflated)
  AC->>AC: candidates from the cell cache, RouteMatcher (route or road ahead)
  AC->>AE: onFix(fix, candidates, matcher)
  AE-->>AC: AlertEvent FIRST, SECOND, PASSING, ZONE_ENTER, ZONE_EXIT or OVERSPEED
  AC->>AD: dispatch(alert, event, speak)
  AD->>NS: carSink.show(alert): banner on the map, else a heads-up notification
  AD->>TTS: speak(text, priority, poiId, kind, distance)
  TTS->>TTS: offer then next: QUEUED, REPLACED, SPOKEN, DROPPED stale, MUTED
  TTS-->>NS: records shown in More, Alerts and alert-debug.log
```


**Process model:** one APK and one process. The car service and phone UI share the same Hilt singletons (`MapboxNav`, `PoiRepository`, `AdaptiveLocationSource`, `CarDataSource`, `AlertCoordinator`, `AlertDispatcher`, `NavTts`, `GuidanceController`, `SettingsStore`, `EventLog`, `DriveRecorder`, …; the car side reaches them through `CarDeps`, since the host constructs sessions and screens). **As built (2026-10-24): there is no foreground service of our own.** No foreground service type or permission is declared either (2026-12-30: it was, and nothing used it). The Android Auto host keeps `NavCarAppService` bound for as long as the car is connected, which is what keeps location and alerts alive while the car screen is hidden behind media: `NavSession.onCreate` starts `CarDataSource`, `AlertCoordinator` (and with it `AdaptiveLocationSource`) and the drive recorder, and `onDestroy` stops them. Alerts with no car connected (phone only) are not built (README "Planned").

**Threads:** all work uses coroutines.
- `Dispatchers.IO` for Room and network.
- The engine runs on the app scope (`App.appScope`, `Dispatchers.Default`), not a dedicated thread (as built): `AlertCoordinator` collects the location source's `fixes` flow **conflated**, so fixes are handled one at a time in order and a slow fix drops the ones behind it, and the engine is guarded by one lock. The design's "one alert thread" is met by serialisation, not by a thread of its own.
- The main thread only for the Car App Library and map calls.

---

## 3. Package layout and each class's job

**Two Gradle modules**:
- **`:core`**: plain Kotlin/JVM with no Android dependencies. It holds the logic that has to be right and is easy to unit-test on the JVM: geo maths, the grid, importers, the location estimator, the PGW feed and page parsers, the alert maths, the speech policy, and the guidance prompts.
- **`:app`**: the Android parts (Car App Library, Mapbox, Room, WorkManager, Compose), which call into `:core`.

The tree below is the source tree as it is (checked against the code on 2026-12-30; the namespace stays `io.autonav.alerts`, the application ID is `uk.damiendye.autonav`, §13.3). Each line is the class's job and the section that specifies it. Every class carries the same in its KDoc.

```
app/src/main/kotlin/io/autonav/alerts/
  App.kt                      Hilt application; the app-wide coroutine scope
  alerts/
    AlertCoordinator.kt       Runs AlertEngine on every fix; 5×5 cell cache; resolves each set's stages (lead-time slider); ActiveAlert for the UI; MarkerState in one `markers` StateFlow (nearby, facingAway, verdicts, active, lastFix; the per-field flows are views of it); feeds the core AlertTraceLog (§10–12, §11.1, §15.5)
    AlertDispatcher.kt        Routes an AlertEvent: the car banner via CarAlertSink, else a navigation heads-up notification; speech via NavTts (§12, §12.1, §12.2)
    NavTts.kt                 TextToSpeech on the navigation audio channel, audio focus (duck, never pause), drives the core SpeechScheduler; alerts and directions in one voice (§12.3)
  car/
    NavCarAppService.kt       The CarAppService Android Auto binds to; navigation category; host validator; geo:/NAVIGATE intents (§9.1)
    NavSession.kt             One car session: creates MapSurface, PoiMarkerLayer, TripPublisher; starts/stops CarDataSource, AlertCoordinator and the recorder; CarAlertSink → AlertCards → banner; the screens' CarScreenHost (§8, §9)
    AlertCards.kt             Shows the alert cards one after another in step with the voice: drives the core AlertCardQueue from NavTts's callbacks and a timer (§12.1)
    CarScreenHost.kt          What the car screens read from their session: the app's singletons (CarDeps), the display units, the MapSurface and the best-known limit for a report; NavSession is the one implementation, and the screens are typed against it so their templates can be built in JVM tests (§8, §15.1)
    CarDeps.kt                The car side's handle on the Hilt singletons (sessions and screens are built by the host) (§2)
    TripMapper.kt             NavInfo → RoutingInfo, TravelEstimate, Trip; displayKey so a template is re-sent only on change (§8, §12.4)
    TurnIcons.kt              Mapbox's pictures of turns and lanes, white, for Android Auto's turn card and the cluster (§19.5a)
    TripPublisher.kt          NavigationManager.navigationStarted / updateTrip / navigationEnded from the session, whichever screen is on top (§9.3, §12.4)
    screens/HomeScreen.kt     The map: free drive or guidance; Search, capture a camera and More along the top (§8, §8.5)
    screens/SearchScreen.kt   SearchTemplate: Mapbox search as you type, recents in the empty state, contacts above the results (§8, §8.2, §8.3, §19.7)
    screens/RoutePreviewScreen.kt  Route alternatives, low bridge warning, Go; Back abandons the preview (§8, §6.5, §19.6)
    screens/LayoutProbeScreen.kt  The route planner's template, loading, opened for a moment when the host has sent no map area, so that it does (§8)
    screens/ContactsScreen.kt Contacts with a postal address, recent first; a LoadingListScreen (§8.3)
    screens/CameraTypeScreen.kt  Fixed, Mobile or Specs: a pick saves the captured camera (§8.5)
    screens/TrafficReportScreen.kt  Traffic and road reports to Mapbox, one tap each (§19.5b)
    screens/VehicleHeightScreens.kt  Asks how tall a new vehicle is, only when stopped (§6.5a)
    screens/ListScreens.kt    LoadingListScreen (a list screen loaded then re-sent once: loading, empty message, actions, optional reload on resume), MoreScreen (five rows; live GPS/Alerts rows, re-sent only on change), RouteOptionsScreen, PoiLayersScreen, AlertsRecordsScreen, RecentsScreen, PlaceDetailScreen, ConfirmScreen (§8, §8.2, §8.3a, §12.3)
    screens/CarUi.kt          Shared by the car screens: header/loading/list template helpers, row and contactRow, host alert cards (alert), icons, PlaceEntity.toDestination, the contact pick (§8, §8.3, §12.1)
  contacts/ContactsSource.kt  Contacts' postal addresses, geocoded on pick and cached (§8.3)
  data/
    AppDatabase.kt            Room database, migrations, DatabaseModule (§4.1, §11.1 MIGRATION_6_7)
    Entities.kt               PoiSetEntity, PoiCategoryEntity, PoiEntity, PlaceEntity, CameraReportEntity, ContactGeocodeEntity and their enums (§4.1)
    Daos.kt                   The DAOs for the above
    CameraListWorker.kt        (data) Update now for OpenStreetMap's cameras (§6.8) and Lufop's (§6.8a): from the button only, never while guiding
    PoiRepository.kt          Import pipeline (file, zip, PGW zip), staging and atomic swap, cell queries, `changes` flow (§4.4, §5)
    IconRepository.kt         Built-in and user icons as cached bitmaps (§7.1)
    BridgeSign.kt             Every low bridge's icon: the Highway Code's height limit sign with its height (BridgeSignPainter, §6.5b)
    CameraIcons.kt            Our camera icons: CameraType, CameraLook, CameraLooks (which icon a camera gets) and CameraIconPainter (the roundel with the limit and the type tab, drawn from the ic_cam_glyph_* vectors) (§7.1)
    StageRules.kt             The §11.1 stage checks shared by the set editor and the backup restore
  diag/
    EventLog.kt               The two 15 s-batched logs and their switch, debug-nav.log and alert-debug.log (§15.5)
    DriveRecorder.kt          Opt-in CSV of every fix and car report, for replay; rows are DriveLog.RecordedFix (§15.5)
    DiagFiles.kt              Save/Share of the logs through the FileProvider; DiagnosticsSnapshot (§15.5)
  map/
    MapSurface.kt             SurfaceCallback → VirtualDisplay → Presentation → Mapbox's MapView; the camera, the overlays' places, visible and stable areas, taps; zoom cap 17.5 (§8, §19.5)
    CameraAlertView.kt        The camera alert at the bottom of the map, Mapbox's status view (§12.1, §19.5a)
    MapboxPanels.kt           Mapbox's own views on the map: turn with lanes, trip with Stop, speed and limit, road name, and every button; one for each surface, light and dark (§19.5a)
    MapboxMarkers.kt          MarkerMap on a Mapbox map: annotation layers, changes sent as one (§19.5)
    MarkerMap.kt              What the marker code needs of a map, so its tests run without one; GeoBox (§8.1)
    RouteLine.kt              The routes on the map, coloured by traffic, with an arrow at the next turn (§19.5a)
    LimitChangeMarker.kt      The next limit change on the map (§8.4a)
    ZoneLayer.kt              The charging zones: tint, edge and road sign, from their outlines (§6.6)
    PoiMarkerLayer.kt         Markers redrawn per fix as a diff from the coordinator's MarkerState; dimmed facing-away cameras; verdicts from the engine; draws through MarkerMap (§8.1)
  nav/
    OfflineCache.kt           The map and roads ahead kept on the phone, for no signal (§19.5c)
    MapboxNav.kt              The one MapboxNavigation, created only after applyToken(); NavUnavailable, why there is no map (§1.4, §19.6)
    MapboxRoutes.kt           Route requests and each route's figures for the preview (§19.6)
    MapboxTurns.kt            Mapbox's route progress as our NavInfo, the only place its manoeuvres are read (§19.6)
    TurnByTurn.kt             NavInfo: the turn-by-turn state the turn card, cluster and spoken directions read (§19.6)
    RouteSimulator.kt         Debug Simulate: positions along a route (§15.3)
    GuidanceController.kt     Destination, preview, routes, start/stop guidance (StopReason), route points ahead; RouteView in one `route` StateFlow (the per-field flows are views of it) (§8, §19.6, §9.3)
    DirectionsSpeaker.kt      Speaks the directions via NavTts (§12.3)
    LimitAnnouncer.kt         When to announce a limit change ahead (§8.4a)
    RoadAheadFeed.kt          Mapbox's road ahead: which cameras are on our road, and limit changes (§19.6a, §19.6c)
    RouteOption.kt            What a route avoids and allows, one list for car, phone and request (§19.6)
    TrafficReport.kt          Traffic and road reports to Mapbox, as its own types (§19.5b)
    AdaptiveLocationSource.kt The phone's GPS at its own rate (phoneRequest(), the one §10.2 request), the car's GPS while fresh, the simulator on the bench → Fix via FixEstimator; EstimateMapper; LocationStats for More → GPS (§10)
    MapboxLocationFeed.kt     Hands the engine's fixes to Mapbox as its device location (§19.4)
    CarDataSource.kt          Car speed and car GPS from CarHardwareManager at UPDATE_RATE_FASTEST; listenTo(hw, executor) registers the listeners; the freshness rules in the companion (§10.6, §10.7)
  pgw/
    PgwClient.kt              PocketGPSWorld login, feed check, download, report submission over HTTPS; the site's base and feed URLs are constructor values (production: PgwConfig) so tests run it against a fake site (§6, §8.5)
    PgwWorkers.kt             PgwScheduler (daily), PgwFeedCheckWorker, PgwSyncWorker (never while guiding), PgwBridgeWorker (low bridges, buttons only, never while guiding), ReportSubmitWorker (phone Send only) (§6.2, §6.2a, §6.5, §8.5)
  phone/
    MainActivity.kt           The phone UI host; PhoneDeps, built by Hilt (§13)
    PhoneScreens.kt           The Compose screens: Settings (setup, the Mapbox and PocketGPSWorld logins, speech, backup, diagnostics, vehicle and low bridges), POIs, Cameras, Bridges, Zones, Reports (§6.5, §6.6, §13, docs/SETTINGS.md)
    PhoneUi.kt                The phone screens' shared cards, rows, text styles, chips, folds, dialogues, save-to-file launcher, the background-work button (Btn) and the IO hop (io) (§13)
    Sbom.kt                   Settings → Third-party software and data: the PocketGPSWorld data's licence, and the list of libraries the build wrote (§13 item 13)
  places/PlacesSearch.kt      Mapbox search and addresses; recents (§8, §8.2, §19.7)
  util/Background.kt          WorkManager network constraints, notification channels (`ensureChannel` with an optional channel configurator) and the `POST_NOTIFICATIONS` gate (`notifyIfAllowed`) shared by the alert heads-up, the PGW sync, the limit download and the report reminder (§6.2, §8.4a, §8.5, §12.2)
  util/Flows.kt               `StateFlow.view(f)`: a synchronous read-only view of one field of a state flow, for RouteView and MarkerState (§2)
  reports/
    CameraReportRepository.kt Cameras captured with a type, drafts, review and Send on the phone, "My reports" set (§8.5)
    DrivingState.kt           "Never while driving" guard for sending (§8.5)
  settings/
    SettingsStore.kt          DataStore of every setting; AppSettings, PgwState, SpeedSource; the one field table (DataStore key, backup name, default, clamp) that SettingsBackup iterates too (docs/SETTINGS.md, §13.4)
    SecretBox.kt              AES-GCM with an Android Keystore key, for the Mapbox token, PGW login and cookies (§6.1, §19.7a)
    MapboxAccount.kt          The user's own Mapbox login: checks and saves their token (§19.7a)
    SettingsBackup.kt         The settings backup file (§13.4)
app/src/debug/kotlin/io/autonav/alerts/bench/BenchReceiver.kt   Debug-only adb broadcast hooks for the bench, on CarDeps (TESTING.md §3)

core/src/main/kotlin/io/autonav/alerts/core/
  alerts/
    AlertEngine.kt            The alert maths: Fix, AlertPoi, AlertStage, AlertEvent, RouteMatcher; the direction hard rule applied, stages, ratchet, the open average-speed zone as one Zone holder, fire() marks a stage, emits it and feeds the zone chain; AlertKind carries each kind's speech priority and isStage (§11, §11.1, §12.3)
    AlertTrace.kt             Verdict (with its `suppressed reason=` word) and ClearReason enums; directionMismatchDeg, the one place the camera direction rule is written (§11 step 3, hard rule 1); the engine's optional diagnostic hook (§11 step 10, §8.1)
    ZoneWarnings.kt           One warning per charging zone per approach: which of a zone's events are told (§6.6)
    AlertTemplateRenderer.kt  {category} {speed} {units} {distance} {direction} templates (§7.2)
    AlertCardQueue.kt         Which alert card is on the screen and which wait: most important first, each as its words start (§12.1)
    SpeechScheduler.kt        The speech queue policy: replace, stale, never drop PASSING, record ring; the watchdog extension while the engine still speaks; Record.describe()/logLine() (§12.3)
    AlertTraceLog.kt          The engine's trace as alert-debug lines and the PASSED passage summary; TraceInfo; mismatchDeg and reasonOf delegate to directionMismatchDeg and Verdict.reason (§11 step 10, §15.5)
  contacts/ContactMatch.kt    Name matching, postcodes, geocode cache key (§8.3)
  diag/
    BatchLog.kt               One log channel's 15 s batches with a fix summary per block (§15.5)
    DriveLog.kt               The drive recorder's CSV format, read for replay (§15.5)
  geo/
    Geo.kt                    Haversine, bearings, angle differences; unit constants (mile, yard, mph⇄km/h), flat-projection metres-per-degree and point/segment distances for the road matching; cumulativeM, the distance along a point list (the route's and the road walk's measure)
    UnitsByCountry.kt         mph or km/h from the country the car is in (§13.5)
    LatLngLike.kt             A position type the app's map types can satisfy
  io/Io.kt                    skipFully, the secure XML factory, SHA-256 hex, Element.child/childText and NodeList.elements for the KML, GPX and PGW-feed DOM reads, shared by the importers, the PGW feed and the limit file (§5, §6.2, §8.3, §8.4a)
  location/FixEstimator.kt    Speed (median of 3; displacement only without hasSpeed) and heading (adaptive chord, circular EMA, GPS-bearing blend, stale guard, none when still) (§10.2, §10.6a)
  nav/
    GuidancePrompter.kt       When and what to say for a direction: prepare, now, continue (§12.3)
    RoutePolyline.kt          Route segments ahead of the car; cross-track distance (§11 step 4)
    OverlayScale.kt           How much bigger the camera alert and the speed panel are drawn on a larger screen (§12.1)
    CarPlace.kt               Where the car is drawn, one spot with and without a route, and the padding that puts it there (§8)
    MapPanel.kt               The part of the surface our map shows in: learnt only from Home with a clear map, settled when it narrows, read from the right edge until then (§8)
    CarCentreCheck.kt         Whether the car is drawn in the middle and a panel holds the visible area; CarCentreGuard says when to centre it again (§8)
    BottomRow.kt              Where the camera alert stands between the trip and the road's name (§12.1, §19.5a)
    RouteBridges.kt           The low bridges on a route, for the preview's warning (§6.5)
    RouteZones.kt             The charging zones a route goes through, for the preview and reroutes (§6.6)
    ZoneOutlines.kt           The seven charging zones, from the resource zone-outlines.txt; no PocketGPSWorld data (§6.6)
    OsmCameras.kt             (core/poi) OpenStreetMap's cameras from its query server's answer: the query, the direction of the traffic, what is left out (§6.8); for the phone's update and the tool
    LufopCameras.kt           (core/poi) Lufop's British cameras from the zip the user fetches (§6.8a)
    SuppliedPoints.kt         (core/poi) The lists that come with the app: the low bridges of Network Rail and four other public bodies (§6.5b), Network Rail's level crossings, and heritage railways' from OpenStreetMap (§6.7) OpenStreetMap's cameras too (§6.8).
    BridgeHeight.kt           (core/poi) A low bridge's height from its set name, and whether it alerts for the vehicle + safety height (§6.5)
    RoadAheadMatcher.kt       (core/alerts) Free drive's RouteMatcher over Mapbox's road ahead (§11 step 4)
    LimitSnap.kt              (core/geo) A camera's km/h limit as a real mph one, for a report (§8.5)
    NorthernIreland.kt        (core/geo) The UK's land border, for the units; the ring is the resource core/src/main/resources/io/autonav/alerts/core/geo/ni_ring.txt (§13.5)
    TapTargets.kt             Which car map button a tap belongs to: the whole box plus a margin, nearest wins (§8)
  pgw/
    PgwPages.kt               PgwConfig (every URL, field and selector), page parsing (cameras, the POI page's low bridges), PgwSubmission, PoiSelection (§6.1, §6.5, §8.5)
    PgwUpdateFeed.kt          speed-camera-rss.php → PgwRelease; version comparison (§6.2)
  poi/
    PoiModel.kt               DirectionType, SpeedUnit, ZoneRole, ImportRow, RowError, ImportResult (§4.1, §5.1)
    Grid.kt                   0.01° grid cells and neighbourhoods (§4.3)
    importers/PgwOv2.kt           PGW's OV2 download: direction and limit from each entry's name (§5.2a)
    importers/OtherImporters.kt   FormatSniffer, KmlImporter, GpxImporter, Ov2Importer, CsvImporter, CsvProfile; dirTypeOf (the one bearing→DirectionType rule for every importer), ImportCollector/collectImport (§5.3–5.7)
    importers/ZipEntries.kt       Zip reading via the central directory; LazyBytes, with LazyBytes.select for a lazily keyed subset (§5.8)
```

Not in the code (designed only, §17–18 and README "Planned"): the Home Assistant people finder, EV chargers, Google Maps history imports, a phone "Send to car" target, phone-only background alerts.

---

## 4. Data model

### 4.1 Room entities

```mermaid
erDiagram
  PoiSetEntity ||--o{ PoiCategoryEntity : "has"
  PoiSetEntity ||--o{ PoiEntity : "has, cascade delete"
  PoiCategoryEntity |o--o{ PoiEntity : "classifies"
  CameraReportEntity }o--o| PoiEntity : "relatedPoiId hides, localPoiId is the My reports copy"
  PoiSetEntity {
    long id PK
    string name
    enum source "PGW, PGW_PENDING, REPORT, FILE"
    string format
    bool showOnMap
    bool alertsEnabled
    bool soundEnabled
    string defaultIconId
    string firstTemplate
    string secondTemplate
    string passingTemplate
    StageCols first "enabled, mode, metres, seconds"
    StageCols second
    enum state "ACTIVE or STAGING"
    long replacesSetId "the set this staging set replaces"
    string version
  }
  PoiCategoryEntity {
    long id PK
    long setId FK
    string sourceCode "e.g. OV2 name code"
    string iconId "override, nullable"
    string templates "per-stage overrides, nullable"
    bool alertsEnabled
    enum zoneRole "NONE, START, END, POINT"
  }
  PoiEntity {
    long id PK
    long setId FK
    long categoryId FK
    double lat
    double lon
    int speedLimit "in speedUnit"
    enum directionType "ANY, ONE_WAY, BOTH"
    float bearing "degrees true, nullable"
    long gridCell "0.01 degree cell"
    bool hiddenByReport
  }
  PlaceEntity {
    long id PK
    string placeId
    enum kind "RECENT or FAVOURITE"
    long lastUsedAt
  }
  CameraReportEntity {
    long id PK
    enum kind
    double lat
    double lon
    float heading
    int speedLimit
    enum status "DRAFT, QUEUED, SENT, FAILED"
    string audioPath
    string transcription
  }
  ContactGeocodeEntity {
    string addressHash PK
    double lat
    double lon
    long updatedAt
  }
```

*Columns from `data/Entities.kt`; the per-stage settings (`StageCols`) and the meaning of `bearing` are in the tables below.*

```kotlin
// The Room entities exactly as declared in app/src/main/kotlin/io/autonav/alerts/data/Entities.kt (comments stripped; regenerated 2026-10-24).
// Column meanings, units and which importer fills each one are in that file's KDoc.
enum class PoiSourceType { PGW, PGW_PENDING, FILE, REPORT, CAMERA_FILE }
enum class SetState { ACTIVE, STAGING }
data class StageCols(
    val enabled: Boolean,
    val mode: DistanceMode,
    val metres: Int,
    val seconds: Int?,
)
@Entity(tableName = "poi_set")
data class PoiSetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val source: PoiSourceType,
    val format: String,
    val enabled: Boolean = true,
    val showOnMap: Boolean = true,
    val alertsEnabled: Boolean = true,
    val soundEnabled: Boolean = true,
    val defaultIconId: String,
    val firstTemplate: String,
    val secondTemplate: String,
    val passingTemplate: String,
    @Embedded(prefix = "a1_") val firstAlert: StageCols,
    @Embedded(prefix = "a2_") val secondAlert: StageCols,
    val minZoom: Float = 11f,
    val state: SetState = SetState.ACTIVE,
    val replacesSetId: Long? = null,
    val poiCount: Int = 0,
    val version: String? = null,
    val lastUpdated: Long,
)
@Entity(
    tableName = "poi_category",
    foreignKeys = [ForeignKey(entity = PoiSetEntity::class, parentColumns = ["id"], childColumns = ["setId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("setId"), Index(value = ["setId", "sourceCode"], unique = true)],
)
data class PoiCategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val setId: Long,
    val sourceCode: String,
    val name: String,
    val iconId: String? = null,
    val firstTemplate: String? = null,
    val secondTemplate: String? = null,
    val passingTemplate: String? = null,
    val alertsEnabled: Boolean = true,
    val soundEnabled: Boolean? = null,
    val zoneRole: ZoneRole = ZoneRole.NONE,
)
@Entity(
    tableName = "poi",
    foreignKeys = [ForeignKey(entity = PoiSetEntity::class, parentColumns = ["id"], childColumns = ["setId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["setId", "gridCell"]), Index("gridCell"), Index("categoryId")],
)
data class PoiEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val setId: Long,
    val categoryId: Long?,
    val lat: Double,
    val lon: Double,
    val name: String?,
    val speedLimit: Int?,
    val speedUnit: SpeedUnit?,
    val directionType: DirectionType,
    val bearing: Float?,
    val gridCell: Long,
    val hiddenByReport: Boolean = false,
    @ColumnInfo(defaultValue = "NULL") val expiresAt: Long? = null,
    @ColumnInfo(defaultValue = "NULL") val sourceId: String? = null,
)
enum class PlaceKind { RECENT, FAVOURITE }
@Entity(tableName = "place", indices = [Index("lastUsedAt")])
data class PlaceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val placeId: String?,
    val name: String,
    val address: String?,
    val lat: Double,
    val lon: Double,
    val kind: PlaceKind = PlaceKind.RECENT,
    val lastUsedAt: Long,
    val useCount: Int = 1,
)
enum class ReportKind { UNSPECIFIED, MOBILE_SEEN, NEW_FIXED, NEW_AVERAGE, NEW_RED_LIGHT, NEW_RED_LIGHT_SPEED, CAMERA_GONE, WRONG_LIMIT, WRONG_DIRECTION, WRONG_TYPE }
enum class LimitSource { CAMERA, NONE, USER }
enum class ReportStatus { DRAFT, QUEUED, SENDING, SENT, FAILED, DISCARDED }
@Entity(tableName = "camera_report", indices = [Index("status")])
data class CameraReportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: ReportKind,
    val lat: Double,
    val lon: Double,
    val heading: Float?,
    val speedMps: Float?,
    val accuracyM: Float?,
    val road: String?,
    val speedLimit: Int?,
    val directionType: DirectionType,
    val relatedPoiId: Long?,
    val comment: String?,
    val createdAt: Long,
    val status: ReportStatus,
    val lastError: String? = null,
    val audioPath: String? = null,
    val limitSource: LimitSource = LimitSource.NONE,
    val localPoiId: Long? = null,
    val transcription: String? = null,
)
@Entity(tableName = "contact_geocode")
data class ContactGeocodeEntity(
    @PrimaryKey val key: String,
    val placeId: String?,
    val lat: Double,
    val lon: Double,
    val formattedAddress: String?,
    val updatedAt: Long,
)
```

**Meaning of `bearing`:** the direction of travel the POI applies to, in degrees clockwise from true north. A camera facing north-bound traffic has bearing ≈ 0, whichever way the camera itself points. Each importer converts to this meaning (§5).

### 4.2 Icon and template resolution
For an alert or marker about POI *p* in set *s* with category *c*:

```
icon     = p.iconOverride     ?: c?.iconId        ?: s.defaultIconId
template = p.alertOverride    ?: c?.alertTemplate ?: s.defaultAlertTemplate   // 2nd/passing templates use the same order
alertsOn = s.enabled && s.alertsEnabled && (c?.alertsEnabled ?: true)
soundOn  = alertsOn && (c?.soundEnabled ?: s.soundEnabled) && !globalMute && !setMute
stage1   = c?.firstAlert  ?: s.firstAlert
stage2   = c?.secondAlert ?: s.secondAlert
passing  = soundOn          // passing alert 5 s ahead (≥ 50 yd): compulsory whenever sound is on, and has no settings (§11.1)
```

### 4.3 Grid-cell scheme
- Cell size is **0.01°** of latitude by 0.01° of longitude. That's about 1.11 km north–south everywhere, and about 0.69 km east–west at 52°N (UK).
- `row = floor((lat + 90) / 0.01)`, `col = floor((lon + 180) / 0.01)`, `gridCell = row * 36_000 + col`. This fits in a Long and has no collisions.
- **Viewport query**: list the cells covering the visible bounds. If there are more than 400 cells (zoomed out), skip the query; `minZoom` usually prevents this anyway. Then `SELECT … WHERE gridCell IN (:cells) AND setId IN (:enabledSets)`.
- **Alert cache**: `AlertCoordinator` holds the block of cells around the vehicle that covers the engine's reach, the larger of the 3 km lookahead and the 5 km zone gap: `Grid.reachCells(lat, 5 km)` gives about ±5 cells N–S and ±8 E–W in the UK (11×17). It was a 5×5 block (±2.2 km N–S, ±1.3 km E–W) until 2026-10-13, which ended zones early when the next SPECS camera was over ~1.3 km away and fired the 1st alert late at long lead times (code review). An invalidation (data changed, lead time changed) that lands during a reload is never undone by it (a generation counter). It reloads only when the vehicle moves into a new cell, and the reload runs on IO in the background. The engine's per-fix work never touches Room.
  - Fixes are handled one at a time with `conflate()` (a fix arriving meanwhile replaces any waiting one), never `collectLatest`: with a fast GPS the next fix would cancel a reload half-way. The cell is marked loaded only after the new POIs are in, so an interrupted reload is retried on the next fix.
  - Per fix there's no DataStore read (the latest settings are kept by their collector) and no list copy: the engine's candidate list is built once per reload and only rebuilt per fix while a set is muted or a report is being kept quiet.

### 4.4 Staging and atomic swap
1. Import creates a `PoiSet(state = STAGING, replacesSetId = old?)` and streams rows into it in batches of 2,000 in a single transaction per batch.
2. On success, one transaction does the swap:
   - Copy the user's icon and template customisations from the old set's categories to the new ones, matched on `sourceCode`. Copy set-level settings too.
   - Delete the old set, which cascades to its POIs.
   - Mark the new set ACTIVE.
3. On failure the staging set is deleted, and the old set is never touched.
4. At startup, any leftover STAGING sets are deleted.
5. After the swap, `PoiRepository.changes` emits; `AlertCoordinator` drops its cell cache and `PoiMarkerLayer` reloads.

```mermaid
flowchart LR
  A["Importer rows (ImportResult)"] --> B["PoiSetEntity state STAGING, replacesSetId = old set"]
  B --> C["Rows in chunks of 2,000, one transaction each"]
  C --> D{"ImportResult.failed? (over 20% bad rows, or none good)"}
  D -- yes --> E["Delete the staging set. The old set is never touched"]
  D -- no --> F["One transaction: copy icon and template choices by sourceCode, delete the old set (cascade), mark the new set ACTIVE"]
  F --> G["PoiRepository.changes emits"]
  G --> H["AlertCoordinator cache invalidated; PoiMarkerLayer reloads"]
```


---

## 5. POI importer spec

**No set name is asked for on import.** Names come from what's loaded: a single file is named after the file, and a **zip becomes one set per POI file inside it (never merged)**, each named after its file and using the zip's matching `.bmp`/`.png` as its icon. Re-importing a zip updates its sets, matched by **zip name and file name** (2026-10-13; by file name alone, a second zip with a file of the same name replaced the first zip's set). Two files with the same name in different folders of one zip both become sets (the later keeps its folder path), and a PGW download with two regions keeps each region's file of a type apart. Sets can be renamed in the set editor.

**Free and third-party POI files are loaded by hand only.** You pick a file on the phone, through the Storage Access Framework or by sharing a file to the app. There's **no automatic download, scheduled refresh or URL subscription** for any source other than PGW (§6). Updating a free set means re-importing it by hand (§13 → set detail → **Re-import**), which keeps your icon, template and alert settings (§4.4).

```mermaid
flowchart TB
  U["Phone: file picked (SAF) or shared to the app"] --> IF["PoiRepository.importFile"]
  W["PgwSyncWorker: the downloaded zip"] --> IP["PoiRepository.importPgwZip"]
  IF --> Q{"zip?"}
  Q -- yes --> ZE["ZipEntries.read (central directory): every POI file inside becomes its own set, never merged; a matching .bmp or .png is its icon"]
  Q -- no --> SN
  IP --> ZE
  ZE --> SN["FormatSniffer.detect(name, first bytes)"]
  SN --> IM["PgwOv2, Ov2Importer, KmlImporter, GpxImporter or CsvImporter (CsvProfile)"]
  IM --> IR["ImportResult: rows, errors, failed"]
  IR --> ST["Staging set, chunks of 2,000, atomic swap (§4.4)"]
```

### 5.1 Common interface
```kotlin
interface PoiImporter {
  val format: PoiFormat
  fun sniff(head: ByteArray, fileName: String): Boolean   // auto-detect
  suspend fun import(input: InputStream, ctx: ImportContext): Flow<ImportRow>
}
data class ImportRow(val lat: Double, val lon: Double, val name: String?, val categoryCode: String?,
                     val speed: Int?, val speedUnit: SpeedUnit?, val dirType: DirectionType,
                     val bearing: Float?, val extra: Map<String, String>)
```
- `PoiRepository.importFile` handles the shared steps:
  - unzipping and choosing the files inside
  - character set detection (UTF-8 first, then Windows-1252)
  - validation: lat −90..90, lon −180..180, and not (0,0)
  - batching, progress reporting and staging
  - an error report: counts of good rows, skipped rows and why, and the first 20 bad lines
- An import **fails as a whole** if more than 20% of rows are bad or there are no good rows. Otherwise it succeeds with warnings.

### 5.2 PocketGPSWorld downloads: common rules (iGO support dropped)
**iGO is no longer supported** (owner, 2026-12-30: "drop igo support for camera imports"). The one PocketGPSWorld camera download is TomTom OV2 (§5.2a): the same cameras, plus their make and PGW id. The cost: OV2 gives direction as one of eight compass points (within 22.5° of iGO's exact degrees for 98% of cameras), well inside the 45° rule for most but less exact. The Download format choice, the iGO importer and its type codes are gone.
- **An iGO file is refused, with the reason**, on both import buttons and inside a zip: "iGO camera files are no longer supported. Use the TomTom OV2 version." It is known by its header, `X,Y,Type,Speed,DirType,Direction`. It must never fall through to the CSV importer, where its cameras could lose their direction (§1.3, §11 step 3; hard rule 1).
- An old settings backup's download choice is ignored.
- PGW sets that a new download no longer has are removed, but only once at least one file came in.
- `PgwSyncWorker.IMPORT_LAYOUT` forces a re-download when the import logic changes.

**Every PGW download:**
- **`Release.txt`** (`Version 24.101 (07 Oct 26)`) is the installed-version source of truth, cross-checked against the RSS feed (§6.2). `Licence.txt` and `_Need_Help.htm` are not imported.
- **Reading the zip**: PGW's zips must be read through the zip's **central directory** (`java.util.zip.ZipFile`, `ZipEntries.kt`). Java's streaming `ZipInputStream` stops after the first entry (`_Need_Help.htm`) and never sees the camera files. Found on the first real sync, 2026-10-11.
- **Never all in memory**: `ZipEntries.read(file)` returns a closeable map whose values are read from the zip on disk **when used** and not kept, so icons, readmes and other camera files never sit in RAM together. A nested zip is streamed to a temp file. A file picked on the phone is streamed to a temp file first (not read into memory), and the import dialogue's list of files in a zip comes from the zip's directory alone (`ZipEntries.names`), without inflating anything. Each entry is capped at 200 MB inflated.
- **Watermark**: each file carries a copyright entry with a position. The importer **must skip it**, quietly.
- **Direction** is the heading of the traffic the camera enforces (PGW's own form calls it "Direction of Travel"), which is our `bearing` (§4.1). Nothing is inverted.
- **pMobile set**: imported as a **separate PoiSet** "PGW pending mobile sites", alerts **on by default** (owner, 2026-10-23: "turn pending mobile alerts on by default", after a pending site passed silently on the bench) and a lighter "P" icon. PGW says these sites "have not been checked for accuracy", so they may give the odd false alert; being a separate set, they can be turned off in Camera sets. The direction rule (§11 step 3) and the mobile 100 m side allowance apply as to every camera. Until then they were off by default, so DB v9 (`MIGRATION_8_9`) turns alerts on for every existing `PGW_PENDING` set once; a sync keeps each set's switches after that.
- **Fixtures**: PGW's licence forbids copying the data and each download is **watermarked to the member**, so **no real PGW data goes into the repo or tests**. The fixtures are made up and copy the structure only.

### 5.2a TomTom OV2 from PGW (default download)
The only camera download (iGO dropped 2026-12-30, §5.2): TomTom OV2 → "UK – Speed Zoned Complete", **package 1**, `System=TomTom OV2`. The other OV2 package, "consolidated by type", is package 2.

- **Files**: one per type and speed, e.g. `pocketgps_uk_gatso_30.ov2`, `…_gatso_var.ov2`, `…_gatso_tba.ov2`, `…_redlight.ov2`, `…_specs_50.ov2`, `…_pmobile_70.ov2`. There's also a `.bmp` icon per file, which is ignored.
- **Every file becomes its own set. Files are never merged** (owner's rule). For example `gatso_30` → "PGW fixed cameras · 30 mph", `specs_var` → "PGW average speed cameras (SPECS) · variable limit", `redlight` → "PGW red light cameras".
  - v24.101 has **33 files / 33 sets**.
  - Each set keeps its own icon, alerts and sound across syncs, matched by file stem.
- **Icons supplied in the download are used.** Each file's `pocketgps_uk_<stem>_X2.bmp` (44 px, otherwise the 22 px `.bmp`) becomes that set's icon (`user:pgw_<stem>`), and category icons don't override it.
  - A sync refreshes a set's icon unless the user chose their own.
  - **No icon credit or licence in the app** (owner, 2026-10-25: "remove icon copy rights as now we are using our own or customer is supplying them"): the camera icons drawn by default are our own (§7.1), and a download's bitmaps are the user's own copy, fetched with their own login and shown only when they choose "From the download". So the app no longer saves the download's icon licence file, and neither the set editor nor Settings → About shows a credit or a "Show icon licence" button. (Before: the `_X2` icons' licence text was saved beside them and credited in both places.) A licence file left by an older version stays in the app's private storage, unused.
- **Plain OV2 has no direction field, but PGW encodes it in each entry's name**: `<compass>-[R-][t]<TYPE>:<pgwId>[@<mph>]`, e.g. `E-R-MONITRON:3209@30`.
  - **compass** (N, NE, … NW) is the direction of travel. It's within 22.5° of iGO's exact degrees for 98% of cameras. It's missing for 49 entries, mostly pending mobiles, which are treated as ANY.
  - **`R-`** means reversible (BOTH). It matches iGO DirType 2 for 3,955 of 3,958 cameras.
  - **`t`** means a temporary (roadworks) camera.
  - **TYPE** is one of GATSO, MONITRON, TRUVELO, **REDSPEED** (316 entries: red light + speed, with that icon), REDLIGHT, SPECS, MOBILE, pMOBILE.
  - **pgwId** is stored as `poi.sourceId` and sent as `idCam` when reporting a known camera (Action 2/3/4, §8.5).
  - **@mph**: `@0` means variable; a missing speed means it's still to be confirmed.
  - The copyright watermark entry in each file is skipped.
- Verified on v24.101: **19,826 cameras**, identical to iGO.
- The parser is `PgwOv2.kt` in `:core`, with tests and an optional `PGW_OV2_ZIP` real-file check.

### 5.3 RadarDroid TXT / Nokia SpeedCam TXT (designed, not built: no importer and no `PoiFormat` value exist as of 2026-10-24; Appendix B)
- Similar layouts, with the exact columns confirmed from a sample file. *Not built.* `CsvImporter` with its columns set by hand reads them meanwhile.

### 5.4 KML (NDrive or generic)
- Stream-parse with XmlPullParser.
- Each `Placemark/Point/coordinates` gives lon,lat. The name comes from `<name>`. The category is the enclosing `<Folder><name>`, or the `styleUrl` if there's no folder.
- Bearing, if present, comes from `<ExtendedData><Data name="heading|bearing|direction">` or `<Style><IconStyle><heading>`. With a bearing, the direction type is ONE_WAY unless an extended `dirtype` or "both" in the description says otherwise. With no bearing it's ANY.
- Speed comes from extended data `speed`, or a regex on the name or description: `(\d{2,3})\s*(mph|km/?h)?`.

### 5.5 GPX
- Each `<wpt lat lon>` gives one POI. The name comes from `<name>` and the category from `<type>`, or else `<sym>`.
- Bearing from `<course>` (GPX 1.0) or `<extensions>` keys `course|heading|bearing`. Speed is regex-matched as in KML.

### 5.6 TomTom OV2 (binary, no direction)
- Records are read until the end of the file:
  - **type 2** (POI): `int32 len, int32 lon×100000, int32 lat×100000, zero-terminated name`
  - **type 1** (skipper): always **21 bytes**: `int32 blockSize, int32 east, int32 north, int32 west, int32 south`. `blockSize` is the size of the block of records the skipper covers (a bounding box TomTom uses to skip whole areas), **not** the record's own length, so the reader steps over the 16 bytes after the header and goes on reading the records inside the block. (Bench, 2026-10-25: PGW's free tram, metro and clean-air-zone zip has a skipper at the start of every file covering the whole file; read "by its length" every file came out empty, "Import failed: 0 bad rows out of 0", 22 of 22 files.) A skipper cut short by the end of the file stops reading quietly.
  - **type 0** (deleted): skipped
- All values are little-endian.
- The direction type is always ANY. Speed is regex-matched from the name, for example `[SPECS] 50`: a standalone 2–3 digit number, **never part of a road or junction number** ("M25", "J10", "A303" aren't limits; 2026-10-13), and one with a unit wins over a bare one. The same rule applies to KML and GPX names; a KML `speed` of 0 or less is no limit.
- **Type 3** records (`name\0id\0extra\0`) use the first field as the name. A POI record shorter than 13 bytes is a row error, not a crash. The file is read as a stream, record by record.

### 5.7 Generic CSV (wizard)
- The phone wizard:
  1. Pick the file.
  2. Auto-detect the delimiter (`,` `;` tab `|`) and whether there's a header.
  3. Show the first 10 rows in a table.
  4. Choose a column from a dropdown for each field (lat, lon required; name, speed, bearing, direction type, category optional).
  5. Map direction-type values, with presets: `0/1/2`, `any/one/both`, `A/O/B`.
  6. Choose the speed unit.
  7. Live preview of 5 parsed POIs with their direction arrows.
  8. Save as a `CsvMappingProfile`, which can be reused on re-imports.
- With a bearing column and no direction-type column, the direction type defaults to ONE_WAY. With neither, it's ANY.

### 5.8 Zip handling
- As built, `ZipEntries` (core) reads the zip through its central directory and **every POI file inside becomes its own set, never merged** (hard rule 9; §5 above). There is no picker and no merge option.
- For PGW, the expected file name pattern lives in `PgwConfig`.
- Zip-slip protection: entries are never written outside a temp directory. Total unpacked size is capped at 200 MB.

---

## 6. PGW sync

### 6.1 Flow
```mermaid
sequenceDiagram
  participant SCH as PgwScheduler (daily)
  participant FCW as PgwFeedCheckWorker
  participant CL as PgwClient
  participant SW as PgwSyncWorker
  participant GC as GuidanceController
  participant PR as PoiRepository
  SCH->>FCW: daily, conditional GET
  FCW->>CL: checkFeed(etag, lastModified)
  CL-->>FCW: PgwUpdateFeed.newest, a PgwRelease
  alt newer than installedVersion, or Sync now / Force re-download
    FCW->>SW: enqueue (any network, battery not low, KEEP)
    SW->>GC: guiding?
    GC-->>SW: yes, Result.retry (never a swap mid-journey, §6.2)
    SW->>CL: login only if PgwPages.loginState says the session is gone
    SW->>CL: download(): POST DownloadPackage, PgwPages.findZipLink, GET the zip to cacheDir
    SW->>PR: importPgwZip(zip, version): one set per file, staging, swap (§4.4, §5.2a)
    SW->>SW: save installedVersion, lastSyncAt and the result, post a quiet notification, delete the zip
  end
```

0. **Update check (RSS)**: `PgwUpdateFeed` reads `https://www.pocketgpsworld.com/speed-camera-rss.php` (§6.2). The download in steps 1–4 only runs when the feed shows a **newer database version** than the one installed, or when you press **Sync now** or **Force re-download**.
1. `SettingsStore`, through `SecretBox`: the username and password are encrypted with AES-GCM, using a key in the Android Keystore with no user authentication required, so it works in the background. The encrypted data is kept in DataStore.
2. `PgwClient`, using OkHttp with an in-memory cookie jar, a 30 s timeout and a User-Agent naming the app:
   1. **Login**: checked on 2026-10-11. The site is PHP-Nuke. A plain form POST to `https://www.pocketgpsworld.com/modules.php?name=Your_Account` (`application/x-www-form-urlencoded`) with:
      `username=<u>&user_password=<p>&op=login&redirect=&mode=&f=&t=`
      - There's **no CSRF token and no captcha** on the login form. Its hidden fields are empty constants.
      - A login counts as successful if a session cookie is set and the response contains "logout" / "My Account" and **not** the `user_password` field.
      - The session cookie's name and how long it lasts are recorded in phase 1. The cookie jar is persisted in encrypted storage so a weekly sync can usually skip logging in. If any request gets the login form back, the app logs in again once and retries.
   2. **Generate the download**: POST to `modules.php?name=Cameras` with
      `op=DownloadPackage&idPackage=<package>&getPmob=yes&getFrance=no&getSwiss=no` (`idPackage` is 1, the OV2 download, §5.2a)
      - These are the same fields the site's own **"Download Same Format (Current Version)"** button sends.
      - `System=TomTom OV2` and `voicePack=noVoice` are only used on the page to fill the package list. They're sent anyway to match the browser.
      - Other regions use the `idPackage` values found: EUR 155, AUS/NZ 156, AFRICA 157, USA 158, ASIA 159, CANADA 193, plus the "consolidated by type" variants 288–294. A region picker in the phone app is left to v2.
   3. **Find the link**: the response contains a link matching `/temp/users/pgpsw-speed-cams-<random>-(24-101).zip`, which includes the version, for example `pgpsw-speed-cams-tETDF-(24-101).zip`. The random part is new for every request, so no cache can hold an older one (checked 2026-12-31: every one a `MISS`; the site's own button takes the same two steps, so there is no direct reply as for the POIs, §6.5 step 3). The version in the file name is checked against the RSS release.
   4. **Download**: GET the temp URL. **No cookie is needed**: it was fetched without authentication and returned `200 application/zip`, 216 KB. It's streamed to `cacheDir/pgw-<millis>.zip` (as built) with checks on Content-Type `application/zip`, a size over 50 KB, and that the expected entries are inside. The zip is **deleted after import**.
3. `PoiRepository.importPgwZip` runs the OV2 importer into staging and swaps it in (§4.4). On a re-sync, existing categories keep the user's icon and template choices.
4. Save `lastSyncAt`, `lastSyncResult`, `poiCount` and **`installedVersion`** (from the feed item that triggered the sync). Post a quiet notification with the result, including the feed's own summary, for example "PGW database updated to 24.101: 20 static and mobile cameras added/removed/modified across the databases (12,345 cameras)".

- **Speed and load**: one login (if needed), one POST and one GET of about 220 KB, about once a week.

All URLs, form field names and selectors live in **`PgwConfig`** (a single Kotlin object). The first real login session is used to fill it in.

### 6.2 Update detection and scheduling (RSS feed)
- **The feed** (`speed-camera-rss.php`, RSS 2.0, public, no login needed):
  - Channel: "PocketGPSWorld.com Speed Camera database updates".
  - One `<item>` per database release:
    - `<title>`: version and date, for example `version 24.101:07 Oct 26`
    - `<description>`: a summary of changes, for example "This release sees 20 static and mobile speed cameras added/removed/modified…"
    - `<link>`: the cameras page
  - **The feed has no camera data at all**: no coordinates, types, limits, directions, or per-camera added/removed lists. It's only used to detect a release, and the cameras still come from the logged-in download (§6.1).
  - New releases come out roughly weekly.
- **`PgwUpdateFeed`**: a small XmlPullParser reader.
  - Parses each item into `PgwRelease(version: String, major: Int, minor: Int, date: LocalDate?, summary: String, guid/link)`.
  - The version comes from the regex `version\s+(\d+)\.(\d+)`. The date comes from the part after the colon (`dd MMM yy`, English locale).
  - The newest release is the one with the highest (major, minor). The feed's order isn't relied on.
  - If parsing fails, the whole item's hash is used as the version key, so any change counts as a new release.
- **`PgwFeedCheckWorker`**: a periodic WorkManager job running **every 24 h** (flex 4 h) that needs any network connection. The feed is tiny, so mobile data is fine.
  - It does a conditional GET: `If-None-Match` with the stored `ETag` and `If-Modified-Since` with the stored `Last-Modified`. Most checks get a **304** reply and cost almost nothing.
  - When the newest version is greater than `installedVersion`: save `pendingRelease`, then queue a one-time **`PgwSyncWorker`** straight away (constraints: **any network connection**, battery not low, unique-work policy KEEP).
  - The whole update is about 220 KB, so it runs on mobile data too, and the new database arrives within minutes of the release. An optional **Wi-Fi only** setting (off by default) can hold it back.
  - First run, with no installed version: queue a sync right away.
- **Safety net**: `PgwSyncWorker` also runs if no sync has succeeded in **14 days**, even if the feed hasn't changed. This covers a feed that has stopped updating or a missed item.
- **Backoff**: the feed check retries with backoff on network errors, capped at the next periodic run. The download uses exponential backoff from 1 h, up to 3 attempts. After that `pendingRelease` is kept and retried on the next feed check.
- **Sync now** checks the feed and, if a newer version exists, downloads it. **Force re-download** downloads without checking the version. Both only need a network connection.
- The phone's PGW screen shows: the installed version and date, the latest version in the feed with its summary, the last feed check, and the last download result.
- **No POIs are updated while navigating** (owner, 2026-12-31: "none of the POI's are to update [while] navigating"): cameras, low bridges and files imported by hand. Each download checks for a route when it starts **and again before anything is stored**, so a route begun during the download changes nothing; the cameras try again by themselves, a button says why. **Import file** is disabled during a route. The driver's own camera report still shows at once (§8.5).
- **While driving** (as built): `PgwSyncWorker` returns `Result.retry()` at the start while guidance is running, so the whole job, download included, waits for guidance to end; the design's finer split (download and staging in the background, only the **swap** held back until guidance ends or the car disconnects, so the cameras don't change mid-journey. If nothing is being guided, the swap happens straight away.

### 6.2a Fully automatic update (no user action)
When the feed shows a new release, the app does the whole update **by itself**, with no prompt, no tap and no browser:

```
PgwFeedCheckWorker (daily, conditional GET)
  └─ new version > installedVersion?
       └─ PgwSyncWorker (queued at once, any network)
            1. Load the saved cookie jar → GET Cameras page; still logged in?
               └─ no → log in with the saved credentials (Keystore, §6.1 step 1), once
            2. POST op=DownloadPackage (idPackage=1, getPmob=yes) → find the temp zip link
            3. GET the zip (no cookie needed) → check it → Release.txt version == feed version?
            4. Import into staging (sc + pMobile sets) → swap now, or after the drive
            5. installedVersion = new version; quiet notification with the release summary
```

- Credentials are entered **once**, in the phone app's PGW account screen, and then used without asking for every update. They're only sent to `www.pocketgpsworld.com` over HTTPS.
- **You're only asked to do something** when it can't be done automatically: wrong password or an expired subscription (`AUTH_FAILED` or no download link on the page), or a site change (`PARSE_FAILED`). Each gets one notification with a "Fix" action that opens the PGW account screen. Until then the old data stays in use.
- **Expired subscription**: if you're logged in but the download page has no package form or link, the status is `SUBSCRIPTION_REQUIRED` and you're notified once.

### 6.3 Failure handling
| Failure | Behaviour |
|---|---|
| Wrong credentials | Mark `AUTH_FAILED` and stop scheduling until the credentials are re-entered; notify once |
| Site layout changed (selectors miss) | `PARSE_FAILED`; keep the old data; as built the status line on the Cameras tab says so (no notification yet, and the AUTH_FAILED / subscription notifications have no "Fix" action) |
| Captcha / 2FA detected | Same as above, plus a "Log in via browser" hint |
| Network/timeout | Retry with backoff |
| RSS feed unreachable / changed format | The feed check fails quietly. The 14-day safety net still syncs. Diagnostics show "Update feed: last OK N days ago" |
| Feed shows a new version but the download has the same content | Accepted as done: `installedVersion` is updated, and the swap is skipped if the content hash matches |
| Import fails validation | Staging set discarded; old data kept |

### 6.4 Terms-of-use risk
PGW's terms may forbid automated downloads. To limit the risk:
- The app logs in only as the user, and **only when the public RSS feed shows a new release** (about weekly), or at most every 14 days. It never redistributes the data.
- The daily feed check is an anonymous conditional GET of a public feed that PGW provides for update notifications.
- Auto-sync can be switched off, and manual import is always available.

- **What the licence covers** (owner, 2026-10-25: "only speed camera POI data is licenced", "the POIs in POIs (2).zip are public domain"): the licence is on PGW's **speed-camera** data. Their free extra POI files (tram and metro stops, level crossings: the `*_PGPSW.ov2` files a user downloads and imports by hand) are public domain. **Corrected 2026-12-30:** the clean air, low emission and congestion charge zone files are **Premium** (owner; PGW's forum says the same) and are treated as licensed data (§6.6). Test data stays **made up** all the same (owner's choice the same day): `Ov2Samples` in `core/src/testFixtures` builds OV2 files with the real files' structure (§5.6 skippers) from invented names and places, and the real zip is only read by a local check through `OV2_POI_ZIP`, never committed. The download's `.bmp` icons are not covered by this and stay out of the repo.

- **What the licence says** (`Licence.txt` in each download):
  - The data is licensed for **individual use**.
  - It may not be "copied, redistributed… incorporated… in any application… without prior written authorisation".
  - It may not be stored "on any platform accessible to anyone apart from the purchaser".
  - Each download is **watermarked** so it can be traced to the member.
- **How we comply: each user uses their own account.** The app **never ships, hosts or shares PGW data**. Every user must enter **their own PGW subscriber login**, and the app downloads **that user's own watermarked copy** for their device only. That meets the licence's main terms:
  - "individual use": one subscriber, one copy, on their own phone
  - no copying or redistribution: no data leaves the device, and no shared server or cache exists
  - "only the purchaser": private app storage, no backup, no export
  - the per-member watermark stays traceable to the account that downloaded it
- **The app enforces this**: there's no built-in or default PGW account, credentials can't be shared, and PGW data is never exported or synced between devices. If a subscription lapses, auto-sync stops (`SUBSCRIPTION_REQUIRED`) and nothing more is downloaded.
- **What that means for the design**:
  - The PGW data lives only in the app's **private storage** on your phone.
  - It's **excluded from Android backup** (`dataExtractionRules` / `fullBackupContent` exclude `poi.db` rows for PGW sets; in practice the whole POI DB is excluded and re-synced after a restore).
  - There's **no export** of PGW sets, they're never sent to any server, never bundled in the APK, and never put in the repo or test fixtures.
  - **Personal, non-commercial use only.** The one clause the own-account model doesn't settle directly is "incorporated… in any application… without prior written authorisation", because the app converts the file into its own database. **Low priority** for personal use. A short email to PGW confirming that a subscriber may use their own download in a self-built app removes the doubt, and is **needed before the app is shared with anyone else** (§16).

The user accepts this risk for personal use.

### 6.5 Low bridges (owner, 2026-11-01; approved and built the same day)

**What** (owner, 2026-11-01: "we are going to add low bridge support, these also come from pocketgps world … you use the same login as for the cameras"; then: separate files in TomTom format like the cameras, alerts only for bridges lower than my vehicle, a height setting in the main settings, the same three alert stages as cameras, downloaded only when I press a button). PocketGPSWorld's POI database has a **Low Bridges** category, every subcategory marked **Premium** (subscriber login). Checked logged in on 2026-11-01: 3,927 UK bridges in **47 subcategories, one per signed height**, "Bridge - 5ft 6in" … "Bridge - 16ft 9in" in 3-inch steps plus "Unknown Height" (77), each labelled with its last-update date and count, e.g. `Bridge - 13ft 6in (2026-02-07 : 191)`.

**Download** (`PgwClient`, the camera login and session, §6.1 step 2; found with the browser on 2026-11-01, nothing downloaded):
1. `GET modules.php?name=POIs` (logged in). The download form is `fDownload1`. **The category tree is built by script** (the page's BlueShoes `Bs_Tree`, `myTree.initByArray(a)`), so the categories are read from `a[n]['caption'] = "Low Bridges {…}";` and `a[n]['children'][k]['caption'] = "Bridge - 13ft 6in (…)";` in the page, not from `<input>`s (bench, 2026-11-01: the first parser looked for inputs and found none on the real page). The widget names each checkbox after its caption. It carries a hidden `uid` (the member's number), the country boxes (`C_United_Kingdom=United Kingdom`, checked by default), `System` (a select), `FileType` (`Separate` / `Combined`), `Link` (show the link instead of sending the file; never sent, step 3) and one **tree checkbox per category and subcategory whose field *name* is its label** (with date and count, so it changes with every update) and whose value is `0` unticked, `1` part-ticked, `2` ticked (the page's BlueShoes `Bs_Checkbox` widget).
2. `POST modules.php?name=POIs&Download` (form-encoded) with `uid`, `C_United_Kingdom=United Kingdom`, `System=TomTom (OV2)`, `FileType=Separate`, the **Low Bridges** category label `=2` and **every subcategory label in its branch** `=2`, all read from the page in step 1 (never hard-coded). Without a ticked label the site answers "Error in selection criteria".
3. **The reply is the zip**, as for the site's own Download button (checked in a browser, 2026-12-31: one plain form `POST`, no headers set by script). It is streamed to `cacheDir`, checked to be a zip with only the files asked for, imported and deleted. **Never by `Link`**, as it was until 2026-12-31: the linked address, `temp/users/<uid>_POIs.zip`, is the same for every download, and Cloudflare in front of the site keeps it for up to 4 hours. The first zone download got the bridges that way, and a bridge update could get the old bridges under the new version. Cloudflare ignores `Cache-Control: no-cache` for it (tried). Every request to the site carries that header all the same (owner, 2026-12-31).
4. **Up to date** is judged by the category label's date and count, `Low Bridges {2026-11-01 : 3927}`, kept as the installed version.

**Import**: the zip holds one OV2 per height and its icon (`Bridge - 13ft 6in.ov2` / `.bmp`). **Every file becomes its own set** (hard rule 9), named from its file **with "PGW" in front** (owner, 2026-12-31: "prefix all bridge imports from PGW with PGW so source [is] known when on map"): "PGW Bridge - 13ft 6in". It shows on the map's alert and in the lists and is left out of the speech; bridges already on a phone are renamed by the database's upgrade to v12 (`MIGRATION_11_12`). Only our set's name changes, never their data. The icon is the height sign (§6.5b), not their `.bmp`, through the same staging swap as the cameras (§4.4), with a new source type **`PGW_BRIDGE`** (stored as text, no schema change) so a bridge download replaces only bridge sets and a camera sync never touches them. **Never swapped in while navigating** (§6.2). The bridge's **height comes from its set's name**: `(\d+)ft( (\d+)in)?` → centimetres; "Unknown Height" has none. OV2 records have no bearing, so bridges alert from **either direction** (`ANY`; the camera direction rule needs a bearing and doesn't apply).

**Only bridges lower than the vehicle alert**: a new setting **Vehicle height** in Settings (main settings, "Vehicle"), in the user's units (feet and inches, or metres), **not set by default**. A bridge set alerts when its height is **at or below the vehicle height plus the safety height**, a **slider from 0 to 1 m** under the vehicle height (owner, 2026-11-01: "add a slider to add safety height from 0 to 1m"), default 8 cm (about 3 in), shown in the user's units; an **"Unknown Height"** bridge alerts whenever a vehicle height is set. With no vehicle height, or a taller bridge, the set's markers still show on the car map and nothing is spoken. Worked example, vehicle 13ft (3.96 m) with the default 8 cm: 12ft 9in, 13ft and 13ft 3in alert (13ft 3in ≤ 13ft + 3in); 13ft 6in and taller don't; with 30 cm, 13ft 9in alerts too. Half a centimetre is allowed for rounding, since heights are kept in whole centimetres (`BridgeHeight` in `:core`). Both settings go in the settings backup (§13.4).

**Alerts**: the **same three stages as cameras** (§11.1): 1st and 2nd counted out from the passing alert by the lead slider, the passing alert 5 s / 50 yd before the bridge. The spoken text uses the existing templates: `{category}` is the set name, so a bridge says "Bridge 13 foot 6 inches …" with **no new template word** (§7.2 unchanged). Bridge sets get their own default templates (e.g. `{category}, {distance}`); no `{speed}`.

**Warned on the route preview** (owner, 2026-11-01: "warn on route previews"; on every route's row since 2026-12-31, as the charging zones, §6.6; since 2026-12-30 a route also goes round those Mapbox knows of, §19.6). Once the preview's route is set, its geometry (the route Go would use) is checked against the bridges that alert for the vehicle by the same rule as the alerts (§6.5 above; enabled sets only). A bridge **within 30 m of the route** counts (`RouteBridges` in `:core`, pure and tested). The route's row then carries a second line with **how many, how far to the first along the route, and the lowest** (owner, 2026-11-01: "when there is a low bridge on route say the distance", "and the count of them"): **"Low bridge 6ft 3in in 3.2 mi"** or **"3 low bridges, first in 3.2 mi, lowest 6ft 3in"** (the user's units; distance as the car's other rows, yards under 0.2 mi; no height when none is known: "Low bridge in 3.2 mi"), in place of the queue line. The distance is measured along the route's geometry from its start (the car, for a route being driven) to the point on the route nearest the first bridge; it is worked out again when the driver picks the other route (§8.3a), and shown for the selected route only, since only its geometry is known. With no vehicle height nothing is checked. Like the alerts it may flag a bridge the route only crosses *over* (the road above, §6.5 "Known limitation"). Nothing is spoken; the alerts still come on the drive. **A reroute is checked too** (owner, 2026-11-01: "a reroute should also cause this check"): while guiding, every SDK route change (a reroute, the energy-efficient re-ask, a new route set over guidance) runs the same check on the new route (`RoutePreviewScreen.routeBridges`, shared with the preview). When its result differs from what was last shown for this guidance, and finds bridges, the car shows a toast **"Rerouted. Low bridge 6ft 3in in 3.2 mi"** and says it once in words (**"Rerouted. 3 low bridges, the first in 3 miles, lowest 6 foot 3 inches"**, distance as the alerts speak it, §7.2; voice on and not muted; the speech queue's ordinary priority, so camera alerts still go first). "Differs" compares the count and the lowest height, not the distance, which shrinks as the car drives. The result at Go is taken as already shown (the preview showed it), so starting guidance says nothing; a reroute that leaves the same bridges says nothing either.

**Phone app** (owner, 2026-11-01: "I see no bridges tab or setting to set the height or in settings to force redownload"): a tab of its own, **Safety** (called Bridges until 2026-12-31; owner: "rename [bridges] tab to safety"), showing the installed version (the site's `{date : count}`), when it was downloaded and the last result, a **Download low bridges** button (skips with "Already up to date" when the site's version equals the installed one) and the bridge sets with their switches, as on the other tabs. **Settings** has the **Vehicle height** (section "Vehicle") and, in the PocketGPSWorld section, **Force re-download low bridges** (downloads whatever the version). Both are refused while navigating, with the reason shown, and use the camera login; with no login they say so. No automatic or scheduled download (owner's choice). The download runs as a one-off `PgwBridgeWorker` (WorkManager, any network), never at the same time as itself.

**Licence**: Premium PGW data, handled exactly like the cameras (§6.4): the member's own login, private storage only, no export, no Android backup, never in the repo, tests or fixtures (hard rule 6); tests use made-up OV2 files named like the real ones.

**Known limitation**: a bridge's point is also where the road *above* crosses it; in free drive a car on the upper road passes over the point and could be alerted. With a route the route match (§11 step 4) keeps it to the road being driven. Only vehicles at least as tall as a bridge hear anything, so this is rare; noted for the first drives.

### 6.5a A height for each vehicle, asked for when it is new (owner, 2026-12-30: "ensure we ask the user for height information on connecting to a new vehicle")
Android Auto can't give the height: the Car App Library's `fetchExteriorDimensions` always answers empty on a phone (checked in `app-projected` 1.8.0). It can give the make, model and year (`fetchModel`), which many cars leave out.

- **Which vehicle:** make, model and year as one name. A car that says nothing within 5 s is "this vehicle", one entry shared by every car that says nothing: they can't be told apart, so for those the height is asked once and changed by hand.
- **Each vehicle keeps its own height** (`vehicles`: the last connected one, and a height per name). Connecting to a known one puts its height into use. A height saved in Settings belongs to the vehicle last connected, named on the card. Not in the settings backup; the vehicle's name is never logged.
- **A new vehicle is asked about on the car screen**, over the clear map, when the car is not moving and no route is running: "How tall is your …?" A list, so every answer is one tap: **Feet and inches** and **Metres** (owner, same day: "should ask height in meters or feet and inches"; the app's own units first), **Same as now: 5ft 4in** when a height is in use, and **Don't ask for this vehicle**, which leaves it with no height and no bridge alerts. Either unit opens typed entry, which shows the height it understood before saving.
- **Typed in one unit, shown in the other** (owner, same day: the car's papers may only give metres, so "the users should be able to provide their preferred unit and the app convert"). The unit typed in is picked each time, in the car and on the phone. **Show heights in** (`heightUnits`: As the app's units (default), Feet and inches, Metres) is the driver's own choice, apart from mph or km/h. Every height is converted to it: the saved height, the safety height, the Safety tab, the route preview's bridge line and the reroute speech. The save row shows both when they differ: "Save 5ft 4in", "1.62 m". Heights are kept in centimetres, so changing the unit never changes the height. **Bridges and tunnels too, names, signs, alerts and lists** (owner, 2026-12-31: "all heights should be the same either [metres] or feet and inches based on the settings"; before, each kept its source's unit). `BridgeHeight.shownIn` works from the source's exact figure and always rounds down, to 0.1 m or a whole inch, so no more room is shown than there is: 14ft 9in (4.496 m) is 4.4m, and 4.8 m is 15ft 8in. Only what is shown and said is converted; the alert is judged on the source's own height, and the stored name is unchanged.
- **It closes when the car moves**, like POI layers. Closed, or Back: asked again at the next connection, and Settings and the Safety tab say the height is still needed.
- **Until answered the last height stays in use**, since some height warns of more than none. It may be wrong for the new vehicle, which is why it asks.

### 6.5b Low bridges from the bodies that publish them (owner, 2026-12-31: "collect as much information as you can and create zones for each source by [height] so we know the source"; "put network rail bridges in and we can [disable them] if they deny use"; "add the other four government bridge lists")
**Five official lists come with the app.** `tools/bridge-heights.py` fetches each publisher's own and writes one file per source beside `level-crossings.txt`, with **one set per signed height, named with whose it is**: "Highland Bridge - 13ft 3in". `SuppliedPoints` reads them. Positions, heights and names are as published, never corrected or converted. **No PocketGPSWorld data was used**, nor any from OpenStreetMap.

| Source | In front of the name | Bridges | Sets | Its date | Licence |
|---|---|---|---|---|---|
| Network Rail | NR | 4,017 | 116 | 2025-08-11 | its website's terms; permission asked for |
| Transport for London | TfL | 862, and 11 tunnels (§6.5c) | 5 | 2019-10-14 | Transport Data Service licence, based on the Open Government Licence v2.0 |
| Department for Infrastructure, Northern Ireland | NI | 88 | 35 | March 2021 | Open Government Licence |
| Highland Council | Highland | 48 | 35 | April 2026 | Open Government Licence v3.0 |
| Perth & Kinross Council | Perth | 22 | 13 | not given | Open Government Licence v3.0 |

- **Bridges with no signed height are left out**: 2,310 of Network Rail's and one of Highland's.
- **London gives ranges, not heights** ("Between 13ft 3in and 14ft 9in"), and includes tunnels and road barriers. A range counts, and is signed, as its lowest. "Up to 9ft 10in" could be any lower, so it is treated as a height not known: no figure on the sign, and told whenever a vehicle height is set.
- **Some heights are only given in metres**, so those sets are named in metres ("Highland Bridge - 4.3m"). Shown, they are in the driver's unit like the rest (§6.5a).
- **Waiting for permission, so not used:** Pembrokeshire County Council (about 38; its re-use page asks for express permission). The owner asked on 2026-12-31 under the Re-use of Public Sector Information Regulations 2015.
- **Not usable or not reachable:** Warwickshire (Open Government Licence, from 2010, its file is gone), Surrey and Torfaen (their sites refuse the tool), Lincolnshire (sent only on request), Hillingdon and Lancashire (no licence stated).

**In the app.** Source `OFFICIAL_BRIDGE`; they come with the app, start on, and can be switched off, not deleted. They have the same height sign, alerts, route warnings and speech as any bridge; whose it is isn't spoken.
- **A bridge of several spans in Network Rail's list is one point, at its lowest** (owner, 2026-12-31: "multispan is lowest value").
- **One bridge for each place, whichever list it is from** (owner, the same day: "where network rail bridge [information] is present use that rather than PGW data if [they're] both present"; "only show the winning value on the map"). Of those within 25 m of each other one is shown and told (`BridgeHeight.onePerPlace`), taken in this order, then the lowest:
  1. an official list's height, **even where it is higher than PocketGPSWorld's** ("network rail is [official] gov data");
  2. London's range, by its lowest: it is official too (owner, the same day: "[London's] is [official government]"), but where another official list has the exact height, as for 472 of its 877, that is better;
  3. PocketGPSWorld's height;
  4. one with no height, London's "Up to 9ft 10in" included, an official one first.
- No list is changed by this, PocketGPSWorld's included (hard rule 6), and a set switched off lets the next one back. Compared 2026-12-31: of PocketGPSWorld's 3,929, 3,202 are within 25 m of one of Network Rail's; 2,828 agree, 224 are lower in Network Rail's and 140 higher, 21 of them by over 30 cm. Of Perth's 22 and Highland's 48, 19 and 29 have the same height in Network Rail's.
- **The more official data, the more PocketGPSWorld is optional** (owner, the same day).
- **Limits.** Network Rail's own disclaimer: what has been seen on the signs, not measured; not definitive, and may be out of date; its own bridges over public roads only, not all of them. London's list is from 2019. Drivers must not rely on it alone, and the Safety tab says to go by the sign at the bridge.
- **Network Rail's permission is asked for, not given.** `network-rail-bridges.txt` is **in `.gitignore`**: a build has the bridges only where the file is, and the app's own list of data says so. **The Play internal testing build has them, for its closed group of testers; the GitHub release doesn't** (owner, 2026-12-31). Before a push, a public release or a wider Play track with them, the owner to decide. To take it out, delete the file: the next version takes its sets off the phones, and PocketGPSWorld's are used again. A copy already given out can't be called back.

**Grouped by source on the Safety tab** (owner, the same day: "group them in the safety page"), as the cameras are by type (§13 item 8): one card for each list, with how many it has, its date and a switch for all of it. Tapped, it opens to its heights, lowest first. The level crossings are two groups, Network Rail's and heritage railways'. A bridge group has the height sign with no figure.

**Grouped by source on the Safety tab** (owner, the same day: "group them in the safety page"), as the cameras are by type (§13 item 8): one card for each list, with how many it has, its date and a switch for all of it. Tapped, it opens to its heights, lowest first. The level crossings are two groups, Network Rail's and heritage railways'. A bridge group has the height sign with no figure.

**Grouped by source on the Safety tab** (owner, the same day: "group them in the safety page"), as the cameras are by type (§13 item 8): one card for each list, with how many it has, its date and a switch for all of it. Tapped, it opens to its heights, lowest first. The level crossings are two groups, Network Rail's and heritage railways'. A bridge group has the height sign with no figure.

**Grouped by source on the Safety tab** (owner, the same day: "group them in the safety page"), as the cameras are by type (§13 item 8): one card for each list, with how many it has, its date and a switch for all of it. Tapped, it opens to its heights, lowest first. The level crossings are two groups, Network Rail's and heritage railways'. A bridge group has the height sign with no figure.

**Updating the lists** (owner, the same day: "ensure the scripts for these are retained so the lists can be updated"). `tools/update-lists.sh` fetches every list that comes with the app again: these bridges, the tunnels (§6.5c), the level crossings (§6.7) and the charging zones (§6.6). It says how many lines are new and gone in each bridge and crossing list, leaves one that hasn't changed alone, and names any that failed. The tools find Network Rail's newest files from its pages. **A new version of the app with a changed list replaces it on the phones** (each file has a mark that changes with what is in it, so two of the same day are told apart), keeping the user's switches, words and icons. The dates of the Highland, Northern Ireland and London lists are written in the tool, as nothing says them in a form it can read: look at their pages when updating. The app's own list of data and licences is built from the files.

**Signs** (owner, 2026-12-31: "look up the [official] bridges height definition and create correct svgs design for them"; "make the SVG take the size but otherwise be consistent"; "all the same design as per highway code spec"). **Every low bridge, PocketGPSWorld's too, has one icon: the Highway Code's "No vehicles over height shown"**, the red ring, with the bridge's own signed height. Only the figures change. The app draws it (`BridgeSignPainter`) from the set's name, to the Department for Transport's drawing P 629.2A in its Transport Heavy figures; `tools/bridge-signs.py` draws the same as SVG (docs/signs/bridge_height.svg). The drawing sets its text a little right of the middle with no measurement; ours is in the middle. **With no height known, the sign has no figures.** PocketGPSWorld's bridge bitmaps are no longer saved, and those a phone has go at start-up; bridges already there get the sign at the upgrade to v12, unless the user picked an icon.

**What a signed height is** (Traffic Signs Manual, chapter 4, 7.3 to 7.5: <https://assets.publishing.service.gov.uk/media/5c41d683ed915d38b0437c2d/traffic-signs-manual-chapter-4.pdf>): a bridge is low, and signed, under 16ft 6in (5.03 m). The sign is **not the measured height**. In feet it is at least 3 inches less, rounded down to 3 inches (15ft 2in is signed 14ft 9in; 16ft is normally the most). In metres it is worked out apart, to one decimal (4.19 m is signed 4.1, 4.17 m is signed 4.0; 4.9 m is normally the most). So **one unit is never converted into the other for a sign**: where a source gives one, the sign shows one. The driver's own safety height (§6.5) comes on top of the signs' margin.

### 6.5c Road tunnels with a height limit (owner, 2026-12-31: "show tunnels at the published [heights]"; "can you find other tunnel data from [government]"; "but tunnels on [their] own grouping on the safety page")
**No body publishes one list**, so each height was looked up in the law or on the operator's own page. `tools/tunnels.py` holds them with their addresses, reads each page again on every run, and stops if one no longer gives the height.

| Tunnel | Height | From |
|---|---|---|
| Rotherhithe | 6ft 6in | Transport for London |
| Mersey, Queensway (Birkenhead) | 3.9 m | Merseytravel |
| Blackwall, both ways | 13ft | Transport for London, northbound; southbound is 15ft 6in. **The lower is used for both** (owner, 2026-12-31: "blackwall tunnel should have the lowest so you can go both ways"). The Silvertown Tunnel Order 2018 has 9ft for the northbound offside lane |
| Dartford, west | 4.8 m | SI 2014/2949 |
| Tyne | 16ft | TT2, the operator: higher loads, up to 16ft 8in, only once briefed |
| Mersey, Kingsway (Wallasey) | 5 m | Merseytravel |
| Dartford, east | 5.03 m | SI 2014/2949 |
| Silvertown | 16ft 6in | Transport for London |

- **One point at each entrance, with the way in**, so a tunnel is told only to a car going into it, by the direction rule cameras have (§11 step 3): Dartford's two are both northbound. The entrances are OpenStreetMap's, so `tunnels.txt` is under the Open Database Licence.
- **London's other tunnels** are from its bridge list (§6.5b), in `london-tunnels.txt`: 11 points at Limehouse Link, East India Dock Road, Kingsway in Holborn and Heathrow's Tunnel Road. They have ranges, counted at the lowest. Its Rotherhithe and Blackwall points are left out for the exact heights above.
- **As low bridges in everything else**: source `OFFICIAL_BRIDGE`, the vehicle's height, the sign, the alerts, one for each place. **On the Safety tab they are under a heading of their own, "Tunnels"**, between the level crossings and the bridges, **with a card for each source** (owner, the same day: "road tunnels should be grouped by source"): Transport for London, with its list's ranges, Merseytravel, TT2 for the Tyne, and UK legislation for Dartford.
- **Not there:** the Clyde Tunnel (no official height found, and others disagree: 4.5 to 5.3 m), Heathrow's tunnels on the airfield (private; its document is gone from its address), and tunnels with no limit of their own, such as Hindhead, Hatfield and Conwy.

### 6.6 Congestion charge, clean air and low emission zones (owner, 2026-12-30; built 2026-12-31)
**Official zones only, built from government data** (owner, 2026-12-31: "ensure you use gov data to make the zone"; "you can't make changes to the data, you either make completely new zones not using PGW data or use the PGW data [...] record where that data has come from so you record that no PGW data was used"; "the new zones go in and you [remove] support for downloading them [from] PGW and update all the app docs to state in full how you got the data"). `ZoneOutlines` reads them. Mapbox has no such zones (checked 2026-12-31: Directions API, street map data, Navigation SDK 3.37.1).

**PocketGPSWorld's zones are gone.** For a day they were downloaded like the low bridges; the button, the form's part, the worker's and the settings are taken out. **What a phone had is removed** (owner, 2026-12-31: "ensure the zones downloaded to the phone from PGW are removed"): the sets, points and categories by the database's upgrade to v11 (`MIGRATION_10_11`), and at start-up their icons, the download's saved state and any still queued. Files a user imported by hand are theirs, and stay.

**How the data was got**
1. **Finding them.** The outlines were found on 2026-12-31 in public catalogues: ArcGIS Online, data.gov.uk, opendata.scot and the councils' own open data pages. Only one that the body running the zone publishes, under the Open Government Licence, was taken.
2. **Fetching them.** `tools/zone-outlines.py` asks each publisher's own server, at the address below, for the whole outline in latitude and longitude (`f=geojson`, `outSR=4326`). The server does that conversion.
3. **Writing them.** The tool copies every ring and every corner, in the figures it was given, into `core/src/main/resources/io/autonav/alerts/core/nav/zone-outlines.txt`. Nothing is simplified, moved, added or left out. The file starts with where it came from, the date it was fetched, and each publisher and address.
4. **What was not used.** **No PocketGPSWorld data was used to build them**, and the tool never reads any. None came from OpenStreetMap either. Both were laid over the outlines once afterwards, to judge them; nothing was changed as a result. The app's rule that a road counts once it is 15 m inside was picked by trying sample routes against OpenStreetMap's outlines.
5. **Keeping them right.** They change only when someone runs the tool again and a new version of the app goes out. Edinburgh's is labelled "Proposed" by its council; it is the same shape as the zone in force.

| Zone | Published by | Their last edit | Open Government Licence | Address |
|---|---|---|---|---|
| London Congestion Charge | Transport for London | 2026-07-31 | stated on its page | <https://services1.arcgis.com/YswvgzOodUvqkoCN/arcgis/rest/services/Congestion_Charge_Zone/FeatureServer/8> |
| Birmingham Clean Air Zone | Birmingham City Council, on Transport for West Midlands' server | not given | stated on its page | <https://maps.tfwm.org.uk/server/rest/services/Hosted/Clean_Air_Zone/FeatureServer/0> |
| Bradford Clean Air Zone | City of Bradford Metropolitan District Council | not given | linked from its page | <https://gis.bradford.gov.uk/server/rest/services/Open_Data/Clean_Air_Zone_Boundary/MapServer/0> |
| Bristol Clean Air Zone | Bristol City Council | 2023-11-08 | stated on its page, no version | <https://services2.arcgis.com/a4vR8lmmksFixzmB/arcgis/rest/services/Clean_air_zone_hosted/FeatureServer/0> |
| Sheffield Clean Air Zone | Sheffield City Council | not given | stated on its page and data.gov.uk | <https://sheffieldcitycouncil.cloud.esriuk.com/server/rest/services/AGOL/OpenData/MapServer/28> |
| Edinburgh Low Emission Zone | City of Edinburgh Council | 2023-11-08 | stated on opendata.scot | <https://services-eu1.arcgis.com/FgpikkYuSUOuITxp/arcgis/rest/services/Low_Emission_Zone/FeatureServer/59> |
| Glasgow Low Emission Zone | Glasgow City Council | not given | stated on its page; Crown copyright and database right 2022, OS licence 100023379 | <https://www.mapping.glasgow.gov.uk/arcgis_web/rest/services/OPEN_DATA/Low_Emission_Zone/MapServer/0> |

Contains public sector information licensed under the [Open Government Licence v3.0](https://www.nationalarchives.gov.uk/doc/open-government-licence/version/3/). Contains OS data © Crown copyright and database rights.

**No zone in the public app for:** Aberdeen and Dundee (the councils publish an outline but state no licence; the national Scottish dataset has one but refuses the download), Bath, Newcastle and Portsmouth (all rights reserved, or no licence); the owner asked all five councils for the boundary and permission on 2026-12-31 (ISSUES V16), and London's ULEZ and Low Emission Zone (Transport for London publishes it under the licence; not built). The Zones tab says so, or silence would read as "no charge".

**Five more for the Play internal testers only** (owner, 2027-01-01: "Aberdeen, Dundee, Bath, Newcastle and Portsmouth should be in the google build to allow testing"). Each is the council's own outline, from the map it shows the public, copied whole by the same tool, but **with no licence to give it out**: permission was asked for on 2026-12-31 (ISSUES V16). So they are handled as Network Rail's bridges are (§6.5b): `tools/zone-outlines.py` writes them to a file of their own beside the other, `zone-outlines-testers.txt`, which **git ignores**. A build from a fresh clone is without them, and so is every public release. `ZoneOutlines` reads that file when the build has it. The licence list says "No licence stated; permission asked for" of them, and the Zones tab says they are for testing. A build without them takes their sets off the phone. As a council says yes, its line moves to the licensed list; on a no it goes.

| Zone | Class | From |
|---|---|---|
| Aberdeen Low Emission Zone | – | Aberdeen City Council's layer on ArcGIS Online |
| Dundee Low Emission Zone | – | Dundee City Council's layer on ArcGIS Online |
| Bath Clean Air Zone | C | Bath & North East Somerset Council's map server |
| Newcastle and Gateshead Clean Air Zone | C | the councils' map at breathe-cleanair.com |
| Portsmouth Clean Air Zone | B | the council's map at cleanerairportsmouth.co.uk |

Class B (Portsmouth) charges buses, coaches, taxis, private hire and lorries, not cars. It is told like the others, as class C is.

**Icons** (owner, 2026-12-31: "use the [official] highways sign symbols as icons. convert [them] to SVG to use in the app"). The icons are the official road signs' symbols, made by `tools/road-signs.py` into the SVGs in `docs/signs/` and the same shapes for Android, which can't draw an SVG itself:
- **Clean air zone**, the cloud with the zone's class: the Department for Transport's drawing S 68, from its authorisation of Bristol's signs (<https://assets.dft.gov.uk/trafficauths/case-4905.pdf>, last page). The class is GOV.UK's (<https://www.gov.uk/guidance/driving-in-a-clean-air-zone>): D for Birmingham and Bristol, C for Bradford and Sheffield; B, for Portsmouth, is on the same page.
- **Low emission zone**: Transport Scotland's drawing S 69 (S) (<https://www.transport.gov.scot/media/51876/working-drawing-s69.pdf>).
- **Congestion charge**, the C: drawn by us to the proportions in the Department for Transport's drawing NS 67, in the red GOV.UK gives for sign images. That drawing says it must not be reproduced, so it was not copied; GOV.UK lets anyone reproduce the signs themselves, accurately (<https://www.gov.uk/guidance/traffic-sign-images>).

Traffic signs are Crown copyright.

- **Phone app:** a **Zones** tab of its own, after Safety (owner, 2026-12-31: "the charging zones should go on there own tab"): one card per zone with its sign, who published it and its switch. Nothing to download. Each is a set (source `OFFICIAL_ZONE`, no points), so its words, stages and sound are edited like any other's; it can be switched off, not deleted.
- **Told as you drive from the outline itself**: the place where the road ahead goes 15 m inside is what the engine alerts on, as it would on a camera with no direction, so the stages, distances and speech are the same (hard rule 16). The road ahead is the route while guiding, else Mapbox's (§19.6a), else straight on. With no route, a turn into a zone is only known once made, as for a camera on a side road. **Already inside, nothing is told**, so there is no warning on the way out.
- **Drawn on the map, whatever the car** (owner, 2027-01-01, of an electric car that isn't told of them: "yes but still show on maps"; until then they weren't drawn): a light purple tint over the area, its edge as a line, and the zone's road sign along the edge. Purple, as green, amber and red are the traffic's and blue is the route's; lighter at night. The tint and the edge are under the roads' traffic and names, the signs over them, and all of it under our markers. In free drive, on a route and on the preview, day and night. Only a zone that is switched on, and its own **Show on map** turns the drawing off alone. Its alerts, the fuel and mute don't matter to it. `ZoneLayer` draws it from the outline once for each style, and again only when a zone's switches change (hard rule 3). **Low bridges are the same**: on the map with no vehicle height set, or one that fits, and told only to a vehicle too tall.
- **One warning per zone per approach**: its three stages, each once, and none again until the car has been over 3 km from the zone for 10 minutes (`ZoneWarnings`), kept while the app runs.
- **Clean air zone classes:** a private car is only charged in class D (Birmingham, Bristol). Class C (Bradford, Sheffield) charges buses, coaches, taxis, private hire, lorries, vans and minibuses. **Both are treated as charging, as class D is** (owner, 2026-12-31: "treat C D [emission] zones as D [chargeable]"): every driver but an electric car's is warned of both. The icon keeps the zone's real letter, as on the road sign.
- **Told on the route** (owner, 2026-12-31: "see if the navigation can say if the route passes a low emissions zone or [congestion] charge and report it on the route if possible"): **every route on the preview** names each zone it goes through, picked or not, so the driver can take the one that goes round (owner, 2026-12-31: "do the route cards show if they cross them?") and how far off it is, **the distance first** (owner, 2026-12-31: "put the distance 1st then the zone name that way we get the [important] info"): "3.2 mi: Bath Clean Air Zone", after any low bridge (§6.5) and before what couldn't be avoided (§19.6e). **The card can't be made wider** (owner, 2026-12-31: "make the [route planning] nav card wider by 30% so it shows data properly"): Android Auto fixes it, no template has a width or a text size (asked for too, 2026-12-31: the only styles a line may have are colour, icons, distances and times), and the newer `MapWithContentTemplate` came out the same 416 px on the head unit. So the row's one line is sent in several lengths and Android Auto takes the longest that fits: "2.9 mi: Birmingham Clean Air Zone", else "2.9 mi: Birmingham Clean Air" ("8.0 mi: Edinburgh LEZ"), with "+1" for one more. With more than one thing to say a toast gives them all for the picked route, "On this route: …". A reroute into a zone not yet told is shown and spoken once, as for the bridges. Only zones switched on. Mapbox can't say (nothing in its routes), so our own points are used.
  - **The rule** (`RouteZones`): the route goes **15 m** or more inside it, clear of the boundary road, which is free. Checked 2026-12-31 on 240 sample routes in eight cities against OpenStreetMap's outlines: 96 of the 101 that go in are named, and none of the 139 that don't. London: 51 of 51, and none of 37.
  - **Not told:** London's ULEZ and Low Emission Zone (no data), and whether the car has to pay.
  - **A congestion charge is red on the card** (owner, 2026-12-31: "congestion charge should show in red on the the nav card"): every car pays it, whatever its emissions. It is our own light red, `#FF8A80` (owner, the same day: "the red is too [dark], make it a [lighter red] that [stands] out on dark grey"): Android Auto's own can hardly be read on its card. The other zones keep the card's own colour.
  - **Not built: routes that go round a zone.** Mapbox has nothing to ask for it with.
- **A switch per zone.** All start on.
- **An electric car is told only of a congestion charge** (owner, 2026-12-31: "when electric fuel mode the clean air doesn't alert but any other fuel type it does", "congestion charge alerts in all cases"). With the fuel Electric, the car's own answer first and else the setting (§10.6b), the clean air and low emission zones, which don't charge electric cars, give no alert, no line on the route and nothing on a reroute. **Every other fuel alerts, Not set and Hybrid too.** A congestion charge alerts whatever the fuel: electric cars have paid London's since 2 January 2026. A zone's own switch still turns it off. The Zones tab says so while the fuel is Electric. A petrol or diesel car's Euro standard, which decides whether it pays, isn't known.

### 6.7 Level crossings on public roads (owner, 2026-12-31: "look at network rail data for road level crossings"; "use gov [official] [crossing] icons by crossing type")
**From Network Rail's own list** of all its crossings, "Level crossings data", under the Open Government Licence (<https://www.data.gov.uk/dataset/level-crossings-data>). `tools/level-crossings.py` fetches the spreadsheet that <https://www.networkrail.co.uk/who-we-are/safety-in-the-community/level-crossing-safety/active-level-crossings/> links to and writes `core/src/main/resources/io/autonav/alerts/core/poi/level-crossings.txt`, which `SuppliedPoints` reads. Positions and names are as published. **No PocketGPSWorld data was used**, nor any from OpenStreetMap in this file.

| Set | Network Rail's types | Crossings | Sign |
|---|---|---|---|
| NR Level crossing with barriers | CCTV, MCBOD, MCB/MB, MCBR, MBW, TMOB, TOB, AFBCL | 740 | with gate or barrier |
| NR Level crossing with half barriers | AHB, AHB-X, ABCL, ABCL-X, AOCLB | 525 | with gate or barrier |
| NR Level crossing with gates | MGH, MGW, MG, TMOG, TOG | 98 | with gate or barrier |
| NR Level crossing with no barrier | AOCL, AOCR, OC | 55 | without gate or barrier |

- **1,418 of its 6,121 crossings**, as they were on 2025-07-20. Left out: private roads (the user-worked types), footpaths and bridleways, stations, and two closed for now. The list has the types' codes but not their meanings; those are from published lists of the codes. The tool stops at a code it doesn't know. It judges by type, so a few on a private or works road may be in.
- **Heritage and narrow gauge railways** aren't in Network Rail's list, and no official list of them was found. **They are from OpenStreetMap** (owner, 2026-12-31: "yes add the heritage crossings"), in a file and sets of their own, `heritage-crossings.txt`, under the Open Database Licence: 152 crossings as of 2026-12-31. Only those on a public road (no tracks, service roads, paths or private roads), one for each crossing where there are several tracks, and none within 40 m of one of Network Rail's, whose list comes first (owner, 2026-12-31: "same with level crossing network rail data 1st"). No PocketGPSWorld data was used. Volunteers make OpenStreetMap, so some may be missing or wrong; the Safety tab says so.

| Set | OpenStreetMap's `crossing:barrier` | Crossings | Sign |
|---|---|---|---|
| OSM Heritage level crossing with barriers | any but "no" | 70 | with gate or barrier |
| OSM Heritage level crossing with no barrier | "no" | 38 | without gate or barrier |
| OSM Heritage level crossing | not recorded | 44 | without gate or barrier, as it shows a train |

- **Not there:** tramways and Northern Ireland's main railway. The Safety tab says so, or silence would read as "no crossing".
- **Signs:** the Department for Transport's drawings P 770 (with gate or barrier) and P 771 (without), which the Highway Code shows, made by `tools/road-signs.py`. There is no sign of its own for half barriers.
- **In the app:** seven sets (source `LEVEL_CROSSING`) on the **Safety** tab, put in at start-up and again when a new version of the app has a newer list, keeping the user's switches, words and icon. All start on. They can be switched off, not deleted. On the map and told like any point with no direction, with the same three stages (hard rule 16). "NR" or "OSM" says whose list it is on the map and in the lists, and is left out of the speech.

### 6.8 OpenStreetMap's cameras (owner, 2026-12-31: "yes add openstreetmap cameras as their own group"; "those without direction fire both directions")
**A second, optional list, for those with no PocketGPSWorld subscription and to fill gaps.** `tools/osm-cameras.py` writes `osm-cameras.txt`, under the Open Database Licence: 3,421 in the United Kingdom as of 2026-12-31. No PocketGPSWorld data was used, and none is changed or added to by it.

| Type | Cameras | With a limit |
|---|---|---|
| OSM Fixed camera | 1,275 | 886 |
| OSM Average speed camera | 187 | 154 |
| OSM Red light camera | 46 | 13 |
| OSM Red light and speed camera | 11 | 11 |
| OSM Camera (direction not known) | 1,902 | 941 |

**The direction (hard rule 1).** OpenStreetMap's `direction` is the way the camera **faces**. Many British cameras photograph the back of a car and so face with the traffic; others face it. Checked against the 252 cameras that also have an enforcement relation, it was the wrong way for 69. **It is never used.** The way the traffic goes is from, in this order:

1. The enforcement relation's "from" and "to" points, along the road at the camera (626 cameras).
2. `direction=both` (13).
3. The one-way carriageway it is nearest to, if any other way is at least 8 m further off (906). Against the relations this was right for 142 of 146.

- **A camera with none of these alerts both ways** (owner, above), as any point with no direction in its data does (§11 step 3). They have a card of their own, so they can be switched off alone. The verge a camera stands on was tried and left out: right for only 85%.
- **Left out:** those marked not in use or for bus lanes, and the second of a pair or gantry within 30 m. **One with a limit no public road has is left out** (owner, the same day: "remove any camera with invalid speeds"): anything but 20 to 70 mph in tens; three were at 96. A number without "mph" is km/h to OpenStreetMap: 64 is 40 mph; but 30, 40 or 50 alone is more likely a slip, and taken as not known.
- **On from the start** (owner, the same day: "open street map cameras are enabled by default"). Volunteers make it, so some are missing, gone or wrong, and the card says so. A limit that is new in an update follows its card: off only if the user has switched off all of that card.
- **A set for each limit** (owner, the same day: "osm cameras should be grouped by speed"), named as PocketGPSWorld's are, "OSM Fixed camera · 30 mph", or "· limit not known". Said by the type alone.
- **The same icons as PocketGPSWorld's** (owner, the same day: "the OSM cameras icons and the PGW should be using the same icon sets"): a set has the icon id a download's set of that type and limit has (`IconRepository.cameraIconFor`), so its card shows the limit too, and both follow Settings → camera icons. With no download on the phone, ours are drawn.
- **Two cards on the Cameras tab**, last: "OpenStreetMap cameras", by type and then limit, and "OpenStreetMap cameras, direction not known", so that one switch is for all of those. Source `OSM_CAMERA`. Switched off, not deleted; a new list keeps the user's switches.
- **Never beside another list's.** Where a camera of PocketGPSWorld's, a file's or a report is within 75 m and switched on, OpenStreetMap's isn't shown or told (`PoiRepository.bestCameras`), so one camera isn't told twice. That goes for those with no direction too (owner, the same day: "if unknown [maps] to pgw camera the pgw camera wins"): PocketGPSWorld's own direction then counts.
- **No average speed zones** from it (§11 step 8): its gantries are too patchy. Each is told as a camera.
- **Updated in the app** (owner, 2026-12-31: "make it so these camera can be updated in the app", and, asked where from, "OpenStreetMap directly"). **Update now** on the Cameras tab (`CameraListWorker`) asks OpenStreetMap's query server, `overpass-api.de`, for all of the United Kingdom's: about 2 MB, read as a stream. **One reading, `OsmCameras`**, serves the phone and the tool, so both give the same list.
  - Only from the button, never on its own: the server is free and shared. Not while navigating, checked again before storing (§6.2).
  - **Refused, with the old ones kept**, when the server says it stopped early, or when under 70% of the cameras, or of those with a direction, came.
  - The question is the same for everyone and holds no position and nothing about the user.
  - A newer version of the app replaces them only if its own list is newer.
- **Never in a report to PocketGPSWorld:** the camera a report is about is only ever one of `isOwnCamera`. Crossings, bridges and tunnels are left out by the same test.
- "OSM" says whose it is on the map and in lists, and isn't said, nor is "(direction not known)".

### 6.8a Lufop's cameras, fetched by the user (owner, 2026-12-31: "ok [t]ake it and make a set, and look at building an updater based on where the zip is from")
A second list for those without PocketGPSWorld: 6,744 places in Great Britain in the file of 1 October 2026. 3,343 are within 75 m of one of OpenStreetMap's; 3,401 are not. Of those, 1,931 are near a fixed camera of PocketGPSWorld's and 1,378 near none of its cameras, so some are gone or wrong. That comparison was made once on the owner's computer; nothing of it is in the app.

- **Whose it is isn't proved.** <https://free-speed-cam-updates.web2diz.net/download/> says its files are Lufop.net's. The zips name nobody and no licence. A GitHub page about Lufop's paid feed says its data is under the Open Database Licence; that this covers these files is not confirmed.
- **So none of it is in the app, the repository or a release.** The phone fetches it from that site, only when the user presses **Get cameras** on the Cameras tab, as with PocketGPSWorld's (§6.4). The card says whose the site says it is, that no licence is given, and links to the page, which asks for a contribution.
- **The file is the site's `garmin.zip`**, 0.7 MB for all of Europe: a CSV for each country, type and limit; the app reads Great Britain's, "GB…". Its iGO file has the same places, but gives red light cameras only as a number. None of the formats has a direction (owner, the same day, "you downloaded igo files though", had the others looked at).
- **All alert both ways**, having no direction in the data (§11 step 3; hard rule 1).
- **Read by `LufopCameras`** (`:core`): fixed, and red light. The limit is mph, as 94% of those compared with OpenStreetMap's agree. One with a limit no public road has is left out (nine), and the second of a pair within 30 m, as §6.8.
- **A set for each limit, one card**, "Lufop cameras", source `LUFOP_CAMERA`, with §6.8's icons. On once fetched, as the user asked for them; switched off, not deleted.
- **Last of all** (`PoiRepository.bestCameras`): shown and told only where neither the user's own list nor OpenStreetMap's has one switched on within 75 m.
- **The updater is §6.8's**, `CameraListWorker`, for either list: only from the button, not while navigating, and refused with the old ones kept when under 70% came. The site says it updates monthly.

### 6.9 Official speed cameras: none (owner, 2026-12-31: "if the licences are not consistent then drop them both")
**There is no national list**, and what councils and police forces publish differs in form, date and terms. Lincolnshire's and Avon and Somerset's, the two that were current, were tried the same day and taken out again: Lincolnshire's is under the Open Government Licence, and Avon and Somerset's terms forbid copying it without written consent.

- **Being on a public site doesn't make a list free to give out.** Its publisher's terms do.
- **A list with no date of its own can't be counted as current** (owner, the same day).
- It must also give the direction each camera watches (hard rule 1).
- **Other UK-wide lists, looked for the same day: none used.** Most free ones are OpenStreetMap's again (speedcams.world, campo, speedcameramap.uk). **MapAtlas** (CC BY 4.0, 5,806 in the UK) is a copy of May 2024; checked against OpenStreetMap's enforcement relations, the way its cameras face was opposite for 111 of 393; and it gives 807 red light cameras a limit of 140. GPS Data Team's and POIbase's pages give no terms for reuse in an app.
  - **Lufop's own feed: out** (owner, 2026-12-31: "it's paywalled so out"). A GitHub page about it, not confirmed as Lufop's, says its data is under the Open Database Licence; the United Kingdom needs the paid plan. By its own notes, a camera's angle is the way it points, not the way the traffic goes.
  - **free-speed-cam-updates.web2diz.net**, said to be Lufop's: fetched by the user only (§6.8a).
  - **SpeedCamerasUK: out.** Free to look up on its site, but all rights reserved, never shared with a manufacturer, and there is no download or feed.
  - **By contract only, not asked:** Cyclops (Garmin's), HERE, TomTom and SCDB.

| Area | Last changed | Direction | Terms |
|---|---|---|---|
| Lincolnshire | December 2026 | 46 of 54, in the name | Open Government Licence |
| Avon and Somerset | November 2026 | a few, in the name | all rights reserved |
| Essex | September 2025 | no | none stated |
| Lancashire | October 2024 | no | Open Government Licence |
| Kent, council's layer | May 2020 | rarely | none stated |
| London | December 2019 | 197 of 872, in the name | not checked |
| Wales (GoSafe), Cornwall, Kent's own map | none given | Cornwall yes; Wales 57 of 262 | none found, or not checked |

---

## 7. Icons and alert templates

### 7.1 Icons
- **Built-in pack** (vector drawables, as built in `IconRepository.BUILTIN`): `camera_fixed`, `camera_mobile`, `camera_average`, `camera_redlight`, `camera_redlight_speed`, `camera_pending` (drawn by the camera vector set below since 2026-10-25), `pin`, `hazard`, `school`, `fuel`, `ev`, `star`. (The designed `camera_variable`, `ev_charge`, `parking`, `toilet` and coloured pins were not built.)
- **Camera icons, our own vector set** (owner, 2026-10-25: "redraw them as clean svg's"; the owner chose an original set over copying the download's bitmaps, because those are © GerryC and PocketGPSWorld artwork never enters the repo, hard rule 6). Every camera marker is drawn from vectors at the size it is shown, so it stays sharp on any car screen:
  - **Sources**: `art/icons/*.svg` are the source of truth, original drawings on a 24-unit grid, one colour, made for this app. `tools/camera_icons.py` turns each into an Android vector drawable (`res/drawable/ic_cam_glyph_<type>.xml`) and writes preview SVGs of every type and limit to `art/icons/preview/` for review. Nothing is traced from or based on the PocketGPSWorld icons.
  - **Types and glyphs**: fixed (Gatso, Monitron, Truvelo: the UK speed-camera sign, below), mobile (**the sign's camera on a tripod**, black on a white tab; owner 2026-10-25: "mobile camera icon uses the fix camera icon on a tripod"), average speed (SPECS: the same sign on a yellow panel, owner 2026-10-25: "specs should have the same icon with white background replaced with Yellow"), red light (**a traffic light with red, amber and green lamps**, black housing on a white tab, owner 2026-10-25: "redlight camera should contain traffic light with the red light on", then "the standard for redlight looks like" the download's red-light bitmap: the common traffic-light picture, drawn here ourselves, never traced from that bitmap, hard rule 6; the lamps are the glyphs' only other colours, red `#E53935`, amber `#FDD835`, green `#43A047`, drawn by the painter in the holes the glyph leaves for them), red light + speed (a traffic light with a camera, its three lamps coloured the same way, on its red tab), pending mobile site (**the mobile glyph in grey `#757575` on a white tab**; owner 2026-10-25: "the possible mobile is the same as mobile just grey on white"). An iGO type code, an OV2 type name or our own built-in id picks the type, as `IconRepository.pgwIconFor` does today.
  - **Anatomy** (48-unit box): a UK speed-limit roundel (white disc, red ring) carrying the limit in bold condensed digits, and a rounded type tab at the bottom right in the type's colour with its glyph: fixed **the UK speed-camera sign** (owner, 2026-10-25: "the fix camera SVG should have this in the bottom corner", with a picture of the sign, TSRGD diagram 880: a black camera on a white panel inside a black rounded frame; redrawn here as our own vector, Crown-copyright sign designs being usable under the Open Government Licence; it fills the whole tab, the tab white under it), mobile blue `#1565C0`, average the same sign on a yellow `#F2B705` panel, red light white (the black traffic light on it), red light + speed red `#C62828`, pending grey `#757575`, all with white glyphs and a white edge. A **temporary** (roadworks, OV2 `t` prefix) camera's tab is orange `#EF6C00`.
  - **Red light cameras have no roundel** (owner, 2026-10-25: "the redlight camera Icon should not have a circle it should just be the icon of the traffic light"): the icon is the traffic light alone, its black housing and three lamps filling the icon, on a white rounded backing (orange when temporary) so it shows on the night map; no limit is drawn. Red light **and speed** cameras keep the roundel and limit.
  - **The limit is always shown** on every other camera (owner, 2026-10-25: "you will always have a speed if not it will be * replacing the speed"): the POI's own limit in the display units; else the file's "var" → "VAR" (a variable limit is a known limit); else **"*"** in the number's place, for a "tba" file and any camera with no limit known. Every camera icon is the roundel with its type tab; there is no glyph-only layout. The limit is part of the camera icon, not a corner badge, so the rule below ("a camera is drawn with its icon alone") still holds.
  - **Default and choice**: our vector icons are the default for every camera set, including PocketGPSWorld sets that came with their own bitmaps. Settings → Car screen → **Camera icons**: "AutoNavAlerts" (default) or "From the download" brings back the supplied bitmaps (`user:pgw_<stem>`, unchanged on disk and refreshed by every sync as before). A set whose icon the user picked keeps it either way. The setting is in the settings backup (`cameraIcons`).
  - The same drawing is used for the map marker, the car alert icon, list rows and the phone's set list and icon picker. The direction arrow under a camera (§8.1) is unchanged.
- **User icons**: a bitmap image (PNG, BMP, JPEG, anything `BitmapFactory` decodes; SVG is not supported as built) picked through the Storage Access Framework or found in a POI zip. It's scaled to 256 px wide, saved under `filesDir/icons/` and its id is `user:<uuid>`.
- **Rendering**: `IconRepository` makes and caches two bitmaps per icon:
  - **map marker**: 48 dp. **A camera is drawn with its icon alone, never with a speed-limit badge**, at the usual icon size (80% of the marker: drawn larger, at 95%, it covered the head of the flat direction arrow under it on the tilted map, which hard rule 1 needs; bench, 2026-10-23, owner: "speed camera have lost the directional maker"): the PocketGPSWorld download icon (`user:pgw_…`, which shows the limit itself) or, where there's none, the built-in camera icon (`builtin:camera_…`, e.g. My reports) (owner, 2026-10-23: "only use the large icon if 2 icons are presented for a POI", "am getting the icon and a little speed limit in the bottom corner on the map icon", "would prefer you to use the supplied icon only for the camera POIs"). Other POIs with a speed limit get the badge (red circle with the number), cached per (icon, speed). `IconRepository.isCameraIcon` decides.
  - **CarIcon**: 64 dp, for alerts, list rows and the notification.
  - **Phone list rows** (the POIs tab's sets and the Cameras tab's camera groups): **64 dp square**, drawn at that size in pixels so they stay sharp (owner, 2026-10-25: "POI icons in the menu should be 64px square", then 64 dp when asked; was 40 dp from a 96 px bitmap).
- Cache: an LRU of 96 bitmaps (as built).

### 7.2 Template placeholders
| Placeholder | Value |
|---|---|
| `{category}` | Category name, or the set name if the POI has no category |
| `{speed}` | Speed limit converted to the user's units (number only) |
| `{units}` | On screen "mph" / "km/h"; spoken "miles per hour" / "kilometres per hour" (as built, `AlertTemplateRenderer`) |
| `{distance}` | Distance spoken in the user's units, rounded: "400 yards", "a quarter of a mile", "300 metres" |
| `{direction}` | "ahead" / "on your left" / "on your right", from the bearing to the POI relative to your heading |

- **Rendering rules**:
  - When a placeholder's value is missing, any sentence piece that depends on it is dropped. For example `"{category} ahead, {speed} limit"` with no speed becomes "Fixed camera ahead".
  - Blank spaces and commas left behind are tidied up.
- Each POI has three alert templates, one per stage (§11.1):
  - **1st**: `{category} ahead, {speed} limit`
  - **2nd**: `{category}, {distance}`
  - **Passing** (5 s ahead, ≥ 50 yd): `{category} now`
- Zone enter/leave/over have their own templates: "Entering average speed zone, {speed} limit", "Leaving average speed zone" and "Average speed zone, {speed} limit, you are over the limit". {speed} is the zone's limit (§11 step 8).
- **Heights are said in words** (owner, 2026-12-30: "when using TTS for bridges Ft is foot and in is inches"): "Bridge - 12ft 9in" on screen is spoken "Bridge 12 foot 9 inches", and "3.9m" is "3.9 metres" (same day: "when a bridge has m its meters"). The reroute line says heights the same way.
- The display text and the spoken text come from the same template. Display uses short units ("30 mph") and speech uses full words.

---

## 8. Car UI

All screens use **NavigationTemplate-family** templates, so the map always stays on screen and split-screen with media keeps working.

| Screen | Template | Content |
|---|---|---|
| Home / free-drive | `NavigationTemplate` (no RoutingInfo) | Map, speed panel (§8.4), the map buttons. No message card for the next camera: the alert banner (§12.1) is the only alert surface on the map (one element per job, the hard rule below; 2026-10-13) |
| Search | `SearchTemplate` | Mapbox search as you type (debounced 300 ms, biased to your location; §19.7); recents when the box is empty (§8.2). **Voice** (2026-10-12): the host delivers spoken input through `onSearchSubmitted` (Assistant's "navigate to …" arrives as the navigate intent, §9.1); both paths are handled and logged to `debug-nav` (`Search textChanged/submitted/voice len=`, `Places textSearch n= ms= status=`, `NavigateIntent`). `submit()` shows "Searching…", then the results or "No results for …", never a silent empty list; a contacts-only submit searches contacts and places |
| Recents | `ListTemplate` | Recents and favourites as name and address rows; delete action on each row, plus Clear all (§8.2) |
| Place detail | `MessageTemplate` (older hosts only) | Navigate · Remove from recents (Favourite: designed, not built) |
| Contacts | `ListTemplate` (`ContactsScreen`) | Contacts with a postal address to pick from, recently used first; one row per contact ("Home · 12 High St", with the known distance); a last "Search contacts…" row opens the typed search (§8.3) |
| Results | rows of the `SearchTemplate` | Up to 6 places with their address |
| Route preview | `RoutePreviewNavigationTemplate` | Up to 3 routes with time, distance and traffic; the low bridge warning (§6.5); "Go". The whole route is drawn on the map. **Preview and guidance are separate** (§19.6): **Back** drops the preview (`abandonPreview()`), also while it is loading, and never touches a route being guided; **Go** switches guidance to it. **Go** first remembers the destination in Recents from the app scope (`NonCancellable`, awaited before the screen pops; before, Recents stayed empty after a real drive, 2026-10-12; logged `Places remember "<title>"`). If the route isn't ready, Go keeps the preview open and says so |
| Navigating | the same `NavigationTemplate` | The turn, its lanes and road signs, time, distance and arrival, and Stop, all in **Mapbox's own views on the map** (§19.5a). Android Auto's turn card is not sent, so nothing shows twice; the cluster still gets its `Trip` (§12.4) |
| Arrival | `CarToast` | **Arrival ends guidance at once** (owner, 2026-10-13): `stopGuidance(ARRIVED)` runs and a toast says "You have arrived at <title>"; the route's panels go and the camera-reports reminder fires (§8.5). An arrival while not guiding is ignored and logged |
| POI layers | `ListTemplate` (pushed; map stays behind) | **Only while parked** (owner, 2026-12-26: "we should not be allowing POI settings to be altered while moving anyway"): More's row is a `ParkedOnlyOnClickListener`, so the host refuses the tap while driving and says so, and the page closes itself once the car moves (1 m/s), so it can't be left open for the next red light. Cameras first, then My reports, imported files and low bridges; should a host ever allow fewer rows than there are sets (Android Auto 18.3 allows 1000), the last row says how many are on the phone only. Per set: one on/off toggle (`enabled`), with its alerts state shown as text (as built; a separate alerts toggle was designed). Mute is on More |
| **People** | `PlaceListNavigationTemplate` | Tracked HA people with live markers, distance, "updated 2 min ago", and accuracy; tap → Find (§17.3) |
| **Capture a camera** (two taps) | `ListTemplate` "Which camera?" | The tap captures position, speed and direction; Fixed, Mobile or Specs saves it; an alert with Undo (§8.5). No review or Send on the car. |
| More | `ListTemplate` | Five rows: POI layers, Route options, Save current zoom as default (§19.5a), Alerts, GPS; Mute in place of the zoom row on a car where the map takes no taps, and **never more than five**: at six Android Auto slides the whole list on every live change (§8 "no shake"). POI layers · Route options (§19.6) · **Alerts** (live counts; opens the speech records, whose last row is **Refresh**) · **GPS** (feeds and rates). Muting is the sound button on the map (§19.5a), recents are in Search (§8.2). Row icons are our white drawables sent as `IMAGE_TYPE_ICON`, so the host tints them; sets' camera pictures go as bitmaps in their own colours (`CarUi.picture`) |

```mermaid
flowchart LR
  Home["HomeScreen (NavigationTemplate)"] -- "Search" --> Search["SearchScreen"]
  Search -- "All recents" --> Recents["RecentsScreen"]
  Home -- "More" --> More["MoreScreen"]
  Home -- "camera with a plus" --> Type["CameraTypeScreen"]
  Home -- "speech bubble" --> Traffic["TrafficReportScreen"]
  Search -- "pick a place" --> Preview["RoutePreviewScreen"]
  Search -- "contacts row" --> Contacts["ContactsScreen"]
  Contacts --> Preview
  Recents --> Preview
  Recents -- "older hosts" --> Detail["PlaceDetailScreen"]
  Recents -- "Clear all" --> Confirm["ConfirmScreen"]
  More --> Layers["PoiLayersScreen"]
  More --> Options["RouteOptionsScreen"]
  More --> Records["AlertsRecordsScreen"]
  Preview -- "Go: startGuidance" --> Home
  Preview -- "Back: abandonPreview" --> Home
  StopX["Stop on the trip panel"] -- "stopGuidance(DRIVER)" --> Home
  Host["Host stops navigation"] -- "onStopNavigation: stopGuidance(HOST)" --> Home
```

*The screen graph as pushed by `ScreenManager` in `car/screens/*.kt`. There is no separate "navigating" screen: `HomeScreen` shows Mapbox's turn and trip panels while guiding.*

**What is on the map, and where**, is in §19.5a: one slim row along the top, one along the bottom, the buttons down the right. The rules below hold for all of it.

**The buttons along the top right**: Search · **capture a camera** · More. **All three, and every button under them, are one shape and follow day and night** (owner, 2026-12-30: "ensure all elements on the screen follow day night colours", "buttons are not consistent"). Android Auto draws its own buttons dark by day with some of its themes, whatever the phone or the car says, and the library lets an app colour only one button in the strip (`FLAG_PRIMARY`). So **More is the host's, in our day or night colour**, and **Search and the camera are our own buttons beside it**, in the places the host gave them, sized from the area it reports (`MapboxPanels.place`).
- **Every button is the host's own size on every screen** (owner, 2026-12-30: "buttons should be useable at all resolutions"): 64 dp, or 68 dp on a big one. So that they fit at 800×480, + and − open in a second column beside the first.
- **On a narrow map (under 600 dp: 800×480 beside the music card) every button is ours, the 3 dots included** (owner, 2026-12-31, with pictures: "3 dots menu should be above road name here as it moves everything too high up the screen", "you need to work out how to control the layout placement", "work on fixing the UI at this res so that it works"). There Android Auto puts a button marked **primary** at the bottom right, over the row, and shows an unmarked one nowhere (bench, eight variants of the strip, Android Auto on the emulator). It is marked only to be coloured, so on a narrow map it is sent unmarked, and `MapboxPanels` draws the 3 dots with the rest: **two columns at the top right, 52 dp each: 3 dots, sound, + and − at the edge; search, camera, traffic report and recentre, when they are there, beside them** (owner, 2026-12-31: "swap the zoom buttons and the GPS recentre around"; the same on every screen). The bottom of the screen is then the row's alone: logo or trip, the camera alert, the road's name in the corner. The template is sent again only when the map becomes narrow or wide (no shake).
- **If an Android Auto version still puts its button at the bottom**, or while a message of its own shows (which must not move the car: `MapPanel`), ours is not drawn (hard rule 2) and the row ends beside the host's, 88 dp wide there, never above it.
- Below car API 5, where the map takes no taps, all of them stay the host's, with Stop among them while guiding.
- All the host's actions are persistent (`Action.FLAG_IS_PERSISTENT`), so it never fades them out. The menus and the music card are the host's to colour.
- **A tap anywhere on a button counts, and a little around it** (owner, 2026-11-01): its whole box plus 16 dp on every side (`TAP_SLOP_DP`); where two overlap, the nearest wins (`TapTargets.pick` in `:core`). A camera alert is hit first, in its exact box, since it can lie over the trip's Stop.

**Hard rule: nothing is shown on the car screen that doesn't work, and nothing is shown twice** (owner, 2026-10-13). No touch reaches the Mapbox view on Android Auto: taps come through `SurfaceCallback.onClick` and are matched against our views alone. So its compass, scale bar and attribution button are not made at all, and a view of ours is there only where it takes a tap or shows live data. **One element per job**: one turn panel, one Stop, one recentre, one speed and limit, one alert surface. A UI change isn't done until a DHU screenshot during guidance shows nothing dead and nothing duplicated (TESTING.md §6.2, U1).

**Hard rule: all our on-screen buttons are on the right-hand side only** (owner, 2026-10-12), with two exceptions by the owner: **Stop** on the trip panel, and Mapbox's logo, which is no button. They stay on the right whatever side the driver sits (owner, 2026-10-23): no seat detection, no mirroring.

```mermaid
flowchart TB
  SC["Host SurfaceContainer (SurfaceCallback)"] --> VD["VirtualDisplay (own content only)"]
  VD --> PR["Presentation"]
  PR --> FL["FrameLayout"]
  FL --> MV["Mapbox MapView: map, traffic, route line, the car"]
  FL --> MP["MapboxPanels: turn, speed and limit, trip with Stop, road name, buttons (§19.5a)"]
  FL --> AB["CameraAlertView, bottom centre (§12.1)"]
  MV --> MK["PoiMarkerLayer and LimitChangeMarker, through MapboxMarkers (§8.1, §8.4a)"]
  TAP["onClick from the host"] -. "hit-test: alert, then buttons, else the map" .-> FL
```

**Visible and stable areas**: `MapSurface` hears `onVisibleAreaChanged` and `onStableAreaChanged`. The **visible** area places our panels, the camera alert and the buttons clear of the host's cards. **The host only reports a change** (bench, 2026-10-23, twice: after our app was restarted under a connected head unit, no visible area arrived until the media panel was toggled, so the car sat at the centre of the whole surface and the buttons and speed panel were laid out under the host's panel; owner: "you should be dynamically doing the controls"). **Nothing is saved across connections** (owner, 2026-10-27; on `main` since 2026-12-24): from 2026-10-23 the last areas were kept per surface size and restored, but the surface is 1816×1056 in every layout, so a restored area can't be checked against the screen, and one from another layout put the car and our buttons under the media panel. Each connection starts from unknown and **asks the host** ("The car centres itself" below). A report narrower or shorter than 200 px (a screen without the map, or nothing) changes nothing (review, 2026-10-24); the areas belong to the surface they were reported for, so a surface of another size starts from unknown and asks again, and a report that came before the surface existed counts once it does. The map's **camera padding no longer follows either area** (owner, 2026-10-23, below): it is fixed, so the car never moves when the host's cards come and go.

**Where the car sits** (owner, 2026-10-23: "have our nav car in the middle about 2 cm up", "the camera alert should be able to display without overlaying the car", then "Bottom centre, car higher" when asked where the banner goes, and "the nav view and free drive should have the car arrow in the same place consistently"): **the same spot in free drive and in guidance**, **centred across the map the host shows**, **just above the camera alert banner**, which stays bottom centre (§12.1). The centre is worked out from the host's visible area each time it changes (owner, 2026-10-23: "you should be working out the centre position dynamically", after the host split the screen for a media panel and the car, centred on the whole 1816 px surface, sat off to the right of the 1283 px map): left and right padding are the visible area's left inset and right inset (12 px each on the full-screen DHU; 424 and 636 px with the host's media panel up; 1216 and 12 px when our map is the host's narrow right-hand panel, so neither inset is capped at half the width: a first version capped them and put the car left of that panel's middle, bench 2026-10-23), keeping a padded map at least 200 px wide, top the action strip's clearance (`ACTION_STRIP_CLEAR_DP`). **The host's cards never push the car** (owner, 2026-10-23, with a route preview up beside the media panel: "still not in the center", "under navigation it doesn't work so you're not using a common code base for it": the host's visible area counts its own route-preview card as a 440 px left inset, as it does the turn card in guidance, so the car sat at the visible area's middle, 894 px on the screen, not the 1192 px map panel's, 688): the car is centred across the **map panel**, the part of the surface the host shows our map in (full width, or the left or right panel beside the host's media panel), and the host's cards over the map (route-preview card, turn card, travel-estimate card, message card, all on the left, §8 driver side) float over it. The panel is worked out from the host's own reports: a visible area reported **while our template carries no left card** is the panel; a report while a card is up keeps the panel and measures the card's inset (its left minus the panel's left); if such a report moves the right edge by more than 32 px the host has re-laid out with the card up, so the panel's right edge is the new one and its left is the report's left less the last card inset measured. Whether a left card is up is ours to know (`MapSurface.homeCard` as built, set by `HomeScreen` when its template carries navigation info; the derived `hostCard` is preview-or-home, a travel estimate or the set-up message, and by `RoutePreviewScreen` while it shows), never guessed from pixel sizes. Until a panel is known the visible area is used. The overlays (speed panel, buttons, banner) keep placing themselves from the visible and stable areas, clear of the cards; only the car's horizontal centre uses the panel. Logged `panel Rect(…) card= inset=` when the panel changes, bottom the banner's height plus its 16 px margin and an 8 dp gap. The top and bottom are fixed, not from the visible area, because its top changes between free drive and guidance. Before this, it followed the stable area, whose top and left change between free drive and guidance (28 vs 92 px on the DHU), so the car jumped when a route started; and the turn card's inset pushed the car right of centre. A first try that also lifted it 2 cm was too high (owner). **Free drive matches guidance** (owner, 2026-10-23: "free drive and route should have the car in the same place"): one camera of ours draws both, from the first position on, with the same tilt and padding (§19.5). Bench check: a free-drive and a guidance screenshot have the car arrow at the same pixel (±10 px).
- **The car's height is the same with and without a route, on every screen** (owner, 2026-12-26: on a route the car sat higher, "hard to see upcoming turns with the route card on"). Its centre is **24 dp above the room a camera alert needs** (`CarPlace.ABOVE_BANNER_DP`). **The bottom is the map's, not the surface's**: some screens (800×480 on the bench) have Android Auto's bar along the bottom, and the car hid behind the alert there. **One piece of code decides it** (owner, same day: "the code path for free drive and with a route should share the same car position code"): `CarPlace` in `:core`, made by `MapSurface.carPlace()`, gives the spot without knowing whether a route runs, and the padding whose middle is that spot.
- **The car centres itself, whatever the host reports** (hard rule, §1.3; owner, 2026-10-27 and 2026-12-24: "its a hard requirement that it self centres regardless"). Overrides the flag-per-card rule above. The same in free drive and guidance and on both map types:
  1. **The host is asked for the area when it doesn't send it.** Android Auto 18.0 often sends no visible area to the first map screen of a connection (Google issue 572988456, fixed in 18.1), and the Car App Library has no call to ask for one; it does report once a template with a left card goes up. So with no report **0.5 s** after a surface comes and Home on top, `NavSession` pushes `LayoutProbeScreen`, the route planner's template in its loading state with no destination and no route request, which closes on the first report or after 0.25 s. **With still no answer it asks again after 3 s and after 10 s more** (2026-12-24; before, only once). Logged `layout probe opened / closed`.
  2. **The panel is learnt only from a known-clear map** (`MapPanel` in `:core`): a report while `HomeScreen` is on top with no card. Every other screen and card, the probe included (and for 1 s after it closes, since the host can answer late), counts as card up by default and never teaches it. **Nor does a card-shaped report, whatever is on top** (2026-12-24, `MapPanel.cardShaped`): the host replays its last report to a restarted app, before the surface, and the last session's probe card (440–1164) was taken for a clear Home and put the car 212 px right. A top gap under 44 dp (no action strip) or a left edge at 400–460 dp is a card's; such a report only gives the layout (3). A report from before the surface is also confirmed by one ask (1), since the layout can have changed meanwhile. A wider clear report is taken at once, a narrower one after it has held 1 s. A report that reaches past the panel proves it wrong: the newest of the last four that holds it is used, else none.
  3. **Until the panel is known** the layout is read from the last report's **right edge**, never a card's left edge (`MapPanel.fallback`): past the middle on the left means our map is the host's right-hand panel; a right edge short of three quarters of the surface means the media panel is on the right; else the whole surface. The report stops short of the map's own edge (28 px with a card up, the same as its top gap; 12 px clear), so that margin is added back and the car is already where the first clear report will put it (bench, 2026-12-24: without it the car was 14 px left of the middle).
  4. **The car is checked on every fix** (`CarCentreCheck`): drawn more than **16 px** from the middle of the padded map on **three fixes running**, the frame is set again, at most every 5 s (`CarCentreGuard`). Logged `centre off by N px` / `centre ok` on a change.
  5. **A message of the host's own moves nothing** (2026-12-30): it leaves its button out from the right by a button's width, which is not the map moving (`MapPanel`).
  6. **A right-hand map is told from a card by asking, never by its left edge alone** (2026-12-26). In a right-hand-drive car Android Auto puts its media panel on the left and our map on the right. In the owner's MG (1920×720, 240 dpi) the split map is 630–1776, and 630 px is 420 dp, inside the 400–460 dp that (2) takes for a card: the true report was refused, the fallback took the whole surface, and the car sat at 960 instead of 1203 (243 px left; 309 px left when the split came after a full-width map). The hard check (4) said `centre ok`, because it measures against the same wrong middle. So:
     - **A card only ever moves the left edge right.** While the probe's own card is up the report is remembered; a report with the same right edge that then comes back at least 325 dp further left, within 3 s and with Home on top, is the map with no card, whatever its shape, and teaches the panel (`MapPanel.uncovered`). The owner's car: 630, probe 1128, then 630 again. A replayed card doesn't move when the probe's card goes up, so it is still refused. **On a map under 500 dp wide the host lays the card across the top instead**: the sides stay and the top edge goes down by 40 dp or more, which proves it just as well (800×480 beside the music card, 324–792, where the car sat at 400 instead of 558).
     - **A card-shaped report with Home clear, once a surface is up, is asked about**: when it has held 1 s, `NavSession` opens the probe once for it (`layout probe opened (card or right-hand map)`). The same report is not asked about again until a different one comes.
     - **When the layout changes with a card up** (guidance, where nothing can be asked) the panel is worked out from under the card (`MapPanel.underCard`), whenever the right edge moves, the left passes the middle by more than a card reaches, or the card's edge comes within 325 dp of the panel's, which no side card's can. In order: a narrow map keeps its left edge (the card lies across its top); a layout already seen clear on this connection that the card fits on; else the card's width is taken off: it has two, measured from 800×480 to 1080p, 416 dp where at least 600 dp of map is left beside it and 332 dp where not. The host slides its panels in over about 250 ms, so the estimate is followed for 1.5 s; it is never remembered as a layout, and the next clear report corrects it. Seen on the bench on 2026-12-26: without this the car sat at 1199 instead of 894 when the map went back to full width during a route.
  - The speed panel and our buttons keep to the right edge of the visible area, or of the fallback before one is known; the camera alert is centred on the car where there is room (`BottomRow`, §12.1).

**Map surface set-up** (`MapSurface`, created by `NavSession.onCreateScreen`):
1. The host calls `onSurfaceAvailable(container)`. `MapSurface` cancels any set-up still running and starts a new one on its own main-thread scope.
2. It waits for `MapboxNav.applyToken()`. With no token it stops there: the surface stays empty and the home screen says "Log in to Mapbox in the phone app's Settings." Android Auto can start the car session in a fresh process, before the phone screens have run, so the token is applied here too.
3. `attach(container)` releases any old map, creates a `VirtualDisplay` (`VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY`, the container's size and dpi) on the host's `Surface`, and a `Presentation` on it. **Frame rate: 20 a second** (`MAP_FPS`; owner, 2026-10-25: "why are we doing 30fps for when 15 fps would do"). 15 can't be had: Android rounds the request to 60, 30 or 20, and a display made with a requested refresh rate of 15 shows no map.
4. The `Presentation`'s content is a plain `FrameLayout`: the `MapView`, the camera alert and the panels.
5. The camera is set to the car's place and heading before the map is first seen (§19.5), the style is loaded, and `onMapReady` hands the markers their layers.
- **The host takes the surface away under a list** and gives a new one afterwards, so 1 to 5 run again each time the map comes back.
- **Tear-down:** `onSurfaceDestroyed` cancels the set-up and releases the map, the `Presentation` and the `VirtualDisplay`. `close()`, from the session's `onDestroy`, cancels the scope for good.
- **The camera** is Mapbox's navigation camera, held to our frame (§19.5). `MapSurface.applyView(reason)` is the only place it is set, for free drive, a route and the preview, on both map types; each change logs one `view <reason>` line.
- **Hard rule: no shake** (owner, 2026-10-13; §1.3): nothing on the car screen is re-sent or redrawn unless what the driver sees has changed. **Live rows on More (GPS, Alerts):** a once-a-second ticker while the screen is showing, which re-sends the template **only when one of the live lines changed**, so a parked car's menu holds still. **While driving, a fade per changed figure is accepted; a jump is not** (owner, 2026-10-27, "Every second"; the jump reported again 2026-12-24: "look at the shake on the menu again"). Android Auto redraws the whole list for any change in it, and how depends on its length: with **five rows** the unchanged rows fade by up to 54/255 and don't move; with **six or seven** they slide over each other (measured on the DHU, 2026-12-24, 30 mph, 90 frames: 0 jumps at five rows, 16 to 20 at six, 15 at seven; Car App Library 1.7.0 and 1.8.0 alike). So **More has at most five rows** (below). The October menu that did this was never merged from `more_playing`, which is how the jump came back. The same rule covers every template with a ticker or a collector (`invalidate()` only on a change of visible content) and our map views (the speed panel, banner and buttons redraw on new values, never on a clock). **The map screen:** `HomeScreen` re-sends its template only when what the host shows changes: guiding, the unavailable message, and day or night. A press that landed during a needless rebuild was lost (2026-10-23). Bench check: a burst of DHU screenshots of a still screen, every pair identical (TESTING.md U2).
- **Event log:** what the map and session do that matters afterwards (surface size, visible area, taps and what they hit, follow off, session create/destroy, host stop) goes to `debug-nav.log` (§15.5). More → GPS is refreshed by a 1 s ticker from the same `LocationStats` (engine and display speed, sources, heading and its accuracy, chord, GPS bearing), and an **Alerts** row shows ahead / facing away / last stage / last suppress and the speech record ring (§12.3).

**Gestures**:
- `onScroll` pans and turns camera-follow off; `onFling` gives a short animated pan.
- `onScale` zooms. **While the map follows the car it keeps following**, at the zoom you chose.
- `onClick` on a camera alert dismisses it; on a button does its job; anywhere else on the map brings + and − for 8 s (§19.5a).
- **The zoom you chose lasts the whole car session, route or no route** (owner, 2026-10-24): a route starting or ending, the preview closing, a new surface and **recentre** all follow at that zoom (`followZoom`). It starts at **17** (§19.5a "Size"), between 3 and the cap.
- **One view with and without a route, and on both map types** (owner, 2026-10-23 and 2026-10-24: "we need to fix the view so its the same with and without a route set"): tilted 45°, heading up, at `followZoom`, the car at its one spot. Nothing may branch on the map type except the style itself.

**Traffic** is **always on** (the owner's rule), on both map types, with no setting to turn it off (§19.5).

**Zoom cap 17.5** (`MAX_ZOOM`; owner, 2026-11-01: "so the limit should be 17.5"). It was set where Google's road map stopped drawing traffic, and stays as the owner's figure.

**Satellite view: gone** (owner, 2026-12-30: "sat view is broken so disable it we will use mapbox 3d nav at a later date"). Its pictures often didn't come: Mapbox answered 429 "Too Many Requests" to 87 picture requests in two minutes on the bench, and why isn't known. There is no button, no row in More and no switch on the phone, and an old setting or backup that has it on is ignored, so the car always has the road map. Its drawing code and icon were deleted too (owner, 2026-12-31: "yes delete the unused satellite code and icon"); they are in the git history before version 0.2.

### 8.1 POI marker redraw (on every GPS update)
`PoiMarkerLayer` redraws on **every fix** (cheaply: the on-screen POIs are picked without allocating, a distance sort runs only when more than 100 are on screen (`MAX_MARKERS / 2`, as built), and each marker image is handed to the map once and reused) from `AdaptiveLocationSource`, so it runs at up to the 10 Hz GPS rate. It also redraws on camera idle (the user panned or zoomed) and on `setsChanged`.

Each redraw:
1. **Pick the POIs to show**: POIs from `AlertCoordinator`'s cell cache (in memory, with no Room access per fix) in sets with `showOnMap`, inside the current visible bounds **plus a 10% margin** (implemented 2026-10-12; before, markers at the edge dropped out), where the visible bounds are **the whole car screen**: its four corners projected onto the map (`GeoBox.around`, §19.5), **clipped to 3 km around the car** (review, 2026-10-24: on the tilted follow camera the top corners sit near the horizon and the bounds would span tens of km², so every redraw would rank far more POIs than can be drawn; nothing beyond 3 km is legible at those zooms) (owner, 2026-10-23: "they should be on the map as soon as the placement is on screen"; in free drive the top padding that keeps the car low covered most of the screen, so a camera was drawn only once it reached the lower part, about 20 s after it came into view at motorway speed), and at or above each set's `minZoom`. **Cameras on our road that point the other way are drawn dimmed, never hidden** (owner, 2026-10-12): the engine's `classify(fix, pois, route)` gives each nearby POI a `Verdict` (`AHEAD_OK`, `WRONG_DIRECTION` (shown dimmed, "facing away"), `OFF_ROAD`, `BEHIND`, `OUT_OF_RANGE`, `NOT_MOVING`, `NO_HEADING`; the same enum the trace writes, §11 step 10) and the layer uses it: one source of truth, so the layer no longer has its own 30° "ahead" test. `WRONG_DIRECTION` (shown dimmed, "facing away") needs a **confident mismatch**: the camera's bearing against our heading exceeds 45° + `headingAccuracyDeg` (§10.6a, clamped 5–20°, 10° when unknown), the car is moving, and the POI is on our road (on the route, or within the side allowance of our line: 40 m, 100 m for mobile sites) and ahead or behind within 45°, within 3 km; with **hysteresis**, a dimmed camera goes back to full colour only once the mismatch drops below 40°. These cameras never alert (§11 step 3), so they're dimmed with their arrow visible, which shows at a glance that a silent camera faces the other way; nothing is dimmed before the heading is known; cameras on other roads are drawn as before. (Found on the bench: a pending mobile site for westbound traffic on our eastbound road, silent as it should be. The first fix hid such cameras altogether, which in the real car looked like cameras vanishing on approach whenever the heading or the 8-point compass bearing in the data was a little off.) While the user is panning, the bounds come from the camera; on camera idle the markers are redrawn from the cache only (as built: no Room viewport query; cells the car hasn't been near stay empty until it gets there).
2. **Rank and cap**: sort by distance to the vehicle and keep the closest **200**.
3. **Work out each marker's state**:
   - **icon**: §4.2 resolution
   - **badge**: the speed limit, never on a camera (§7)
   - **emphasis**:
     - **ACTIVE**: the POI the alert engine is currently alerting on. Shown 1.3× larger, with a pulse ring and drawn on top.
     - **AHEAD**: the engine's verdict is `AHEAD_OK` (§11 steps 2–4; one source of truth). Full colour.
     - **FACING_AWAY**: 35% alpha, with its arrow (owner, 2026-10-12).
     - **OTHER**: shown at 60% opacity.
   - **direction arrow** (owner, 2026-10-12): every camera with a bearing gets an arrow pointing at the bearing in its data file: single-headed for ONE_WAY, two-headed for BOTH, none when the bearing is null. The follow camera is bearing-up, so the arrow is a **second, flat marker** per directional POI (rotated to true bearing) beneath the unrotated icon: a chevron on a transparent square 2.2× the icon, so the head sits outside the icon. At most 8 bitmaps (by direction type and emphasis), pre-rendered and cached in `IconRepository`; no allocation per redraw. Two markers per directional POI, counted inside the 200-POI cap. The phone's POI previews (§13) show the same arrow.
4. **Diff against what's drawn**, using a map of `poiId → (marker, arrow?, last state)`:
   - newly visible → added; no longer visible → removed
   - still visible → change only what differs. If nothing changed, no map call is made.
5. All map calls go to Mapbox as **one batch per fix** (`MarkerMap.commit`). If the previous redraw hasn't finished when the next fix arrives, the older one is dropped (conflated `StateFlow`) and only the newest is drawn.

**Cost**: per fix, the work is a distance sort over at most a few hundred in-memory POIs plus a handful of changed markers. In steady driving, usually only emphasis changes, affecting 0–3 markers. Icon bitmaps come from the `IconRepository` LRU, with variants per (icon, badge, emphasis) pre-made, so a redraw never creates a bitmap.

### 8.2 Recent places

- **Recents come from our own app**: every destination you navigate to and every search result you pick, in one `place` table. Up to 200, oldest removed first.
- **Same place**: two entries are one when their place ID matches, or when they are close together with the same name (below).
- *Not built:* importing Google Maps' history (Takeout, Timeline) and a share target. Fetching Home and Work from Google was built and removed (owner, 2026-10-12), and has no place in a version without Google. The designs are in the Google version's DESIGN.md, at commit `a844f27`.

**Car screen use**:
- With the search box empty, the `SearchTemplate` shows recents ordered by `lastUsedAt`. The car's list limit applies (`ConstraintManager.CONTENT_LIMIT_TYPE_LIST`): Android Auto 18.3 gives **1000**, parked and with driving restrictions on alike (bench, 2026-12-26; this said "usually 6 rows while driving", never measured). Another host may give fewer.
- Each row shows the name and address.
- **Every recent says where it is** (owner, 2026-12-30: "recent destinations should have details not just labled "destination""). A search pick keeps its address as well as its name. A place opened by position alone (a `geo:` link) is looked up with Mapbox's reverse geocoding before its preview, for at most 1.5 s, so the preview, the arrival message and the recent all name it; with no answer it is "Place at 52.51800, 0.14900". Recents saved before this are filled in, a few at a time, when the list is opened. The stored position never changes.
- **Each place once** (2026-12-30): recents with the same name within 50 m are one place; the newest stays.
- **All recents** in Search (owner, 2026-12-30; it was a button on the map before) opens `RecentsScreen`, a plain list.

**Deleting from the car screen**:
- Each row in `RecentsScreen` has a **secondary action** (`Row.addAction`, car API ≥ 6) with a delete icon. Tapping it removes the row straight away and shows a "Removed …" toast (as built; the 5 s `Alert` with **Undo** was designed, not built).
- On car API < 6, tapping a row opens `PlaceDetailScreen` with **Navigate** and **Remove from recents**.
- There's also a **"Clear all recents"** action at the bottom of the list, with a confirmation step.
- These are all a couple of taps, and the Car App Library already blocks text entry while driving.
- **Favourites**: nothing built creates one (ISSUES N7). The kind and its icon stay, because rows from older data can carry it.

### 8.3 Navigating to contacts' addresses
- **Permission**: `READ_CONTACTS` (in the manifest), **optional**. Settings → Permissions has a "Contacts (optional)" line and its own **Allow contacts** button (the main **Allow** only asks for the needed permissions). Without it the contact rows and the Contacts entry are hidden, and search works as before.
- **Source** (`ContactsSource`): `ContactsContract.CommonDataKinds.StructuredPostal` rows, read with the `ContentResolver`, each with its contact's `DISPLAY_NAME_PRIMARY`, the address type (HOME/WORK/OTHER or the custom label, via `StructuredPostal.getTypeLabel`) and `FORMATTED_ADDRESS`. Read-only; the app never changes your contacts. Addresses with a blank formatted address are skipped.
- **Matching a name**: case-insensitive; a contact matches when its display name **starts with** the query or **any word** in it does ("mum" → "Mum", "smith" → "Dave Smith"). From **2 characters**. At most **3** addresses above the places found (car lists are short) and **6** in the contacts-only search; names that start with the query first, then by name. It's a local query, so it runs on every keystroke with no delay.
- **Geocoding**: an address is turned into a location only when you pick it, never for the whole address book, using Mapbox geocoding on the formatted address, biased to where you are (§19.7).
  - **Choosing the result**: if the address has a **UK postcode** and one result's address has the same postcode (spaces and case ignored), that one is used. Otherwise, one result is used directly; several results are shown in the search list under "Which address?" to pick from; none gives "Couldn't find <name>'s address".
  - **Cache**: the chosen `(placeId, lat, lon, formatted address)` is stored in Room table **`contact_geocode`** (DB **v4**, migration `MIGRATION_3_4`), keyed by SHA-256 of the normalised address (lower case, single spaces), so the address text itself isn't stored. Entries older than **90 days** are looked up again. Settings → Permissions → **Clear contact locations** empties it. The table is in `poi.db`, so like everything else it's excluded from Android backup, and it isn't in the settings backup file (§13.4).
- **Car UI**:
  - **Search**: typing or speaking a name ("Mum", "Dave Smith") in the `SearchTemplate` shows matching contact addresses **above** the places found. A contact row has the contact icon, the name as title, and "Home · 12 High Street, Sheffield" as text (plus the distance once the address has been located before).
  - **Contacts** (owner, 2026-10-12): the Search screen's empty state (under favourites/recents) has a **Contacts** row that opens `ContactsScreen`, a `ListTemplate` of contacts with a postal address to pick from: recently used first (from the `contact_geocode` cache), then alphabetical; one row per contact with "Home · 12 High St" and the known distance; the host's list limit (`ConstraintManager.CONTENT_LIMIT_TYPE_LIST`) decides how many rows (`ContactsSource.all(limit)`). Tapping a row locates the address and opens the route preview. A final **"Search contacts…"** row opens the typed contacts search (the same Search screen with places off and the hint "Search your contacts") for long address books.
  - Picking a contact address → geocode (cached or new) → RoutePreview. Contacts with several addresses show one row per address.
- **Assistant**: "Hey Google, navigate to Mum's house" usually reaches us as `ACTION_NAVIGATE` with an address Assistant has already looked up (§9.1). If it only sends a name, it opens Search with that name, where matching contacts are listed first, then places.
- **Recents**: a contact destination is stored as a recent titled with the name and type, for example "Mum (Home)", with the formatted address. It can be deleted like any other recent (§8.2).
- **Privacy**: contact data is only read on the device, when you search. Only the address you pick is sent, to Mapbox, on your own account. Names, phone numbers and other addresses never leave the phone.

### 8.3a Route options
See §19.6: what a route avoids and allows, in the car (More → Route options) and on the phone (Settings → Routing), one list for both. **Avoid tolls is on to begin with** (the owner's choice).
- **On every preview**: up to three routes (owner, 2026-11-01: "alternatives on every preview"), each naming its main road (owner, 2026-10-27), with its time, distance and traffic: the delay, and "queue in N min" for the first heavy stretch.
- **Energy-efficient routes** went with Google's Routes API. The setting is hidden and its saved value kept for when Mapbox's electric-car routing can be used (§19.6b).
- Camera alerts, the direction rule (§11) and the speed panel work the same on any route.

### 8.4 Speed panel: current speed and the road's speed limit
- **What it shows**: the limit and the speed side by side at the **bottom right** of the map, over the road's name (`MapboxSpeedInfoView`, §19.5a), always:
  - **Current speed** in your units, from `AdaptiveLocationSource` (§10.2): the **same fix the alert engine used**, showing the car's display speed when the car gives one (`displaySpeedMps ?: speedMps`, §10.6).
  - **The road's limit** in a red-ringed sign, with its unit in it (owner, 2026-12-30: "speed limit should have the unit under it too").
  - **Colour**: the speed turns **red** as soon as it is over the limit shown. The Google version used amber from 5% over and red from 10%; the Mapbox panel has the one step (ISSUES D12).
- **Where the limit comes from** (§19.6c), the first that has one:
  1. **Mapbox**, for the road the car is on.
  2. **Camera or zone**: the limit of the camera being alerted (last 20 s) or the average-speed zone you're in.
  3. None known: the sign is **still shown**, with "–" (owner's rule, 2026-10-12).
  - **Units**: every limit is shown in the display units. A camera's is in its own data's unit (`Poi.speedUnit`) and is converted; the others are mph or metres a second and converted the same way.
- **Always a limit next to the speed** (owner, 2026-10-12):
  - **Held through gaps**: the last limit shown stays for up to **30 s or 300 m** when the lookup briefly finds nothing (junctions, where road pieces meet, a camera alert ending), then the next source in the list takes over.

### 8.4a Limit changes ahead
The Google version filled its gaps from a 1.1 GB OpenStreetMap download. **It is gone** (owner, 2026-12-30: "we should not have a speed limit download", "old files need to be removed too"); §19.6c says what went. The design of it is in this file's history before 2026-12-30.

As the car approaches a change of limit **on the road it's on**, the voice says the new limit and the map marks where it starts (owner, 2026-10-12).
- **From Mapbox's road ahead** (`RoadAheadFeed`, §19.6c), which is the route's while guiding: the first piece within **600 m, or the announcement's distance when that is longer**, whose limit differs. **A step of under 100 m between two limits is passed over** (40, then 50 for 40 m, then 60: "sixty" is said, once and in time), unless the step is the lower one. Where that road isn't known, nothing is said.
- **Evaluated on every fix, the same one the alert engine used** (hard rule, §1.3; once a second on a timer of its own until 2026-12-30), by `NavSession`, as a `RoadAheadFeed.LimitChange`.
- **Announced once per change** (keyed by the new limit and the position), **20 s ahead at the current speed, never under 50 yd** (owner, 2026-12-30: "speed limit notifications are late"; "speed limit and cam alerts do they share a common code path ?"), by the final alert's own rule, `AlertEngine.passingTriggerM`. **Settings → Alerts has its own slider, "Speed limit lead time", 5–30 s, default 20** (`limitLeadSeconds`, in the backup; owner, 2026-12-30: "I only want seconds": a distance was offered beside it for an hour), shown only while the announcement is on. The seconds are the real ones, counted from the sign. It was max(300 m, speed × 12 s) before that day. **It is said on the second fix running that shows it**, because at a junction Mapbox can take us straight on for a second (bench, 2026-12-30: a side road's 30 was announced). Until 2027-01-01 one under 100 m off was said on the first fix; on the road that told the next road's limit before the one just entered. **Under 30 m it is not told ahead at all**: if we do go under it, the turn-in rule (§19.6c) says it once the panel shows it. On the road the limit of a street 24 m off was said, and the car never took it (2027-01-01). **And it must be nearer than on the fix before**: Mapbox's road ahead can be a fix behind a turn, and a change we are driving away from isn't ahead (bench, the same day: 26 m, then 31 m). **What was announced is remembered for 60 s**, through such a guess, so it isn't said again on reaching it. **An announced limit that shows in under half the time it takes to get there is such a guess too** (bench, 2026-12-31: "thirty ahead" at 531 m, a side road's 30 on the panel 3 s later, then "thirty ahead" and "forty" again): it is not taken as reached, and the road going back to its own limit is not a turn-in. **Once the change has been passed it can be said again** the next time round; before, a second pass on the same road was only told after the sign: "Speed limit changes to thirty ahead" through `NavTts` **as its own kind, `AlertKind.LIMIT_CHANGE`** (owner, 2026-10-13: a limit change is reported as a limit change only, never as a camera): no POI, not a stage, the same priority as a camera FIRST (respects voice and mute; never pre-empts a camera PASSING, §12.3; a newer limit announcement replaces one still waiting), logged `Alerts limitChange spoken=` and listed as "Speed limit change" in More → Alerts.
- **Marked on the map where it starts** (**as a European-style sign since 2026-12-30**, owner: "use euro style speed limit makers on the map instead of the grey boxes"; before that, 2026-10-23, "just the text of the limit over a light grey backing square"; first asked "where are the markers on the map for the speed limit changes"): one marker (upright, so the number reads at any map rotation) at the next change ahead (where the piece of road with the new limit starts), showing **only the new limit's number** in the display units as a **round sign: white with a red ring and dark number**, 36 dp, with a thin white edge so the ring stands out on any map. The ring and ink are those of our camera icons (§7.1). A camera always carries its camera tab as well, so a plain sign is never a camera; the current limit is only on the speed panel. It replaces the panel's "→ 30" chevron (one element per job, hard rule 2), which is gone. `LimitChangeMarker` holds the one marker: its bitmap is made once per value (a few cached), and it is moved or redrawn **only when the change's value or position changes** (hard rule 3), never merely because a fix came; it clears when there's no change ahead (the car is under the new limit, or the change is behind), the limits are off, or there's no heading.
- **Setting**: `announceLimitChanges`, default **on** (Settings → Alerts, "Announce speed limit changes"; in the backup).
- **Logged** to `alert-debug` as `limitAhead new=30 d=412`, and `limitChanged 50→30` when the panel's limit flips, so what was announced is checked against what happened. Tests: `RoadAheadFeedTest`, `LimitAnnouncerTest`; bench on the A61 (§15.3).

- **Overspeed audio**: none. Only an alert says you are over the limit (§11 step 9).
- **Power**: the panel only redraws when the shown speed or state changes, and it piggybacks on fixes that are already coming in.

### 8.5 Report a camera menu

**Goal**: report a camera while driving with **two taps** (the button, then the type), then check the details calmly after the drive and send them to PocketGPSWorld's **Submit Speed Cameras** form (`modules.php?name=Cameras&op=SubmitCamera`, login needed). PGW checks the reports, and verified new cameras earn subscription rewards.

**Car flow (one button)**:
1. Tap the **camera with a plus** at the top right (`ic_action_add_camera`; it was the ⚠ of the alerts until 2026-12-30). **At that moment** the app captures:
   - **position**: from car GPS if fresh, otherwise the phone (§10.7)
   - **direction of travel**: the heading at the moment of the tap, saved as one-way in that direction
   - **speed limit**: that of the camera being alerted on in the last 20 s, otherwise none; it is confirmed or set at review. The source is recorded as CAMERA or NONE.
   - **your speed**, shown at review and **never sent** to PocketGPSWorld, the **time**, and the nearest camera already in the database (for "not there" or "seen again")
   - Once a type is picked, a "My reports" marker at that spot. It **doesn't alert while you're still there**: it's quiet until you're 300 m from it, then alerts normally on the next pass. (Without this, the app said "My reports now" seconds after the tap; bench, 2026-10-12.)
2. **Which camera?** Three rows: **Fixed**, **Mobile**, **Specs** (average speed) (`CameraTypeScreen`; owner, 2026-12-30: "when pressing the capture button offer 3 types, fixed, mobile, specs and that will store the type. without a type don't store the submission for review"). What step 1 captured is held in memory from the moment of the first tap, however long the choice takes. **Only a pick saves it**: Back, or 20 s without a pick, saves nothing and says so.
3. Back on the map, a 5 s alert says what was saved ("Fixed camera saved", "40 mph, heading S") with **Undo**; below car API 5 it is a toast without Undo.
   - Total: **two taps**, nothing to say or type. The type can still be changed at review.

**No voice comment** (owner, 2026-12-30: "change the icon for capturing new camera, take the GPS location and your current speed and direction for review don't need speach to text"). The recording, the speech to text and the **microphone permission** are gone. The two columns they used (`audioPath`, `transcription`) stay in the table, unwritten, so an older report still opens and its recording is still deleted once it is sent or discarded.

**Buffering and end-of-drive review**:
- Reports are **buffered as drafts** on the phone. **Nothing is ever sent from the car screen or while driving.**
- **End of drive**: when guidance ends at the destination, or the car disconnects (the car session closes), and there are drafts, the phone shows a notification: **"3 camera reports to check"**. Tapping it opens the **Reports** tab.
- **Final review and submission happen only in the phone app** (Reports tab). The head unit never shows the review screen, the edit controls or a Send button; it only captures.
- **Review on the phone**: for each draft you can:
  - **check the map pin** and adjust it with fine nudges (move 10 m N/S/E/W)
  - **change the type**
  - **confirm or change the speed limit** (with its source shown: "from camera data" / "unknown")
    - The limit is saved **in mph whatever the display units** (2026-12-26): a km/h camera's limit becomes the nearest real mph limit (`LimitSnap`). The review and PocketGPSWorld's form are in mph.
  - **change the direction**: heading (±5°/±45° steps or "reverse"), plus **One way / Both ways**
  - see **your speed** at the tap
  - **type a comment**, if you want one
  - then press **Send**. There's also **Send all checked**.
- **Never while driving**: Send is disabled, and the submit worker refuses to run, while the phone is connected to Android Auto (`CarConnection` type ≠ NOT_CONNECTED) or has moved faster than 5 mph in the last 2 minutes. A queued send waits and retries once you've stopped.
- There's **no auto-send**. Every report is checked by you before it goes to PGW.
- **`PgwReportSubmitter`**: re-uses the `PgwClient` login and cookies (§6.1).
  1. GET `modules.php?name=Cameras&op=SubmitCamera` while logged in. Pick out the per-user hidden fields `POISubmitted`, `email`, `userid`, `Country` and `MAX_FILE_SIZE` from the page. **Never hard-code or log them.**
  2. Build a `multipart/form-data` POST to `modules.php?name=Cameras` that matches the browser's **"Send Entry"** button (`SendEntry`). **The fields were checked on 2026-10-11; nothing has been submitted yet:**

| PGW field | Type | Our value |
|---|---|---|
| `Action` | select | `1` Add New Camera · `2` Change existing camera · `3` Remove existing camera · `4` **Mobile Seen Again** |
| `idCam` | text | PGW camera ID, needed for Action 2/3/4. Our `Poi.extra` must keep the PGW camera ID. |
| `Latitude`, `Longitude` | text | Location saved when Report was tapped, 5 decimal places |
| `Type` | select | `0` Not sure · `1` Gatso (rear) · `2` Mobile · `6` Truvelo (front) · `8` Monitron · `88` Vector-SR · `3` Temporary (roadworks) · `5` Red light · `10` RedSpeed · `4` Specs · `888` Specs start · `777` Specs middle · `999` Specs end · `12` Video |
| `Speed` | select (**code, not mph**) | `0` Unknown · `7` Variable · `1`=20 · `14`=25 · `2`=30 · `15`=35 · `3`=40 · `16`=45 · `4`=50 · `17`=55 · `5`=60 · `18`=65 · `6`=70 · `8`=80 · `9`=90 · `10`=100 · `11`=110 · `12`=120 · `13`=130 · `19`=140 · `20`=160 |
| `Heading` | text | **Direction of travel** in degrees (our saved heading) |
| `Direction` | select | `0` Single direction · `2` Reversible (both) |
| `UsrComments` | textarea | Your comment + "Reported via AutoNavAlerts; heading 274°; ±6 m; road A61" |
| `mapCountry2` | select | `0` United Kingdom (`1` Ireland), from the location |
| `userphoto1/2` | file | Not used in v1 |

  - **Mapping our report types**:
    - MOBILE_SEEN with no known camera → Action 1, Type 2. With a known camera → Action 4 + `idCam`, as PGW asks: "report ALL active mobile camera sites even if they are already known… Select 'Mobile Seen Again'… enter the Camera ID".
    - NEW_FIXED → Action 1, Type 0 (Not sure), unless you pick Gatso/Truvelo on the phone.
    - NEW_AVERAGE → Type 4.
    - NEW_RED_LIGHT → Type 5.
    - NEW_RED_LIGHT_SPEED → Type 10.
    - CAMERA_GONE → Action 3.
    - WRONG_* → Action 2, with the details in the comment.
  - **Camera IDs**: as built `idCam` comes only from the OV2 download's `sourceId`. The form's "AutoFill Current Values" lookup by position for iGO sets is designed, not built (§16 row 19). Which endpoint that uses gets confirmed in phase 1, without submitting anything. If no ID can be found, the report is sent as **Action 1 with a comment** ("Mobile seen again at the known site at lat,lon") and you're shown the browser fallback option.
  - **PGW's tips are built in**: don't report warning signs or Traffic Master cameras (shown as a hint in the phone review screen), use the Comments box, and only report mobiles when a unit is actually there.
  3. Treat the response as success if it contains PGW's thank-you or confirmation text (recorded on the first real submission, which you'll do by hand). Otherwise FAILED, with the response saved for diagnostics (without personal fields).
- **Fallback** when the form can't be automated (fields changed, captcha): **"Open in browser"** opens the SubmitCamera page with the report details copied to the clipboard and shown on screen, so you can paste them.
- Status SENT/FAILED shows in the Reports screen. As built a failed submission is marked FAILED at once and offered for manual sending (Send again, or Browser); only the "still driving" case retries. The designed 3-attempt backoff is not built.

**Privacy**: a report only contains the camera location and the details above. Nothing is sent until you have reviewed it and pressed Send on the phone, and never while driving. Your own speed is never in what is sent.

---

## 9. Being the navigation app on the head unit

### 9.1 Default navigation app
- The manifest declares `androidx.car.app.category.NAVIGATION`, so Android Auto lists the app as a navigation app.
- The user picks it in Android Auto → Settings → Default navigation. On some versions, launching it once makes it the active nav app.
- `NavSession.onNewIntent` handles `CarContext.ACTION_NAVIGATE` with `geo:lat,lon`, `geo:0,0?q=address` and `google.navigation:q=…`. An address is searched for with Mapbox, coordinates are used directly, and then go to the RoutePreview screen. Assistant's "navigate to …" and links from messaging and calendar apps all come in this way.
- Phone: the manifest also registers an intent filter for `geo:`/`google.navigation:` VIEW intents. A "Send to car" share target queues the destination for the next car session, or starts it right away if a session is connected.

### 9.2 Split screen with media (Coolwalk)
- On Android Auto's split layout the nav app gets the large map area, and media and calls get cards. Navigation-category apps on NavigationTemplate get this without any extra code.
- We must:
  - keep important content inside the visible area (§8)
  - not show full-screen non-map templates while driving, and keep the list screens short
  - support the narrow and portrait head-unit layouts, which happen automatically through the templates; use the padding rules to keep the marker in the stable area

### 9.3 Background guidance
- **As built (2026-10-24): there is no foreground service of our own.** The host keeps `NavCarAppService` bound while the car is connected (§2 "Process model"), and Android counts that as in use: **location "While using the app" is enough, with the phone locked and its screen off** (owner, 2026-12-30: "remove the requirement for needing location always on"; "it need to work with the phone screen locked and powered off"). Background location is not asked for or declared. The ongoing next-turn notification is the host's own. A separate foreground service for phone-only background alerts is on the planned list (README).
- `TripPublisher` (session-level; 2026-10-12, owner: "nav updates on the driver's screen, not just the main screen") calls `NavigationManager.navigationStarted()` and then `updateTrip(Trip)` on **every** turn-by-turn update while guiding, **whichever screen is on top** (Search, More, the preview or the home map) and through reroutes. As built it is `car/TripPublisher`, created by `NavSession` and fed by `GuidanceController`, with `TripMapper`, so the cluster never goes stale while another of our screens is open. When another app is full screen, Android Auto shows our turn info in its rail and widget, and on the driver's screen (§12.4).
- `NavigationManagerCallback.onStopNavigation` (the user stopped from the system UI, or another navigation app took over) → logged (`Session hostStopNavigation`, then `Guidance stop caller=HOST`, §15.5) and `stopGuidance(HOST)` runs; the service stops. Our own Stop is `DRIVER`, so the two can be told apart in the log.
- **`stopGuidance(reason: StopReason)`** (`DRIVER`, `HOST`, `ARRIVED`, `ACCOUNT_CHANGED` when the Mapbox login changes) is the only way guidance ends. It resets everything the next route must not inherit; every call is logged with its caller.
- `onAutoDriveEnabled` (a DHU test hook) → start the simulator, only when a route is set (`start skipped: no route` otherwise; code review, 2026-10-23).
- **Guidance starts only on a route that is there** (owner, 2026-11-01): Go hands the previewed route to Mapbox, and with none ready it keeps the preview open and says "The route isn't ready yet" (hard rule 2: nothing that silently does nothing).
- In free-drive with no route, the service still runs while the car session is connected, so POI alerts keep working. It stops when the session is destroyed and nothing is being guided.

### 9.4 Audio coexistence
See §12.3. Media is **ducked, never paused**.

---

## 10. Location strategy

### 10.1 One feed for everything
| Step | Source | Used for |
|---|---|---|
| Our fix | `AdaptiveLocationSource`: the car's GPS while fresh (§10.7), else the phone's (`LocationManager`, `GPS_PROVIDER`, asked at 1 Hz, any faster fix accepted, §10.2), through `FixEstimator` | The alert engine, the speed panel, camera reports |
| The same fix, handed to Mapbox | `MapboxLocationFeed` (§19.4) | Mapbox places it on the road (`MapboxNav.position`): the car on the map, guidance, the road ahead (§19.6a) |

The alerts use our own fix, not Mapbox's road-placed one: their distances need the position as measured, and a wrong guess at the road must not move a camera's distance.

```mermaid
stateDiagram-v2
  [*] --> Phone : AdaptiveLocationSource.start()
  Phone --> Car : two car fixes in a row, each within 3 s (hysteresis, §10.7)
  Car --> Phone : no car fix for 3 s
  Car --> Car : car fix, fresh
  Phone --> Phone : phone fix at the phone's own rate
  Phone --> Simulated : Simulate drive (debug)
  Car --> Simulated : Simulate drive (debug)
  Simulated --> Phone : simulation stops
  note right of Car
    Every flip calls FixEstimator.resetTrack(reason)
    and is logged (Location source car to phone).
    Speed for the engine: car raw speed while fresh, else the estimator's.
  end note
```

### 10.2 Rate: what the phone offers, never forced
**The phone's GPS is taken at the rate the phone offers** (owner, 2026-10-24: "we should be using the rate that the car or phone can offer not forcing it", watching a bench drive stutter when fed at a forced 10 Hz: the car on the map glides between fixes, and bunched fast ones made it jump). The request asks for the natural GPS rate, **1 fix a second** (`AdaptiveLocationSource.GPS_HZ`), and **accepts any faster fix the phone already delivers** (`setMinUpdateIntervalMillis(0)`): it never drives the chip faster than it would run on its own, and never throws away a fix. At every speed, stopped or moving, and whether or not the car's GPS is in use. Before this (2026-10-12 to 2026-10-24) the phone was always asked for 10 Hz; that choice was for freshness after a restart (a slow rate left the car map at 0,0 until the next fix), which the 1 s interval still gives. The car's own GPS and speed stay at the fastest rate the car provides (§10.6–10.7).
- **Request**: Android's own `LocationRequest.Builder(1000 ms).setQuality(QUALITY_HIGH_ACCURACY).setMinUpdateIntervalMillis(0).setMinUpdateDistanceMeters(0).setMaxUpdateDelayMillis(0)` on `GPS_PROVIDER`, sent once when location starts. Fixes come in on the `adaptive-location` thread's Looper.
- **What arrives**: 1 Hz from most phone chips; more when another app or the chip itself runs faster. The rate actually delivered (a moving average of the time between fixes) is shown in the car's **More → GPS** row as "Requested 1 Hz · actual …". The request is never changed while running.
- **Speed** (`FixEstimator` in `:core`, its speed half; the heading half is §10.6a): the median of the last 3 `Location.speed` values when `hasSpeed()`; **a reported 0 is a real 0**. Displacement ÷ time is used **only when the fix carries no speed** (`!hasSpeed()`), against a reference fix at least **1 s** old, and only when the displacement exceeds max(3 m, the fix's accuracy) **on two fixes in a row** (one jitter spike can't become a speed); the displacement speed is itself the **median of its last 3 windows**, and standing still for 5 s re-anchors the reference so drift can't build up (as built, 2026-10-13); fixes with accuracy > 30 m are ignored. (Before, a reported 0 with 10 Hz jitter became distance ÷ 0.1 s: 1 m of jitter read as 22 mph while parked, which fed the engine, the panel, the report guard and the heading; found 2026-10-12.) The `Fix` records `speedSource` (gps / displacement / carRaw / simulated).
- **Power**: at the phone's own rate the GPS costs what any navigation app costs (§14); the earlier forced 10 Hz cost more, mostly when slow or parked with the car screen open.
- The old speed-dependent rate curve (`RateCurve`, `AdaptiveRateController` and the stored `gps_min_mph`/`gps_max_mph`/`gps_max_hz` values) was **deleted** on 2026-10-13 (code shrink); a backup file's old `gpsRate` block is ignored on restore. The median-of-three `SpeedSmoother` it held now lives with `FixEstimator`.

### 10.5 Lifecycle
**As built:** `AlertCoordinator.start()` (which starts `AdaptiveLocationSource`) runs from `NavSession.onCreate` to `NavSession.onDestroy`, i.e. while a car is connected, with the car session kept alive by the host (§2 "Process model", §9.3). It does nothing useful while every set has alerts turned off, until a set's alerts are turned back on.

---

### 10.6 Car speed from the head unit
Android Auto can pass the **car's own speed** to the app. The Car App Library reads it through `CarHardwareManager.carInfo.addSpeedListener` (car API level 3+, permission `com.google.android.gms.permission.CAR_SPEED`). The permission is a **runtime** one, so declaring it in the manifest isn't enough: the phone's Settings → Permissions asks for it with the others (`PermState.CAR_SPEED`, shown as "Car speed (speed panel uses the car's own speed)"). Without it the host refuses the listener: the host's log shows `SecurityException: The car app does not have the required permission: com.google.android.gms.permission.CAR_SPEED` on each car session start, nothing crashes, and the phone's GPS speed is used. (Found on the bench 2026-10-12: before this the app never asked, so car speed never worked.) The `Speed` object it returns has:
- **raw speed**: the car's measured road speed
- **display speed**: what the car's own speedometer shows, usually a few percent high
- **speedometer unit**: the car's mph/km/h setting

**Setting:** **Speed and location source** = **Car when available** (default) / **Phone only**. The same setting covers car GPS (§10.7).

**Rate:** the car's speed arrives **as fast as the host sends it** (as built: `CarInfo.addSpeedListener(executor, listener)` takes no rate parameter in the Car App Library; only the location listener has `UPDATE_RATE_FASTEST`, §10.7; owner, 2026-10-12: never a slower rate than the car offers), so the engine's speed is as fresh as the car's; the rate actually delivered is logged (`CarData firstSpeed`, the block header's Hz, §15.5) and shown in More → GPS.

**What each speed is used for** (when the car's speed is *fresh*, i.e. reported in the last 3 s):
| Use | Speed used | Why |
|---|---|---|
| Speed panel number | **Car display speed** | Matches the dashboard exactly |
| Alert engine (TIME-mode trigger distance, over-limit check) | **Car raw speed** | Accurate in tunnels, under trees and at low speed, and doesn't lag |
| Position and heading | **Car GPS** while fresh (§10.7), else the phone; the heading comes from `FixEstimator` over whichever feed is live (§10.6a) | The car's GPS is steadier than the phone's in the cabin; the estimator is reset on every handover |

The panel shows the **same fix the engine used** (`displaySpeedMps ?: speedMps`), so the dial and the engine can't silently diverge; before, the panel read the car's display speed and the engine the raw speed from different reports.

**Fallback:**
- If the car doesn't provide speed (the value status isn't SUCCESS), or nothing has arrived for 3 s, the phone's smoothed GPS speed is used, exactly as before. A car reporting raw 0 with status SUCCESS is logged (`CarData zeroFix`, §15.5) so it can't silently kill `moving`.
- The car screen's **More → GPS** row shows which source is in use, refreshed every second.

**Simulation:** during a debug **Simulate** drive the simulated speed is used, and car speed is ignored. The DHU only sends speed with `config/default_sensors.ini`.

### 10.6b Fuel type, and EV mode (owner, 2026-12-30: "if the car shares it and it's electric, automatically enable EV modes")
**Two sources, the car first** (owner, same day: "have a fall back for fuel type and ask the user in the settings, if the car provides it then that overrides the fall back setting"):
1. **The car**: `carInfo.fetchEnergyProfile` (car API 3+, runtime permission `com.google.android.gms.permission.CAR_FUEL`, asked for with the others), asked once per car session. Many cars leave it out.
2. **Settings → Vehicle → Fuel type** (`fuelType`): Not set (default), Petrol, Diesel, Hybrid, Electric, Other. Used whenever the connected car says nothing, and when no car is connected. The car's answer never changes the setting; while it is in use the page says so ("Your car says Electric, so that is used").

- **From the car's list**: electric alone is Electric; electric with anything else is Hybrid; then diesel, petrol (with E85), else Other. Unknown or empty is no answer.
- **An electric car turns on EV mode by itself, once.** `evSetAuto` records that the app did it. If the driver then turns it off, it stays off, until they pick Electric afresh in Settings. A driver's own "on" is never touched.
- **Any other fuel** (a hybrid too) turns off only what the app turned on. No answer from either source changes nothing.
- **What EV mode covers:** nothing the driver can see yet. Energy-efficient routes, its first use, are hidden until Mapbox offers them (§19.6, §19.6b); the setting is kept. As they are built: chargers offered (§18), with the car's own plug types (`evConnectorTypes`) as the vehicle profile. The zones that don't charge electric cars go by the fuel itself (§6.6).
- Independent of "Speed and location source", which is about position and speed only. Logged as `CarData fuel types=… fuel=…` (§15.5). `fuelType` is in the settings backup; `evSetAuto` is not.

### 10.6a Heading
`FixEstimator` (`core/location/FixEstimator.kt`, pure, tested; its heading half is referred to as `HeadingEstimator`, its speed half as `SpeedEstimator`, §10.2) turns the live feed into a heading **with an accuracy estimate**, so the direction rule (§11 step 3) and the dimming of facing-away cameras (§8.1) know how far to trust it (2026-10-12).
- **Track**: the bearing over an **adaptive chord** of clamp(speed × 2 s, 10–60 m) behind the car (10 m at a crawl, 60 m above 30 m/s), smoothed with a circular EMA. Its accuracy is `headingAccuracyDeg ≈ atan2(2 × accuracy, chord)`: 3 m fixes over a 40 m chord give about 8.5°.
- **GPS bearing**: blended with the track by inverse variance when the speed is over 3 m/s, `bearingAccuracyDegrees` ≤ 20° and the bearing is within 45° of the track. **Stale-bearing guard**: a bearing that is bit-identical for 10 or more fixes while the track has turned more than 20° is marked stale and ignored (the emulator reports 0° on every fix, found on the bench 2026-10-12; some cars repeat the last value).
- **No heading when still**: after 30 s under 1 m/s the heading is **null**. (A parked car used to keep its last heading, and 5 m of jitter could invent a new one, which consumed alert stages for cameras within range before the car ever moved.) **The chord ring is emptied whenever the speed is under 1 m/s** (as built, 2026-10-13), so a chord never spans a stop and moving off in a new direction can't read as the old one through parked jitter.
- **Right after a reset** (`resetTrack`, below) the ring is empty, so until a chord of at least 10 m exists the heading is the **GPS bearing alone** when it's trustworthy (over 3 m/s, accuracy ≤ 20°, not stale), otherwise none (as built, 2026-10-13).
- **`resetTrack(reason)`**: on a car↔phone handover (§10.7), a gap over 5 s, a jump over 200 m, and when simulation starts or stops; logged as `Location TRACK_RESET reason=` (§15.5).
- **What the engine sees** (as built: `LocationSource` is one enum in `core.location`, aliased by `core.alerts` since 2026-10-25; `FixEstimator` has its own `SpeedSource`/`HeadingSource` and the engine's `Fix` has its own, mapped by `EstimateMapper` in `AdaptiveLocationSource.kt`; the estimator's `DISPLACEMENT` is the engine's `DERIVED`, and the two names are kept because the recorder logs `displacement` and the engine `derived`): the `Fix` carries `headingSource` (track / gps / blended / none), `headingAccuracyDeg`, `speedSource`, `displaySpeedMps` (the car's dial speed when there is one), `locationSource` (car / phone / simulated) and `accuracyM`, all defaulted so `:core` callers without them still compile. Tests: `FixEstimatorTest`, `FixEstimatorResetTest` (§15.1).

### 10.7 Car GPS for location
The car's GPS position is read through `CarHardwareManager.carSensors.addCarHardwareLocationListener(UPDATE_RATE_FASTEST, …)` (car API 3+, uses the existing fine-location permission). It's controlled by the same setting as speed, renamed **Speed and location source**: **Car when available** (default) / **Phone only**.

- **Primary feed:** while the car's location is **fresh** (a fix in the last 3 s, with status SUCCESS), car fixes feed the alert engine, the per-fix marker redraw, the report snapshot and the free-drive camera checks. Phone fixes are ignored during that time.
- **Phone as backup:** while car GPS is fresh, phone fixes are ignored for alerts (the phone keeps reading at its own rate, §10.2). If the car stops reporting for 3 s, phone fixes take over straight away.
- **Hysteresis** (code review, 2026-10-23): once on the phone, the car takes over again only after **two car fixes in a row**, each within 3 s of the last. Before, a head unit reporting at about 0.5 Hz sat on the 2 s freshness edge and flipped car↔phone on most fixes, and every flip reset the track (no heading for a few fixes).
- **Rate:** the car's position is requested at **the fastest rate its GPS unit can provide** (`addCarHardwareLocationListener(UPDATE_RATE_FASTEST, …)`; owner, 2026-10-12), never a slower one; the car decides what it can deliver, and the delivered rate is logged (`CarData firstLocation`, the block header's Hz, §15.5). The phone is asked for 1 Hz and any faster fix is accepted (§10.2).
- **The map and the guidance follow the same position**, the car's GPS included, since Mapbox is fed our fixes (§19.4). Google's SDK could only follow the phone.
- **Handover reset** (2026-10-12): every car↔phone flip calls `resetTrack(reason)` (§10.6a) and is logged (`Location source car→phone (+ms since last car fix)`, §15.5). Before, the heading anchor and the speed smoother carried across the two feeds.
- **Clock:** the engine's and the estimator's times are the fix's `elapsedRealtimeNanos` (the time since boot, the same base for phone, car and simulated fixes), else its arrival time on that clock (code review, 2026-10-23). `Location.time` is a GNSS or car clock and was mixed with the wall clock when a feed stamped 0, which could make a gap or a stale clear look minutes long.
- **Diagnostics:** **More → GPS** shows "Location from car / phone" and "Speed from car / phone", refreshed every second.
- **Simulation:** during a debug Simulate drive, simulated positions are used and car GPS is ignored; `setSimulated(false)` is also applied when the session is destroyed or the simulated drive arrives, not only on stop. The DHU provides car location with `config/default_sensors.ini`.

## 11. Alert engine maths

Inputs per fix: position *P*, smoothed speed *v* (m/s), heading *h*, plus the route polyline if one is set.

- **Heading**: from `FixEstimator` (§10.6a): a chord track blended with the GPS bearing when it's trustworthy, with an accuracy estimate (`headingAccuracyDeg`), and **null** after 30 s under 1 m/s, so a parked car has no heading and no **new** alerts start until the speed is over 2 m/s. (The emulator's fixed 0° bearing, which made every camera on a southbound road fail the direction check on the bench, A61 Sheffield → Derby, 2026-10-12, is caught by the stale-bearing guard.)
- **Speed** *v* is the car's raw speed when fresh, otherwise the GPS speed (§10.6), in m/s, and every time-based distance is converted from it on every fix.

For each candidate *q* in the cached cells, with the set's and category's alerts on and not `hiddenByReport`:

1. **Distance**: *d* = haversine(*P*, *q*). Skip if *d* > `maxLookahead`, which is the trigger distance + 200 m, capped at 3 km.
2. **Ahead of you**: β = bearing(*P*→*q*). Keep if |angleDiff(β, *h*)| ≤ **45°** (owner's choice, 2026-10-12; was 30°, widening to 45° only within 150 m). Parallel roads are still filtered by step 4.
3. **Direction check** (**hard rule**, §1.3: never dropped or loosened; a camera with a bearing in its data is never treated as "any direction"; tests cover both facing and opposite). A camera's direction matches when its stored bearing is within **45°** of the car's current heading *h* **or** within 45° of the bearing β from the car to the camera (the road must be turning towards it); the camera must still be ahead (step 2: within 45° of the heading, or closer than 15 m) and the ONE_WAY / BOTH semantics are unchanged:
   - ANY or no bearing: passes
   - ONE_WAY: passes if |angleDiff(*q*.bearing, *h*)| ≤ 45° **or** |angleDiff(*q*.bearing, β)| ≤ 45°
   - BOTH: passes if either of those holds for *q*.bearing **or** for *q*.bearing + 180
   - An opposite-facing camera cannot pass either test. The bearing-to-camera alternative was **approved by the owner on 2026-10-12 as an amendment to the direction hard rule** (a camera just past a bend is faced only once the car has turned); the 45° tolerance itself is unchanged. **As built (2026-10-13): the β alternative applies only while the camera is properly ahead** (|angleDiff(β, *h*)| ≤ 45°), not in the "closer than 15 m" case of step 2, so a camera the car is practically on top of is judged against the heading alone.
   - **Error budget**: the 45° has to absorb the data's 22.5° compass quantisation (PGW OV2 bearings are 8-point), up to 5° of heading error (§10.6a) and a few degrees of curve, which is why nothing else may eat into it.
4. **Route matching** (only with a route): the cross-track distance from *q* to the route polyline **ahead** of you, the next 3 km of segments, found by `RoutePolyline` in `:core` (segments behind are never matched; the whole route was, 2026-10-12). **When the car itself is more than 50 m from its segment it is off the route** (no reroute yet, or the route took a road parallel to the one being driven), and the route then says nothing about the road the car is on: the matcher returns "no route" and the road ahead below is used until the car is back on a route (logged `Guidance carOffRoute d=` / `carOnRoute`; 2026-10-13). **The car is located once per fix, from the car's position** (`GuidanceController.locateCar`, before the engine runs), and the matcher then only measures each POI against the route ahead (bench, 2026-10-23: the matcher had located the "car" at every POI it was asked about, so the car's place on the route jumped from camera to camera and any camera over 50 m from the route made the car look off-route, sending that camera to the looser free-drive corridor; the log flipped `carOnRoute`/`carOffRoute` several times a second). **The car's own segment is chosen among segments running the car's way** (bearing within 90° of the heading; without a heading, or when no segment matches, the plain nearest one): on the bench (2026-10-13) a route from a parked car went north first, U-turned at a roundabout and came back south along the same A61, and the nearest-segment snap pinned the car to the northbound leg 10 m away, so every southbound camera was "off road" by over a kilometre and nothing alerted. If it's more than **50 m**, drop the POI, which removes cameras on parallel roads. Without a route, a **lateral offset** check is used instead: *d*·sin(angleDiff(β, *h*)) must be ≤ **max(40 m, *d*·sin 12°)** (`Config.freeDriveFarDeg`): 40 m inside 192 m, where the 2nd and passing stages live, widening with distance so a bend or heading noise doesn't reject a camera at first-stage range. (A fixed 40 m was 4.9° at the 70 mph first trigger of 469 m, so the 1st fired late or not at all on any bend.) The 12° budget: ≤ 5° of heading error, a few degrees of road curve over the lookahead, and GPS lateral noise.
   - **Free drive follows the road ahead, not a straight line** (owner, 2026-10-23: "mobile camera alerts are for road we are not on", then "its fired again"; chose "road only"; and 2026-12-30: "we are not on it so it should come into scope if we turn onto that road only"). A straight corridor let through a camera on a nearby road roughly parallel to ours and facing our way: on the bench one alerted from a road 211 m away, another from 496 m. So in free drive, and in guidance while the car is off the route, `RoadAheadMatcher` gives the engine a camera's distance from the road ahead, checked against the same side tolerance as a route (50 m, 100 m for mobile sites). `AlertCoordinator.matcherFor` takes the road from the first of these that has one:
     1. **Mapbox's road ahead** (`RoadAheadFeed`, §19.6a): 3 km of the most likely path, used while it is under 5 s old and the car is within 50 m of it.
     2. **The straight corridor** above, without it, or past its end.

     **Trade-off (owner's choice): a camera on a road you are about to turn onto is silent until you are on that road;** the stages already passed are then marked fired and the next one is spoken (often SECOND or PASSING). The direction rule (step 3) is unchanged and applies to all. `alert-debug` says which is in use: `Alerts roadAhead mapbox` or `none`.
   - **Tracked latch** (2026-10-12): once a POI has passed ahead + direction + corridor it is marked tracked and stays valid for its stages until it is clearly behind, far outside the corridor, or its direction is off by more than 90°, so a moment of heading noise on the approach can't drop it between stages. **"Far outside the corridor" as built (2026-10-13): lateral > max(side tolerance, 2·*d*·sin 12°) in free drive (twice the entry corridor), or > the route tolerance with a route.
   - **Mobile camera sites get 100 m** for both checks (PGW mobile and pending-mobile sets, and mobile reports): a site is marked where the van parks (bridge, lay-by, verge), often 50–100 m from the carriageway's centre. Found on the bench, 2026-10-12: a PGW mobile site on a motorway, 62 m off the route and facing the right way, was dropped by the 40 m check. Fixed, red-light and average-speed cameras keep 40/50 m so parallel roads stay filtered. The direction check (step 3) applies to all, unchanged.
5. **Alert stages**: three per POI, defined in §11.1. Each fires once, when *d* ≤ that stage's trigger distance. The lead time is in **seconds** and is always converted through the **current speed**: on every fix `triggerMetres = max(floorMetres, speedMps × seconds)`, never a fixed distance. **Trigger ratchet** (owner, 2026-10-12): per POI, the trigger is `max(previous, trigger(v))` from the moment the camera comes into range, i.e. it uses the highest speed seen since then, so the distance never shrinks during an approach and braking cannot shorten the warning. (Before, the trigger shrank with the speed on every fix, which felt like wrong timing.)
6. **Missed-passing safety net**: if a POI that passed steps 2–4 suddenly goes from ahead to behind (|angleDiff(β, *h*)| > 90°) within 150 m, and its passing alert hasn't fired yet, the passing alert fires right away. This covers a GPS jump or slow fixes that skip over the 20 yd mark. When sound is on the passing alert can't be missed. **PASSING may fire below 2 m/s** (down to 0.5 m/s) once the POI was ahead-and-valid, so a crawl past a camera isn't silent (2026-10-12).
7. **Deduplication**: per POI it keeps `{firstFired, secondFired, passingFired, closestD, firedAtMs, firedAtD, lastSeenMs, firstTriggerM, secondTriggerM, tracked}`. **Stage flags are set only when an event is emitted** (2026-10-12; before, they were set before the rate limit decided not to speak, so a suppressed stage was gone for good). The state is cleared once *d* is past its lowest point by more than 100 m (you've passed it), when the POI is more than **2 km behind**, when a stage fired but there was no approach for 90 s (*d* ≥ `firedAtD` − 30 m: parked jitter had consumed the stage; **not once PASSING has fired**, so waiting at a red-light camera's stop line doesn't say PASSING again on moving off, 2026-10-13), or when the POI has been out of the candidate cache for 60 s (`prune(now)` at the end of `onFix`). Each clear writes the `PASSED` summary line (§15.5). That way the same POI re-alerts on a later pass but not twice on one approach.
   - **Events are never dropped.** The engine has no rate limit (the old 3 s window, with a never-reset "closer than the last one" rule, lost one of two cameras at a junction for good). `NavTts` serialises speech (§12.3): the newest stage per POI replaces an older one still waiting; a FIRST or SECOND that has become stale (by distance) is not spoken; **PASSING cuts in on anything else being spoken and is never dropped**.
   - If one fix crosses several thresholds at once (because of high speed or a late cell load), only the closest stage is spoken. For example, crossing the 1st and 2nd together speaks the 2nd. The skipped stages are marked as fired.
8. **Average-speed zones**:
   - **With marked start and end** (sources that tag ZONE_START/ZONE_END):
     - Going past a ZONE_START POI that passes the checks starts zone mode, with the limit taken from that POI.
     - While in the zone, the overspeed check runs on each fix.
     - A ZONE_END POI ends it with a "Leaving zone" alert.
   - **PGW (all SPECS points are type 4, with no start or end)**: zones are worked out from **chains of points**.
     - **A zone is only real if it has a camera ahead.** When you pass a type-4 POI that passes the checks while you aren't in a zone, zone mode starts ("Entering average speed zone, {speed} limit") only if another type-4 POI **with the same limit** is ahead of you, facing your direction (as built: its bearing within 60° of the heading), within the gap (5 km). A lone SPECS point, or the last camera of a zone you joined part-way through, doesn't start a zone: there's nothing ahead to time you against.
     - Each later type-4 POI you pass (one that passes the direction check) keeps the zone going and updates the limit if it changes.
     - **Passing the last camera ends the zone.** When you pass a zone camera and no same-limit type-4 POI is ahead within the gap, you hear "Leaving average speed zone" there, not 5 km later.
     - The zone also **ends** when no type-4 POI that passes the direction check is ahead within **5 km**, or none has been passed for **5 km** (SPECS points are usually ≤ 2–3 km apart). Then you hear "Leaving average speed zone". Only same-limit points count as "ahead", so a nearby zone with another limit (common in cities, where SPECS 20 and SPECS 30 zones touch) can't keep a finished zone open.
     - **A jump ends the zone.** If two fixes in a row are more than 1 km apart (GPS lost in a tunnel, a bench `geo fix` jump), the zone ends with no alert: we can't know which road you're on now. Zone mode starts again at the next camera that passes the checks.
     - The 5 km gap is a setting.
     - Optional pre-processing at import: `ZoneChainer` groups type-4 points by nearest neighbour (≤ 5 km, bearing within ±30°) into `zoneId` chains and marks the ends of each chain. That improves the "entering" alert at the first camera, but the engine also works without it.
   - The zone also ends after 30 km or 30 min without an end POI.
   - **What a zone alert shows.** Zone alerts (enter, over the limit, leave) belong to the zone camera you last passed: its id, its set's icon (for PGW that's the set for the limit, e.g. "SPECS 50", so the icon itself shows the limit) and its limit. The over-the-limit text names the limit: "Average speed zone, 50 mph limit, you are over the limit" (spoken "…50 miles per hour limit…"). The banner's subtitle also gives the limit. Before this, zone alerts had no POI, so they showed the generic average-speed icon and no limit.
9. **Overspeed**: if the POI or zone has a limit and *v* > limit × (1 + `overspeedPct`). It's set with a **slider from −5% to +20% in 0.1% steps**, defaulting to **−0.1%** (so the warning triggers just below the limit, at 99.9% of it), the alert gets an "you are over the limit" suffix. In a zone, a repeat overspeed chime can play at most every 15 s. **Which limit** (2026-10-13): a zone camera is judged against the zone's limit; any other camera inside the zone (a 30 red-light camera in a 50 zone) against its own, and the zone's only when it has none. Passing a zone camera with no limit (variable) keeps the zone's limit. `overspeedPct` is **updated in place**; the engine is no longer recreated when it changes (that lost every POI's state, 2026-10-12).
10. **Trace** (`fun interface Trace` with `verdict(...)`, `stage(...)` and `cleared(...)`; an optional constructor parameter, zero cost when null; 2026-10-12): the engine reports each **change** of a POI's `Verdict` inside the lookahead (`AHEAD_OK`, `WRONG_DIRECTION` (shown dimmed, "facing away"), `OFF_ROAD`, `BEHIND`, `OUT_OF_RANGE`, `NOT_MOVING`, `NO_HEADING`: the one enum `classify()` gives the marker layer, §8.1), every stage with the distance, speed, heading, camera bearing and expected distance, and every state clear with its reason. The app writes them to `alert-debug.log` (§15.5). Only on change, never per fix. The speed-limit-ahead announcement (§8.4a) goes through the same speech path at FIRST priority.

```mermaid
flowchart TB
  F["Fix: position P, speed v, heading h (none when still)"] --> MV{"heading known and v over 2 m/s?"}
  MV -- no --> N0["No new alerts (NO_HEADING or NOT_MOVING). A tracked POI may still get PASSING down to 0.5 m/s"]
  MV -- yes --> C["Each candidate q in the cached cells, set and category alerts on, not hiddenByReport"]
  C --> S1{"1. d = haversine(P, q) within maxLookahead (trigger + 200 m, at most 3 km)?"}
  S1 -- no --> V1["OUT_OF_RANGE"]
  S1 -- yes --> S2{"2. ahead: angle between bearing(P, q) and h within 45°, or d under 15 m?"}
  S2 -- no --> V2["BEHIND"]
  S2 -- yes --> S3{"3. direction, the hard rule: ANY passes; ONE_WAY: camera bearing within 45° of h or of bearing(P, q); BOTH: either of those for the bearing or the bearing plus 180°"}
  S3 -- no --> V3["WRONG_DIRECTION: drawn dimmed with its arrow, never alerts"]
  S3 -- yes --> S4{"4. on the road: cross-track to the route ahead (RoutePolyline) or the road ahead (RoadAheadMatcher) within 40/50 m, 100 m for mobile sites?"}
  S4 -- no --> V4["OFF_ROAD"]
  S4 -- yes --> T["AHEAD_OK: tracked latch; trigger per stage = max(previous, floor, v × seconds), the ratchet"]
  T --> ST{"5. d within the stage's trigger?"}
  ST -- "1st, then 2nd" --> EV["AlertEvent FIRST / SECOND (several at once: only the closest is spoken)"]
  ST -- "d within max(45.72 m, v × 5 s), one fix ahead" --> PASS["PASSING: compulsory while sound is on, never dropped; the behind-net fires it if a fix skips past within 150 m"]
  T --> Z["8. Average-speed zones: start only with a same-limit camera ahead, end at the last camera, a 1 km jump ends it"]
  T --> O["9. Over the limit: v over limit × (1 + overspeedPct), default −0.1%"]
  EV --> TR["10. Trace: every verdict change, stage and clear to alert-debug.log"]
```

*The steps are numbered as in the text above. Verdicts are the `Verdict` enum in `core/alerts/AlertTrace.kt`, shared with the marker layer (§8.1).*

### 11.1 Alert stages
| Stage | Settings | Default | Can be turned off? |
|---|---|---|---|
| **1st alert** | Mode FIXED (distance) or TIME (seconds ahead at the current speed, with a minimum distance). In TIME mode it is **15 s before the final alert**, whatever that is set to (2026-12-30; until then the slider set these seconds) | **TIME: 15 s before the final alert** at the current speed, min 242 m (265 yd) | No. Its distance can be set, but the stage stays (turn the whole set's alerts off to remove it). |
| **2nd alert** | Turned on/off; mode FIXED or TIME; distance and minimum. In TIME mode it is **7.5 s before the final alert** | On, **TIME: 7.5 s before the final alert** at the current speed, min 142 m (155 yd) | Yes |
| **Passing alert** ("Final alert" on the phone) | **Its distance is along the road ahead**, the route's or Mapbox's in free drive (2026-12-31: measured the way the car points, it came at 92 m in place of 67 m before a camera round a bend). Never taken as more than 1.5 times the straight line, all that a right-angled turn can make it, so a road matched wrongly can't make it late; with no road known, the way the car points, as before (`RouteMatcher.alongRoadM`). **The global Alert lead time, `finalAlertSeconds`, 5–30 s, default 5** (owner, 2026-12-30: "Alert Lead time should be the global setting for the final alert the timing works backwards from and it should have a slider from 5s to 30s"), never under the 50 yd floor. The rest of this cell is how the default was arrived at, and holds for any N in place of 5. None per set: **at least 5 s before the camera at the current speed, never less than 50 yd (45.72 m)** (owner, 2026-12-26: "they fire too late it should be 5 seconds before passing the alert position"). `passingTrigger = max(PASSING_METRES, speed × PASSING_LEAD_S)` with 5 s = 67 m at 30 mph, 112 m at 50 mph, 156 m at 70 mph (the floor up to 20 mph), **and it fires on the last fix before that mark, not the first one after it**: fixes come once a second, so the engine looks one fix ahead (`along − speed × the time since the last fix < trigger`, at most 1.5 s), which gives 5 to 6 s. On the owner's drives the 3 s alert fired 2.0 to 2.6 s before the camera on all six approaches, its voice started 0.4 s later, and it ended between 0.9 s before the camera and 0.3 s after it. The 1st and 2nd move out with it (below). **Before (2026-11-01): 3 s at the current speed, never less than 50 yd** (owner, 2026-11-01: "the final alert for the camera POI is also firing late it needs to fire at 50 yards at 10mph and then work out my speed there after", then chose "50 yd floor + time to speak": 1 s ahead plus about 2 s to say it, so the words end before the camera; on the bench at 67 mph the 1 s alert fired at 24 m and its 1.2 s of speech started 0.3 s later, finishing about 20 m past the camera. `passingTrigger = max(PASSING_METRES, speed × PASSING_LEAD_S)` = 46 m up to 34 mph, 67 m at 50 mph, 94 m at 70 mph. **Before (2026-10-24): 1 s at the current speed, never less than 20 yd (18.29 m)** (owner, 2026-10-24: "the now alert should happen 1 second before it not after", "the alert should use time at current speed", on a long bench drive at 55 mph with 1 Hz fixes, where a fixed 20 yd fell between fixes and the alert came from the behind net, after the camera; before that fixed 20 yd from 2026-10-23, and 100 yd before that). `passingTrigger = max(PASSING_METRES, speed × PASSING_LEAD_S)` on every fix from the current speed (24.6 m at 55 mph, 31 m at 70 mph; the floor below 41 mph), measured along the track | 5 s, ≥ 50 yd | **No. Compulsory whenever sound is on for the POI** (`soundOn`, §4.2). With sound off it's skipped and only the visual alerts run. A camera that is tracked stays `AHEAD_OK` until it is behind (the tracked latch, §11 step 4), so one set back from the road still gets it, **measured along the track** (review, 2026-10-24: the trigger is the camera's along-track distance, *d*·cos(angleDiff(β, *h*)), not the straight-line *d*, so a camera 30 m beside the carriageway, which never comes within 18 m in a straight line, is announced as the car draws level with it rather than one fix after it is behind; for a camera straight ahead the two are the same); one the car never draws level with gets it from the missed-passing safety net (step 6) as it goes behind. |

- **Where it's set**: **Alert lead time, one global slider** in Settings → Alerts, **is the final (passing) alert's own time: 5–30 s before the camera, default 5** (owner, 2026-12-30: "Alert Lead time should be the global setting for the final alert the timing works backwards from and it should have a slider from 5s to 30s"). The 1st and 2nd are worked backwards from it, always 15 s and 7.5 s earlier (`AlertStage.DEFAULT_FIRST`, `DEFAULT_SECOND`), so at the default nothing moves: 5, 12.5 and 20 s. At 30: 30, 37.5 and 45 s. Before (2026-10-12), it set the 1st alert at 15–60 s with the 2nd at half. It is stored under a **new name** (`finalAlertSeconds`), so an old 15 is never read as a 15 s final alert; an old backup's `alertLeadSeconds` is passed over. `AlertCoordinator` gives it to the engine (`AlertEngine.passingLeadS`) at once, no reload. A set's stored seconds (`a1_seconds`/`a2_seconds`) stay in the database, unread. Per set, the editor (§13) keeps enabled, map, sound, the mode and the floor metres. A stage set as a **distance** stays at it: if the final alert comes from further out, that stage is passed over. With a long lead time below about 15 mph, the 2nd can fall inside the final alert and is passed over too; the final alert is never lost. The words are the set's own, and the default final text says "now", so a driver who chooses a long lead time may want to change it. **Per-category overrides and dismissing the passing alert: not implemented.** Distances are entered in the user's units.
- **Measured out from the passing alert** (owner, 2026-11-01: "the rest of the alert stages should then work out from that", choosing "add the slider's time on"): in TIME mode the 1st and 2nd alerts are the passing alert's distance **plus** 15 and 7.5 seconds at the current speed, `D = max(metres, passing + v × seconds)`, so the warning time is counted from the moment the passing alert would fire. At 70 mph with N = 15: passing 156 m, 2nd 156 + 235 = **391 m**, 1st 156 + 469 = **626 m**; at 30 mph: passing 67 m, 2nd 168 m, 1st 268 m (with the 5 s passing alert of 2026-12-26). FIXED stages are unchanged. The floors (242 m, 142 m, and the 1st at least 100 m beyond the 2nd) stay as minimums. The worked numbers in the next bullet are the 2026-10-12 rule, before the passing distance was added. **Zones still start and end at their cameras**: the zone chain (§11 step 8) counts a camera as passed when the car reaches it, judged by the old mark (1 s at the current speed, never under 20 yd; `AlertEngine.ZONE_PASS_M`/`ZONE_PASS_LEAD_S`), not by the passing alert, which now comes 5 s ahead; otherwise an average-speed zone would open and close about 5 s before its cameras (AGENTS §3.2: zones end at the last camera).
- **Trigger distance**: FIXED `D = metres`. TIME `D = max(metres, v × seconds)` on **every fix**, with *v* the **current speed** in m/s (the car's raw speed when fresh, otherwise GPS; §10.6), never a fixed distance, so the warning time stays the same at any speed. Worked numbers at the default 15 s: 70 mph (31.3 m/s) → **469 m**, 50 mph (22.4 m/s) → **335 m**, 30 mph (13.4 m/s) → 201 m, lifted to the **242 m floor**; the second stage uses half the seconds (7.5 s → **235 m** at 70 mph, 168 m at 50 mph, floor 142 m). At 60 s: 1877 m and 938 m at 70 mph. The floors keep the 2nd outside the passing alert at low speed and the 1st 100 m before the 2nd. **Ratchet** (§11 step 5): the distance never shrinks during an approach, since it uses the highest speed seen since the camera came into range, so braking cannot shorten the warning.
- **Existing sets**: DB v7 (`MIGRATION_6_7`) moves sets still on the old defaults (1st TIME 30 s / 457 m, 2nd FIXED 274 m) to the new ones; sets the user changed are left alone.
- **Validation** (in the editor, and again at runtime):
  - D(2nd) must be at least 142 m (155 yd), a fixed floor (`AlertEngine.SECOND_FLOOR_M`); it was 100 yd + 50 m and stayed 142 m when the passing alert moved (now at least 5 s ahead, never under 50 yd)
  - D(1st) must be at least D(2nd) + 100 m
  - In TIME mode the rule is checked at the current speed every fix. If the times shrink the gap, the 2nd distance is held to D(1st) − 100 m; the passing distance is never moved.
- **What each stage does**:

| Stage | Visual | Speech | Car `Alert` / notification |
|---|---|---|---|
| 1st | The camera alert on the map (§12.1) | 1st template | New alert, id = POI |
| 2nd | The same alert, its text changed in place | 2nd template | Replaces the 1st (same id) |
| Passing | The same alert with the passing text; the marker is emphasised (§8.1) | Passing template | Replaces; goes after 7 s |

**Output** (as built): the core `AlertEvent(poiId, kind = FIRST|SECOND|PASSING|ZONE_ENTER|ZONE_EXIT|OVERSPEED, distanceM, overspeed, priority, triggerM, staleBelowM)`; priorities PASSING 100, SECOND and OVERSPEED 50, the rest 10. The app's `AlertCoordinator` resolves the set, category, icon, display and spoken text into an `ActiveAlert` for the dispatcher (§12).

**Cost**: the 5×5 cell cache holds about 10–200 POIs in the UK. Each fix does about 200 haversine and bearing calculations, well under 0.1 ms. Even at 10 fixes a second the CPU cost is negligible.

---

## 12. Alert dispatch

`AlertDispatcher` takes `AlertEvent`s on a channel and decides where each one goes based on what's showing:

| State | Visual | Speech | Cluster |
|---|---|---|---|
| Our car screen in foreground | Alert banner on the map (§12.1) | NavTts | Trip update (if guiding) |
| Car connected, another app full screen (e.g. media) | Nav heads-up notification | NavTts | Trip update (if guiding) |
| Phone only (no car) | Phone heads-up notification | NavTts | — |

**As built:** the dispatcher has no lifecycle or connection check of its own. `NavSession` sets `AlertDispatcher.carSink` on create and clears it on destroy; `dispatch` tries the sink (the banner, which needs the map surface) and falls back to the heads-up notification when there is no sink or it returns false. The same navigation-category notification serves "another app on top" and "phone only".

```mermaid
flowchart TB
  E["AlertEvent + ActiveAlert from AlertCoordinator (alert thread)"] --> D["AlertDispatcher.dispatch(alert, event, speak)"]
  D --> V{"CarAlertSink set and the map surface ready? (NavSession sets it while the car screen exists)"}
  V -- yes --> Q["AlertCards + AlertCardQueue (main thread): one card at a time, most important first, in step with the voice (§12.1)"]
  Q --> B["CameraAlertView on the map; host Alert only while the surface doesn't exist"]
  V -- no --> N["Heads-up notification, navigation category, CarAppExtender, id = POI id (§12.2); Android Auto shows it over other apps"]
  D --> SP{"speak? (sound on for the set, not muted, not Silent mode)"}
  SP -- yes --> T["NavTts.speak(text, priority, poiId, kind, distance, staleBelowM)"]
  SP -- no --> M["Visual only; the scheduler records MUTED"]
  T --> SS["SpeechScheduler (§12.3)"]
  SS -- "words started / ended, by card id" --> Q
```

*As built there is one notification path for "car connected, another app on top" and "phone only": the same navigation-category notification.*

### 12.1 The camera alert on the map
Drawn by us on the map surface, in the same `Presentation` as the map (`CameraAlertView`), with **Mapbox's own status message** (`MapboxStatusView`, §19.5a), not with Android Auto's `AppManager.showAlert`: the host puts its card at the top beside the rail and slides it in, and the owner wants the alert to **sit at the bottom**, steady.
- **Where:** in the map's bottom row, centred on the car. The trip (left) and the road's name (right) stay beside it wherever all three fit: the alert is measured with its own text and moves off the car's middle before anything goes. On a row too narrow the road's name **moves up a line, the limit and speed over it**, for as long as the alert shows (owner, 2026-12-31, with a picture at 1080p: "there is room at this resolution", "you not being resolution aware are you"). It goes only where a line up it would reach the car, and the trip only when the alert needs its place (`BottomRow` in `:core`, tested; owner, 2026-12-30: "on screens where everything fits don't do that"). It appears and goes in place, with no slide.
- **What:** the set's icon, the alert's text and, under it in bold, "140 yd · 20 mph". **Neither is said twice on the card** (owner, the same day): the text's own distance or limit is left out there (`AlertTemplateRenderer.cardTitle`), and still spoken. There is no timer bar (it went with our own banner, §19.5a).
- **Updates:** the SECOND and PASSING alerts for the same POI change it in place.
- **Two alerts at once: one after another, the most important first** (owner, 2026-12-24: "should play one after another most important 1st"; cards "follow the voice"). Before, each new alert replaced the last at once, so when two fired on one fix the **least** important covered the passing alert. Now `AlertCardQueue` (`:core`, pure, tested), driven by `AlertCards`, holds the card showing and those waiting:
  - **Nothing showing:** the card appears at once; it doesn't wait for the voice, for a direction being spoken or for a slow speech engine.
  - **Another POI's card showing:** the new card waits until **its own words start**. A **PASSING takes the screen at once** (its speech cuts in too, §12.3), except from another PASSING; the card it displaces waits and comes back when its words are said again. A zone message for the camera just passed waits its turn as well, so it no longer wipes the passing card.
  - **Skipped:** a waiting card goes only when its speech was dropped as stale or replaced (§12.3). An engine error still shows it.
  - **Next:** when a card's time runs out (8 s, 7 s passing) or it is tapped, the most important waiting card shows, so no card waits forever even if the speech engine never answers.
  - **Muted** (nothing to follow): the same order, **3 s** per card while others wait, else the normal time; a muted passing card always keeps its 7 s.
  - The **active alert** (marker highlight, the camera's limit on the speed panel, a report's related camera) follows the same importance: a different POI's alert takes over only when it is at least as important or the current one's card time is over. The same POI's newer alert always takes over, so a zone's end still clears the zone's limit (§8.4).
  - The heads-up notification (§12.2) is unchanged: one per POI, posted at once.
- **Dismiss:** tap the banner (`SurfaceCallback.onClick`). There are no buttons on it: the map surface can't host them. **Mute** is the sound button on the map (30 minutes, §19.5a).
- **Size and look:** text 16 sp, up to two lines, at most 520 dp wide, **52 dp** kept free for it above which the car stands (`CameraAlertView.HEIGHT_DP`). All of it is scaled to the display like the rest of the panels (`OverlayScale.panels`: 1 at 800×480 and on the MG, about 1.12 at 1080p, 0.8 on a smaller one). **A bigger screen is for showing more, not only for drawing larger** (owner, 2026-12-31): at 1.5 the trip, the alert and the road's name took 1,590 of the 1,138 px beside the music card. At 1080p they share one line (owner, the same day: "you make it all fit on a single line at higher resolutions ?"); only a longer alert or road's name still needs the line above. Light by day and dark by night, also while it is showing; the camera's picture keeps its own colours.
- **Drawn once per alert**, never on a timer (hard rule 3).
- **Timing:** shown for 8 s, or 7 s for the passing alert, less when the next card's words start first (above); each new stage restarts the time. `AlertCoordinator` keeps the alert as "active" (for the markers and the diagnostics) for 12 s after the event. It hides itself when the time runs out, or at once when tapped.
- **Identity:** it remembers the POI id it's showing. A later stage for the same POI changes the text in place; a different POI's alert comes when its turn does.
- **Threading:** `AlertDispatcher` calls `NavSession.showCarAlert` on the alert thread; `AlertCards` posts to the main thread, where the queue, its timer, `NavTts`'s callbacks and the banner all run. The tap hit-test in `MapSurface.onClick` compares the tap with the banner's bounds on the surface.
- **Tap delivery:** `SurfaceCallback.onClick` needs car API 5+ and a template that passes clicks to the surface. If a host doesn't deliver it, the alert still goes by itself after its time.
- **Fallback:** if the map surface isn't ready, the host `Alert` is used as before (`Alert.Builder(alertId = poi.id, title, 8000)`, icon, subtitle, Dismiss and Mute 30 min actions; car-app API ≥ 5).
- No template message for the alert: the banner is the only alert surface on the map (one element per job, §8; 2026-10-13). The host `Alert` fallback above is used only while the map surface doesn't exist, never alongside the banner.

### 12.2 Navigation heads-up notification (background)
- Channel `poi_alerts`, `IMPORTANCE_HIGH`, with no sound because TTS does the speaking. Vibration is off.
- Built with `NotificationCompat.Builder`:
  - `.setCategory(CATEGORY_NAVIGATION)`
  - `.setSmallIcon(...)`, `.setLargeIcon(iconBitmap)`
  - `.setContentTitle(displayText)` (*as built the distance is in the title line; no separate content text*)
  - `.setOnlyAlertOnce(false)`, `.setTimeoutAfter(10_000)`
- `.extend(CarAppExtender.Builder()`:
  - `.setImportance(IMPORTANCE_HIGH)`
  - `.setSmallIcon`, `.setLargeIcon`
  - `.setContentTitle`, `.setContentText`
  - *Designed, not built (2026-10-24; ISSUES N8):* `.setContentIntent(CarPendingIntent → open our car screen)` and `.addAction(Mute)`.
- Notification id = `20_000 + poi.id % 10_000` (as built; two POIs exactly 10,000 ids apart would share one), so SECOND and PASSING alerts update the existing notification instead of stacking.
- Android Auto shows navigation-category heads-up notifications from the active nav app the same way it shows turn notifications.

### 12.3 TTS on the navigation audio channel
- `NavTts` sets up one `TextToSpeech` engine and warms it up when the car connects or guidance starts. **Voice: the phone's default text-to-speech voice** (owner, 2026-10-23: "now we are doing the speaking you can remove the settings and use the phones default tts voice"): the engine's own default language and voice, as chosen in Android's text-to-speech settings, for the alerts **and the directions** (below), so they are always one voice. Only if the default language has no voice data does it fall back to the phone's language, then any English; what's used is logged (`Tts ready engine= lang= voice=`). There is no voice setting in the app.
- **Directions in our voice** (owner, 2026-10-23; `GuidancePrompter` in `:core`, pure and tested; `DirectionsSpeaker` in the app):
  - While guiding, we speak Mapbox's directions from our turn-by-turn feed (`NavInfo`, made by `MapboxTurns`: the current step's `fullInstructionText` and `distanceToCurrentStepMeters`) through `NavTts`, so directions and alerts are one voice. Mapbox's own voice is not used.
  - **When**, once per step: a **prepare** prompt "In 300 yards, turn right onto Main Rd, A61" when the distance falls to clamp(speed × 30 s, 150 m, 2 km), rounded down to a spoken distance (UK units: 100, 200, 300, 500 yards, a quarter of a mile, half a mile, 1 mile, 2 miles; metric: 100, 200, 300, 500 metres, 1 kilometre, 2 kilometres); a **now** prompt, the instruction alone, at clamp(speed × 5 s, 40 m, 300 m); and on a step longer than 3 km, when it starts, "Continue for N miles" (or kilometres). A step that starts already inside a prompt's distance skips the earlier prompt; a prompt is never repeated for the same step; nothing is said while rerouting. The last step is worded by us from its manoeuvre: "In 300 yards, your destination is on the left" / "Your destination is on the right" / "… is ahead". On arrival "You have arrived" (with the toast, §8). Units follow the app's units (§13). "/" in road names is read as a pause (", ").
  - **Speech kind `AlertKind.GUIDANCE`** (add, don't rename), priority **80**: above a camera's 1st and 2nd stages, below its PASSING (still never dropped, §11). A newer direction replaces one still waiting; a waiting one is stale once the car is past its distance (a prepare prompt inside the now distance, a now prompt past the turn). **Mute and the alerts' Voice switch don't silence directions** (they are the alerts' controls); directions follow Android Auto's own volume.
  - **With no working speech there are no spoken directions**: the turn card still shows them, and `debug-nav` says `Directions off reason=ttsUnhealthy`. No other voice stands in (§19.6).
  - Logged: `Directions say kind=prepare|now|continue step=n d= text=` to `debug-nav`, and the speech records list them as "Directions".
- Audio attributes: `USAGE_ASSISTANCE_NAVIGATION_GUIDANCE`, `CONTENT_TYPE_SPEECH`. On Android Auto this routes to the car's navigation audio stream, the same one turn prompts use.
- Focus: `AudioFocusRequest(AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)` is requested just before speaking and **abandoned after the last utterance** (as built: on `onDone`/`onError`/`onStop` only when nothing else is waiting, and when the queue goes idle, so back-to-back utterances keep the focus rather than flapping it). Media apps duck and don't pause.
- **Speech policy** (2026-10-12; `SpeechScheduler` in `:core`, pure with an injected clock and tested; `NavTts` drives it and is the only speech serialiser, since the engine never drops an event, §11 step 7):
  - **Ours is the only voice on the guidance channel**, so nothing waits for another speaker.
  - **Staleness by distance** (`staleBelowM`): a waiting FIRST or SECOND is not spoken once the car is already closer than the stage's distance makes sense for (it would be announcing a camera it's nearly at); PASSING is **never dropped**.
  - **A passing alert cuts in at once** (owner, 2026-12-24): a PASSING offered while anything else is being spoken, a direction included, **stops it and speaks straight away**, with no 400 ms gap (before, it waited for the sentence to end). It never cuts off another PASSING: the second waits. What was cut off is **said again in full afterwards**, unless it no longer matters: an earlier stage of the same POI, or a direction or limit change with a newer one waiting, is `REPLACED`; a FIRST, SECOND or direction out of date by then goes by the staleness rule. Recorded as `CUT_IN` (not an end: the repeat's own outcome follows). `SpeechScheduler.cutIn`; the repeat gets a new utterance id, so a late engine callback for the cut-off one can't be taken for it.
  - **Same POI**: only a **later stage** replaces an earlier one still waiting (the newest stage wins); the replaced one is recorded as `REPLACED`. SECOND/OVERSPEED jump the queue; otherwise first come, first served.
  - **Speaking watchdog**: `speaking` is cleared by `onDone`, `onError` and **`onStop(id, interrupted)`** (an interruption by the car's audio handling used to leave the flag set forever, so every later alert queued silently), and by a timeout of **3000 + 120 × characters ms, capped at 15 s** (`TTS_STUCK`). While the engine still reports `isSpeaking` the deadline is extended in 1.5 s steps (`SpeechScheduler.Config.watchdogExtendMs`, the rule lives in the scheduler since 2026-10-25) up to 15 s from `onStart` rather than cutting the sentence off: numbers speak far longer than their characters ("148 yards" is "one hundred and forty-eight yards"), and on the bench the old 1500 + 70/char allowance killed every SECOND mid-sentence (2026-10-13).
  - **Errors**: a non-SUCCESS `speak()` or `onError` → **retry once**, then the chime plus the banner and a one-off toast, so an alert is never silently lost; the audio-focus request's result is recorded.
  - **No speech engine, or no voice** (owner, 2026-12-30: "add a check to test for the phone having a TTS engine and add a effor message if not rather than crash"). `NavTts` finds out before it speaks (`SpeechProblem`):
    - **No engine**: no service answers `TTS_SERVICE`, so no `TextToSpeech` is made. The manifest declares that query, which Android 11 and later need.
    - **No voice**: the engine starts but has none for its default language, the phone's, or English. It would take the words and stay silent, so it is dropped. This is /e/OS's eSpeak the first time anything uses it: it unpacks its voice files then, and the second look, 5 s later, finds them (bench, /e/OS 14 and 15, 2026-12-30). Before, the app looked once and stayed silent.
    - **In the car**, a toast once per connection says which: "No speech engine on your phone. Alerts will show and beep." or "Your phone's speech engine has no voice. …".
    - **On the phone**, a red **Speech** card at the top of Settings, there only while it can't speak: a button to Android's text-to-speech settings, or **Install the voice**, which opens the engine's own installer (`INSTALL_TTS_DATA`). **Test speak** gives the same message.
    - Alerts still show and chime. It looks again on the retry times (5 s, 30 s, then every minute), at each alert and when the phone app comes to the front, so what is installed meanwhile is used without a restart. Directions stay silent until the next route.
  - **Every decision is recorded** (`QUEUED / REPLACED / SPOKEN / DROPPED reason / CUT_IN / INTERRUPTED / TTS_ERROR status / TTS_STUCK`) in a 50-entry ring shown in car More → Alerts and the phone's Diagnostics, and written to `alert-debug.log` (§15.5); `spoken`/`spokenDelayMs` are written back onto the STAGE event, so a silent alert can always be explained.
```mermaid
flowchart TB
  O["NavTts.speak → scheduler.offer(utterance)"] --> MU{"muted?"}
  MU -- yes --> R0["MUTED, recorded, not spoken"]
  MU -- no --> SAME{"same POI already waiting?"}
  SAME -- "later stage" --> R1["REPLACED: the newest stage wins"]
  SAME -- "no" --> Q["QUEUED: SECOND and OVERSPEED jump the queue; PASSING has the top priority; GUIDANCE sits at 80"]
  Q -- "a PASSING while something else speaks" --> CI["cutIn: stop it (CUT_IN); it goes back in the queue to be said again, or REPLACED if superseded"]
  CI --> NX
  Q --> NX["scheduler.next(now) on every change"]
  NX --> STL{"stale by distance? (FIRST and SECOND only; a prepare prompt inside the now distance)"}
  STL -- yes --> R2["DROPPED stale (PASSING is never dropped)"]
  STL -- no --> SPK["SPOKEN: audio focus TRANSIENT_MAY_DUCK, TextToSpeech.speak"]
  SPK --> END{"onDone, onError, onStop(interrupted), or the watchdog: 3000 + 120 × characters ms, extended while isSpeaking, capped at 15 s"}
  END -- "error" --> RT["Retry once, then chime + banner + a one-off toast (TTS_ERROR)"]
  END -- "stuck" --> ST["TTS_STUCK recorded; the queue moves on"]
  END -- "done" --> REL["Focus abandoned; next(now)"]
```

- **No chime before the passing alert** (owner, 2026-12-30: "chime before passing alert has never worked so remove it"): the setting and the 250 ms wait it put before the words are gone. **The beep when the phone can't speak stays** ("Errors" above).
- The engine lives for the process (`NavTts` is a singleton created by Hilt); it is never shut down by us, so the `shutdown()` method nobody called was removed on 2026-10-25 (owner). A broken engine is dropped and re-created by the error path, not shut down.
- Mute: global and per-set mute **stop speech only**; the visual alerts, including the passing card, still show. The engine still emits PASSING while muted: the coordinator only clears `speak`, it no longer rebuilds the candidates with `soundOn=false` (2026-10-12). The compulsory rule means "always when sound is on", not "even when muted". A "Silent mode" setting turns off visuals as well.

### 12.4 Driver's screen (instrument cluster) and rail
**What the driver's screen can show** (owner request, 2026-10-12): Android Auto renders the active navigation app's `Trip` on the instrument cluster of cars that support cluster navigation: the next manoeuvre icon, its distance, the road, and the ETA/remaining distance from the destination's `TravelEstimate`. Third-party navigation apps get this turn card only; the cluster **map** is Google Maps' own and no API offers it to apps. Whether the XPENG G6 shows it at all is the car's decision, so it's **checked on the first drive after this change** (§15.4) and recorded here.
- **What we send** (`TripMapper.trip`): the current `Step` (manoeuvre, cue, road) with its estimate, the destination with the trip's estimate, and `setCurrentRoad`; Mapbox's own turn and lane pictures (`TurnIcons`); the **next step is added as a second `Step`** so clusters that show two manoeuvres can; `setLoading(true)` while rerouting so the cluster shows a spinner, not a stale turn. Published on every `NavInfo` update and from whichever screen is on top (§9.3); each `updateTrip` is sampled into `debug-nav` (`Trip update step=… d=…`, every 5 s), so a blank driver's screen can be told apart from a car that ignores trips.
- **POI alerts on the cluster** (**designed, not built as of 2026-10-24**: `TripPublisher` sends the route's steps only): while guiding, `TripPublisher` would put the active POI alert into the `Trip` for 8 s as a `Step` whose **`Maneuver` icon is the camera's own icon with its limit badge** (no badge on a camera icon, §7) (the same `IconRepository` bitmap as the marker, §8.1, through `CarIcon` from a bitmap, as `TripMapper` already does for Mapbox's turn pictures) and whose cue carries the alert text and distance ("Fixed camera · 30 mph · 0.4 mi", the road in `setRoad`), then puts the normal step back. Clusters that don't support this ignore it. Car cluster support varies by vehicle, so this is best effort.
- **The media artwork slot** (owner question, 2026-10-12): the artwork the driver's screen shows comes from the playing media app's `MediaSession` metadata (title, subtitle, album art, playback state), which Android Auto takes from whichever session is active. There's no navigation API for it, but it **could be borrowed**: our foreground service owns a `MediaSessionCompat`; for the 8 s of an alert it goes active with state `PLAYING` (no audio focus taken, so the music keeps playing), title "Fixed camera · 30 mph", subtitle "0.4 mi" and the camera icon as artwork, then `STOPPED` and released. **Unverified and risky**: Android Auto's main-screen media card would likely switch to us too and may not switch back by itself; the cluster may only accept sessions from a declared Android Auto media app; the car decides whether the media card is even visible while navigating. Open question §16 row 27: prototype on the DHU's cluster config, then the real car, before the owner decides. Until then, camera details on the driver's screen go through the `Trip` step above.

---

## 13. Phone app screens (Compose, Material 3)

The phone app has **six tabs: POIs · Cameras · Bridges · Zones · Reports · Settings** (Zones: owner, 2026-12-31). There's no separate Setup tab: the setup steps are the first sections of Settings, and the app opens on Settings until the user has logged in to Mapbox, otherwise on POIs.

1. **Setup** (top of the Settings tab, in order):
   1. **Mapbox account** (§19.7a): log in on Mapbox's page, paste the token. It is checked, then saved encrypted.
   2. **Permissions**: location ("While using the app" is enough, §9.3), notifications, the car's speed and its fuel type; contacts have a button of their own, being optional.
   3. **Android Auto**: pick the app on the car screen, with a button to Android Auto's settings. Nothing about developer mode (item 12).

   **Once setup is complete** (logged in, permissions allowed) these **collapse into one "Setup" row** ("✓ Logged in to Mapbox, permissions allowed." with **Show**), so the settings proper start at the top of the tab (owner, 2026-10-13: a cleaner Settings tab). They stay expanded while anything is missing.

   Above them, only while the phone can't speak, a red **Speech** card (§12.3).
2. **Reports**: the end-of-drive review (§8.5). Per report: type (as picked in the car), position nudges, speed limit with its source, direction (heading ± and One way / Both), then Send / Send all / Save / Discard / Browser. Send is disabled while connected to the car or moving.
3. **POI sets** (POIs tab): **only POI files you imported by hand** (source FILE). A card per set showing the name, source, count, last updated, and an on/off switch; swipe left to delete, tap to edit. Button: Import file. Camera sets never appear here.
4. **Import flow** (as built): pick file → auto-detect format (shown, can be overridden) → the CSV wizard if needed (§5.7) → progress → result report. **No set-name prompt and no icon or template step at import** (hard rule 9, §5): the name comes from the file, a zip's matching image is its icon, and icon and templates are edited afterwards in the set detail.
5. **Set detail**:
   - Default icon, and **Alerts** settings:
     - **1st alert**: mode (distance / seconds ahead), value, minimum distance, template
     - **2nd alert**: on/off switch, mode, value, minimum distance, template
     - **Final alert (N s ahead, at least 50 yd)**, N being Alert lead time: shown read-only as "Always on while sound is enabled", with its own template
     - **Sound** switch
     - checks from §11.1 shown inline as you type

   - *Designed, not built (2026-10-24):* a category list with per-category icon and template overrides, a map preview of 50 sample POIs with direction arrows, and re-import / export-settings actions. Today the editor has the set's icon, stages, templates and sound; delete is a swipe on the list; re-import is importing the file again (matched by name, §5).
6. **Icon picker**: grid of built-in icons and user icons, plus "Add from file".
7. **Template editor**:
   - text field with placeholder chips
   - live preview against a sample POI (display and spoken versions)
   - **Test speak**, which uses the real NavTts so the audio route can be checked, and **says what that stage's alert would really say for this set** (owner, 2026-10-25: "the test speak button should say the actual alert format linked"): one of the set's own cameras (one with a limit when there is one) is resolved against the edits as they stand and the **field's own template** is rendered by the same code as a live alert (`AlertCoordinator.alertText`: the camera's category name, limit and units), so a change to the text is heard at once, at that stage's real trigger distance with the camera's limit as the speed (1st and 2nd: the stage as edited, with the Alerts slider's seconds; passing: 5 s, at least 50 yd), direction "ahead", spoken as the dispatcher speaks it (the stage's priority). A set with no cameras falls back to the sample 30 mph fixed camera. The preview line under each field shows the same text
8. **PGW account.** The login (username and password, **Save and test**, **Forget login**) is on the **Settings** tab, under Setup, since it serves the cameras, the bridges and the zones (owner, 2026-12-31: "move the [PocketGPSWorld] login details to the setting page from the camera page"). The Cameras, Bridges and Zones tabs say to add it there while there is none, and follow it live (`SettingsStore.hasPgwLogin`). The **Cameras** tab has the auto-sync switch, the last sync status and **Sync now**.
   - **The page says only what is true** (owner, 2026-12-26: "the camera page in the UI says things known to be wrong"). A login PocketGPSWorld refuses is not saved, and the reason shows in the error colour; Forget login clears the line; a good login clears an old "Login problem". Sync now records when it read the feed; "Last sync" is the last one that worked; a sync held back by navigation says so. Deleting a downloaded set says it comes back with the next new release or Force re-download (Sync now stops at "Already up to date"). "Wi-Fi only" is named for what it holds back: automatic updates, never the buttons. The camera data is never backed up; the login is in the settings backup (§13.4).
   - **Camera sets**: every camera set lives here, not on the POIs tab: the PGW sets (source PGW and PGW_PENDING), **cameras imported by hand** (CAMERA_FILE) and **My reports** (REPORT).
   - **Manual import: the same import as the POIs tab** (owner, 2026-10-25: "camera manual import should run the same process as POI imports as manual load could be from anywhere other the pocketgps world", "manual import can also be any supported format not specifically igo"): an **Import file** button opens the same `ImportDialog` and `PoiRepository.importFile` as the POIs tab: any supported format (OV2, KML, GPX, CSV with the column wizard) or a zip of them, from any source, every file its own set named from the file with its matching icon (hard rule 9; §5). The only difference is the sets' source, CAMERA_FILE, so they are listed here as camera sets, start with the built-in fixed camera icon and give each category the camera icon for its OV2 type code, as a PGW set does (`IconRepository.pgwIconFor`; drawn by our camera icons, §7.1, unless the zip supplied one), and alert by default; average-speed zones stay PGW-only; their import key is `<FORMAT>:camera:<zip>/<file>`, so the same file imported on both tabs makes two separate sets. No PGW naming is assumed (a PGW file imported by hand is read by its format, not as a PGW download). "Open download page" stays beside it.
   - They're **batched by camera type**, taken from the set name before " · ": e.g. the OV2 download's "PGW fixed cameras · 20 mph", "· 30 mph"… form one **PGW fixed cameras** group. Groups are ordered by source (PGW, then PGW_PENDING, then CAMERA_FILE, then REPORT) and by name within a source, so the PGW groups are alphabetical and pending mobile sites come last, then My reports. Sets inside a group are sorted by the number after "· " (20, 30 … 70 mph), then by name for those without one.
   - Each group shows its total cameras and number of sets, a **group switch** (turns every set in the group on or off; on while any set in it is on) and an expand arrow. Expanded, it lists the sets as on the POIs tab: switch, tap to edit, swipe left to delete.
   - A summary line above the groups gives the total, e.g. "19,826 cameras in 33 sets".
9. **Settings** (one scrolling page of cards, in this order; **every control has at most one short line of help** on the phone, the full explanation lives in docs/SETTINGS.md; owner, 2026-10-13):
   - **Car screen**: units (by country, mph or km/h; §13.5), speed panel show/hide, camera icons ours or the download's (§7.1).
   - Alerts: voice on/off (the alerts only; directions are always spoken, §12.3), overspeed %, **Alert lead time** (the final alert, 5–30 s; §11.1), **Announce speed limit changes** (on; §8.4a) with **Speed limit lead time** (5–30 s). Both sliders are one control: the title gives the seconds, one line under it the distances at 30/50/70 mph (owner, 2026-12-30: "make the settings text cleaner"). (Default stage modes and floors for new sets: designed, not built; new sets get the §11.1 defaults.)
   - Over-limit warning: −5% to +20% slider, default −0.1%.
   - **Vehicle**: fuel type (§10.6b). **Low bridges**: the vehicle's height, the safety height and their units (§6.5). 
   - Speed and location source: car when available / phone only (§10.6).
   - Routing: everything Mapbox can avoid or allow (§19.6e), tolls avoided to begin with.
   - Backup: save / restore the settings file (§13.4).
   - Bench testing (debug builds): simulated-drive speed.
   - There's no GPS card: the rate is what the phone offers (§10.2).
10. **Places** (*designed, not built*): favourites and recents with undo. Recents are managed on the car screen (§8.2). Contacts have their permission and **Clear contact locations** in the setup section.
11. **Diagnostics** (Settings → Diagnostics, between Backup and About, **folded behind Show/Hide**: collapsed, the card is one line, "On · drive recording on/off" or "Off"; owner, 2026-10-13; **the Diagnostics switch comes first when open** (owner, 2026-12-30): off, the drive recording switch and **Engine now** are hidden, and what is already on the phone can still be saved, shared or cleared; §15.5; 2026-10-12): for each of the two debug logs a status line (size, oldest entry), **Show last 200 lines** (monospace, scrollable), **Save** (`CreateDocument("text/plain")`, `autonavalerts-<name>-YYYY-MM-DD.log`), **Share** (via `FileProvider`, `${applicationId}.diag`) and **Clear**; **Engine now** (shows and records `AlertCoordinator.snapshot()`); the speech record ring (§12.3); the **Drive recording** switch and its Save. About shows the build stamp (§1.3).
12. **Connecting to a car: gone from the app** (owner, 2026-12-30: "remove the connecting to your car details from the settings menu so that is dosn't get questioned by google reviwers"). The steps are in docs/INSTALLATION.md §4 and §6 and TESTING.md §2.2. The app does not mention developer mode or Unknown sources anywhere.
13. **Third-party software and data (SBOM)** (Settings, between Diagnostics and About, **folded behind Show/Hide**; owner, 2026-12-31: "add the the settings pack a SBOM section with everything we use from a 3rd party including version [and licence], [it] should be [an expanding] section"): every library in the app, its version, under its licence; a licence opens in the browser. **The build writes the list** (`SbomTask` in app/build.gradle.kts → `assets/sbom.json`, CycloneDX 1.6) from the libraries whose files go into that very build and the licence each one publishes, so it is never typed in and can't fall behind. A library with no licence on record fails the build. **What Mapbox's compiled map code is made of is in it too** (owner, 2026-12-31: "all 3rd party used should be in and credited"), read from Mapbox's own licence file for that version, `app/licences/mapbox-maps-<version>.md`, which goes into the app whole; a new version of the maps without its file fails the build. Mapbox publishes no such list for its compiled navigation code. **Only what the app uses is in it** (owner, same day: "only put in the app what is used by the app"): what the build, the tests and our own tools use is in [tools/THIRD-PARTY.md](tools/THIRD-PARTY.md), beside the tools. **The data and artwork in the app that isn't ours is in the same file**, as CycloneDX `data` (owner, 2026-12-31: "update our licences and SBOM because its out of date"): the charging zones, read from their own file, then `app/third-party-data.txt`: Northern Ireland's border (OpenStreetMap, Open Database Licence), the road signs, Google's Material Icons, and Mapbox's online map with OpenStreetMap's data. A credit a publisher asks for in its own words is shown with its entry (Glasgow's). **Anything of someone else's that goes into the app gets a line there and in NOTICE; anything a tool of ours uses or fetches, in tools/THIRD-PARTY.md**; a line without a licence or a source fails the build. **Each shows the address it came from**, which opens (owner, same day: "provide the source URL in the SBOM data"), so no paragraph about it is shown (owner, same day); the full credit wording is in NOTICE and README. The bridge lists of §6.5b join it when they go in the app. **PocketGPSWorld's comes first** (owner, 2026-12-31: "show the licence for PGW camera, and POI's we use"): the installed cameras and low bridges with PocketGPSWorld's licence in our words (§6.4). **Files a user imports are not listed** (owner, 2026-12-31: "thats a post publish action not ours").

### 13.1, 13.2 Maps API key (gone)
There is no Google Maps key in this version. Each user logs in to their own Mapbox account instead (§19.7a). How the Google version made its key is in [its design](https://github.com/damo2929/AutoNavAlerts/blob/a844f27/DESIGN.md), §13.1 and §13.2.

### 13.3 One signing key for every build, and Google Play
**Application ID `uk.damiendye.autonav`** (owner, 2026-10-24: "use uk.damiendye.autonav as id", for the Google Play listing). Only Gradle's `applicationId` changed; the Kotlin namespace and packages stay `io.autonav.alerts`, and the code never hard-codes the ID (`BuildConfig.APPLICATION_ID`, `context.packageName`, FileProvider authority `${applicationId}.diag`). Android treats it as a **new app** beside the old `io.autonav.alerts` install (move settings with Backup → Restore, §13.4, then uninstall the old one). The debug bench action string `io.autonav.alerts.BENCH` is unchanged (it is an intent action, not the ID).

**Why**: Android only updates an app signed with the same key. With one key, a build from any PC installs over another, debug over release included, and Google Play's install over a sideloaded one, with the app's data kept.

**The key**:
- One PKCS12 key, alias `autonavalerts`, RSA 4096, valid 30 years. SHA-1 **`6C:48:A1:E5:4D:22:D5:0E:D5:C5:6E:E4:86:9E:E5:FF:AC:9D:2C:0F`**.
- The Google Play developer account's details (owner account, account ID, Console links) are likewise private: `play-console.md` in that same private folder, never this repo (owner, 2026-10-24).
- It's kept in the **private** GitHub repo `damo2929/autonavalerts-signing`, cloned to `~/.config/autonavalerts` on each PC (`autonavalerts-signing.jks` + `signing.properties` with the passwords; `storeFile` is relative to that file). **Never in this public repo**: anyone holding it can sign an app that Android accepts as an update to AutoNavAlerts.
- `app/build.gradle.kts` signs **debug and release** builds with it when `~/.config/autonavalerts/signing.properties` (or the file named by `AUTONAV_SIGNING`) exists, and otherwise falls back to the PC's own debug key. `signing.properties` holds `storeFile` (relative to the properties file, so the folder works wherever it's cloned), `storePassword`, `keyAlias` and `keyPassword`; Gradle loads it into a `signingConfigs.create("shared")`. The passwords are never in `local.properties` (which now holds only `sdk.dir`).
- **A new PC:** `git clone git@github.com:damo2929/autonavalerts-signing.git ~/.config/autonavalerts`, then build as normal. **Check** a build is signed with it: `apksigner verify --print-certs app/build/outputs/apk/debug/app-debug.apk` must show SHA-1 `6c48a1e5…9d2c0f`. A different SHA-1 means the folder wasn't found and the PC's own debug key was used, so that build won't install over the others.
- Changing an installed app's signing key needs an uninstall first (Android refuses the update), which clears its data: both logins, the camera database and reports.

**Google Play** (owner, 2026-10-24; set up that evening):
- The app exists in the owner's personal Play developer account as **AutoNavAlerts**, free, package `uk.damiendye.autonav`. The account's details (owner account, account ID, Console links, tester addresses) are in `play-console.md` in the private signing folder, never here.
- **Play App Signing is enrolled with the shared key as the app signing key** (the key exported and encrypted with Google's PEPK tool, uploaded through Change key → "Export and upload a key from Java keystore"; the tool, Google's encryption public key and the encrypted output live in the private folder, gitignored). Google had generated its own key when the app was created; it was replaced before any release, with no installs. The upload key is the same shared key, so `:app:bundleRelease` signs the bundle and the Console accepts it. **Never let Google generate or rotate the key:** a build signed with another key can't update an installed one.
- **Automatic protection (Play's installer check) stays off** (owner: "turn protection off"): a Play-protected build refuses to run when sideloaded, which would end the developer path and make the shipped build differ from the tested one.
- **Every Play upload increments `versionCode`** in `app/build.gradle.kts`; the Console refuses a version code it has already seen. **The default `versionName` carries the date of the version bump as a suffix** (now `0.2.2-2027-01-01.3`, versionCode 13; versionCode 12 was built and never given out; versionCode 11, `0.2.2-2027-01-01`, was on GitHub only; versionCode 10 was `0.2.1-2026-12-31`; versionCode 8, `0.1.0-2026-12-30.2`, brought the offline cache; versionCode 7, `0.1.0-2026-12-30`, was its first bundle; versionCode 6, `0.1.0-2026-12-27`, was the last release of the Google version; a second bump on one day adds `.2`; owner, 2026-11-01: "bump the version to have the current date suffix"); it is updated with `versionCode` at each bump, and `-PversionName=` still stamps a one-off build.
- **The release bundle carries native debug symbols** (`ndk { debugSymbolLevel = "SYMBOL_TABLE" }` on the release build type, NDK `29.0.14206865` pinned by `ndkVersion`; the symbols are the `.so` files' symbol tables). Without them the Console warns on every upload and native crashes in Android vitals are unsymbolicated (owner, 2026-10-24: "we should comply with the warning").
- **The Mapbox version is on the internal testing track**, 0.2.1 (versionCode 10) since 2026-12-31; that track has no review. A public Play review would fail it on rule NF-2 (§19.5a).
- **Internal testing track:** one email list, "AutoNavAlerts testers", up to 100 Google accounts; a tester must be on it before the opt-in link works. The link is public and lives in docs/INSTALLATION.md. Releases are live within minutes, with no Play review. Until the store listing is finished and reviewed, Play shows the app under a temporary name (`uk.damiendye.autonav (unreviewed)`) to testers.
- **A build moves up by promotion, one test at a time** (owner, 2027-01-01): **internal testing → closed testing → public beta (open testing)**. Upload a bundle once, to internal testing, and try it there. Then use **Promote release** on that release to take the same build to the closed test ("Closed testing - Alpha"), and from there to the public beta, which can only be reached through the closed test. Never upload it again or start a new release on the next track: an empty draft there greys the promotion out until it is discarded.
  - Internal testing has no review; a closed test is reviewed by Google before it goes live.
  - Google opens the public beta to this account only after at least 12 testers have been opted in to the closed test for 14 days in a row, and it has granted production access. Opt-ins to internal testing don't count.
  - Both tests use the one email list, "AutoNavAlerts testers", but each has its own opt-in link. So the closed test gets the same build, Network Rail's bridges and the five testers' zones included (owner, 2027-01-01; ISSUES V16, V17). The public beta with them still waits for the permissions.
- **Towards a public test** (owner, 2026-12-30: "complete all the privacy policy etc for the app needed to make it for public testing"): the policy is `docs/PRIVACY.md`, linked in the Console at `https://github.com/damo2929/AutoNavAlerts/blob/mapbox-navigation/docs/PRIVACY.md`. **Move that link to `main` after the merge, and never delete the branch before.** Advertising ID, government, financial and health are answered and saved, not sent for review. In data safety, where Mapbox does not say what its SDK sends, the form declares it. **All the forms were finished on 2027-01-01**: sign-in details (a Mapbox token for Google's reviewers), content rating, target audience (16–17 as well as 18 and over, since a learner can drive at 17; owner), data safety, precise location and the store listing. **Background location and foreground services need no form** once a bundle without them is the live one (versionCode 9 is the first; §9.3). **The app links to the policy** in Settings → About, always the copy on `main`. **Google opens a public test only after a closed test with 12 testers for 14 days in a row and production access**; and rule NF-2 (§19.5a) would likely fail the car review.
- **Not needed for internal testing, needed before any closed, open or production release:** the App content declarations (privacy policy, ads, data safety, target audience, content rating, advertising ID, government/financial/health, location permissions, foreground service permissions) and the store listing. There is no Android Auto / car-app declaration in the Console for this app; the Car App Library category needs none at this stage.
- **Still the owner's to check (ISSUES N5):** that a Play-installed build is kept in Android Auto's Customise Launcher across a reboot on the phone, which is what the sideload never managed (§16 row 10).

---

### 13.4 Settings backup file
**Goal**: one tap saves everything you set up by hand into a single JSON file you keep yourself, so a new phone or a reinstall (which wipes the app's data, §13.3) doesn't mean logging in to Mapbox and PocketGPSWorld again.

**Where**: Settings tab → **Backup** card → **Save settings backup…** (and **Restore from backup…**, below). Android's file picker (`ActivityResultContracts.CreateDocument("application/json")`) opens with the name `autonavalerts-settings-YYYY-MM-DD.json`, so the user chooses where it goes (Downloads, Drive, a USB stick). The app never uploads it anywhere and keeps no copy. A toast says "Settings backup saved" or why it failed.

**Plain text, with a warning**: the file holds the **Mapbox token and the PocketGPSWorld username and password in plain text** (the user asked for a readable JSON file). The card says so before the button: "The file holds your token and password in plain text: keep it private." Inside the app the secrets stay encrypted (`SecretBox`); they're only decrypted to write this file.

**What's in it** (`SettingsBackup.toJson`, format 1):
```json
{
  "app": "AutoNavAlerts", "format": 1,
  "createdAt": "2026-10-12T13:40:00Z", "appVersion": "0.1.0", "package": "uk.damiendye.autonav",
  "settings": {
    "units": "IMPERIAL", "unitsAuto": true, "voiceOn": true, "overspeedPct": -0.001,
    "finalAlertSeconds": 5, "announceLimitChanges": true, "limitLeadSeconds": 20, "diagnosticsOn": true,
    "speedSource": "CAR_WHEN_AVAILABLE", "speedPanelOn": true, "cameraIcons": "OURS",
    "evEfficientRoutes": false, "avoidTolls": true, "routeOptions": "",
    "pgwAutoSync": true, "pgwWifiOnly": false,
    "vehicleHeightCm": 0, "bridgeMarginCm": 8, "heightUnits": "APP", "fuelType": "NOT_SET"
  },
  "secrets": { "mapboxToken": "…", "pgwUsername": "…", "pgwPassword": "…" },
  "poiSets": [
    { "name": "PGW fixed cameras · 30 mph", "source": "PGW", "enabled": true, "showOnMap": true,
      "alertsEnabled": true, "soundEnabled": true, "icon": "user:pgw_gatso_30", "minZoom": 11.0,
      "templates": { "first": "{category} ahead, {speed} limit", "second": "{category}, {distance}", "passing": "{category} now" },
      "firstAlert": { "enabled": true, "mode": "TIME", "metres": 457, "seconds": 30 },
      "secondAlert": { "enabled": true, "mode": "FIXED", "metres": 274, "seconds": null } }
  ]
}
```
- The settings are the rows of `SETTINGS_FIELDS` (`SettingsStore`) that have a backup name, in that order. `secrets` leaves out anything not set (no empty strings).
- `poiSets` holds each **active** set's own settings (show, alerts, sound, icon, templates, alert stages, zoom), keyed by **name**, because set ids change when PGW data is downloaded again. It doesn't hold the POIs.
- **Not included**: the camera data and imported POI files (PGW data is never copied out of the app; imports come from your own files), camera reports and their recordings, recents/home/work/favourites, the PGW session cookies and sync state, "mute until", the heights remembered for each car, `evSetAuto`, the drive-recording switch and the debug simulator speed.

**Restore**: Backup card → **Restore from backup…**.
1. Android's file picker opens (`OpenDocument`, types `application/json`, `text/plain` and `application/octet-stream`, because some file stores label `.json` files as one of those).
2. The file is read and checked: it must be JSON with `"app": "AutoNavAlerts"` and a `format` this version knows (1). Otherwise nothing changes and the card says why ("This isn't an AutoNavAlerts settings backup", "This backup was made by a newer version of the app").
3. A **confirm dialogue** shows what the file holds before anything is changed: when it was made and by which version, "Mapbox token: included / not included", "PocketGPSWorld login: included (user name) / not included", "Set settings: N sets, M of them match sets on this phone". Buttons: **Restore** and **Cancel**.
4. On **Restore**:
   - **Settings**: each value in `settings` replaces the current one. A missing or unreadable value (unknown enum name, out-of-range number) keeps the current value, so a hand-edited or older file still restores what it can. Over-limit is clamped to −5%…+20% as usual.
   - **Mapbox token**: saved if the file has a public one, and `MapboxNav.accountChanged` is told (§19.7a). A file without one never removes the current one. A `mapsApiKey` in a Google version's backup is ignored.
   - **PGW login**: saved if the file has one (this clears the PGW session cookies, so the next download logs in afresh).
   - **Camera set settings**: matched to this phone's active sets **by name**. A match takes the file's show/alerts/sound switches, templates, alert stages and zoom, and its icon **if that icon exists on this phone** (a PGW icon comes back with the camera download; until then the set keeps its current icon). Sets in the file with no match are skipped.
   - Mute-until, the debug simulator speed, PGW sync state and all data (cameras, imports, reports, places) are untouched.
5. A summary: "Restored settings, Mapbox login, PGW login and 31 sets. 2 sets weren't found: download the cameras first, then restore again." Restoring twice is safe; it just applies the same values again.

**Order on a new phone**: install → **Restore from backup** (both logins come back) → allow the permissions → Cameras → download → **Restore from backup** again so the PGW sets get their alert settings.

**Secrets and the keyboard** (2026-12-30): the PocketGPSWorld password and the Mapbox token fields are password fields for the keyboard as well as on screen. Before, Google's keyboard showed the typed password in its suggestions.

### 13.5 Units by country
**Built 2026-12-30** (owner: "speed units should be worked out from the country your in by GPS").
- **Settings → Car screen → Units: By country (default), mph or km/h.** By country, the car's position picks them: mph, miles and yards in the UK, the Isle of Man and the Channel Islands; km/h, km and metres in the rest of Europe. Picking mph or km/h fixes them.
- **On the phone, with no lookup** (`UnitsByCountry` in `:core`): a line drawn through the sea round Great Britain, and Northern Ireland's border, built into the app (`NorthernIreland`: OpenStreetMap relation 156393, simplified to 50 m).
- **Changes after 10 s on the other side**, so a road weaving along the Irish border doesn't flip the panel. The first fix of a session counts at once. debug-nav: `Session units=METRIC (by country)`.
- **It sets the one `units` setting everything reads**: the panel and its sign, the alerts, the turn card, the spoken directions, and the heights when they follow the app (§6.5a). Off the car it stays as it was.
- **Outside Europe the last units stay**; pick them by hand. Mapbox gives a unit with each road's limit, so the speed-limit stage (§19.6c) can cover the rest of the world.

## 14. Power budget

**App size** (owner, 2026-12-24: "get the code down to < 50MB", then "only build for arm64"): the release APK is **49.96 MB** (2026-12-31), of which Mapbox's native libraries are 44 MB for **64-bit ARM phones only** (arm64-v8a): the navigator 22.5 MB, the map 14.6 MB, common 6.8 MB. It is just under the rule, so check the size after every Mapbox update. A 32-bit phone (armeabi-v7a) can't install it. **The debug build is arm64-only too**: Google's x86_64 emulator image runs arm64 apps through its translator. /e/OS's image has none, so it needs the bench-only x86 build (§15.3a). R8 shrinks the code; Mapbox's libraries bring their own keep rules, and `proguard-rules.pro` holds only two `-dontwarn` lines.

| Consumer | Strategy | Expected impact |
|---|---|---|
| GPS (alerts) | The rate the phone offers, asked at 1 Hz and never forced (§10.2) | About what any navigation app costs |
| GPS (map) | None of its own: Mapbox is fed our fixes (§19.4) | None |
| CPU (alerts) | Event-driven; in-memory 5×5 cell cache; no Room per fix | Negligible |
| Map frame rate | **20 fps** (owner wanted 15, 2026-10-25; 20 is the lowest Android gives, §8 step 3, 2026-12-24) | Not measured on Mapbox's map yet. On Google's it was 27 % of a core against 57 % at 60 fps |
| Map drawing | Mapbox; POI markers redrawn on **every GPS fix** (§8.1) as a diff, ≤ 200, existing markers changed rather than re-created, unchanged markers left alone | Small at one fix a second; measured on its own in the power test |
| Network | Map tiles and traffic, stored on the phone by Mapbox; search only while typing; PGW: a daily conditional GET of the feed (usually a 304) plus about 220 KB per release (about weekly), on any network | Negligible |
| TTS | Engine stays warm while connected; focus only while speaking | Negligible |
| Startup | R8 code shrinking (release builds), Room DB opened in the background; a Baseline Profile is not built | Faster cold start |
| Wakeups | No timers or polling; WorkManager only for sync | — |

**How it's to be measured** (not done yet on this version):
1. A 30-minute simulated drive on the DHU, using the debug **Simulate** drive on a fixed route that mixes town (≤ 30 mph) and motorway (≥ 50 mph) driving.
2. Battery Historian (`adb bugreport`) and Android Studio Energy Profiler, comparing (a) our app with alerts on, (b) our app with alerts off, and (c) Google Maps on the same route.
3. Town and motorway segments are reported separately as the GPS rate and map drawing cost differ between them.

**Target**: (a) within 10% of (c) overall.

---

## 15. Testing strategy

### 15.1 Unit tests (JVM, `src/test`)
- **Importers**: **made-up** fixture files for each format. No real PGW data, because of the licence (§5.2). They cover:
  - iGO: refused with its reason, alone, in a zip and with CSV columns set (§5.2)
  - valid input
  - CRLF line endings, BOM and Windows-1252
  - comment lines, bad rows, and the 20% failure rule
  - OV2 skipper blocks, from **`Ov2Samples`** (`core/src/testFixtures`, shared with the app tests; added 2026-10-25 after the skipper bug of §5.6): made-up files laid out as TomTom writes them (a skipper over the whole file, nested blocks, chains of 15 single-child skippers, deleted and type-3 records inside blocks, an outer block over 1 MiB, a file cut at every byte), a 22-file pack with a 24-bit `.bmp` per file, and PGW-named camera files, so the free-POI import and the speed-camera download (`PgwOv2`, which reads through the same `Ov2Importer`) are both covered (`Ov2SampleDataTest`; the app's `PoiRepositoryOv2SampleTest` imports them end to end). `OV2_POI_ZIP` points the optional local check at a real zip (§6.4)
  - KML heading in each of its possible places
  - CSV profiles with each direction-type preset
- **Grid**: cell maths at the equator, 52°N, the antimeridian and near the poles. The viewport cell list, and the 400-cell cap.
- **Template renderer**: every placeholder; the rules for dropping missing pieces; spoken vs display units; the order overrides apply in.
- **FixEstimator** (`:core`, 2026-10-12): **FixEstimatorTest**, **FixEstimatorResetTest**: the heading (adaptive chord, circular EMA, GPS-bearing blending by inverse variance, the stale-bearing guard, heading null after 30 s under 1 m/s, `resetTrack` on gap/jump/handover) and the speed (median of 3; displacement speed only without `hasSpeed()`, reference ≥ 1 s old, jitter below max(3 m, accuracy) ignored; a reported 0 stays 0).
- **SpeedSmoother** (median of three, used by `FixEstimator`): `SpeedSmootherTest`.
- **The scripted scenarios, all at once** (`ScenarioDrivesTest`; owner, 2026-12-31: "can you create a test that runs multiple of these in parallel"): eleven drives of `tools/scenario.sh` (several cameras in one drive, bend at two speeds, side road both ways, wrong way and back, crawl at two speeds, two cameras, parked then go), one thread each, in seconds in place of half an hour. The cameras are the bench's own files and the roads are `tools/scenarios/roads.csv` (OpenStreetMap's); importers, `FixEstimator`, `RoadAheadMatcher` and `AlertEngine` are the app's. It holds the alert rules, not what only the bench has: the car screen, the voice, Mapbox's own road ahead, the car's feed (handover).
- **PoiAlertEngine**, with synthetic tracks built by a track generator:
  - straight approach at 30 and 70 mph (trigger distance in TIME and FIXED modes)
  - passing the POI and then coming back on a second pass (dedup clears)
  - stages: 1st, 2nd and passing fire in order at their distances in FIXED and TIME modes. With the 2nd turned off, 1st → passing. With sound off, no passing alert. With sound on, the passing alert always fires, even when the 3 s rate limit is active.
  - a missed passing: a GPS jump from 120 m ahead to 30 m behind still fires PASSING once
  - several thresholds crossed in one fix → only the closest stage is spoken
  - validation: a 2nd distance below 142 m is rejected; TIME mode shrinking the gap holds the 2nd distance down
  - opposite direction against ONE_WAY (no alert), BOTH (alert), ANY (alert)
  - a parallel road 60 m away with a route (dropped) and without a route (lateral offset check)
  - a bend within 150 m (the wider 45° check)
  - an average-speed zone start → overspeed → end, and the 30 km timeout
  - heading lost below 2 m/s
  - **Added 2026-10-12**, with a noisy-track builder (straight or arc, gaussian σ, speed profile, chord-derived heading and accuracy): defaults at 70 and 30 mph; the 1st on schedule with σ = 2.5 m; compass-quantised bearings (a 45° camera alerts on a 60° road, not at 95°; BOTH ±180); gentle bend R = 800 m with all three stages, sharp bend R = 250 m late but never missed; `camera_30DegBend_directionPassesViaBearingToCamera` and `oppositeCameraStillRejectedOnABend` (the direction **hard-rule regression**, §11 step 3); facing-away needs confidence and hysteresis; an opposite camera dimmed and silent with a good heading; no stage lost with two cameras 150 m apart; parked jitter doesn't consume stages; stale fired state expires; the tracked latch holds through a heading blip; passing while crawling; braking doesn't delay the 1st (ratchet); muted still emits passing; heading clears after a stationary hold; route-ahead-only; `traceReportsWhyACameraWasSuppressed` over the wrong-way and parallel-road tracks; `leadSliderScalesStages` (15 s → 469/235 m at 70 mph; 60 s → 1877/938 m; floors hold at 20 mph) and `secondIsHalfOfFirst`.
- **DriveReplayTest** (env-gated by `DRIVE_CSV`/`DRIVE_POIS`, §15.5): the engine over a recorded drive kept outside the repo.
- **SpeechSchedulerTest** (`:core`): interruption, later-stage replacement only, locale failure with one retry, distance staleness, directions (GUIDANCE: replaced by a newer one, before camera stages but after PASSING, kept by mute, stale by distance), PASSING never dropped, PASSING cutting in and what it cut off said again (2026-12-24), the watchdog timeout.
- **AlertCardQueueTest** (`:core`, 2026-12-24): one card at a time, most important first, in step with the voice; PASSING takes the screen; stale and replaced cards skipped; muted turns; a speech engine that never answers (§12.1).
- **Where the car and the alert sit** (`:core`): `CarPlaceTest`, `CarCentreCheckTest`, `MapPanelTest`, `BottomRowTest`, `OverlayScaleTest`, `TapTargetsTest`.
- **Mapbox's side** (`:app`, no network): `MapboxRoutesTest` (what a request carries: tolls, height, the retry without it), `MapboxTurnsTest` (progress and lanes to our own model), `RoadAheadFeedTest` (the road ahead and its limits), `TrafficReportTest`, `MapboxAccountTest` (each kind of token), `PlacesSearchTest`.
- **LimitLookaheadTest** (synthetic index): straight 50→30 at 400 m; a curve of 6 pieces; a junction where straight on keeps 50 and the side road is 30 → only the continuation is reported; route-based lookahead across a turn.
- **EventLog** / **DriveLog**: 15 s batching and the block header, the bounded buffer's dropped marker, rotation at the cap, CSV parsing.
- **PoiMarkerLayer diff** (fake map): the first fix adds N markers; a fix with no change makes no map calls; one POI's emphasis changing changes only that one; leaving the viewport removes the marker; a burst of fixes faster than the redraws only draws the latest.
- **PlaceRepository**: duplicate merging by place ID and by distance with the same name; the 200 limit.
- **ContactsSource**: a fake contacts provider (several addresses, custom labels, no address); name matching in search; the geocode cache hit, miss and 90-day expiry; choosing between several matches.
- **Speed and limit**: unit conversion, rounding and steadying; red over the limit; the fallback to a POI limit with its icon; "no limit" showing speed only.
- **PgwUpdateFeed**: a fixture of the real feed → releases in order; "version 24.101:07 Oct 26" → (24, 101, 2026-10-07); a list in mixed order still finds the newest; a missing date is accepted.
- **CameraReportRepository**: capture saves the type picked, the position, speed, heading and limit with its source; undo removes the report and its marker; review edits update or remove the My reports marker; "not there" hides the related camera; DrivingState blocks Send while connected or moving.
- **TripMapper**, **TripPublisher**: our turn-by-turn model → the `Trip` for the instrument cluster (§12.4).

- **As built (2026-12-31):** 481 tests in `:core` (4 skipped, they need real files) and 665 in `:app`, all passing (owner, 2026-10-25: test code at least as large as the app's code). `:app` has a pure-JVM tier and a **Robolectric tier** (SDK 36; TESTING.md §1.3): every car screen's template as a value through `CarScreenHost` and `TestCarContext` (rows, actions, one stop, one recentre, re-sent only on change), Room DAOs and the migration chain from a raw v1 file, PoiRepository imports (one set per file), PgwClient and the PGW workers against a fake site, the speed-limit repository, notifications and their permission gate, camera reports, the camera alert, the marker-layer diff through its `MarkerMap` seam, NavTts focus, mute and no speech engine, the alert heads-up, the location feeds and contacts. `BritishEnglishTest` reads the app's own words. Each test pins today's code unless it says otherwise.

### 15.2 Instrumented tests (`src/androidTest`)
*None built: there is no `src/androidTest`. Most of this list runs on the JVM instead (§15.1, the Robolectric tier).*
- Room: staging import, atomic swap keeping the user's customisations, cleanup of leftover staging sets at startup, cascade delete.
- **Automatic update end to end** (MockWebServer): feed shows new version → PgwSyncWorker runs with **no user action**; expired cookie → logs in once and continues; wrong password → AUTH_FAILED + one notification, old data kept; logged in but no package → SUBSCRIPTION_REQUIRED; Release.txt version ≠ feed version → warning but import goes ahead; during guidance → staging done, swap held until guidance ends.
- PgwFeedCheckWorker against **MockWebServer**: 304 → nothing queued; 200 with the same version → nothing queued; 200 with a newer version → PgwSyncWorker queued exactly once; an unparseable title → hash fallback; feed down → the 14-day safety net still queues a sync.
- PgwReportSubmitter against **MockWebServer**: form fields picked out → POST body mapped correctly for each report type; logged-out → login and retry; captcha page → FAILED with the browser fallback offered.
- PgwClient against **MockWebServer**: login success, wrong password, changed layout, captcha page, and download streaming.
- NavTts audio focus: a fake media player holding focus gets `AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK`, not a full `LOSS`, and focus is abandoned after `onDone`.
- Notification: the built notification has CATEGORY_NAVIGATION and a CarAppExtender with the expected fields.

### 15.3 DHU end-to-end checklist
**With and without the music card is mandatory too** (owner, 2026-12-26: "test all screen sizing with the music card present"; "add testing with and without the music card as mandatory"): Android Auto splits the screen for it, and the map's part, its middle and the room for our buttons all change. The full set for a car-screen change is every size (800×480, the MG, 1080p) × card or no card × free drive or route × light or dark (TESTING U16).

**Light and dark are both mandatory** (owner, 2026-12-26: "when the lights are on on the cars android auto switches to dark mode"; "add the light and dark to the mandatory testing"): Android Auto goes dark when the headlights come on, in the middle of a drive, so every check of the car screen is made in both, in free drive and with a route, and once switching while moving (`tools/bench.sh dhu night`, `dhu day`; TESTING U15). The car keeps its place, the map changes colour, and everything of ours stays readable.

**Right-hand drive first** (owner, 2026-12-26; §1.3): the bench's head unit starts in right-hand drive (`driverposition = right` written into every profile by `tools/bench.sh car`), and every row below is run that way. `tools/bench.sh car mg` is the owner's MG's screen (1920×720, 240 dpi), and `car WxH@dpi` any other, on which Android Auto 18.3 reports exactly the areas the car did (12–1776 full width, 630–1776 beside the media panel, 1128 with a card). Rows about where things sit are then repeated once with `BENCH_DRIVER=left`. The right-hand cases are unit-tested in `MapPanelTest` (`rhd…`), from the car's own reports. The bench had never shown the car's layout: its 1080p profile puts the panels at other places, so the car was centred there and not in the owner's car.


> The full procedure is in [TESTING.md](TESTING.md). **Bench simulation:** while the debug **Simulate** drive is running, `AdaptiveLocationSource` ignores the phone's real GPS and takes the route's own points from `RouteSimulator` (`inject`). So alerts and the speed panel can be tested at a desk. Free-drive tests need a moving phone GPS: `tools/drive.py` (a road route from OSRM played through the emulator's GPS, with speed), the emulator's route playback, or a mock-location app. **The bench drive follows the app's own route** when asked (owner, 2026-11-01: "the routes should have been calculated the same"): OSRM and the app's router pick different roads between the same two points, so a drive from OSRM leaves the guided route and the app keeps rerouting. The debug bench hook `--ez route true` writes the current route's geometry to the app's `files/bench/route.csv` (`lat,lon` per point; debug builds only, kept out of the repo), and `tools/drive.py --route app` asks for it and drives it, or `--route FILE` drives a saved one; `--limits`, noise and the other options apply as before.
Setup: phone with Android Auto developer mode → "Start head unit server"; `adb forward tcp:5277 tcp:5277`; `desktop-head-unit` (with `--config` set to a split-screen 1920×720 profile and a portrait profile).

1. Launch the app on the DHU, logged in to Mapbox: the map appears. Logged out, it says to log in on the phone.
2. Start media. **Check**: split screen with the media card, and the car is in the middle of the map's own part, not under the card.
3. Import a made-up POI set with known POIs along a test route.
4. Search for a destination → results → preview with up to 3 routes → Go. **Check**: Mapbox's turn, lanes, trip and arrival, the rail shows the next turn when media is full screen.
5. Drive the route (**Simulate**, or `tools/drive.py --route app`). **Check** at each POI: the marker, the camera alert at the bottom of the map with our app in front, the heads-up with media full screen, speech ducks the music, which comes back; a direction and a camera stage due together: the direction first, then the stage (a PASSING before both).
6. **Check**: a ONE_WAY POI facing the other way does not alert, and a POI on a parallel road does not alert.
7. Average-speed zone: enter, overspeed, leave.
8. **Check**: the markers follow every fix: emphasised during its alert, full colour ahead, faded once passed. More → GPS says "Requested 1 Hz · actual …".
9. Contacts: search for a contact by name, pick their Home address, check the route preview. The panel shows the speed and the limit in free drive and in guidance, and the speed turns red over it.
10. Recents: delete one from the car screen, and it's gone.
11. `adb shell am start -a android.intent.action.VIEW -d "geo:0,0?q=Leeds"` while connected → route preview opens.
12. Report: while driving, tap the camera with a plus, drive on, then pick Mobile. Check Undo, that the report's position is where the button was tapped, and that a "My reports" marker appears and alerts on a second pass. After disconnecting, the phone notification lists the drafts. **Never send one.**
13. **Park → preview → Go → drive off** (`drive.py --hold 90`): sit still 90 s, open the preview for 15 s, Go, move. **Check**: the route stays, and there is no `Guidance stop`.
14. **Stops:** Stop on the trip → `stop caller=DRIVER`. Starting a route in another navigation app → `hostStopNavigation`, `stop caller=HOST`. **Preview Back** → `preview abandoned`, no route drawn. **Arrival** → "You have arrived" and the route goes. After any of them Recents lists the destination.
15. **Car GPS 1 km from phone GPS** (`bench.sh dhu "location …"`): the map and the alerts both follow the car's; `Location source` handover lines only, with `TRACK_RESET`.
16. **Scenarios** (`tools/scenario.sh`, each with an empty camera database): `parked-then-go`; `bend-camera` (90° bend, camera 80 m past the apex, 30 and 50 mph, noise 5 m; pass: one `enter`, three stages, ≤ 1 verdict change); `wrong-way` (a ONE_WAY camera reversed → no alert, dimmed with its arrow; BOTH → alerts); `two-cameras`; `turn-in`; `crawl` (3 and 6 mph past a camera: PASSING fires); `handover` (car dropout 5 s every 60 s → `source car→phone` and back). DHU screenshots show the arrows and the dimmed camera.
17. **Logs**: both files grow in 15 s blocks (Settings → Diagnostics), one `App start` per process, Save/Share/Clear work, the `run-as` pull, `--ez engine true`, a drive CSV records and replays, `am kill` keeps the lines flushed so far. `limitAhead` before each change of limit, and the limit-change sign on the road in the screenshot.

### 15.3a x86 debug builds for emulators that can't run ARM (2026-12-30)
The app ships for 64-bit ARM only (§14). Google's emulator image translates ARM code; /e/OS's doesn't. `-PbenchX86` makes a **debug** build for x86-64 instead, for the bench only: Gradle refuses it for a release or a bundle, so it can never be shipped.

### 15.4 Real-world
- **Protocol for every real-car drive** (V0–V3, TESTING.md): **V0** Drive recording on, Clear both logs, phone on the dash; **V1** say the time aloud at each anomaly; **V2** afterwards Save both logs and the recording and `adb pull` them (kept out of the repo); **V3** build the POI CSV for the cameras passed and run the replay (`DriveReplayTest`).
- **This version has never been in a real car.** The Google version's first drive (XPENG G6, wireless Android Auto, 2026-10-12) lost its route on drive-off, had dead controls, vanishing markers, silent alerts and an empty Recents (§16 rows 22, 24). **Acceptance for the first drive of this one**, read from the logs on a route with ≥ 10 cameras including ≥ 3 ONE_WAY passed both ways and a gentle bend:
  - **Route**: a 10-minute guided drive from parked shows no `Guidance stop` before the driver's own Stop at the end (`caller=DRIVER`) or the arrival; everything on the screen works; Recents lists the destination.
  - **Alerts**: every enforced-direction camera on our road gets FIRST ≥ 0.9 × (N s × speed, floor 242 m), SECOND ≥ 0.9 × (N/2 s × speed, floor 142 m) and PASSING at least 5 s before the camera and never under 50 yd, all spoken (banner-only when muted) with no `spoken=false` except under mute; |d − expectedD| ≤ v × 0.5 s + 10 m for ≥ 90% of FIRST/SECOND; stage → speech ≤ 1.5 s; two cameras < 200 m apart: four stage events all spoken within 8 s; the `PASSED` summaries confirm all three stages per camera; the replay reproduces the distances.
  - **Direction** (and the meaning of DIRECTION, §5.2): every ONE_WAY camera passed against its bearing gives zero STAGE events and is drawn dimmed with its arrow; no camera drawn AHEAD within 300 m is then dimmed without a STAGE unless its bearing mismatch is over 45°.
  - **Heading and speed**: heading accuracy ≤ 6° above 30 mph for ≥ 95% of FIX samples; no heading-source flapping faster than 10 s; `TRACK_RESET` only at handovers and gaps; parked ≥ 2 min and at every stop > 30 s the engine speed is < 0.5 m/s with no STAGE or `NOT_MOVING` suppress for cameras later passed; no `late=true` STAGE on a straight approach; engine vs dial speed within 5%.
  - **Limit lookahead**: `limitChanged` follows each `limitAhead` within the predicted distance ± 60 m for ≥ 80% of changes (errors in the map's own data logged, not counted).
  - **Driver's screen**: with guidance running, the cluster shows the next manoeuvre and ETA, and keeps updating while Search or More is open on the main screen; `Trip update` lines in `debug-nav` throughout (§12.4). If the G6 shows nothing, note it in §16 row 26.
- A battery comparison drive (§14).

### 15.5 Diagnostics: the two debug logs, the drive recorder and the replay
**Why** (owner, 2026-10-12): the owner's OPPO/ColorOS phone keeps no app `Log.i` lines, so the first real-car drive left no evidence of why the route cleared or why some alerts were silent. The app now records its own activity to files, **on unless switched off** (the drive that produced the bugs had nothing to switch on), kept tiny by rate rules and a size cap.

**The switch** (`diagnosticsOn`, default on, in the backup; owner, 2026-12-30: "diagnostics should also have an on off toggle that disable and enables diagnostics"): off, `EventLog` writes no line to either file or to logcat and `DriveRecorder` records nothing, whatever its own switch says. What was logged before stays until it is cleared. Turning it off writes what was pending first. At start-up, the few lines from before the setting is read are held in memory and not written while it is off. The speech and alert lists on the car's More screen are in memory only and carry on.

**Two files** (`EventLog`, `@Singleton`, `files/diag/`): **`debug-nav.log`** (route, map, navigation, Mapbox and the location feeds) and **`alert-debug.log`** (alerts and what was done at each camera). Each has a 1 MB cap with one rotation (`*.1.log`), and `diag/` is excluded from Android backup (`backup_rules.xml`, `data_extraction_rules.xml`).

**15-second batches**: `record(channel, tag, msg)` appends to an in-memory buffer; one `HandlerThread("diag")` writes each buffer to its file **once every 15 s** as one block headed `--- 18:04:00–18:04:15 fixes=147 src=car/phone hz=9.8 ---` (a fix accumulator — counts, min/max, sources, rate — feeds the header rather than lines), plus a **forced flush** on car-session destroy, `NavCarAppService.onDestroy`, `MainActivity.onStop`, `App.onTrimMemory` and export. A hard kill loses at most the last 15 s, and the headers make gaps visible. The buffer is bounded: the oldest lines go, replaced by one `…dropped N` marker. Helpers: `sample(key, intervalMs)` (the location feed every 5 s) and `onChange(key, value)` (only when a source, heading source, panel limit source or verdict changes). Never a line per 10 Hz fix, nothing in marker redraws or `onGetTemplate`. Lines are mirrored to `Log.i("AutoNav")` for the emulator bench. `App start build=<GIT_COMMIT> model= android= pid=` goes to both files on `App.onCreate`, so a second `App start` between a session's create and destroy means the process died. `Report` taps while driving land in the log as timestamps to refer back to.

**What each subsystem writes**:

| Tag | File | Lines |
|---|---|---|
| `Session` | nav | `create api= host=`, `destroy guiding=`, `hostStopNavigation guiding=`, `units= (by country)`, `vehicle new=` |
| `Guidance` | nav | `setDestination choices= height= hdg=`, `routes n= from= ms= (why)` or `routes failed=…`, `routes not avoided: …`, `start simulate=`, `stop caller=<DRIVER\|HOST\|ARRIVED\|ACCOUNT_CHANGED> guiding=`, `rerouting height=`, `reroute failed offline=`, `route changed reason=`, `carOffRoute d=` / `carOnRoute d=`, `preview abandoned`, `arrived`, `bridges on the new route: …`, `Places remember "<title>"`, `Directions off reason=` |
| `Mapbox` | nav | `navigation created`, `create failed`, `trip session started` / `stopped`, `report <kind> placed=` (a traffic report, §19.5b) |
| `Horizon` | nav | `piece <id> limit raw= mph= names=`: each new piece of the road ahead (§19.6a); `junctions: …`: what was decided within 600 m where the name changes or the road turns over 30°, as `<angle>° <from>→<to> <on\|same road again\|no names\|stop>`, when it changes |
| `Directions` | nav | `start`, `say kind= step= d= text=`, `stop reason=` (§12.3) |
| `Trip` | nav | `navigationStarted` / `navigationEnded`, `update step= d= next= toDest=` every 5 s |
| `Map` | nav | `surface w×h dpi=`, `ready followZoom= dark=`, `animations on\|off` (§19.5), `style …`, `map errors n= last=` (one line a minute at most), `no map (…): not logged in`, `visible … stable=`, `view <reason> padding=`, `tap x,y hit=`, `followOff (how)`, `recenter`, `dark=`, `centre again`, `layout probe opened` / `closed` |
| `Search` | nav | `textChanged len=`, `submitted len=`, `<searchbox\|geocode> n= ms= status=`, `results contacts= places=`, `NavigateIntent`: never the words typed |
| `Location` | nav | `request hz`, `source car↔phone (+ms since last car fix)`, `heading src= hdg=`, `speed src=`, a 5 s `fix` sample (lat lon acc spd hdg src hz gpsBrg track), `gap ms=`, `accuracy>50m`, `TRACK_RESET reason=` |
| `CarData` | nav | `listening`, `unavailable`, `firstSpeed`, `firstLocation`, `locationStatus`, `zeroFix` |
| `Panel` | nav | `limit n src=` |
| `Bench` | nav | each bench command |
| `Alerts` | alert | `cache n= cell=`, `mute …`, `quiet poi=`, `roadAhead mapbox\|none`, `limitAhead new= d=`, `limitAhead announce`, `limitTurnedInto new= speak=`, `limitChanged a→b src=` |
| engine `Trace` | alert | `enter` / `leave`; `suppressed reason=direction\|offRoad\|notAhead\|notMoving\|noHeading\|muted\|quiet d= offAxis= hdg= camBrg= dir= lateral= allowed=`; `stage KIND poi= set= d= spd= hdg= brg= expectedD= late= overspeed= spoken= spokenDelayMs=`; `stateClear reason=`; `dim`/`undim` with bearingDiff and headingAcc; `zone enter/exit/overspeed` |
| `Dispatch` | alert | `shown via=car\|notification\|none` |
| `Tts` | alert | `ready engine= lang= voice=`, `cannot speak: …`, `queued`, `start waited= queue=`, `done dur=`, `replaced`, `dropped reason=`, `cutIn … by=`, `interrupted`, `error status=`, `stuck`, `focus=` |
| `PASSED` | alert | one line per camera when its state clears (below) |

**The trace hook** (§11 step 10): `fun interface Trace` with `verdict(...)`, `stage(...)` and `cleared(...)`, an optional `AlertEngine` constructor parameter, zero cost when null, called only on a verdict change inside the lookahead. `Verdict` is the one enum the marker layer uses (§8.1).

**The passage summary**: when a camera's state clears (passed, stale, behind) one line answers "what was done as we passed it": `PASSED poi=<id> set="…" dir=ONE_WAY camBrg=90 ourHdg=92±5 approach: enter d=512 → FIRST d=466 spoken(+0.8 s) → SECOND d=218 spoken → PASSING d=88 spoken`, or `… NOT ALERTED reason=direction(70°) dimmed at d=240`.

**Engine snapshot**: `AlertCoordinator.snapshot()` (Settings → Diagnostics → **Engine now**, and the debug bench's `--ez engine true`) shows and records the last fix, the stats, the cache, the route state, the mutes, the 5 nearest POIs (distance, bearing-to, off-axis, camera bearing, verdict) and the TTS queue and speaking state. Debug bench extras: `--ez diag true` (the last 100 lines of each file to logcat), `--ez go true` (Go on the preview).

**Drive recorder** (`DriveRecorder`, setting `driveRecordingOn`, default off, not in the backup): every `Location` reaching `AdaptiveLocationSource` (including phone fixes dropped while car GPS is fresh, `used=0`), car fixes and car speed reports → `files/diag/drive-YYYYMMDD-HHMM.csv` with the columns `t_ms,kind,src,used,lat,lon,acc_m,spd_mps,brg_deg,has_brg,alt_m,fix_t_ms,eng_spd_mps,eng_hdg_deg,hdg_src,car_raw_mps,car_disp_mps`; the newest 3 files kept, 50 MB cap, flushed every second on the diag thread (about 1–8 MB an hour).

**Replay**: `DriveLog` in `:core` parses the CSV; `DriveReplayTest` (env-gated by `DRIVE_CSV` and `DRIVE_POIS`, like `PGW_IGO_FILE`, with the env passed through in `core/build.gradle.kts`) runs `FixEstimator` and the engine over it, prints the verdict and stage timeline and must reproduce the drive's stages; `tools/drive.py --replay drive.csv [--speed]` plays the positions and speeds through the emulator (bearing and accuracy can't be injected there; the JVM replay covers those).

**Getting the files**: Settings → Diagnostics (view, Save, Share, Clear; §13); on debug builds `adb shell run-as uk.damiendye.autonav cat files/diag/debug-nav.log`; on release builds Save to Downloads, then `adb pull`.

**Privacy**: sampled positions (one in 5 s), the names of the roads ahead, destination titles, the directions spoken and POI ids, on the device only; nothing leaves the phone unless the user exports it. Logs and recordings are never part of the settings backup (§13.4). Documented for users in docs/SETTINGS.md (Diagnostics).

### 15.6 GitHub workflows
There are none. The two that watched Google's Navigation SDK and its bug list went on 2026-12-30 with their scripts (owner: "we should not have any google nav elements left as we moved it out to is branch for history only"). Any added later must stay free: public repo, standard runner, 10-minute cap.

---

## 16. Open questions and risks

Rows about Google's Navigation SDK, Places, its Maps key and its history went with them (their numbers are not used again); undecided ones are void (§19.2). What is open now is in ISSUES.md.

| # | Item | Risk / question | Plan |
|---|---|---|---|
| 3 | Our POI alerts in the turn card | Android Auto has no "custom alert" field in RoutingInfo | Use car `Alert` + nav heads-up; cluster through the trip cue (best effort). |
| 4 | ~~PGW DIRECTION meaning~~ **Resolved** | PGW's form labels it "Heading / 'Direction of Travel'" | Used as direction of travel (§5.2) |
| 4a | PGW data licence | Mostly covered: each user signs in with their own subscription and gets their own watermarked copy, with no redistribution (§6.4). Remaining doubt: the "incorporated in any application" clause | Low priority for personal use; email PGW before sharing the app with others |
| 5 | iGO TYPE codes | Closed: iGO dropped (owner, 2026-12-30, §5.2) | – |
| 6 | PGW automation | Terms of use; site changes; captcha | Everything in `PgwConfig`; manual import fallback; switch to turn it off. |
| 7 | ~~10 Hz GPS on phones~~ **Resolved 2026-10-24** | Many chips cap below 10 Hz | The phone is asked at its natural 1 Hz and any faster fix it offers is accepted; nothing is forced (§10.2, owner). The actual rate shows in More → GPS. |
| 8 | Location with the phone locked | OEM battery killers | Settled on the emulator (2026-12-30): "While using the app" is enough, because Android Auto keeps the app bound (§9.3). A real phone's own battery saver isn't tried. |
| 9 | Default nav app selection | Android Auto UI for choosing the default varies by version | Document the steps; handle `ACTION_NAVIGATE` either way. |
| 10 | Sideload restrictions | Android Auto may hide apps from outside Play | Google's testing guide says Unknown sources "doesn't apply to apps built using the Android for Cars App Library". On the owner's phone (Android Auto 18.0.664204, 2026-10-24) an app installed with the Play Store recorded as its installer (`-i com.android.vending`) runs on a head unit, before and after a reboot, but is not kept in Customise Launcher. The Google version went to Play's internal testing for this; this version is installed directly, and works so on /e/OS 16 (TESTING §3.2) |
| 11 | Car-app API level on older head units | `Alert` needs API ≥ 5 | Fall back to the nav heads-up notification on lower levels. |
| 15 | People-finder privacy and consent | Tracking vulnerable people is sensitive; misuse is possible | Only entities you explicitly choose; the HA user's own permissions apply; nothing stored or logged beyond the live session; consent notice (§17.6) |
| 16 | Stale or poor location from the target | Phone off, no signal, battery saver, coarse fixes | Freshness and accuracy shown at all times; a request-location-update push; the "last known" state is made clear (§17.4) |
| 17 | HA reachable from the car | Home internet down or no remote access set up | Cloud/remote URL first, then a local URL as fallback; clear error on the car screen |
| 19 | Submitting reports to PGW | Fields now known (§8.5); still open: the camera-ID lookup endpoint, the success text, and whether automated sending is allowed; it may change, have a captcha, or terms may not allow automated sending | Fields go in `PgwConfig` in phase 1; review-first by default; "Open in browser" fallback (§8.5) |
| 20 | Electroverse data access | No public API; the web map's private GraphQL is behind bot protection | Don't use it. Ask Octopus for partner or API access; use Open Charge Map, plus a hand-off to the Electroverse app, in the meantime (§18) |
| 20b | Android Auto on the emulator | Recent emulator images ship only a stub of Android Auto (`1.2.x-stub`, no head-unit server), and Play says the real one "isn't compatible". Without it the DHU has nothing to connect to. /e/OS has none at all. | Copy Android Auto from a real phone (`adb pull` its split APKs, `install-multiple` on the emulator; the emulator translates ARM code). Works with 17.9 on the API 36 image (2026-10-12). Never from third-party APK sites. TESTING.md §3. |
| 20c | Driving the DHU from scripts | The DHU console has no tap command, and GNOME blocks desktop screenshots | `bench.sh` uses a touch + rotary profile so `dpad` commands work, and the DHU's own `screenshot` command; restarting the DHU reopens the last nav app |
| 22 | Route cleared on drive-off (the Google version, first real drive, 2026-10-12) | On the bench the next day the **host** called `onStopNavigation` with nothing else navigating; its cause was never found | Every stop is logged with its caller (§15.5). Watch for `stop caller=HOST` on the first real drive |
| 24 | Some alerts not spoken (mixed: some spoke, some didn't, in no order; 2026-10-12) | Four independent silent paths, none logged: a `speaking` flag stuck after an interruption (`onStop` not handled, no timeout); a waiting stage replaced by the next one for the same POI, so only the last spoke, possibly after the camera; silent drops on a non-SUCCESS `speak()`/`onError`; the engine's rate limit setting the fired flag before deciding not to speak | The speech policy of §12.3 (onStop, watchdog, distance staleness, PASSING never dropped, retry then chime, every decision recorded), events never dropped (§11 step 7), `SpeechSchedulerTest`. Resolved when every STAGE has `spoken=true` except under mute. |
| 25 | OPPO/ColorOS drops the app's `Log.i` | The owner's phone keeps no app logcat, so a real drive leaves nothing to read | Evidence comes from the files: the two 15 s-batched logs and the drive recorder (§15.5), always on |
| 26 | Nav updates on the driver's screen (owner, 2026-10-12) | The cluster only shows a third-party app's `Trip` turn card, never a map, and only on cars that support cluster navigation; our trip feed was tied to the home screen, so it stalled while Search or More was open | Publish from the session on every update with the next step and loading state (§9.3, §12.4); check on the XPENG G6 and record the result here |
| 27 | Camera alerts in the cluster's media card (owner, 2026-10-12) | The media card is fed by the active `MediaSession`; a transient session of ours with `PLAYING` state and the camera as artwork might put the alert there (§12.4). Unknowns: whether the cluster takes a session from a non-media app, whether Android Auto's media card then sticks on us and drops the music app, whether the G6 shows the media card while navigating | Prototype behind a debug switch: DHU with the instrument-cluster config, then one real drive; owner decides on the result. Never on by default until the music app is shown to come back by itself |
| 28 | Fork test by drawing direction (review, 2026-10-24) | Gone with the OpenStreetMap limits, 2026-12-30 (§19.6c). |

---

## 17. Home Assistant integration: people finder

> **Purpose**: to quickly find and drive to a person who may need help, such as a child who hasn't come home, or a relative living with dementia who has wandered off. The app shows where Home Assistant says they are and gives turn-by-turn directions that keep updating as they move.

### 17.1 Data source
- Home Assistant `person.<name>` entities. Their `latitude`, `longitude`, `gps_accuracy`, `source` and `last_updated` come from the device trackers linked to the person: the HA Companion app, Life360, Google/Apple Find-My-type trackers or GPS tags.
- Raw `device_tracker.<id>` entities are also supported. That covers dedicated GPS trackers with no `person` set up, such as dementia wearables that report into HA.
- Extra details, when available:
  - battery level (`sensor.<device>_battery_level`, linked through the device registry)
  - the HA zone they're in (`state`: home / not_home / zone name)
  - speed and course, if the tracker reports them
- **Several HA servers** are supported (your own plus a relative's), each with its own token. "Other Home Assistant accounts" in the request means people on any server you've added.

### 17.2 Connection and authentication
- **v1: long-lived access token.** You create it in HA (Profile → Security), ideally for a dedicated HA user with access only to what's needed, and paste it into the phone app. It's stored with the same Keystore encryption as PGW credentials (§6.1).
- **Later: HA OAuth login** (an authorisation code flow with a `client_id` URL page we host), so no token has to be pasted. This is deferred because it needs a hosted client page.
- URLs: an external URL (Nabu Casa `*.ui.nabu.casa`, or your own HTTPS domain), plus an optional internal URL used when on home Wi-Fi. Self-signed certificates are allowed only through a "trust this certificate" fingerprint pin.
- `HaClient`:
  - **REST**: `GET /api/states/<entity>` for the first load. `POST /api/services/notify/mobile_app_<device>` for location requests (§17.4).
  - **WebSocket** `/api/websocket`: `auth`, then `subscribe_entities` filtered to the chosen entity ids, which gives pushed updates with no polling. It reconnects with backoff (1 s → 60 s) and pings every 30 s.
  - The WebSocket is open **only while the People screen is showing or you're navigating to a person**. Otherwise it's closed, which keeps it off the battery budget.

### 17.3 Car UI
- **People screen** (`PlaceListNavigationTemplate`):
  - one row per tracked person: name or photo icon, distance, zone / "Not home", **"updated N min ago"**, ±accuracy, battery %
  - live markers on the map, which move as updates come in
  - shown in order of distance
  - rows whose location is more than 15 min old get a "Last known" label; more than 60 min old, a red "Location may be out of date" label
- Tapping a row opens **PersonDetailScreen** (`MapWithContentTemplate`), with these actions:
  - **Find**: navigate, following the person as they move
  - **Request update**: a push to their device (§17.4)
  - **Navigate to last known**: a normal, fixed destination
- During Find, the NavigatingScreen's destination row shows "→ Mum · updated 40 s ago". A moving person-marker sits on the route, and the heading shows if their tracker reports course.
- Voice prompts during Find (on the guidance channel, §12.3):
  - "Mum has moved, updating route", when a re-route happens
  - "Mum is 200 yards ahead", within 200 yd
  - "Mum's location is out of date", when the location goes stale
- Arrival: once within the person's GPS accuracy plus 25 m, the Arrival screen says "You're near Mum. Last reported 1 min ago, accurate to ±10 m". It stays on the screen with a "Keep following" option, because they may still be moving.

### 17.4 Navigating to a moving target (`LiveTargetController`)
- When you start Find, `GuidanceController.setDestination` is called with the person's current position.
- **Re-route** when:
  - a new update has moved the target more than **max(150 m, accuracy)** from the current destination, **and** it's been at least **30 s** since the last re-route
  - or, more urgently: the target moved more than 500 m (no wait)
- A re-route keeps the current guidance without a preview: `setDestination` and `startGuidance` are called again. Their location jitter doesn't cause re-routes, because of the accuracy threshold.
- **Freshness**: on start and then every 2 min while in Find, if `last_updated` is more than 2 min old **and** the tracker is a HA Companion device, the app sends `notify.mobile_app_<device>` with `message: "request_location_update"`. That's the Companion app's documented command for asking the phone to report its location now. It's rate-limited to once every 2 min per device, because iOS limits background updates too.
  - If that device supports it (Android Companion), an optional setting can also send `command_high_accuracy_mode` (turn on) while you're finding them, and turn it off again when Find ends.
  - Both need a HA user allowed to call notify services, and the options are off by default.
- **Accuracy**: if the reported accuracy is more than 200 m, the route still goes to the reported point, and the car screen shows "approximate location (±N m)".
- **Ending Find**: you stop, you arrive and then dismiss, or the person goes stale for more than 60 min. In the stale case the app asks whether to keep going to the last known location. Ending Find closes the WebSocket and stops the location-update requests.

### 17.5 Phone app
- **Home Assistant** screen:
  - add a server (name, external/internal URL, token, **Test connection**)
  - pick the people/trackers to show from that server's `person.*` / `device_tracker.*` entities (unticked by default)
  - per person: display name, icon or photo (the HA `entity_picture` by default), and which device to send location requests to
  - switches: location requests, high-accuracy mode
- The phone app also gets a simple **"Find…"** entry that sends the person to the car, the same way as "Send to car" (§9.1).

### 17.6 Privacy, safety and consent
- Only the entities you **explicitly choose** are read. The HA user and token you set up limit what can be read, and HA's own permissions apply.
- Locations are **kept in memory only** for the live session. They aren't written to Room, logs or crash reports; diagnostics show only "update received" and how old it is. No location data leaves the phone except in the requests to your own HA server.
- First-time use shows a consent notice: the people being located should be aware and consent, or a carer or guardian should decide this for them. The app is a help to families and **not a replacement for emergency services**. The People screen shows "In an emergency call 999/112".
- People-finder use isn't kept in recents unless you choose to save the place.

### 17.7 Tests
- Unit tests:
  - HA state JSON → `TrackedPerson` parsing, including a missing GPS fix, a zone-only state and the `device_tracker` source
  - freshness labels
  - `LiveTargetController` re-route rules (small jitter → no re-route; 200 m move after 30 s → re-route; 600 m move → immediate re-route; accuracy threshold)
  - request-update rate limiting
- Instrumented: `HaClient` against a MockWebServer WebSocket (auth OK, auth invalid, subscribe and updates, disconnect then reconnect with backoff).
- DHU: a scripted fake HA server moves a "person" along a path. Check the People list, Find, the re-route announcements, the stale warning and arrival while still moving.

---

## 18. EV chargers (Octopus Electroverse and others)

> **Goal**: find EV chargers near you, along the route or near the destination, filtered for your car, see whether they're free, then navigate to one, all from the car screen.

### 18.1 Electroverse: what was found (2026-10-11)
- **There's no public developer API.** Octopus Electroverse **licenses** its network and data to partners (OEM navigation, fleets, apps), now including Chargetrip routing. Access is a commercial or partner agreement.
- The electroverse.com web map uses a **private GraphQL proxy** (`/api/proxy/graphql`) behind a **bot-protection challenge script**. **We will not use it**: it's an internal, protected endpoint, and calling it from the app would mean getting around their protection and breaking their terms.
- **What we can do legitimately**:
  1. **Ask Octopus for partner or developer access**, for personal or non-commercial use of the Electroverse API. If they grant it, `ElectroverseProvider` is turned on (§18.3), with their API key and their terms.
  2. **Hand off to the Electroverse app** to start and pay for a charge. Our app navigates to the charger, and a **"Charge with Electroverse"** action opens the Electroverse app on the phone. It uses a deep link if Octopus documents one; otherwise it just launches the app, with the charger's name and address on the clipboard. This needs no API.
  3. Use **other legal charger data** for finding chargers in the meantime (§18.2).

### 18.2 Charger data providers
One `ChargerProvider` interface lets sources be added or turned off. Results are merged and duplicates removed (same site within 40 m with a similar name/operator, keeping the richest record).

| Provider | Data | Access | Notes |
|---|---|---|---|
| **Open Charge Map** (default) | Free, community data: sites, connectors, kW, operator, access notes | Free API key (registered by the user) | Open-data licence: **attribution shown** in the app ("Data © Open Charge Map contributors"). No live status. |
| **Mapbox EV Charge Finder** (once the free tier has it, §19.6b) | Live availability, connectors, power, prices | The user's own Mapbox token | Private preview today |
| **Electroverse** (turned off until access is granted) | Their network, compatibility with the Electroverse card, pricing and live status | **Partner or API agreement with Octopus** | Implemented only against official docs; the stub returns nothing until it's set up |

- **Vehicle profile** (phone app): connector types (CCS2, Type 2, CHAdeMO), max DC kW, and optional battery size. It filters and ranks the results, for example hiding CHAdeMO-only sites from a CCS2 car.
- **Ranking**: available now > compatible > faster (≥ 50 kW first when you ask for rapid) > closer. Along a route, it's ranked by **detour time** (from a Mapbox route) rather than straight-line distance.

### 18.3 Car UI
- **Action**: "Chargers" sits in the **More** menu and in Search's empty state. Typing or saying "charger", "EV charger" or "rapid charger" in Search shows charger results above places.
- **ChargersScreen** (`PlaceListNavigationTemplate`):
  - **Tabs**: Nearby · Along route (only while navigating) · Near destination.
  - **Rows**: name/operator, distance or detour ("+4 min"), fastest compatible kW, "3 of 6 available" (with how old the status is), and the connector icons.
  - **Map**: pins coloured by speed, matching the Electroverse colours: slow ≤ 7 kW, fast 8–49, rapid 50–149, ultra-rapid 150+.
  - **Filter chips** (a small `GridTemplate`): Rapid only · Available now · All connectors.
- **ChargerDetailScreen** (`MapWithContentTemplate`): connectors with kW and status, operator, and opening and access notes. Actions:
  - **Navigate**: normal guidance to the site's entrance coordinates.
  - **Add as stop**: a waypoint before the destination, a route with several waypoints.
  - **Charge with Electroverse**: the hand-off from §18.1.
- **Low-battery suggestion**: not in v1. The Car App Library does have a battery level call (`addEnergyLevelListener`, the `CAR_FUEL` permission of §10.6b), which this section used to deny; whether a given car fills it in is untested.
- **Chargers as a map layer** (optional switch in POI layers): live charger pins inside the viewport, refreshed when the map stops moving, at most 50, at zoom ≥ 12. Unlike imported POIs, these aren't stored in Room. They're kept in an in-memory cache for 5 min.

### 18.4 Phone app
- **EV** settings: the vehicle profile, provider switches, the Open Charge Map API key, and an Electroverse access-key field (hidden until it's turned on). There's also "Request Electroverse API access", which opens Octopus's partner contact page.

### 18.5 Tests
- **Unit**: Open Charge Map JSON → `Charger`; duplicate merging between providers; filtering by vehicle profile; ranking (available, compatible, kW, detour); speed-band colours.
- **Instrumented**: each provider against MockWebServer, including its cache.
- **DHU**: search "rapid charger" → list → detail → Navigate / Add as stop; "Charge with Electroverse" hands off to the app (if it's installed).

---

## 19. Mapbox: running without Google (owner, 2026-12-30)

> The app runs on Mapbox. Built on the branch `mapbox-navigation`, on `main` since 2026-12-30 (pull request #6). Where this section and an earlier one disagree, this one wins. What is built and what isn't: §19.10.

### 19.1 Why, and what it must do
- The app must work on a **degoogled phone with microG** (owner, 2026-12-30). So Google's Navigation SDK, Places, Routes API, Google sign-in and `play-services-*` are all gone, not only the map.
- The engine is **Mapbox, on its free tier** (owner, 2026-12-30). Every hard rule in AGENTS.md §3.1 still holds.

### 19.2 Decisions

**Nothing of Google's navigation is left in the app, the build or the tools** (owner, 2026-12-30). Its branch keeps the history. DB v10 clears its traces from an updated phone: old reports' limit source and Google's place IDs. Still Google's, because Android Auto is: the head unit's permissions and names, `google.navigation:` links from other apps, Google Play, and the bench's emulator and head unit.

**Decisions left open by the Google Maps build are null and void here** (owner, 2026-12-30). That covers the undecided questions of §16 and of ISSUES.md; a question that matters to the Mapbox version is asked afresh. Decisions the owner had already made, and every hard rule, still stand (§19.1).

| Topic | Decision | Reason |
|---|---|---|
| Libraries | `com.mapbox.navigationcore:navigation-ndk27` and `ui-maps-ndk27` 3.37.1 (Maps 11.37.1), from Mapbox's Maven repository, limited to Mapbox's groups | Resolved here on 2026-12-30 with no secret download token, so nobody building this public repo needs one |
| Google Play services | None in the APK. `play-services-cronet`, the only one Mapbox brings, is excluded; its HTTP/2 client is used instead | Mapbox documents the exclusion; only HTTP/3 is lost |
| Token | **Each user logs in to their own Mapbox account and makes their own public token** (§19.7a), Keystore-encrypted, set with `MapboxOptions.accessToken` before any Mapbox class is used. No token in the manifest, resources or build | Hard rule 5. A Google key saved by the older version is never sent to Mapbox |
| Android Auto | Our own `SurfaceCallback` stays, drawing a Mapbox map. Mapbox's `android-auto-components` are not used | Their screens would replace ours and duplicate our buttons (hard rule 2) |
| Phone-side host | Google's Android Auto where it runs, and **AARE** (§19.8) | microG lists Android Auto as unsupported, but Android Auto 18.3 runs with it on /e/OS 16 once the Google app, Maps and speech app are installed (bench, 2026-12-30; TESTING §3.2) |

### 19.3 Cost and terms
- Free each month, per Mapbox account **with a payment card on it** (mapbox.com/pricing, read 2026-12-30): 100 navigation users and 1,000 trips; 25,000 map users; 500 Search Box sessions; 100,000 geocodes.
- **What happens at the limit depends on the card** (owner, 2026-12-31, from the Mapbox console; corrected that day: this said only that there is no spending cap):
  - **No payment card on the account:** Mapbox stops it at a cap, and nothing can be billed. "When you reach a usage cap on demo access, you lose access to all Mapbox APIs until you upgrade" (https://docs.mapbox.com/accounts/guides/demo-access/). The caps seen in the console on 2026-12-31: 20 navigation users, 100 guided trips, 1,000 free-drive trips, 50 Search Box sessions, 10,000 temporary geocodes and 100 map users a month. They start again each month if none has been reached.
  - **With a card:** use past the free amount is billed, and there is no spending cap to set (https://docs.mapbox.com/accounts/guides/invoices/). Adding a card can't be undone.
  - **Not known:** what the app does when a cap is reached during a drive (ISSUES L11).
- **A trip session runs for the whole car session** (changed the same day, for the road objects of §19.6a). Free drive counts as one trip an hour, a route as one trip. One person's account can't reach 1,000 trips by driving: a month has at most 744 hours. Each reconnection after more than 30 seconds of use also counts, which allows about 33 a day. With a card it matters only if several people share one account. **With no card, 100 guided trips is about three routes a day**, so one driver can reach it.
- **Open, owner to settle with Mapbox before anyone but the owner uses it:** the terms (31 March 2024) ask for a separate licence for an application "primarily intended for use within vehicles", for development as well as production. The free tier does not waive that.

### 19.4 Location: one position for everything
- The phone's GPS comes from Android's `LocationManager` (`GPS_PROVIDER`), not the fused provider. Rate rules are unchanged (§10.2): asked at 1 Hz, no minimum interval, no batching. **Built 2026-12-30.** What it costs: the GPS alone has no position from Wi-Fi or phone masts, so the first fix takes longer indoors or in a car park; the car's own GPS (§10.7) covers a car that shares it. With location switched off on the phone, debug-nav says `gps provider off`.
- The engine's fixes (position, speed and heading after `FixEstimator`, the car's raw speed when fresh) are handed to Mapbox through a `DeviceLocationProvider` (`nav/MapboxLocationFeed.kt`, registered as `MIXED`), so the map, the guidance and the alerts always use the same position, including the car's GPS (§10.7). Google's SDK followed the phone while the alerts could follow the car.
- Simulated drives use the same path, marked `is_mock`, as Mapbox asks.

### 19.5 Map and camera
- `MapSurface` keeps its VirtualDisplay, Presentation, overlays, taps, gestures, `MapPanel` and layout probe: they concern the host, not the map engine. A Mapbox `MapView` takes the place of Google's view. It is made only once the user's own token is applied (`MapboxNav.applyToken`, hard rule 5).
- **Mapbox's navigation camera, held to our frame** (§19.5a): the car, its heading, a 45° tilt, the followed zoom and `CarPlace`'s padding, whose middle is the car's spot. The car is therefore centred by construction (hard rule 13), and `CarPlace` has one padding, not one for each of Google's two follow cameras. A position that changes nothing visible moves nothing (hard rule 3).
- The position is Mapbox's road-snapped one (`MapboxNav.position`), worked out from our own fixes (§19.4). The car marker and the camera glide to it together, both by Mapbox's own animation.
- **The map glides whatever the phone's animation setting** (first drives of 0.2.1, 2027-01-01: "the map screen only updates once a second as a result its choppy"). Mapbox glides with Android's animators, and with animations off on the phone (Developer options → Animator duration scale off, or Remove animations) each one ends at once: with a fix a second the map jumped once a second. So when `ValueAnimator.areAnimatorsEnabled()` is false, `MapSurface` takes the car along the same way itself, `MAP_FPS` steps a second for 1 s, through the path a jump uses, which Mapbox draws at once. It starts from where the car is drawn, ends at the fix, and a new fix takes over from there; parked there are no steps (hard rule 3). With animations on nothing changes. Asked at each fix, and logged as `Map animations on|off`.
- `CarCentreCheck` stays as the check. `FollowWatchdog`, the zoom lock, the settle re-follows, the rebuild and "SDK controls off" existed for Google's camera and views, and are gone.
- **Zoom numbers stay the owner's** (start 17, cap 17.5, a set's minimum zoom). Mapbox counts one lower for the same view, so one is taken off where the number is handed over and nowhere else.
- **Route preview:** the camera shows the whole route in the free part of the map, then follows again.
- Style: Mapbox's navigation day and night styles, following the car. **Traffic is on in both.** Satellite is gone (§8 "Satellite view").
- Markers: two point-annotation layers, the icons and under them the flat direction arrows, and one under those for the limit-change sign. `PoiMarkerLayer` draws through our own `MarkerMap`, so its diff and its emphasis rules (hard rule 1) are unchanged. Each redraw goes to Mapbox as one batch.
- **Attribution:** the Mapbox logo at the bottom left of the map, always. No copyright text beside it (owner, 2026-12-31: "remove the mapbox and openstreet map copyright images just leaving the mapbox logo", "the mapbox watermark should be enough"). The phone's About has both credits with their links. Mapbox's and OpenStreetMap's own guidance both ask for the text on the map, OpenStreetMap's for its first five seconds at least (ISSUES D11). Not buttons. **The second exception to hard rule 4** (owner, 2026-12-30, with the plan); Mapbox's terms require them. Mapbox's usage statistics are **off unless the user turns them on** (owner, 2026-12-30: "you should default to off for sharing diagnostic infomation with mapbox"), with a switch in the phone's Mapbox account card (`shareWithMapbox`, applied with the token, before the map or navigation starts). An update from an older version turns them off too. The line under the switch says that the traffic report button is hidden while it is off (owner, 2026-12-30). The logo's own view takes a new margin but never asks for a layout, so `layoutOverlays` asks for one when it moves; else it stays under the music card (bench, 2026-12-30). The map view is registered before the panels are laid out, or a new map leaves the logo at Mapbox's own spot under the music card (found and fixed 2026-12-30).
- **Until the first position the map shows the UK**, whole on every screen size (owner, 2026-12-30: "open the map over the UK"). Left alone, Mapbox opens at 0° north, 0° east, off West Africa. The first position then takes the map to the car at once, as a jump.
- **A map that comes back faces the live direction, or the last known one until there is a live one, from its first picture** (owner, 2026-12-30: "that should come back to the live direction or last direction"). Never north, and never a turn into place. The host takes the surface away under a list, so the map is a new one each time, and a new map faces north. `applyView("ready")` sets the place and direction outright **from our own last position** (`car`, kept across surfaces). Not from Mapbox's viewport data: on a new map that has no bearing for its first 50 ms or so, which left the map facing north and turning for 3 s (traced and filmed on the bench, 2026-12-30, driving and parked).

- **A camera ahead is on the map until it is passed, whichever way the car faces** (owner, 2026-12-30: "why do the cams disappear as we're driving toward them on the same road?"). The map turns and tilts with the car, so what it shows is found from **all four corners of the screen** (`GeoBox.around`). Never Mapbox's `coordinateBoundsForRect`: up to 11.37.1 it takes two corners, with x and y swapped, and markers were dropped on most headings though the alerts came.

### 19.5a Mapbox's own navigation UI (owner, 2026-12-30: "use mapbox navi UI where possible"; "you're still not using native mapbox UI elements, you still emulate google maps")
**What the driver sees on the map is Mapbox's own views, in Mapbox's own look.** It replaced the Google version's look: the teal turn card, our own speed panel, pills and round buttons.

**As much map as possible** (owner, same day: "make best use of the screen while showing as much map as possible"): one slim row along the top, one along the bottom, two buttons, and bare map between. It started from Mapbox's [landscape layout](https://docs.mapbox.com/android/navigation/v2/guides/drop-in-ui/); its views are used whole and drawn slimmer. The smallest map, 800×480 beside the music card, is designed first.

| Where | What | Mapbox's |
|---|---|---|
| Top left | The next turn, its lanes and road shields. "Rerouting…" takes its place | `MapboxManeuverView`, `MapboxStatusView` |
| Bottom right, over the road's name, on every screen (owner, 2026-12-31: "try moving the speed limit and speed to above the road name", then "speed limit should always stay in bottom right now above road name"), clear of an alert's place; the turn has the top. The buttons under the host's are 52 dp, more on a big screen as all our panels are, never over the host's own size, to leave it room | The limit (our unit in it) and the speed, side by side (owner) | `MapboxSpeedInfoView` |
| Bottom left | Time, distance and arrival, with Stop at the end | `MapboxTripProgressView` |
| Bottom right | The road we are on, where it fits | `MapboxRoadNameView` |
| Bottom centre | **A camera alert**, tapped away. The trip and the road's name stay beside it wherever they all fit (owner, 2026-12-30: "on screens where everything fits don't do that"): it is measured with its own text, and moves off the car's middle before anything goes. On a row too narrow the road's name moves up a line (§12.1), and the trip goes only when the alert's text needs its place | `MapboxStatusView` |
| Right | Sound (mutes speech for 30 minutes; More's row goes, hard rule 2). **Recentre whenever the map isn't following the car**, route or not, and only then (owner, 2026-12-31: "display a GPS recentre button when the maps not tracking the car", "it doesn't need [it] unless we are not tracking the car"). Mapbox's button for the whole route was there while following: its icon passed for recentre, so it is gone; the preview shows the whole route before Go | `MapboxAudioGuidanceButton`, `MapboxExtendableButton` |
| Top right, left of the host's More | Search and camera report, the same size as More (§8 "Action strip") | `MapboxExtendableButton` |
| Right, under the sound | **Traffic and road reports** to Mapbox (§19.5b) | `MapboxExtendableButton` |
| Right, in a column beside the sound, **always** (decision below) | + and − | `MapboxExtendableButton` |
| Map | Camera, route, turn arrow, the car | `NavigationCamera`, `MapboxRouteLineApi`, `MapboxRouteArrowApi`, Mapbox's marker |

- **Every panel and button follows the car's light or dark** (owner, 2026-12-30: "ensure all UI pannels and buttons follow the light dark colour scheme"). **The turn card too is light by day** (owner, 2026-12-30: "ensure all elements on the screen follow day night colours because they currently are not"): Mapbox's is dark blue day and night, so `values/map_panels.xml` makes it light blue-grey with dark text and arrows by day. Mapbox ships its views in day colours only, so `values-night/map_panels.xml` gives its colour names dark values: turn, trip, road name, buttons, camera alert and the plate round the speed. The limit's sign stays white with a red ring, as at the roadside. A change while driving redraws them at once, also an alert that is showing.
- **The car keeps its place on the way into a turn** (hard rule 13; seen on the bench, 2026-12-30): Mapbox's own framing of a junction (`pitchNearManeuvers`, `frameGeometryAfterManeuver`) is off. With it the car slid to the bottom edge, under the camera alert, from about 180 m before each turn.
- **Decision: + and − are always on the map, never brought up by a tap and never timed out** (2026-12-31). They showed for 8 s after a tap on the bare map, to leave more map clear. The owner took them for gone ("we have no map zoom in out buttons anymore"), then saw them come with a tap and stay ("when you tap they come on but stay so make a decision about them and document it"). Why always: the driver finds them in the same place every time without a tap first; with satellite gone they take only two buttons' room, under the top row, which is covered already; and a tap on the bare map now does nothing, so there is no timer to go wrong. Don't bring the tap or the timer back. Checked by TESTING X12 and U17.
- **All in one class, `map/MapboxPanels.kt`,** in the car's light or dark, scaled for the car screen (`OverlayScale`). Views can't be touched on Android Auto, so `MapSurface.onClick` finds what was tapped, as before.
- **Held to the owner's rules:** the car in the middle of the map (`CarPlace`'s padding, the focal point in its centre), our zoom and tilt; buttons on the right (Stop and Mapbox's logo excepted); one element per job, so **Android Auto's own turn card is not sent while guiding**, and with it goes the moving of the car for that card.
- **Still ours, because Mapbox has nothing for it:** the pictures of the camera markers and the limit-change sign, on Mapbox's marker layers.
- **Still Android Auto's:** the buttons along the top, lists, search and the route preview, which the driver has to be able to touch; and the instrument cluster, fed by `TripPublisher` with Mapbox's turn icons (`MapboxTurnIconsApi`).
- **Google Play:** its car app quality rule NF-2 wants turn directions, lanes and arrival time in Android Auto's card, not drawn on the map. This version breaks it on purpose. It can't pass a public Play review like this; that doesn't matter when installed directly, which a phone without Google needs anyway. Hard rule 10 has this one exception.
- **The turn at the top left is 12% bigger than it was, on every screen** (owner, 2026-12-31; `MapboxPanels.TURN_SCALE`).
- **The trip card, the road's name, and the limit with the speed are 15% bigger than the other panels, on every screen** (owner, 2026-12-31: "make the bottom left card and the road name 15% bigger", "also make the speed and limit 15% bigger"; `MapboxPanels.ROW_SCALE`). **The 16 dp the host leaves under the bottom row goes to the row, on every screen, and the sizes are the same with the music card open or closed** (owner, 2026-12-31: "they should stay consistently sized at a resolution", then "keep the layout on all resolutions"): the road's name, the trip card and the camera alert are each 16 dp higher, on a row 16 dp lower (owner, 2026-12-31: "reduce the padding under the road name and make it bigger by the amount of padding we remove", "same with the bottom left nav card", "the alert panel can do the same").
- **Size:** the map and its markers are drawn at the car screen's own scale (`OverlayScale.of`), so the map looks as it does on a phone; our panels and the alert at a smaller one on a big screen (`OverlayScale.panels`, §12.1), so that more fits. Both are the same with the music card open or closed. **The zoom starts at 17**, near Mapbox's own (its follow camera goes no closer than 17.35 on the owner's scale); it was 16 (owner, 2026-12-26). The 17.5 cap stays.
- **The driver sets the zoom the map starts at, for each car: More → "Save current zoom as default"** (owner, 2026-12-31: "need a setting that controls the default zoom level in the 3 dots menu", "want it to save current zoom as default", "should be for the car and as such have a zoom level per car head unit"). Zoom with + and −, then save what is on the screen; the row says both numbers ("Now 15 · default 17"), the tap goes back to the map and says "Zoom saved for this car". Each connection of that car starts there, 17 for a car with none; + and − change only the drive they are pressed on. Clamped to 3–17.5 like them.
- **Which car:** kept with the vehicles of §6.5a (`Vehicles.zooms`), under the car's name **and its screen** (width × height @ density of the map's surface), because many cars give no name and the right zoom goes with the screen. The surface keeps its size whatever is beside the map (bench: 89 starts, one size for each of three head units). Two cars that give no name and have the same screen share one. The last car's name is used until the new one answers (about a second, 5 s at most), so the map can change zoom once just after connecting. Like the heights, not in the settings backup and never logged by name. Not on a car whose map takes no taps (car API below 5): its More has the mute row, and six rows would make the host slide the list (§8 "no shake").
- **Lost with our own views:** the dot saying where a limit came from, and the alert's timer bar.

### 19.5b Traffic and road reports to Mapbox (owner, 2026-12-30: "add the button from mapbox to add traffic updates so users can feedback")
- **A speech-bubble button under the sound button.** It opens a short list: Traffic jam here, Slow traffic here, No traffic here, Road closed here, Wrong speed limit here, Accident here. **One tap sends it**, a toast says so, and the map is back. Two taps in all, no typing.
- **Accident here** (owner, 2026-12-30) goes as Mapbox's "other issue" with those words, since its reports have no type for an accident; it doesn't say what it does with them. There is none for police either: a mobile speed van is a camera report (§8.5). Six rows is all a head unit shows while driving, so the list is full.
- **The place is where the button was pressed**, not where the choice was made: Mapbox's own metadata is taken as the list opens (`provideFeedbackMetadataWrapper`).
- **Sent straight to Mapbox** with `MapboxNavigation.postUserFeedback`, with and without a route. This is not a camera report: those still wait for the phone (§8.5, hard rule 8), and stay on the action strip's Report button.
- **Never a picture of the map**: it would show PocketGPSWorld's cameras (hard rule 6). No name and no text of the driver's.
- **With "Share usage statistics with Mapbox" off, which it is until the user turns it on, the button isn't shown** (hard rule 2) and nothing is sent. Mapbox doesn't document whether it would send a report anyway.
- Mapbox uses reports to correct its map and traffic. It doesn't say how soon, or that other drivers see them, so the app promises neither.
- **Not Mapbox's voice "Feedback Agent"**, whose ready-made button is in another kit: it is a preview, has no British English, and will cost $0.02 a report.
- Car API 5 and up, where the map takes taps.

### 19.5c Without signal: the map and roads ahead are kept on the phone (owner, 2026-12-30: "ensure that the offline cache for nav works")
**What was found first** (bench, network really off): guidance, rerouting and even a new route already worked, because Mapbox keeps road data around the car by itself. **The map did not**: after about a mile it was blank, with only the route line on it.

- **Mapbox's own predictive cache** does it (`OfflineCache`, a `PredictiveCacheController`). It downloads ahead while there is signal; the driver does nothing and there is no setting.
- **One tile store** for the map and the navigation, set after the user's token and before the first map.
- **How far, in metres:**

  | | Around the car | Each side of the route | Around its end |
  |---|---|---|---|
  | Map | 5,000 | 2,000 | 5,000 |
  | Roads (guidance, reroute, new routes) | 20,000 | 5,000 | 20,000 |

  Mapbox's defaults are 20, 5 and 50 km for both. The map is the larger download, and it goes over the user's mobile data.
- **At most 500 MB** on the phone; Mapbox drops the oldest first.
- **Day and night maps**, the only two there are (§8 "Satellite view").
- **A route worked out without signal says nothing about traffic**, because it can't know (it said "light traffic").
- **What still needs signal:** search, live traffic, and a route to somewhere outside the roads kept.
- **Cost:** Mapbox's pages don't say how these downloads count. Its price list counts users and trips, not tiles, for an app on the Navigation SDK (§19.3).
- PocketGPSWorld cameras and bridges are on the phone anyway, and alert without signal.

### 19.6 Routes and guidance
- `driving-traffic` profile with alternatives, up to three on the preview. Avoid tolls is `exclude=toll`. The rest of what can be avoided: §19.6e.
- **One owner:** `nav/MapboxNav.kt` holds the token, the one `MapboxNavigation` and its trip session, which runs while a car is connected or a route is guided. `GuidanceController` keeps the flows and functions the screens use.
- **Preview and guidance are separate.** The previewed routes are ours until Go hands them to Mapbox, so a preview opened while guiding never touches the guided route, and Back just drops the preview.
- **A row's traffic** comes from the route's own figures: the delay is its time against the same road at free-flow speed, and the queue is the first stretch Mapbox calls heavy.
- Reroutes are Mapbox's, with the first request's options. Alternatives are not asked for while guiding.
- **Energy-efficient (EV) routes are lost:** Mapbox's EV routing is a private preview. The option is hidden, its saved value kept. `EcoRoutes` and `EcoReaskPolicy` are deleted.
- The screens, the turn card, the cluster and the spoken directions read **our own turn-by-turn model**. Mapbox's route progress becomes one in `nav/MapboxTurns.kt`, the only place.
- We speak the directions in the phone's default voice (§12.3). Mapbox's voice is not used, and **Google's no longer stands in** when the phone has no working speech: the turn card still shows them.
- **Simulate** (debug) drives the route's own points through `AdaptiveLocationSource.inject` (`nav/RouteSimulator.kt`).
- **While guiding with the car screen closed**, the phone's GPS keeps running, since Mapbox has no GPS of its own (§9.3).
- The red of the speed number is worked out by us against the limit shown (§8.4).
- Speed limits come from Mapbox (§19.6c).

**Routes that avoid low bridges** (owner, 2026-12-30: "just height for now"). §6.5 warns of them; the route also goes round them where Mapbox can:
- When **Vehicle height** is set, every route request carries `max_height` = vehicle height + safety height, in metres: the preview, its alternatives and every reroute. Mapbox then uses only roads whose height limit is at least that. Capped at its 10 m maximum.
- With no vehicle height, nothing is sent and Mapbox assumes 1.6 m. No new setting; width and weight are not sent.
- **It never replaces our warnings.** Mapbox says its height data varies by region, and gives none for the UK. The chosen route is still checked against the PocketGPSWorld bridges (preview line, reroute line) and the approach alerts are unchanged (§6.5). No bridge data is sent to Mapbox, only the height.
- **No route at that height:** ask again without it, so the driver isn't left with nothing, and say so on the preview: "No route found that avoids low bridges". The bridge warnings then apply as usual.
- The height sent is logged with the route request (§15.5).
- **Tests:** the option is sent, in metres with the safety height added, on preview and reroute; left out when unset; capped; the retry and its note. **Bench:** a route past a known low bridge with the height set below and above it, to learn how good the UK data is.

### 19.6e Route options: Everything Mapbox can avoid or allow (owner, 2026-12-30: "add all the route options mapbox support, not just avoid tolls")
| Avoid | Allow |
|---|---|
| Tolls (on to begin with), motorways, ferries, tunnels, tolls that only take cash, country borders, state borders | Car-share lanes for 2 or more, for 3 or more, and those that charge when you have fewer |

- **In the car** (More → Route options) **and on the phone** (Settings → Routing), the same settings. The car has two pages, since a head unit shows six rows at most while driving: five and **More route options**, then the other five. All but tolls start off.
- **Unpaved roads are always avoided, with no setting** (`RouteOption.ALWAYS_AVOID`, on every request and reroute; owner, 2026-12-30: "remove the setting and ensure it's hardcoded to avoid unpaved roads"). Mapbox still uses one where there is no other way, such as a drive to a farm, and the preview then says "This route has an unpaved road".
- One list, `RouteOption`: the words, the setting and Mapbox's own name for it. Sent as `exclude` and `include` on every request and reroute; a change counts from the next one.
- **Mapbox avoids them where it can.** When a route can't, Mapbox says so and that route's own row shows "Can't avoid everything you chose" (each route's since 2026-12-31; it was the first one's, shown on whichever was picked).
- Tunnels and the two borders are marked beta by Mapbox.
- **Not here:** the vehicle's height has its own setting (§6.5); width and weight wait for the owner ("just height for now"); electric-car routing is a private preview (§19.6b); narrow alleys can't be chosen with live traffic.

### 19.6a Cameras as Mapbox road objects (owner, 2026-12-30: "use road objects so we offload logic to mapbox")
**Mapbox answers one question: which of our cameras are ahead on the road we are on, and how far along it.** Everything after that stays ours. **Only the first part, just below, is built.** The rest is a design that may never be needed.

| Mapbox does | We still do |
|---|---|
| Places each camera on its road, using the camera's bearing | Give it the bearing, and check the direction again before any alert (hard rule 1) |
| Works out the road the car will most likely take, with or without a route | The three stages, the lead slider and the 5 s passing alert (§11.1) |
| Gives the distance along the road to each camera on it | Voice, cards, mute, repeats, average-speed zones, low bridges, reports |

**First part built, without giving Mapbox a single camera** (owner, 2026-12-30: "b6014 camera comes into scope early"; "we are not on it so it should come into scope if we turn onto that road only"):
- **A camera on another road is not in scope until we are on that road**, or the route goes down it. Not alerted, not drawn as ahead.
- Mapbox's electronic horizon gives **the shape of the road ahead**, 3 km of the most likely path (`RoadAheadFeed`), and our engine measures each camera against it on the phone (`RoadAheadMatcher`, §11 step 4). Nothing about any camera is sent, so hard rule 6 isn't touched. Steps 1 and 2 below may not be needed at all.
- **It stops at a turn onto another road** (owner, 2026-12-31: "this one is alerting before we are on the road going its direction"). With no route, Mapbox's most likely path is a guess at each junction. At Burneside it guessed a turn, and a level crossing on the other road had all three alerts before the car was on it. So the road ahead ends where the path turns more than 30° onto a road with none of the same names or numbers, and nothing past that counts, not by the straight corridor either, until the car has turned (`RoadAheadFeed.ourRoad`). A bend in the same road goes on, as does a road that has its name again within 150 m of the turn (a roundabout), and a path where neither side has a name. Speed limits and zones use the same road (hard rule 16). With a route nothing changes: it says which way we turn.
- **It stops where our own road comes back the other way** (2027-01-01, traced on the bench from a limit told on a side street on the road). Mapbox's path went round the small roundabout in a street and out of it again to the road the car had just left, and "its name again within 150 m" took that for a roundabout on our way. So a piece with our road's name, after one without it, that goes more than 135° against the way we were going within 150 m, ends the road ahead. The same while the car is on the roundabout itself: the last road with a name it was on is remembered for that and nothing else. Bends in roads with no name are as before, so no camera on them is lost.
- **Order:** the route while guiding; else Mapbox's road ahead; and only with neither the straight corridor. Mapbox's is used only when under 5 s old and the car is within 50 m of it, so a camera is never silenced by an old or wrong road.
- The side allowance is still 50 m (100 m for mobile sites), since cameras are not always plotted on their road. A side-road camera that close to the junction can still count, if it also faces our way.
- `alert-debug` says which is in use: `Alerts roadAhead mapbox` or `none`.

**How:**
1. The POIs in the loaded grid cells (§4.3), never all 20,000, go to `RoadObjectMatcher.matchPointObjects`. What matches goes into `RoadObjectsStore`; a POI is removed when its cell unloads.
2. Direction: a ONE_WAY camera is matched with its bearing. A BOTH camera is matched twice, with its bearing and the opposite one. A POI with no bearing is matched without one. **The matched object carries no direction back**, so our own check (§11 step 3) always runs on our own data. A Mapbox match can never make a camera alert that fails it.
3. `EHorizonObserver.onPositionUpdated` gives the distances, `onRoadObjectPassed` the passing. The horizon is 3 km long (the engine's furthest look-ahead; the SDK's default of 500 m is too short), most probable path only.
4. **A camera Mapbox hasn't matched is never silent.** Matching fails or waits when the road data isn't on the phone. Until a camera is matched, or with no horizon at all, the engine uses the straight corridor of §11 step 4 for it, as it does today off the map.
5. Limit changes ahead come from the same horizon (§19.6c).

**Risks, each checked before the old matching is removed:**
- The electronic horizon is a **public beta**: Mapbox says it may change, be priced separately or lose its free tier. The code needs `ExperimentalPreviewMapboxNavigationAPI`. So it sits behind one interface of ours, and the old matching stays in the tree until this has passed on real drives.
- **Hard rule 6:** Mapbox's documents imply that matching runs on the phone, but don't say so, nor whether the points are sent anywhere. The first runs use made-up cameras only, with the app's traffic captured. **No PocketGPSWorld data goes in until that shows no camera position leaving the phone.** Copilot and history recording stay off.
- No limit on the number of objects is documented. Measure matching time and CPU with a city's worth.
- What the distance means near a junction, on a bend and beside a parallel road: `tools/scenario.sh` `bend-camera`, `wrong-way`, `two-cameras` and `crawl` must give the same alerts as today, and the direction tests stay green.

### 19.6b Mapbox EV charging: add as soon as the free tier has it (owner, 2026-12-30)
**Decision:** add both features below as soon as they can be used on Mapbox's free tier with a user's own token. Until then they are not built, and nothing in the app mentions them (hard rule 2).

| Feature | Gives | State on 2026-12-30 |
|---|---|---|
| EV Charge Finder, `GET api.mapbox.com/ev/v1/locations` | Chargers within 100 km: live availability, connectors, power, prices, operator, amenities (OCPI 2.2.1) | Private preview, price from sales; a token without access gets 401 |
| EV routing, Directions API `engine=electric` | Charging stops on the route, predicted battery level, charge time per stop | Private preview, price from sales |

- **Usable means all three:** the "Private Preview" note is gone from its reference page, the pricing page gives it a free monthly amount, and an ordinary user's public token gets 200 rather than 401.
- **Then:** the charge finder becomes another `ChargerProvider` (§18.2), and EV routing brings back the energy-efficient option hidden by §19.6, using the vehicle profile of §18.2.
- **Check** both pages at each Mapbox SDK update: docs.mapbox.com/api/navigation/ev-charge-finder and docs.mapbox.com/api/navigation/directions (Electric Vehicle Routing).

### 19.6c Speed limits from Mapbox; the OpenStreetMap limits go (owner, 2026-12-30: "port speed limits to using mapbox data, that cleans up as openstreetmap data is painful")
**Built:** Mapbox's limits on the panel and ahead. It sets the source order of §8.4.

| Needed for | From |
|---|---|
| The limit on the panel | Mapbox's limit for the road the car is on (`LocationMatcherResult.speedLimitInfo`), with or without a route |
| When Mapbox has none | The camera or zone being alerted, as now; else the last limit held for 30 s or 300 m (§8.4); else "–" |
| A change of limit ahead: the grey map marker and the announcement | The road ahead from the electronic horizon: walk its edges, each with a length and a limit, to the first different one |
| A camera report's limit | Mapbox's, then the camera's (§8.5) |

- **A road with no limit is not a change.** An edge without data is skipped; if the next known limit is the same, nothing is announced. A change is only announced when both sides are known. "Never invent a limit" is the rule on the panel too.
- **A side road's limit is nothing to us until we turn onto it; then it is said** (owner, 2026-12-30: "do the same notification about speed limit changes on turn ins too"). Ahead, only the road of §19.6a is walked, as far as §8.4a says. On turning in, a limit different from the last road's is spoken once it has shown for 0.8 s, which is the next fix at one a second, and the car is moving (2 s until 2026-12-30, which was late; 1 s until 2027-01-01, which a fix 973 ms later missed, so the limit ahead was said before the road's own): "Speed limit thirty". Not when it was already announced ahead, not for the first limit after starting, and not for a camera's own limit. The same setting, Announce speed limit changes, covers both.
- When and how a change ahead is announced stays (§8.4a): moving, voice on, once per change, `LimitAnnouncer`. 
- The horizon's limit is in **metres a second**, from whole km/h (bench, 2026-12-30: 13.33, 17.78, 22.22 and 26.94 on 30, 40, 50 and 60 mph roads); rounded to whole mph it is exact.
- A change under 30 m away is not told ahead (2027-01-01; §8.4a). Until then it was said as the limit itself ("Speed limit sixty"), also for a road the car then didn't take.

**Gone, 2026-12-30** (owner, 2026-12-30: "we should not have a speed limit download", "old files need to be removed too"): the download, its worker, file format, lookup and road walk with their tests, the Settings card and its two settings, the bench commands, and the data-sync foreground service with its permission. On its first start the app deletes the limits file an older version left, cancels a waiting job and removes the notification channel (`App.removeOldLimits`). A backup holding the two old settings still restores; they are ignored. Kept, in other packages: `RoadAheadMatcher`, `LimitSnap.toMph` and `NorthernIreland`.

**What is lost:** a limit where Mapbox has no data, and limits with no signal beyond the road data Mapbox has already stored on the phone. The panel shows "–" there.

**Not measured:** how much of the UK's roads Mapbox has a limit for. The comparison planned here was not run before the removal (ISSUES V11).

### 19.6d Mapbox's own cameras beside PocketGPSWorld's (owner, 2026-12-30: "enable both sets of alerts then, where both appear ensure they agree")
Mapbox has road cameras of its own: speed, red light, both together, and average-speed zone enter, middle and exit, on a route and in free drive. They come in **separate experimental modules** (`RoadCamerasManager`, SDK 3.16 on) that are not in the core SDK or its API reference.

**Both sources are on. One real camera is one camera in the app:** one marker, one set of alerts, one limit. Mapbox's own markers, sounds and notifications are off; its cameras enter our engine as one more source (`MAPBOX`), so the stages, lead slider, voice, mute and hard rule 1 apply to them as to any other.

**Same camera:** on the same road, within 100 m along it, and of kinds that can be one camera (speed and speed + red light match; a zone point only matches a zone point). Nearest pairs first, each used once. Two cameras facing opposite ways are two cameras.

| They differ on | What the app uses |
|---|---|
| Direction | **PocketGPSWorld's, always.** If it says the camera faces away, there is no alert, whatever Mapbox says (hard rule 1) |
| Limit | The one that equals the road's own limit (§19.6c); if neither or both do, PocketGPSWorld's |
| Kind, position, name, icon | PocketGPSWorld's |
| Average-speed zones | PocketGPSWorld's zone; Mapbox's only where PocketGPSWorld has none |
| Whether it is there | Either is enough to alert. But one the driver has switched off, or reported as not there, stays silent: Mapbox never brings it back |

- **A camera only Mapbox has** alerts only when Mapbox's data shows it applies to our direction of travel: its own direction, or being listed on our route for the way we are driving it. Otherwise it is drawn and does not alert. Whether the data shows this is the first thing to find out: the documented notification carries only kind, distance and limit.
- **Matched late:** the pair keeps the stages already spoken, so nothing is said twice.
- **Every difference is logged** (kind of difference, metres apart, both limits; never which camera or where), so the two can be compared after a drive.
- **Hard rule 6:** the comparison runs on the phone. No PocketGPSWorld camera is sent to Mapbox, or kept in anything of Mapbox's.
- **Without a PocketGPSWorld subscription** Mapbox's cameras work alone.
- A switch, **Mapbox cameras**, on the Cameras tab, on by default. It is not shown until the source works (hard rule 2).

**Blocked until known:** how to get the modules, whether an ordinary user's free token gets the data, UK coverage, and direction. Until then PocketGPSWorld works alone, as now. Nothing of it is built.

**Tests:** a matched pair alerts once per stage; PGW facing away silences the pair; each limit case; opposite-facing cameras stay two; a switched-off or reported camera stays off; Mapbox only, with and without a direction; a late match repeats nothing; either source missing.

### 19.7 Search and the phone
- Mapbox Search Box by HTTPS: suggestions while typing, then one retrieve, as one session. Contact addresses use Mapbox geocoding. No Search SDK.
- Recents keep working: routes always use the stored position. A Google place ID is never sent to Mapbox.
- Speech uses whatever engine the phone has; a degoogled phone may have none, and the app says so (§12.3).

### 19.7a Each user signs in to their own Mapbox account (owner, 2026-12-30)
**Rule:** every user logs in to **their own** Mapbox account and makes **their own** token, so their use is billed to them. The app is unusable for maps, search and routes until they have. There is no shared, built-in or fallback token (hard rule 5), and the maintainer never pays for another user.

**Why the browser:** Mapbox documents no sign-in for other apps (checked 2026-12-30), and creating a token by API needs a *secret* token. So the login happens on Mapbox's own page in the browser. The app never sees, asks for or stores a Mapbox password, and never shows that page in a view of its own.

**Settings → Mapbox account**:
1. A short explanation: maps, search and routes are billed to your own Mapbox account; the free monthly amounts, and that with no payment card Mapbox stops at a limit, while with one it bills you past the free amount (§19.3). **The app's own text still says only that there is no spending limit** (2026-12-31).
2. **Log in to Mapbox** opens `console.mapbox.com/account/access-tokens/` in the browser (it asks for the login first), with **Create an account** beside it (`account.mapbox.com/auth/signup/`).
3. The user creates a token named "AutoNavAlerts" with the public scopes already ticked, and copies it. A new account that can't create tokens until a payment method is added copies its **default public token** instead, which every account has.
4. Back in the app, **Paste token** reads the clipboard, only on that press. Typing it works too.
5. The app checks it, saves it, and shows **"✓ Billed to the Mapbox account <name>"**. The car's set-up card clears by itself (§1.4, `setupChanges`).

**The check**, before anything is saved:
| Token | Result |
|---|---|
| Starts `pk.` | Checked with `GET api.mapbox.com/tokens/v2?access_token=…`; saved only on `TokenValid`, with the account name from `token.user` |
| Starts `sk.` | Refused and **never sent or stored**: "That's a secret token. Copy the public one, which starts with pk." |
| Starts `tk.`, or anything else | Refused: temporary, or not a Mapbox token |
| `TokenMalformed`, `TokenInvalid`, `TokenExpired`, `TokenRevoked` | Refused, each in plain words |
| No connection | Not saved; "Couldn't reach Mapbox. Try again when you're online." |

**Kept:** the token, Keystore-encrypted, and the account name for display. The token goes in the settings backup under its own name, `mapboxToken`, and is never written to a log. **Log out** removes both from the app; the page says the token itself is deleted on Mapbox's site.

**Car screen without a token:** "Log in to Mapbox in the phone app's Settings." The car never asks for it itself (§13).

### 19.8 AARE as the phone-side host
- [AARE](https://github.com/prototux/AARE) (GPL-3.0, a separate app, no code shared) replaces Google's Android Auto app and hosts Car App Library apps. Its source has the calls we use: surface, areas, taps, gestures, trips, alerts, car speed and GPS, microphone. **Not yet run with our app.**
- Release builds accept only the hosts in the Car App Library's list, so AARE's package and release certificate (SHA-256 `63EF0DE1…7F18286F`, from its README) have to be added to `NavCarAppService`. **Not done yet: a release build refuses AARE.** Debug builds accept any host.
- `CAR_SPEED` and `CAR_FUEL` are permissions Google's app defines. Without it the permission can't be granted, so its absence must not hide the car's speed under AARE or show as a set-up fault.
- Limits to tell users: most factory head units accept only Google's own certificate, which AARE downloads from a third party; spoken directions reach the car's speakers only with Shizuku or root; a 2024 MG4 connected with garbled text and dropped after about 90 seconds (AARE issues 334, 349); the XPENG is unreported.

### 19.9 What is lost against Google
Google's traffic and place data, energy-efficient routes, one-press key creation, and Google Assistant's "navigate to".

### 19.10 What is built
| Part | State on 2026-12-30 |
|---|---|
| Our own turn-by-turn model, location from `LocationManager`, the feed to Mapbox (§19.4) | Built |
| Mapbox login and token (§19.7a) | Built |
| Map, camera, markers, Mapbox's own panels (§19.5, §19.5a) | Built |
| Routes, preview, guidance, reroute, arrival, route options, height (§19.6) | Built. A route round a low bridge not tried yet |
| Search and geocoding (§19.7) | Built |
| The map and roads ahead kept for no signal (§19.5c) | Built |
| Traffic reports to Mapbox (§19.5b) | Built. Never sent for real |
| Google's libraries out; release APK under 50 MB | Done for 0.2.0, 49.96 MB; 0.2.1 is 50.48 MB and 0.2.2 50.49 MB, over it (ISSUES V13) |
| Mapbox's road ahead for cameras (§19.6a, first part) | Built |
| Speed limits from Mapbox (§19.6c) | Built. The OpenStreetMap download is gone |
| Cameras as road objects (§19.6a, the rest), Mapbox's own cameras (§19.6d), EV charging (§19.6b) | Not built |
| AARE as the host (§19.8) | Not built: a release build refuses it. Never run |
| Bench | Google's Android 16 and /e/OS 16, partly (CHECKPOINT §4) |
| A real car; a real phone without Google | Never |

---

## Appendix A: what isn't built
- **Mapbox's 3D navigation map**, planned in place of satellite (owner, 2026-12-30: "sat view is broken so disable it we will use mapbox 3d nav at a later date"). Not designed yet.
- Home Assistant people finder (§17), EV chargers (§18).
- A Places screen on the phone (§13 item 10), and any way to make a favourite (§8.2, ISSUES N7).
- A phone "Send to car" share target (§9.1), alerts with no car connected, per-category overrides in the UI (§11.1).
- Saved CSV profiles, the RadarDroid and Nokia importers, `ZoneChainer` pre-processing, PGW camera-ID lookup and the region picker.
- Camera alerts on the instrument cluster (§12.4), the heads-up's own actions (§12.2, ISSUES N8).
- Instrumented tests, a Baseline Profile and power measurement (§14, §15.2).

## Appendix B: history
The Google version was built from 2026-10-11 to 2026-12-27; its build phases and status notes are in [its design](https://github.com/damo2929/AutoNavAlerts/blob/a844f27/DESIGN.md), Appendices A and B. The Mapbox version is in CHECKPOINT.md §9, commit by commit, and CHANGELOG.md, by day.
