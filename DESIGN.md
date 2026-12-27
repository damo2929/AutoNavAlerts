**AutoNavAlerts — Design**  
*Status:* ***in use***. *The app is built and in testing (Appendix B); this is the specification the code must match. Any design change is made here first.*  
  
---  
**1. Goals, non-goals, decisions, prerequisites**  
**1.1 Goals**  
- An Android Auto navigation app that can **stand in for Google Maps on the head unit**:  
  - Google map tiles, traffic, place search, route preview with alternatives, and turn-by-turn guidance with lane info, voice and the cluster/HUD.  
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
- **Speed and speed limit on screen at all times**: your current speed next to the road's speed limit as Google Maps reports it. The display turns amber or red when you're over the limit (§8.4).  
- **People finder (Home Assistant)**: navigate to the live location of people tracked in your Home Assistant, such as a child or a relative living with dementia. The route updates as they move (§17).  
**1.2 Non-goals (v1)**  
- Full navigation UI on the phone. The phone is for settings and import only.  
- Android Automotive OS (built-in car systems, as opposed to phone projection). The design doesn't rule it out but isn't aimed at it.  
- Offline maps or routing. Map tiles and routing come from the Navigation SDK and need a connection, though POIs work offline.  
- Public Google Play publication (store listing, review, open or production tracks). Distribution is Play's **internal testing track** since 2026-10-24 (§1.3 Distribution, §13.3 "Google Play"); the ADB sideload is the developer path.  
- Sharing POI data between users. Each user brings their own data, as PGW licensing requires.  
**1.3 Decisions made**  
  
|  |  |  |  
| - | - | - |  
| **Topic** |  **Decision** |  **Reason** |  
| Build stamp |  `BuildConfig.GIT_COMMIT` = `git rev-parse --short=9 HEAD`, plus `-dirty` when the working tree has changes, set at configure time with `providers.exec` (configuration-cache safe); shown as "Build  (debug)" in Settings → About (owner, 2026-10-12) |  So a phone can be matched to a commit |  
| Diagnostics |  **Two always-on debug logs** on the phone (`debug-nav.log`: route, map, navigation; `alert-debug.log`: alerts and what was done at each camera), written in **15-second batches**, plus an opt-in drive recorder (§15.5) (owner, 2026-10-12) |  The owner's phone drops app logcat, and the first real drive left no evidence of what went wrong. Tiny by rate rules and a size cap, not by a toggle |  
| Licence |  **Apache License 2.0** (`LICENSE`, `NOTICE`, SPDX header in each source file) |  Open-source licence chosen by the owner. PGW data is never part of the project (§6.4). |  
| AI assistance |  The code, tests and notes are written with the help of **Claude** (Anthropic, through Claude Code). A **local AI, Qwen 3.5, running on the owner's own NPU**, has also assisted with the coding and testing: it operated the emulator, found some issues and updated these notes as needed (all as told by the owner, 2026-12-27). Claude has done the same, including the emulator runs, fixes and note changes of 2026-12-26 and 27 (CHECKPOINT §4n, §4o) |  A person reviews, tests and is responsible for the code. The local model runs on the owner's own hardware; Claude runs on Anthropic's servers |  
| Language |  Kotlin only |  Car App Library and Navigation SDK are JVM-only. A cross-platform engine adds power drain. |  
| Map/routing/search |  Google Navigation SDK + Places API (New) |  Closest to the real Google Maps; supports Android Auto directly |  
| POI data |  Generic framework. **PGW is the only automatic source** (RSS-triggered sync). **Free and other POI files are loaded by hand only**, with no automatic fetching or URL subscriptions. |  Not limited to speed cameras; you decide when third-party data changes |  
| PGW format |  iGO TXT as the main format |  Carries direction type and bearing |  
| Low bridges |  PocketGPSWorld Premium POIs, one OV2 per signed height (separate files, like the cameras), downloaded only with a button; alert only when lower than the vehicle height (+3 in), same three stages as cameras (owner, 2026-11-01; §6.5) |  Heights come from the file names; no new template word; a manual download means the member's login is used only when they press it |  
| Distribution |  **Google Play internal testing track** (owner, 2026-10-24; live that day; current release versionCode 6 = `0.1.0-2026-12-27`, published with native debug symbols and no Console warning). Play App Signing with the **shared key** as the app signing key, so the SHA-1 is unchanged and the users' Maps keys, the OAuth client and existing installs stay valid. Testers join by the opt-in link in docs/INSTALLATION.md once their Google account is on the tester list; no Play review. The ADB sideload (`adb install -r -i com.android.vending`, Android Auto developer mode) stays as the **developer and bench path**. Rules in §13.3 "Google Play". |  Google's testing guide: Android Auto's "Unknown sources" setting "doesn't apply to apps built using the Android for Cars App Library"; such apps "must install from a trusted source such as Google Play", and the internal test track or internal app sharing do that "without going through the Google Play review process" (developer.android.com/training/cars/testing). On the owner's phone the sideloaded app runs on a head unit but is never kept in Android Auto's Customise Launcher list across a reboot (§16 row 10). |  
| Phone UI |  Settings, import and editing only |  All driving use happens on the car screen |  
| People finder |  Home Assistant REST + WebSocket API, `person.*` / `device_tracker.*` entities, long-lived access token (v1) |  HA already brings together the family's phone, tracker-tag and companion-app locations; no new tracking setup needed |  
| GPS rate |  Phone: **the rate the phone offers, never forced** (asked at 1 Hz, any faster fix it delivers accepted; owner, 2026-10-24, §10.2; was always 10 Hz from 2026-10-12). Car speed and car GPS: **the fastest rate the car can provide** (`UPDATE_RATE_FASTEST`, §10.6–10.7; owner, 2026-10-12) |  Alerts fire at accurate distances and the map is always fresh; costs more battery when slow |  
| **Camera direction (hard rule)** |  A camera alerts only when it faces your direction of travel (§11 step 3). Never dropped, loosened or defaulted to "any direction" when the data gives one |  Alerts for the other carriageway are wrong and noisy; set by the owner, 2026-10-12 |  
| **Car-map buttons (hard rule)** |  All our on-screen buttons on the car map are on the **right-hand side only** (§8) |  One control column on the right; set by the owner, 2026-10-12 |  
| **Nothing dead, nothing twice on the car screen (hard rule)** |  **Every element visible on the car screen must work, and no function is shown twice.** Anything that can't take a tap or has no job on Android Auto (the SDK's own ETA card, header, recenter, speedometer, trip bar, limit icon) is turned off or hidden (§8 step 6); one element per job so the screen estate is kept (the one cancel: Google's X on the host's travel-estimate card, owner 2026-10-13; **since 2026-10-27 our Stop X under the turn card**, the owner having moved the time and distance to the turn card and dropped the bottom card, §8); every UI change is checked on a DHU screenshot during guidance before it's called done |  Two "stop" affordances with one dead was seen on 2026-10-13; set by the owner the same day ("nothing should be showing on the UI that doesn't function"; "not placing duplicate functionality on the display as the screen estate \[is\] to be maintained") |  
| **Any car screen size** |  Every position on the car map is worked out from the surface's own size, density and visible area, **never from one screen's pixels**, and holds from the smallest Android Auto screen (800×480) to the largest, taken as **1080p** (owner, 2026-12-26). The owner's cars: **MG: 10 in, 1920×720 at 240 dpi, right-hand drive** (measured from its log, 2026-12-26: rail on the right, map 12–1776 full width, 630–1776 beside the music panel, 12–618 as the small left part). **XPENG: 17 in, size in pixels not measured yet** (its first log's `Map surface W×H dpi=` line gives it). Unit-tested over every size to 1080p at 4 densities (`CarPlaceTest`), and on the bench at small, MG and large sizes (`tools/bench.sh car 1920x720@240`, TESTING U14) |  Owner, 2026-12-26 ("the positions should work with any screen size as the XPENG has a 17in screen where the MG has a 10 inch"; "note today's screen size in the requirements as the MG screen") |  
| **Right-hand drive is the default** |  The app is made for the UK, where the driver sits on the right: **every layout is designed, unit-tested and bench-tested in right-hand drive first**, and the bench's head unit starts that way (`driverposition = right`, `tools/bench.sh car`). Left-hand drive must still work and is the second check (`BENCH_DRIVER=left`). Android Auto decides the side from the car, so the app has no setting for it and never assumes which side its map is on (§8 "The car centres itself", §15.3) |  Owner, 2026-12-26 ("this is a UK aim app … all android auto instances will be RHD mode by default"), after the car sat 243 px left of the middle in the owner's right-hand-drive car |  
| **The car centres itself, whatever the host reports (hard rule)** |  **In free drive and with a route the car arrow is drawn in the horizontal middle of the map the host shows**, on every screen layout, and the app puts it back there by itself: it never depends on the host having sent the map's area, and it is checked on every SDK fix, not only on a screenshot (§8 "The car centres itself") |  Owner, 2026-10-27 ("add a hard check here to ensure the car is in the middle of the screen in free drive and route set") and 2026-12-24 ("its a hard requirement that it self centres regardless"), after the car sat 312 px right of the middle beside the media panel because Android Auto 18.0 had sent no area |  
| **No shake on the car screen (hard rule)** |  **A screen that is holding still must look still.** A template is re-sent (`invalidate()`) only when something the driver can see has changed; never on a timer for its own sake. The host animates every refresh, so an identical template re-sent once a second made the More screen's rows judder while the car was parked. Any live row (GPS, Alerts, a countdown) compares its lines first and invalidates only on a change, and a list with a live row has at most five rows, because the host slides a longer one (owner, 2026-12-24, §8); the same goes for any view of ours on the map (no redraw loops at a fixed rate with unchanged content). Checked with a burst of DHU screenshots: consecutive frames of a still screen must be identical |  Seen on the bench by the owner on 2026-10-13 ("why is there a shake on the head unit"); owner: "make sure it's a hard requirement not to cause the shake" |  
| Tolls |  **Avoided by default** (setting, §8.3a) |  The owner's choice |  
| EV routing |  Optional **energy-efficient routes** from Google's Routes API (eco-friendly route for an electric vehicle), followed by the Navigation SDK through a route token (§8.3a); falls back to the fastest route |  The Navigation SDK has no energy option of its own |  
| Speed limits |  Google's when it gives one, else a camera's, else OpenStreetMap's from **one bulk download** (Geofabrik, the whole UK) kept on the phone (§8.4–8.4a). Never live OSM lookups |  Google only gives apps the limit while you're speeding |  
| Spoken directions |  **We speak the turn-by-turn directions** (the Navigation SDK's voice off) in **the phone's default TTS voice**, the same voice as the alerts; no voice setting (owner, 2026-10-23) |  The SDK's recorded voice can't be chosen and didn't match the alerts (§12.3) |  
| Memory |  Big data is streamed from disk, never held whole in RAM: zip entries are read when used (§5.2), a picked single file is copied to a temp file and OV2, iGO and CSV are parsed from it record by record; KML and GPX (read as a whole document) are refused above 50 MB (2026-10-13), the speed-limit download spills to disk and lookups load only the tiles around the car (§8.4a) |  The phone also runs the map, Android Auto and media |  
  
   
**1.4 Prerequisites**  
1. Google Cloud project with billing; **Navigation SDK** (access approval required) and **Places API (New)** enabled. API key restricted to the app package and signing SHA-1. **Each user gets their own key in the phone app (Settings tab, setup sections) after installing: either the app creates it with the Google account on the phone (§13.1), or they paste one.** It's stored encrypted with the Keystore and applied at run time with `NavigationApi.setApiKey()` and `Places.initializeWithNewPlacesApiEnabled()`. **There is never a built-in or build-time key, and no fallback of any kind** (owner's rule): every user's Maps, Navigation and Places use is billed to their own Google account, never the maintainer's. The app works only once the user has their own key.  
  - **Where it lives:** `SettingsStore` keeps it as a Keystore-encrypted secret; `mapsApiKey()` returns it, or `null` when it's missing or blank. Nothing else is consulted: there's no `com.google.android.geo.API_KEY` in the manifest, no `local.properties` entry, and the Secrets Gradle plugin (which copied every `local.properties` entry into `BuildConfig`) has been removed.  
  - **No SDK call before the key:** without a manifest key, *any* Navigation SDK call made before `NavigationApi.setApiKey()` crashes the app on a background thread ("API key not found. Check that \<meta-data android:name="com.google.android.geo.API_KEY" …/> is in the  element"). So every SDK entry point goes through `NavigatorHolder.applyApiKey()` first, and does nothing when it returns false:  
   
 | Call | Where | Guard |  
   
 |---|---|---|  
   
 | `NavigationApi.areTermsAccepted` | phone Settings, `termsAccepted()` | `NavigatorHolder.sdkTermsAccepted()` = `applyApiKey() && areTermsAccepted()`; the app's own record of acceptance is checked first |  
   
 | `NavigationApi.showTermsAndConditionsDialog` | phone Settings | button disabled until a key is saved ("Add your Google Maps API key above first") |  
   
 | `NavigationApi.getNavigator` / `getNavigatorNoToS` | `ensureNavigator()` | `applyApiKey()` first; no key → `NavUnavailable.NO_API_KEY` |  
   
 | `NavigationViewForAuto` (car map) | `MapSurface` | created only after `applyApiKey()` succeeds (§8) |  
   
 | Places client | `placesClient()` | `applyApiKey()` first |  
  - **Changing the key:** saving or removing it calls `NavigatorHolder.keyChanged()`, which stops guidance and cleans up the Navigator. **The Navigation SDK takes one key per run of the app** (`setApiKey` throws the second time, even for the same key; on the bench of 2026-12-24 saving the key with the car screen up crashed the app): a key saved again unchanged goes on working, and a different one shows "Close and reopen the phone app to use the new Maps API key" (`RESTART_NEEDED`) until the app restarts.  
  - **The car screen follows the phone's set-up live** (owner, 2026-10-25: "head unit should not need to be reconnected to make it work"): saving or removing the key (`keyChanged()`) and a newly recorded terms acceptance (`recordTermsAccepted()`) each bump `NavigatorHolder.setupChanges`, and the car session (`NavSession`) runs `ensureNavigator()` on every bump as well as once at start. So with the car screen up, the "Finish setup on your phone" card clears as soon as the key is saved and the terms accepted, and comes back if the key is removed, with no reconnect. (Bench, 2026-10-25: before this the card set at connect, "Add your Google Maps API key", stayed after the key was saved and the terms accepted, until the head unit reconnected; `ensureNavigator()` only ran when the session and home screen were created.)  
  - **Who pays:** Maps use is billed to the Cloud project that owns the key. Each user's key is in their own project (§13.1), so the maintainer is never billed for anyone else. The app's own registration project (§13.3) has no billing at all.  
2. An active PocketGPSWorld subscription.  
3. A phone on the Play internal-testing list (§13.3 "Google Play"). For developer builds: a phone with Android Auto developer mode and "Unknown sources" enabled, and/or the Desktop Head Unit (DHU) on the dev machine.  
4. *(People finder, optional)* A Home Assistant instance the phone can reach away from home (Nabu Casa Cloud, or your own HTTPS domain or VPN), with the people to find set up as `person` entities fed by the HA Companion app or another tracker. You create a long-lived access token for a HA user who can read those entities.  
5. Dev machine (set up in phase 1):  
  - Android SDK at `~/Android/Sdk`: platform **37.0** (compileSdk), build-tools 37, platform-tools, and the DHU (`extras/google/auto`).  
  - No system JDK is needed. Gradle downloads JDK 21 itself through `gradle/gradle-daemon-jvm.properties` and the foojay toolchain resolver. Bytecode targets Java 17.  
  - Versions: AGP 9.4.1 (built-in Kotlin), Kotlin 2.4.21, Gradle 9.8.1, Car App 1.8.0, Navigation SDK 8.2.0, Places 6.1.0 (2026-12-24). minSdk 26, targetSdk 36.  
  - **What 8.2.0 changed for us** (2026-12-24): `CustomRoutesOptions` is deprecated (8.1.0), so a Routes API route is set with `Navigator.setDestinationsWithToken` (§8.3a); 8.2.0 merges `BLUETOOTH_SCAN` for Bluetooth-beacon positioning, which we don't use, so the permission is removed from the manifest and the feature switched off before the first SDK call; the traffic prompts and incident cards on `NavigationView` need a tap that never reaches the SDK on Android Auto, so they are off with the other SDK controls (hard rule 2, §8 step 6). `followMyLocation(int, FollowMyLocationOptions)` is still deprecated with no replacement and stays the one exception (ISSUES.md L8). Guava and protobuf-javalite, which come in through Google's libraries, are held at their security-fixed versions.  
  
---  
**2. System architecture**  
```  
flowchart TB  
   subgraph phoneui["Phone UI, Compose: MainActivity, PhoneScreens (§13)"]  
     PS["Settings, POI sets, Cameras, Reports"]  
   end  
   subgraph work["WorkManager jobs"]  
     FC["PgwFeedCheckWorker (daily RSS)"] --> SW["PgwSyncWorker (login, download, import)"]  
     SLW["SpeedLimitWorker (Geofabrik, once)"]  
     RSW["ReportSubmitWorker (phone Send only)"]  
   end  
   PS -- "file picked or shared" --> PR["PoiRepository: importers in :core, staging, atomic swap (§4.4, §5)"]  
   SW -- "zip, one set per file" --> PR  
   PR --> DB[("Room: AppDatabase (§4.1)")]  
   SLW --> OLF[("osm_limits file (§8.4a)")]  
   OLF --> SLR["SpeedLimitRepository: LimitIndex, LimitLookahead (:core)"]  
   subgraph loc["Location (§10)"]  
     FLP["FusedLocationProvider, 1 Hz asked"] --> ALS["AdaptiveLocationSource"]  
     CDS["CarDataSource: car speed and GPS, fastest rate"] --> ALS  
     ALS -- "FixEstimator (:core): speed, heading" --> FIX["Fix"]  
   end  
   FIX --> AC["AlertCoordinator: 5×5 cell cache, stage resolution, RouteMatcher"]  
   DB --> AC  
   SLR -- "roadAhead, limitAt" --> AC  
   GC["GuidanceController: destination, preview, guidance, GuidanceState (:core)"] -- "route points ahead (RoutePolyline)" --> AC  
   AC -- "AlertEngine (:core, §11)" --> AD["AlertDispatcher (§12)"]  
   AD -- "CarAlertSink" --> NS  
   AD -- "heads-up notification" --> NOTIF["Notification (CarAppExtender)"]  
   AD --> TTS["NavTts + SpeechScheduler (:core, §12.3)"]  
   DS["DirectionsSpeaker + GuidancePrompter (:core)"] --> TTS  
   TTS --> ENG["TextToSpeech on the navigation audio channel"]  
   subgraph sdk["Google Navigation SDK"]  
     NH["NavigatorHolder: Navigator, Places; applyApiKey() first (§1.4)"] --> NAV["Navigator"]  
     NAV -- "turn-by-turn" --> NUS["NavUpdatesService"]  
     NVA["NavigationViewForAuto (map)"]  
   end  
   NUS --> GC  
   GC --> DS  
   GC --> TP["TripPublisher + TripMapper (§9.3, §12.4)"]  
   subgraph carlib["Car App Library (androidx.car.app)"]  
     CAS["NavCarAppService (navigation category)"] --> NS["NavSession"]  
     NS --> SCR["Screens: HomeScreen, SearchScreen, RoutePreviewScreen, RecentsScreen, ContactsScreen, MoreScreen… (§8)"]  
     NS --> MS["MapSurface: VirtualDisplay, Presentation"]  
     MS --> NVA  
     MS --> OV["Overlays: SpeedPanelView, AlertBannerView, MapTypeButtonView, ZoomPillView, MapButtonView, LimitChangeMarker"]  
     NS --> PML["PoiMarkerLayer (§8.1)"]  
     TP -- "NavigationManager.updateTrip" --> HOST["Host: cluster, rail, travel-estimate card"]  
   end  
   carlib -- "Android Auto projection" --> HU["Head unit"]  
   EL["EventLog, DriveRecorder (§15.5)"] -.-> AC  
   EL -.-> NS  
   
```  
*Class names are the real ones in the source tree (§3). Dotted lines are diagnostics.*  
**One fix, one alert, one sentence spoken** (the path every camera alert takes; threads in §2 "Threads"):  
```  
sequenceDiagram  
   participant SRC as FusedLocationProvider or CarDataSource  
   participant ALS as AdaptiveLocationSource  
   participant FE as FixEstimator (core)  
   participant AC as AlertCoordinator (alert thread)  
   participant AE as AlertEngine (core)  
   participant AD as AlertDispatcher  
   participant NS as NavSession and AlertBannerView (main thread)  
   participant TTS as NavTts and SpeechScheduler (core)  
   SRC->>ALS: Location (phone at its own rate, car at the fastest rate)  
   ALS->>FE: onFix(FixInput)  
   FE-->>ALS: Estimate (speed, heading, accuracy, sources)  
   ALS-->>AC: fixes flow emits Fix (conflated)  
   AC->>AC: candidates from the cell cache, RouteMatcher (route or road ahead)  
   AC->>AE: onFix(fix, candidates, matcher)  
   AE-->>AC: AlertEvent FIRST, SECOND, PASSING, ZONE_ENTER, ZONE_EXIT or OVERSPEED  
   AC->>AD: dispatch(alert, event, speak, chime)  
   AD->>NS: carSink.show(alert): banner on the map, else a heads-up notification  
   AD->>TTS: speak(text, priority, poiId, kind, distance)  
   TTS->>TTS: offer then next: QUEUED, REPLACED, SPOKEN, DROPPED stale, MUTED  
   TTS-->>NS: records shown in More, Alerts and alert-debug.log  
   
```  
**Process model:** one APK and one process. The car service and phone UI share the same Hilt singletons (`NavigatorHolder`, `PoiRepository`, `AdaptiveLocationSource`, `CarDataSource`, `AlertCoordinator`, `AlertDispatcher`, `NavTts`, `GuidanceController`, `SettingsStore`, `EventLog`, `DriveRecorder`, …; the car side reaches them through `CarDeps`, since the host constructs sessions and screens). **As built (2026-10-24): there is no foreground service of our own.** `NavCarAppService` is declared with `foregroundServiceType="location"` (the navigation category needs it) and the Android Auto host keeps it bound for as long as the car is connected, which is what keeps location and alerts alive while the car screen is hidden behind media: `NavSession.onCreate` starts `CarDataSource`, `AlertCoordinator` (and with it `AdaptiveLocationSource`) and the drive recorder, and `onDestroy` stops them. `NavUpdatesService` is a plain bound service the Navigation SDK sends the turn-by-turn feed to. Alerts with no car connected (phone only) are not built (README "Planned").  
**Threads:** all work uses coroutines.  
- `Dispatchers.IO` for Room and network.  
- The engine runs on the app scope (`App.appScope`, `Dispatchers.Default`), not a dedicated thread (as built): `AlertCoordinator` collects the location source's `fixes` flow **conflated**, so fixes are handled one at a time in order and a slow fix drops the ones behind it, and the engine is guarded by one lock. The design's "one alert thread" is met by serialisation, not by a thread of its own.  
- The main thread only for the Car App Library and map calls.  
  
---  
**3. Package layout and each class's job**  
**Two Gradle modules**:  
- **`:core`**: plain Kotlin/JVM with no Android dependencies. It holds the logic that has to be right and is easy to unit-test on the JVM: geo maths, the grid, importers, the location estimator, the PGW feed and page parsers, the alert maths, the speech policy, the guidance prompts and the OpenStreetMap limit file.  
- **`:app`**: the Android parts (Car App Library, Navigation SDK, Room, WorkManager, Compose), which call into `:core`.  
The tree below is the source tree as it is (regenerated from the code on 2026-10-24; the namespace stays `io.autonav.alerts`, the application ID is `uk.damiendye.autonav`, §13.3). Each line is the class's job and the section that specifies it. Every class carries the same in its KDoc.  
```  
app/src/main/kotlin/io/autonav/alerts/  
   App.kt                      Hilt application; the app-wide coroutine scope  
   alerts/  
     AlertCoordinator.kt       Runs AlertEngine on every fix; 5×5 cell cache; resolves each set's stages (lead-time slider); ActiveAlert for the UI; MarkerState in one `markers` StateFlow (nearby, facingAway, verdicts, active, lastFix; the per-field flows are views of it); feeds the core AlertTraceLog (§10–12, §11.1, §15.5)  
     AlertDispatcher.kt        Routes an AlertEvent: the car banner via CarAlertSink, else a navigation heads-up notification; speech via NavTts (§12, §12.1, §12.2)  
     NavTts.kt                 TextToSpeech on the navigation audio channel, audio focus (duck, never pause), drives the core SpeechScheduler; alerts and directions in one voice (§12.3)  
   car/  
     NavCarAppService.kt       The CarAppService Android Auto binds to; navigation category; host validator; geo:/NAVIGATE intents (§9.1)  
     NavSession.kt             One car session: creates MapSurface, PoiMarkerLayer, TripPublisher; starts/stops CarDataSource, AlertCoordinator and the recorder; CarAlertSink → AlertCards → banner; the screens' CarScreenHost (§8, §9)  
     AlertCards.kt             Shows the alert cards one after another in step with the voice: drives the core AlertCardQueue from NavTts's callbacks and a timer (§12.1)  
     CarScreenHost.kt          What the car screens read from their session: the app's singletons (CarDeps), the display units, the MapSurface and the best-known limit for a report; NavSession is the one implementation, and the screens are typed against it so their templates can be built in JVM tests (§8, §15.1)  
     CarDeps.kt                The car side's handle on the Hilt singletons (sessions and screens are built by the host) (§2)  
     TripMapper.kt             NavInfo → RoutingInfo, TravelEstimate, Trip; displayKey so a template is re-sent only on change (§8, §12.4)  
     TripPublisher.kt          NavigationManager.navigationStarted / updateTrip / navigationEnded from the session, whichever screen is on top (§9.3, §12.4)  
     screens/HomeScreen.kt     The map: free drive or guidance; action strip Search · Report · Recents · More; one-tap Report (§8, §8.5)  
     screens/SearchScreen.kt   SearchTemplate: Places autocomplete, recents in the empty state, contacts above the results (§8, §8.2, §8.3)  
     screens/RoutePreviewScreen.kt  Route alternatives, Go; Back abandons the preview (§8, §8.3a)  
     screens/LayoutProbeScreen.kt  The route planner's template, loading, opened for a moment when the host has sent no map area, so that it does (§8)  
     screens/ContactsScreen.kt Contacts with a postal address, recent first; a LoadingListScreen (§8.3)  
     screens/VoiceCommentScreen.kt  Step 2 of a report: the spoken comment from the car mic; no review or Send in the car (§8.5)  
     screens/ListScreens.kt    LoadingListScreen (a list screen loaded then re-sent once: loading, empty message, actions, optional reload on resume), MoreScreen (five rows; live GPS/Alerts rows, re-sent only on change), RouteOptionsScreen, PoiLayersScreen, AlertsRecordsScreen, RecentsScreen, PlaceDetailScreen, ConfirmScreen (§8, §8.2, §8.3a, §12.3)  
     screens/CarUi.kt          Shared by the car screens: header/loading/list template helpers, row and contactRow, host alert cards (alert), icons, PlaceEntity.toDestination, the contact pick (§8, §8.3, §12.1)  
   contacts/ContactsSource.kt  Contacts' postal addresses, geocoded on pick and cached (§8.3)  
   data/  
     AppDatabase.kt            Room database, migrations, DatabaseModule (§4.1, §11.1 MIGRATION_6_7)  
     Entities.kt               PoiSetEntity, PoiCategoryEntity, PoiEntity, PlaceEntity, CameraReportEntity, ContactGeocodeEntity and their enums (§4.1)  
     Daos.kt                   The DAOs for the above  
     PoiRepository.kt          Import pipeline (file, zip, PGW zip), staging and atomic swap, cell queries, `changes` flow (§4.4, §5)  
     IconRepository.kt         Built-in and user icons as cached bitmaps (§7.1)  
     CameraIcons.kt            Our camera icons: CameraType, CameraLook, CameraLooks (which icon a camera gets) and CameraIconPainter (the roundel with the limit and the type tab, drawn from the ic_cam_glyph_* vectors) (§7.1)  
     StageRules.kt             The §11.1 stage checks shared by the set editor and the backup restore  
   diag/  
     EventLog.kt               The two always-on 15 s-batched logs, debug-nav.log and alert-debug.log (§15.5)  
     DriveRecorder.kt          Opt-in CSV of every fix and car report, for replay; rows are DriveLog.RecordedFix (§15.5)  
     DiagFiles.kt              Save/Share of the logs through the FileProvider; DiagnosticsSnapshot (§15.5)  
   map/  
     MapSurface.kt             SurfaceCallback → VirtualDisplay → Presentation → NavigationViewForAuto; overlays; visible/stable areas; gestures; traffic always on; zoom cap 17.5; FollowWatchdog (§8)  
     AlertBannerView.kt        The alert banner at the bottom of the map (§12.1)  
     SpeedPanelView.kt         Speed and limit in one white pill, bottom right (§8.4)  
     MapTypeButtonView.kt      The satellite toggle, top right; a MapButton (§8)  
     ZoomPillView.kt           + over − in one pill, right column; a MapButton (§8)  
     MapButtonView.kt          MapButton, the base of the three right-hand buttons (size, day/night palette, edge, dark setter); MapButtonView, the round recenter button (§8)  
     LimitChangeMarker.kt      The next limit change on the map (§8.4a)  
     PoiMarkerLayer.kt         Markers redrawn per fix as a diff from the coordinator's MarkerState; dimmed facing-away cameras; verdicts from the engine; draws through an internal MarkerMap/Drawn seam over GoogleMap/Marker (production adapter; the JVM diff test's fake map, §15.1) (§8.1)  
   nav/  
     NavigatorHolder.kt        The Navigator and Places client, created only after applyApiKey() (§1.4, §9)  
     GuidanceController.kt     Destination, preview, routes, start/stop guidance (StopReason), route points ahead; RouteView in one `route` StateFlow (the per-field flows are views of it); GuidanceState in core (§8, §8.3a, §9.3)  
     NavUpdatesService.kt      The service the Navigation SDK sends the turn-by-turn feed to (§9.3)  
     DirectionsSpeaker.kt      Speaks the directions via NavTts while the SDK's voice is off; falls back to the SDK's voice (§12.3)  
     EcoRoutes.kt              Energy-efficient route token from the Routes API, on the user's own key (§8.3a)  
     LimitAnnouncer.kt         When to announce a limit change ahead (§8.4a)  
     AdaptiveLocationSource.kt The phone's fused location at its own rate (phoneRequest(), the one §10.2 request), the car's GPS while fresh, the simulator on the bench → Fix via FixEstimator; EstimateMapper; LocationStats for More → GPS (§10)  
     CarDataSource.kt          Car speed and car GPS from CarHardwareManager at UPDATE_RATE_FASTEST; listenTo(hw, executor) registers the listeners; the freshness rules in the companion (§10.6, §10.7)  
   osm/  
     SpeedLimitRepository.kt   The on-phone limit file: limitAt, roadAhead; LimitIndex and LimitLookahead from core (§8.4a)  
     SpeedLimitWorker.kt       The one-off Geofabrik download, streamed, as a foreground WorkManager job (§8.4a)  
     RemoteZip.kt              Reads one entry of a remote zip with HTTP range requests (§8.4a)  
   pgw/  
     PgwClient.kt              PocketGPSWorld login, feed check, download, report submission over HTTPS; the site's base and feed URLs are constructor values (production: PgwConfig) so tests run it against a fake site (§6, §8.5)  
     PgwWorkers.kt             PgwScheduler (daily), PgwFeedCheckWorker, PgwSyncWorker (never while guiding), PgwBridgeWorker (low bridges, buttons only, never while guiding), ReportSubmitWorker (phone Send only) (§6.2, §6.2a, §6.5, §8.5)  
   phone/  
     MainActivity.kt           The phone UI host; PhoneDeps, built by Hilt (§13)  
     PhoneScreens.kt           The Compose screens: Settings (setup, key creation, backup, diagnostics, vehicle and low bridges), POIs, Cameras, Bridges, Reports (§6.5, §13, docs/SETTINGS.md)  
     PhoneUi.kt                The phone screens' shared cards, rows, text styles, chips, folds, dialogs, save-to-file launcher, the background-work button (Btn) and the IO hop (io) (§13)  
   places/PlacesSearch.kt      Places autocomplete with session tokens and location bias; recents (§8, §8.2)  
   util/Background.kt          WorkManager network constraints, notification channels (`ensureChannel` with an optional channel configurator) and the `POST_NOTIFICATIONS` gate (`notifyIfAllowed`) shared by the alert heads-up, the PGW sync, the limit download and the report reminder (§6.2, §8.4a, §8.5, §12.2)  
   util/Flows.kt               `StateFlow.view(f)`: a synchronous read-only view of one field of a state flow, for RouteView and MarkerState (§2)  
   reports/  
     CameraReportRepository.kt Reports captured in one tap, drafts, review and Send on the phone, "My reports" set (§8.5)  
     DrivingState.kt           "Never while driving" guard for sending (§8.5)  
     VoiceComment.kt           CarVoiceRecorder (car mic, 15 s) and Transcriber (on the phone) (§8.5)  
   settings/  
     SettingsStore.kt          DataStore of every setting; AppSettings, PgwState, SpeedSource; the one field table (DataStore key, backup name, default, clamp) that SettingsBackup iterates too (docs/SETTINGS.md, §13.4)  
     SecretBox.kt              AES-GCM with an Android Keystore key, for the Maps key, PGW login and cookies (§6.1, §13)  
     MapsKeyCreator.kt         Creates the user's own Maps key in their Google Cloud account (§13.1)  
     SettingsBackup.kt         The settings backup file (§13.4)  
 app/src/debug/kotlin/io/autonav/alerts/bench/BenchReceiver.kt   Debug-only adb broadcast hooks for the bench, on CarDeps (TESTING.md §3)  
   
 core/src/main/kotlin/io/autonav/alerts/core/  
   alerts/  
     AlertEngine.kt            The alert maths: Fix, AlertPoi, AlertStage, AlertEvent, RouteMatcher; the direction hard rule applied, stages, ratchet, the open average-speed zone as one Zone holder, fire() marks a stage, emits it and feeds the zone chain; AlertKind carries each kind's speech priority and isStage (§11, §11.1, §12.3)  
     AlertTrace.kt             Verdict (with its `suppressed reason=` word) and ClearReason enums; directionMismatchDeg, the one place the camera direction rule is written (§11 step 3, hard rule 1); the engine's optional diagnostic hook (§11 step 10, §8.1)  
     AlertTemplateRenderer.kt  {category} {speed} {units} {distance} {direction} templates (§7.2)  
     AlertCardQueue.kt         Which alert card is on the screen and which wait: most important first, each as its words start (§12.1)  
     SpeechScheduler.kt        The speech queue policy: replace, stale, never drop PASSING, record ring; the watchdog extension while the engine still speaks; Record.describe()/logLine() (§12.3)  
     AlertTraceLog.kt          The engine's trace as alert-debug lines and the PASSED passage summary; TraceInfo; mismatchDeg and reasonOf delegate to directionMismatchDeg and Verdict.reason (§11 step 10, §15.5)  
   contacts/ContactMatch.kt    Name matching, postcodes, geocode cache key (§8.3)  
   diag/  
     BatchLog.kt               One log channel's 15 s batches with a fix summary per block (§15.5)  
     DriveLog.kt               The drive recorder's CSV format, read for replay (§15.5)  
   geo/  
     Geo.kt                    Haversine, bearings, angle differences; unit constants (mile, yard, mph⇄km/h), flat-projection metres-per-degree and point/segment distances for the road matching; cumulativeM, the distance along a point list (the route's and the road walk's measure)  
     LatLngLike.kt             A position type the app's map types can satisfy  
   io/Io.kt                    skipFully, the secure XML factory, SHA-256 hex, Element.child/childText and NodeList.elements for the KML, GPX and PGW-feed DOM reads, shared by the importers, the PGW feed and the limit file (§5, §6.2, §8.3, §8.4a)  
   location/FixEstimator.kt    Speed (median of 3; displacement only without hasSpeed) and heading (adaptive chord, circular EMA, GPS-bearing blend, stale guard, none when still) (§10.2, §10.6a)  
   nav/  
     GuidanceState.kt          Everything a route must not pass to the next; reset by stopGuidance (§9.3)  
     GuidancePrompter.kt       When and what to say for a direction: prepare, now, continue (§12.3)  
     RoutePolyline.kt          Route segments ahead of the car; cross-track distance (§11 step 4)  
     OverlayScale.kt           How much bigger the camera alert and the speed panel are drawn on a larger screen (§12.1)  
     CarPlace.kt               Where the car is drawn, one spot with and without a route, and the padding that puts it there (§8)  
     FollowWatchdog.kt         None / Refollow / Rebuild decision for the map camera (§8)  
     MapPanel.kt               The part of the surface our map shows in: learnt only from Home with a clear map, settled when it narrows, read from the right edge until then (§8)  
     CarCentreCheck.kt         Whether the car is drawn in the middle and a panel holds the visible area; CarCentreGuard says when to centre it again (§8)  
     BannerPlacement.kt        The alert banner centred on the car, clear of the host's cards and the speed panel (§12.1)  
     RouteReadiness.kt         Guidance starts only on a route the SDK confirmed for this destination (§9.3)  
     BridgeHeight.kt           (core/poi) A low bridge's height from its set name, and whether it alerts for the vehicle + safety height (§6.5)  
     TapTargets.kt             Which car map button a tap belongs to: the whole box plus a margin, nearest wins (§8)  
     EcoReaskPolicy.kt         When to ask for an energy-efficient route again (§8.3a)  
   osm/  
     OsmSpeedLimits.kt         maxspeed parsing, tiles, matching tolerances (§8.4a); LimitSegment and the segment matcher are test support (core/src/test OsmTestSupport.kt, §15.1)  
     OsmLimitFile.kt           The compact on-phone limit file: writer and reader (§8.4a)  
     LimitIndex.kt             A few tiles around the car in plain arrays; the nearest road's limit (§8.4a)  
     LimitLookahead.kt         The next limit change along the road or route; roadAhead (§8.4a)  
     LimitSnap.kt              Google's derived limit snapped to a real one (§8.4)  
     RoadAheadMatcher.kt       Free drive's RouteMatcher over the road ahead (§11 step 4)  
     ShapefileRoads.kt         Streaming readers for Geofabrik's roads shapefile (§8.4a)  
     NorthernIreland.kt        The border polygon used to keep Northern Ireland's roads; the ring itself is the resource core/src/main/resources/io/autonav/alerts/core/osm/ni_ring.txt (§8.4a)  
   pgw/  
     PgwPages.kt               PgwConfig (every URL, field and selector), page parsing (cameras, the POI page's low bridges), PgwDownload, PgwSubmission, BridgeSelection (§6.1, §6.5, §8.5)  
     PgwUpdateFeed.kt          speed-camera-rss.php → PgwRelease; version comparison (§6.2)  
   poi/  
     PoiModel.kt               DirectionType, SpeedUnit, ZoneRole, ImportRow, RowError, ImportResult (§4.1, §5.1)  
     Grid.kt                   0.01° grid cells and neighbourhoods (§4.3)  
     importers/IgoTxtImporter.kt   iGO TXT, checked against PGW v24.101 (§5.2)  
     importers/PgwOv2.kt           PGW's OV2 download: direction and limit from each entry's name (§5.2a)  
     importers/OtherImporters.kt   FormatSniffer, KmlImporter, GpxImporter, Ov2Importer, CsvImporter, CsvProfile; dirTypeOf (the one bearing→DirectionType rule for every importer), ImportCollector/collectImport (§5.3–5.7)  
     importers/ZipEntries.kt       Zip reading via the central directory; LazyBytes, with LazyBytes.select for a lazily keyed subset (§5.8)  
   
```  
Not in the code (designed only, §17–18 and README "Planned"): the Home Assistant people finder, EV chargers, Google Maps history imports, a phone "Send to car" target, phone-only background alerts.  
  
---  
**4. Data model**  
**4.1 Room entities**  
```  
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
     string sourceCode "e.g. iGO Type, OV2 name code"  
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
```  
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
 enum class LimitSource { GOOGLE, CAMERA, NONE, USER }  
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
**4.2 Icon and template resolution**  
For an alert or marker about POI *p* in set *s* with category *c*:  
```  
icon     = p.iconOverride     ?: c?.iconId        ?: s.defaultIconId  
 template = p.alertOverride    ?: c?.alertTemplate ?: s.defaultAlertTemplate   // 2nd/passing templates use the same order  
 alertsOn = s.enabled && s.alertsEnabled && (c?.alertsEnabled ?: true)  
 soundOn  = alertsOn && (c?.soundEnabled ?: s.soundEnabled) && !globalMute && !setMute  
 stage1   = c?.firstAlert  ?: s.firstAlert  
 stage2   = c?.secondAlert ?: s.secondAlert  
 passing  = soundOn          // passing alert 5 s ahead (≥ 50 yd): compulsory whenever sound is on, and has no settings (§11.1)  
   
```  
**4.3 Grid-cell scheme**  
- Cell size is **0.01°** of latitude by 0.01° of longitude. That's about 1.11 km north–south everywhere, and about 0.69 km east–west at 52°N (UK).  
- `row = floor((lat + 90) / 0.01)`, `col = floor((lon + 180) / 0.01)`, `gridCell = row * 36_000 + col`. This fits in a Long and has no collisions.  
- **Viewport query**: list the cells covering the visible bounds. If there are more than 400 cells (zoomed out), skip the query; `minZoom` usually prevents this anyway. Then `SELECT … WHERE gridCell IN (:cells) AND setId IN (:enabledSets)`.  
- **Alert cache**: `PoiGridCache` holds the block of cells around the vehicle that covers the engine's reach, the larger of the 3 km lookahead and the 5 km zone gap: `Grid.reachCells(lat, 5 km)` gives about ±5 cells N–S and ±8 E–W in the UK (11×17). It was a 5×5 block (±2.2 km N–S, ±1.3 km E–W) until 2026-10-13, which ended zones early when the next SPECS camera was over \~1.3 km away and fired the 1st alert late at long lead times (code review). An invalidation (data changed, lead time changed) that lands during a reload is never undone by it (a generation counter). It reloads only when the vehicle moves into a new cell, and the reload runs on IO in the background. The engine's per-fix work never touches Room.  
  - Fixes are handled one at a time with `conflate()` (a fix arriving meanwhile replaces any waiting one), never `collectLatest`: with a fast GPS the next fix would cancel a reload half-way. The cell is marked loaded only after the new POIs are in, so an interrupted reload is retried on the next fix.  
  - Per fix there's no DataStore read (the latest settings are kept by their collector) and no list copy: the engine's candidate list is built once per reload and only rebuilt per fix while a set is muted or a report is being kept quiet.  
**4.4 Staging and atomic swap**  
1. Import creates a `PoiSet(state = STAGING, replacesSetId = old?)` and streams rows into it in batches of 2,000 in a single transaction per batch.  
2. On success, one transaction does the swap:  
  - Copy the user's icon and template customisations from the old set's categories to the new ones, matched on `sourceCode`. Copy set-level settings too.  
  - Delete the old set, which cascades to its POIs.  
  - Mark the new set ACTIVE.  
3. On failure the staging set is deleted, and the old set is never touched.  
4. At startup, any leftover STAGING sets are deleted.  
5. After the swap, `PoiRepository.changes` emits; `AlertCoordinator` drops its cell cache and `PoiMarkerLayer` reloads.  
```  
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
**5. POI importer spec**  
**No set name is asked for on import.** Names come from what's loaded: a single file is named after the file, and a **zip becomes one set per POI file inside it (never merged)**, each named after its file and using the zip's matching `.bmp`/`.png` as its icon. Re-importing a zip updates its sets, matched by **zip name and file name** (2026-10-13; by file name alone, a second zip with a file of the same name replaced the first zip's set). Two files with the same name in different folders of one zip both become sets (the later keeps its folder path), and a PGW download with two regions keeps each region's file of a type apart. Sets can be renamed in the set editor.  
**Free and third-party POI files are loaded by hand only.** You pick a file on the phone, through the Storage Access Framework or by sharing a file to the app. There's **no automatic download, scheduled refresh or URL subscription** for any source other than PGW (§6). Updating a free set means re-importing it by hand (§13 → set detail → **Re-import**), which keeps your icon, template and alert settings (§4.4).  
```  
flowchart TB  
   U["Phone: file picked (SAF) or shared to the app"] --> IF["PoiRepository.importFile"]  
   W["PgwSyncWorker: the downloaded zip"] --> IP["PoiRepository.importPgwZip"]  
   IF --> Q{"zip?"}  
   Q -- yes --> ZE["ZipEntries.read (central directory): every POI file inside becomes its own set, never merged; a matching .bmp or .png is its icon"]  
   Q -- no --> SN  
   IP --> ZE  
   ZE --> SN["FormatSniffer.detect(name, first bytes)"]  
   SN --> IM["IgoTxtImporter, PgwOv2, Ov2Importer, KmlImporter, GpxImporter or CsvImporter (CsvProfile)"]  
   IM --> IR["ImportResult: rows, errors, failed"]  
   IR --> ST["Staging set, chunks of 2,000, atomic swap (§4.4)"]  
   
```  
**5.1 Common interface**  
```  
interface PoiImporter {  
   val format: PoiFormat  
   fun sniff(head: ByteArray, fileName: String): Boolean   // auto-detect  
   suspend fun import(input: InputStream, ctx: ImportContext): Flow<ImportRow>  
 }  
 data class ImportRow(val lat: Double, val lon: Double, val name: String?, val categoryCode: String?,  
                      val speed: Int?, val speedUnit: SpeedUnit?, val dirType: DirectionType,  
                      val bearing: Float?, val extra: Map<String, String>)  
   
```  
- `ImportRunner` handles the shared steps:  
  - unzipping and choosing the files inside  
  - character set detection (UTF-8 first, then Windows-1252)  
  - validation: lat −90..90, lon −180..180, and not (0,0)  
  - batching, progress reporting and staging  
  - an error report: counts of good rows, skipped rows and why, and the first 20 bad lines  
- An import **fails as a whole** if more than 20% of rows are bad or there are no good rows. Otherwise it succeeds with warnings.  
**5.2 TomTom OV2 from PGW (default download)**  
The user chooses **TomTom OV2** (default) or **iGO** on the Cameras tab (`PgwDownload`). OV2 is TomTom OV2 → "UK – Speed Zoned Complete", **package 1**, `System=TomTom OV2`. The other OV2 package, "consolidated by type", is package 2.  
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
  - **TYPE** is one of GATSO, MONITRON, TRUVELO, **REDSPEED** (316 entries: this is iGO type 11, so red light + speed; as built both the OV2 REDSPEED entries and iGO type 11 get the red-light+speed icon, while the iGO category keeps the name "Fixed camera (type 11)": ISSUES N4), REDLIGHT, SPECS, MOBILE, pMOBILE.  
  - **pgwId** is stored as `poi.sourceId` and sent as `idCam` when reporting a known camera (Action 2/3/4, §8.5).  
  - **@mph**: `@0` means variable; a missing speed means it's still to be confirmed.  
  - The copyright watermark entry in each file is skipped.  
- The parser is `PgwOv2.kt` in `:core`, with tests and an optional `PGW_OV2_ZIP` real-file check.  
**5.3 RadarDroid TXT / Nokia SpeedCam TXT (designed, not built: no importer and no** `PoiFormat` **value exist as of 2026-10-24; Appendix B)**  
- Similar layouts, with the exact columns confirmed from a sample file. Both get their own importer with a column table, sharing code with iGO through `DelimitedCameraImporter(columns: ColumnSpec)`.  
**5.4 KML (NDrive or generic)**  
- Stream-parse with XmlPullParser.  
- Each `Placemark/Point/coordinates` gives lon,lat. The name comes from `<name>`. The category is the enclosing `<Folder><name>`, or the `styleUrl` if there's no folder.  
- Bearing, if present, comes from `<ExtendedData><Data name="heading|bearing|direction">` or `<Style><IconStyle><heading>`. With a bearing, the direction type is ONE_WAY unless an extended `dirtype` or "both" in the description says otherwise. With no bearing it's ANY.  
- Speed comes from extended data `speed`, or a regex on the name or description: `(\d{2,3})\s*(mph|km/?h)?`.  
**5.5 GPX**  
- Each `<wpt lat lon>` gives one POI. The name comes from `<name>` and the category from `<type>`, or else `<sym>`.  
- Bearing from `<course>` (GPX 1.0) or `<extensions>` keys `course|heading|bearing`. Speed is regex-matched as in KML.  
**5.6 TomTom OV2 (binary, no direction)**  
- Records are read until the end of the file:  
  - **type 2** (POI): `int32 len, int32 lon×100000, int32 lat×100000, zero-terminated name`  
  - **type 1** (skipper): always **21 bytes**: `int32 blockSize, int32 east, int32 north, int32 west, int32 south`. `blockSize` is the size of the block of records the skipper covers (a bounding box TomTom uses to skip whole areas), **not** the record's own length, so the reader steps over the 16 bytes after the header and goes on reading the records inside the block. (Bench, 2026-10-25: PGW's free tram, metro and clean-air-zone zip has a skipper at the start of every file covering the whole file; read "by its length" every file came out empty, "Import failed: 0 bad rows out of 0", 22 of 22 files.) A skipper cut short by the end of the file stops reading quietly.  
  - **type 0** (deleted): skipped  
- All values are little-endian.  
- The direction type is always ANY. Speed is regex-matched from the name, for example `[SPECS] 50`: a standalone 2–3 digit number, **never part of a road or junction number** ("M25", "J10", "A303" aren't limits; 2026-10-13), and one with a unit wins over a bare one. The same rule applies to KML and GPX names; a KML `speed` of 0 or less is no limit.  
- **Type 3** records (`name\0id\0extra\0`) use the first field as the name. A POI record shorter than 13 bytes is a row error, not a crash. The file is read as a stream, record by record.  
**5.7 Generic CSV (wizard)**  
- The phone wizard:  
  1. Pick the file.  
  2. Auto-detect the delimiter (`,` `;` tab `|`) and whether there's a header.  
  3. Show the first 10 rows in a table.  
  4. Choose a column from a dropdown for each field (lat, lon required; name, speed, bearing, direction type, category optional).  
  5. Map direction-type values, with presets: `0/1/2`, `any/one/both`, `A/O/B`.  
  6. Choose the speed unit.  
  7. Live preview of 5 parsed POIs with their direction arrows.  
  8. Save as a `CsvMappingProfile`, which can be reused on re-imports.  
- With a bearing column and no direction-type column, the direction type defaults to ONE_WAY. With neither, it's ANY.  
**5.8 Zip handling**  
- As built, `ZipEntries` (core) reads the zip through its central directory and **every POI file inside becomes its own set, never merged** (hard rule 9; §5 above). There is no picker and no merge option.  
- For PGW, the expected file name pattern lives in `PgwConfig`.  
- Zip-slip protection: entries are never written outside a temp directory. Total unpacked size is capped at 200 MB.  
  
---  
**6. PGW sync**  
**6.1 Flow**  
```  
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
     SW->>CL: download(PgwDownload): POST DownloadPackage, PgwPages.findZipLink, GET the zip to cacheDir  
     SW->>PR: importPgwZip(zip, version): one set per file, staging, swap (§4.4, §5.2a)  
     SW->>SW: save installedVersion, lastSyncAt and the result, post a quiet notification, delete the zip  
   end  
   
```  
1. **Update check (RSS)**: `PgwUpdateFeed` reads `https://www.pocketgpsworld.com/speed-camera-rss.php` (§6.2). The download in steps 1–4 only runs when the feed shows a **newer database version** than the one installed, or when you press **Sync now** or **Force re-download**.  
2. `CredentialStore`: the username and password are encrypted with AES-GCM, using a key in the Android Keystore with no user authentication required, so it works in the background. The encrypted data is kept in DataStore.  
3. `PgwClient`, using OkHttp with an in-memory cookie jar, a 30 s timeout and a User-Agent naming the app:  
  4. **Login**: checked on 2026-10-11. The site is PHP-Nuke. A plain form POST to `https://www.pocketgpsworld.com/modules.php?name=Your_Account` (`application/x-www-form-urlencoded`) with:  
 `username=<u>&user_password=<p>&op=login&redirect=&mode=&f=&t=`  
    - There's **no CSRF token and no captcha** on the login form. Its hidden fields are empty constants.  
    - A login counts as successful if a session cookie is set and the response contains "logout" / "My Account" and **not** the `user_password` field.  
    - The session cookie's name and how long it lasts are recorded in phase 1. The cookie jar is persisted in encrypted storage so a weekly sync can usually skip logging in. If any request gets the login form back, the app logs in again once and retries.  
  5. **Generate the download**: POST to `modules.php?name=Cameras` with  
 `op=DownloadPackage&idPackage=<package>&getPmob=yes&getFrance=no&getSwiss=no` (as built `idPackage` is 1 for the default OV2 download or 288 for iGO by type, §5.2; 61 was the original iGO single file)  
    - These are the same fields the site's own **"Download Same Format (Current Version)"** button sends.  
    - `System=iGO` and `voicePack=noVoice` are only used on the page to fill the package list. They're sent anyway to match the browser.  
    - Other regions use the `idPackage` values found: EUR 155, AUS/NZ 156, AFRICA 157, USA 158, ASIA 159, CANADA 193, plus the "consolidated by type" variants 288–294. A region picker in the phone app is left to v2.  
  6. **Find the link**: the response contains a link matching `/temp/users/pgpsw-speed-cams-[A-Za-z0-9]+-\((\d+)-(\d+)\)\.zip`, which includes the version, for example `pgpsw-speed-cams-tETDF-(24-101).zip`. The version in the file name is checked against the RSS release.  
  7. **Download**: GET the temp URL. **No cookie is needed**: it was fetched without authentication and returned `200 application/zip`, 216 KB. It's streamed to `cacheDir/pgw-<millis>.zip` (as built) with checks on Content-Type `application/zip`, a size over 50 KB, and that the expected entries are inside. The zip is **deleted after import**.  
1. `ImportRunner` runs the iGO importer into staging and swaps it in (§4.4). On a re-sync, existing categories keep the user's icon and template choices.  
2. Save `lastSyncAt`, `lastSyncResult`, `poiCount` and **`installedVersion`** (from the feed item that triggered the sync). Post a quiet notification with the result, including the feed's own summary, for example "PGW database updated to 24.101: 20 static and mobile cameras added/removed/modified across the databases (12,345 cameras)".  
- **Speed and load**: one login (if needed), one POST and one GET of about 220 KB, about once a week.  
All URLs, form field names and selectors live in **`PgwConfig`** (a single Kotlin object). The first real login session is used to fill it in.  
**6.2 Update detection and scheduling (RSS feed)**  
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
- **`PgwFeedCheckWorker`**: a `PeriodicWorkRequest` running **every 24 h** (flex 4 h) that needs any network connection. The feed is tiny, so mobile data is fine.  
  - It does a conditional GET: `If-None-Match` with the stored `ETag` and `If-Modified-Since` with the stored `Last-Modified`. Most checks get a **304** reply and cost almost nothing.  
  - When the newest version is greater than `installedVersion`: save `pendingRelease`, then queue a one-time **`PgwSyncWorker`** straight away (constraints: **any network connection**, battery not low, unique-work policy KEEP).  
  - The whole update is about 220 KB, so it runs on mobile data too, and the new database arrives within minutes of the release. An optional **Wi-Fi only** setting (off by default) can hold it back.  
  - First run, with no installed version: queue a sync right away.  
- **Safety net**: `PgwSyncWorker` also runs if no sync has succeeded in **14 days**, even if the feed hasn't changed. This covers a feed that has stopped updating or a missed item.  
- **Backoff**: the feed check retries with backoff on network errors, capped at the next periodic run. The download uses exponential backoff from 1 h, up to 3 attempts. After that `pendingRelease` is kept and retried on the next feed check.  
- **Sync now** checks the feed and, if a newer version exists, downloads it. **Force re-download** downloads without checking the version. Both only need a network connection.  
- The phone's PGW screen shows: the installed version and date, the latest version in the feed with its summary, the last feed check, and the last download result.  
- **While driving** (as built): `PgwSyncWorker` returns `Result.retry()` at the start while guidance is running, so the whole job, download included, waits for guidance to end; the design's finer split (download and staging in the background, only the **swap** held back until guidance ends or the car disconnects, so the cameras don't change mid-journey. If nothing is being guided, the swap happens straight away.  
**6.2a Fully automatic update (no user action)**  
When the feed shows a new release, the app does the whole update **by itself**, with no prompt, no tap and no browser:  
```  
PgwFeedCheckWorker (daily, conditional GET)  
   └─ new version > installedVersion?  
        └─ PgwSyncWorker (queued at once, any network)  
             1. Load the saved cookie jar → GET Cameras page; still logged in?  
                └─ no → log in with the saved credentials (Keystore, §6.1 step 1), once  
             2. POST op=DownloadPackage (idPackage=1 OV2 or 288 iGO, getPmob=yes) → find the temp zip link  
             3. GET the zip (no cookie needed) → check it → Release.txt version == feed version?  
             4. Import into staging (sc + pMobile sets) → swap now, or after the drive  
             5. installedVersion = new version; quiet notification with the release summary  
   
```  
- Credentials are entered **once**, in the phone app's PGW account screen, and then used without asking for every update. They're only sent to `www.pocketgpsworld.com` over HTTPS.  
- **You're only asked to do something** when it can't be done automatically: wrong password or an expired subscription (`AUTH_FAILED` or no download link on the page), or a site change (`PARSE_FAILED`). Each gets one notification with a "Fix" action that opens the PGW account screen. Until then the old data stays in use.  
- **Expired subscription**: if you're logged in but the download page has no package form or link, the status is `SUBSCRIPTION_REQUIRED` and you're notified once.  
**6.3 Failure handling**  
  
|  |  |  
| - | - |  
| **Failure** |  **Behaviour** |  
| Wrong credentials |  Mark `AUTH_FAILED` and stop scheduling until the credentials are re-entered; notify once |  
| Site layout changed (selectors miss) |  `PARSE_FAILED`; keep the old data; as built the status line on the Cameras tab says so (no notification yet, and the AUTH_FAILED / subscription notifications have no "Fix" action) |  
| Captcha / 2FA detected |  Same as above, plus a "Log in via browser" hint |  
| Network/timeout |  Retry with backoff |  
| RSS feed unreachable / changed format |  The feed check fails quietly. The 14-day safety net still syncs. Diagnostics show "Update feed: last OK N days ago" |  
| Feed shows a new version but the download has the same content |  Accepted as done: `installedVersion` is updated, and the swap is skipped if the content hash matches |  
| Import fails validation |  Staging set discarded; old data kept |  
  
   
**6.4 Terms-of-use risk**  
PGW's terms may forbid automated downloads. To limit the risk:  
- The app logs in only as the user, and **only when the public RSS feed shows a new release** (about weekly), or at most every 14 days. It never redistributes the data.  
- The daily feed check is an anonymous conditional GET of a public feed that PGW provides for update notifications.  
- Auto-sync can be switched off, and manual import is always available.  
- **What the licence covers** (owner, 2026-10-25: "only speed camera POI data is licenced", "the POIs in POIs (2).zip are public domain"): the licence is on PGW's **speed-camera** data. Their free extra POI files (tram and metro stops, clean air and low emission zones, level crossings, the congestion charge zone: the `*_PGPSW.ov2` files a user downloads and imports by hand) are public domain. Test data stays **made up** all the same (owner's choice the same day): `Ov2Samples` in `core/src/testFixtures` builds OV2 files with the real files' structure (§5.6 skippers) from invented names and places, and the real zip is only read by a local check through `OV2_POI_ZIP`, never committed. The download's `.bmp` icons are not covered by this and stay out of the repo.  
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
**6.5 Low bridges (owner, 2026-11-01; approved and built the same day)**  
**What** (owner, 2026-11-01: "we are going to add low bridge support, these also come from pocketgps world … you use the same login as for the cameras"; then: separate files in TomTom format like the cameras, alerts only for bridges lower than my vehicle, a height setting in the main settings, the same three alert stages as cameras, downloaded only when I press a button). PocketGPSWorld's POI database has a **Low Bridges** category, every subcategory marked **Premium** (subscriber login). Checked logged in on 2026-11-01: 3,927 UK bridges in **47 subcategories, one per signed height**, "Bridge - 5ft 6in" … "Bridge - 16ft 9in" in 3-inch steps plus "Unknown Height" (77), each labelled with its last-update date and count, e.g. `Bridge - 13ft 6in (2026-02-07 : 191)`.  
**Download** (`PgwClient`, the camera login and session, §6.1 step 2; found with the browser on 2026-11-01, nothing downloaded):  
1. `GET modules.php?name=POIs` (logged in). The download form is `fDownload1`. **The category tree is built by script** (the page's BlueShoes `Bs_Tree`, `myTree.initByArray(a)`), so the categories are read from `a[n]['caption'] = "Low Bridges {…}";` and `a[n]['children'][k]['caption'] = "Bridge - 13ft 6in (…)";` in the page, not from `<input>`s (bench, 2026-11-01: the first parser looked for inputs and found none on the real page). The widget names each checkbox after its caption. It carries a hidden `uid` (the member's number), the country boxes (`C_United_Kingdom=United Kingdom`, checked by default), `System` (a select), `FileType` (`Separate` / `Combined`), `Link` (show the link instead of sending the file) and one **tree checkbox per category and subcategory whose field *name* is its label** (with date and count, so it changes with every update) and whose value is `0` unticked, `1` part-ticked, `2` ticked (the page's BlueShoes `Bs_Checkbox` widget).  
2. `POST modules.php?name=POIs&Download` (form-encoded) with `uid`, `C_United_Kingdom=United Kingdom`, `System=TomTom (OV2)`, `FileType=Separate`, `Link=Link`, the **Low Bridges** category label `=2` and **every subcategory label in its branch** `=2`, all read from the page in step 1 (never hard-coded). Without a ticked label the site answers "Error in selection criteria".  
3. The reply page links `temp/users/<uid>_POIs.zip`: no version in the name. `GET` it to `cacheDir` with the camera download's checks (Content-Type zip, entries present), import, delete.  
4. **Up to date** is judged by the category label's date and count, `Low Bridges {2026-11-01 : 3927}`, kept as the installed version.  
**Import**: the zip holds one OV2 per height and its icon (`Bridge - 13ft 6in.ov2` / `.bmp`). **Every file becomes its own set** (hard rule 9), named from its file, icon from the matching `.bmp` (§5.2a), through the same staging swap as the cameras (§4.4), with a new source type **`PGW_BRIDGE`** (stored as text, no schema change) so a bridge download replaces only bridge sets and a camera sync never touches them. **Never swapped in while navigating** (§6.2). The bridge's **height comes from its set's name**: `(\d+)ft( (\d+)in)?` → centimetres; "Unknown Height" has none. OV2 records have no bearing, so bridges alert from **either direction** (`ANY`; the camera direction rule needs a bearing and doesn't apply).  
**Only bridges lower than the vehicle alert**: a new setting **Vehicle height** in Settings (main settings, "Vehicle"), in the user's units (feet and inches, or metres), **not set by default**. A bridge set alerts when its height is **at or below the vehicle height plus the safety height**, a **slider from 0 to 1 m** under the vehicle height (owner, 2026-11-01: "add a slider to add safety height from 0 to 1m"), default 8 cm (about 3 in), shown in the user's units; an **"Unknown Height"** bridge alerts whenever a vehicle height is set. With no vehicle height, or a taller bridge, the set's markers still show on the car map and nothing is spoken. Worked example, vehicle 13ft (3.96 m) with the default 8 cm: 12ft 9in, 13ft and 13ft 3in alert (13ft 3in ≤ 13ft + 3in); 13ft 6in and taller don't; with 30 cm, 13ft 9in alerts too. Half a centimetre is allowed for rounding, since heights are kept in whole centimetres (`BridgeHeight` in `:core`). Both settings go in the settings backup (§13.4).  
**Alerts**: the **same three stages as cameras** (§11.1): 1st and 2nd counted out from the passing alert by the lead slider, the passing alert 5 s / 50 yd before the bridge. The spoken text uses the existing templates: `{category}` is the set name, so a bridge says "Bridge 13 foot 6 …" with **no new template word** (§7.2 unchanged). Bridge sets get their own default templates (e.g. `{category}, {distance}`); no `{speed}`.  
**Warned on the route preview** (owner, 2026-11-01: "warn on route previews"; Google's routing can't avoid them: `RoutingOptions` in Navigation SDK 8.0.0 has only travel mode and avoid tolls / ferries / highways, no vehicle height, width or weight, so bridges are **warned about, never routed around**). Once the preview's route is set, its geometry (the SDK's route segments, the route Go would use) is checked against the bridges that alert for the vehicle by the same rule as the alerts (§6.5 above; enabled sets only). A bridge **within 30 m of the route** counts (`RouteBridges` in `:core`, pure and tested). The route's row then carries a second line with **how many, how far to the first along the route, and the lowest** (owner, 2026-11-01: "when there is a low bridge on route say the distance", "and the count of them"): **"Low bridge 6ft 3in in 3.2 mi"** or **"3 low bridges, first in 3.2 mi, lowest 6ft 3in"** (the user's units; distance as the car's other rows, yards under 0.2 mi; no height when none is known: "Low bridge in 3.2 mi"), in place of the queue line. The distance is measured along the route's geometry from its start (the car, for a route being driven) to the point on the route nearest the first bridge; it is worked out again when the driver picks the other route (§8.3a), and shown for the selected route only, since only its geometry is known. With no vehicle height nothing is checked. Like the alerts it may flag a bridge the route only crosses *over* (the road above, §6.5 "Known limitation"). Nothing is spoken; the alerts still come on the drive. **A reroute is checked too** (owner, 2026-11-01: "a reroute should also cause this check"): while guiding, every SDK route change (a reroute, the energy-efficient re-ask, a new route set over guidance) runs the same check on the new route (`RoutePreviewScreen.routeBridges`, shared with the preview). When its result differs from what was last shown for this guidance, and finds bridges, the car shows a toast **"Rerouted. Low bridge 6ft 3in in 3.2 mi"** and says it once in words (**"Rerouted. 3 low bridges, the first in 3 miles, lowest 6 feet 3 inches"**, distance as the alerts speak it, §7.2; voice on and not muted; the speech queue's ordinary priority, so camera alerts still go first). "Differs" compares the count and the lowest height, not the distance, which shrinks as the car drives. The result at Go is taken as already shown (the preview showed it), so starting guidance says nothing; a reroute that leaves the same bridges says nothing either.  
**Phone app** (owner, 2026-11-01: "I see no bridges tab or setting to set the height or in settings to force redownload"): a **Bridges** tab of its own (POIs · Cameras · Bridges · Reports · Settings) showing the installed version (the site's `{date : count}`), when it was downloaded and the last result, a **Download low bridges** button (skips with "Already up to date" when the site's version equals the installed one) and the bridge sets with their switches, as on the other tabs. **Settings** has the **Vehicle height** (section "Vehicle") and, in the PocketGPSWorld section, **Force re-download low bridges** (downloads whatever the version). Both are refused while navigating, with the reason shown, and use the camera login; with no login they say so. No automatic or scheduled download (owner's choice). The download runs as a one-off `PgwBridgeWorker` (WorkManager, any network), never at the same time as itself.  
**Licence**: Premium PGW data, handled exactly like the cameras (§6.4): the member's own login, private storage only, no export, no Android backup, never in the repo, tests or fixtures (hard rule 6); tests use made-up OV2 files named like the real ones.  
**Known limitation**: a bridge's point is also where the road *above* crosses it; in free drive a car on the upper road passes over the point and could be alerted. With a route the route match (§11 step 4) keeps it to the road being driven. Only vehicles at least as tall as a bridge hear anything, so this is rare; noted for the first drives.  
  
---  
**7. Icons and alert templates**  
**7.1 Icons**  
- **Built-in pack** (vector drawables, as built in `IconRepository.BUILTIN`): `camera_fixed`, `camera_mobile`, `camera_average`, `camera_redlight`, `camera_redlight_speed`, `camera_pending` (drawn by the camera vector set below since 2026-10-25), `pin`, `hazard`, `school`, `fuel`, `ev`, `star`. (The designed `camera_variable`, `ev_charge`, `parking`, `toilet` and coloured pins were not built.)  
- **Camera icons, our own vector set** (owner, 2026-10-25: "redraw them as clean svg's"; the owner chose an original set over copying the download's bitmaps, because those are © GerryC and PocketGPSWorld artwork never enters the repo, hard rule 6). Every camera marker is drawn from vectors at the size it is shown, so it stays sharp on any car screen:  
  - **Sources**: `art/icons/*.svg` are the source of truth, original drawings on a 24-unit grid, one colour, made for this app. `tools/camera_icons.py` turns each into an Android vector drawable (`res/drawable/ic_cam_glyph_<type>.xml`) and writes preview SVGs of every type and limit to `art/icons/preview/` for review. Nothing is traced from or based on the PocketGPSWorld icons.  
  - **Types and glyphs**: fixed (Gatso, Monitron, Truvelo: the UK speed-camera sign, below), mobile (**the sign's camera on a tripod**, black on a white tab; owner 2026-10-25: "mobile camera icon uses the fix camera icon on a tripod"), average speed (SPECS: the same sign on a yellow panel, owner 2026-10-25: "specs should have the same icon with white background replaced with Yellow"), red light (**a traffic light with red, amber and green lamps**, black housing on a white tab, owner 2026-10-25: "redlight camera should contain traffic light with the red light on", then "the standard for redlight looks like" the download's red-light bitmap: the common traffic-light picture, drawn here ourselves, never traced from that bitmap, hard rule 6; the lamps are the glyphs' only other colours, red `#E53935`, amber `#FDD835`, green `#43A047`, drawn by the painter in the holes the glyph leaves for them), red light + speed (a traffic light with a camera, its three lamps coloured the same way, on its red tab), pending mobile site (**the mobile glyph in grey `#757575` on a white tab**; owner 2026-10-25: "the possible mobile is the same as mobile just grey on white"). An iGO type code, an OV2 type name or our own built-in id picks the type, as `IconRepository.pgwIconFor` does today.  
  - **Anatomy** (48-unit box): a UK speed-limit roundel (white disc, red ring) carrying the limit in bold condensed digits, and a rounded type tab at the bottom right in the type's colour with its glyph: fixed **the UK speed-camera sign** (owner, 2026-10-25: "the fix camera SVG should have this in the bottom corner", with a picture of the sign, TSRGD diagram 880: a black camera on a white panel inside a black rounded frame; redrawn here as our own vector, Crown-copyright sign designs being usable under the Open Government Licence; it fills the whole tab, the tab white under it), mobile blue `#1565C0`, average the same sign on a yellow `#F2B705` panel, red light white (the black traffic light on it), red light + speed red `#C62828`, pending grey `#757575`, all with white glyphs and a white edge. A **temporary** (roadworks, OV2 `t` prefix) camera's tab is orange `#EF6C00`.  
  - **Red light cameras have no roundel** (owner, 2026-10-25: "the redlight camera Icon should not have a circle it should just be the icon of the traffic light"): the icon is the traffic light alone, its black housing and three lamps filling the icon, on a white rounded backing (orange when temporary) so it shows on the night map; no limit is drawn. Red light **and speed** cameras keep the roundel and limit.  
  - **The limit is always shown** on every other camera (owner, 2026-10-25: "you will always have a speed if not it will be \* replacing the speed"): the POI's own limit in the display units; else the file's "var" → "VAR" (a variable limit is a known limit); else **"\*"** in the number's place, for a "tba" file and any camera with no limit known. Every camera icon is the roundel with its type tab; there is no glyph-only layout. The limit is part of the camera icon, not a corner badge, so the rule below ("a camera is drawn with its icon alone") still holds.  
  - **Default and choice**: our vector icons are the default for every camera set, including PocketGPSWorld sets that came with their own bitmaps. Settings → Car screen → **Camera icons**: "AutoNavAlerts" (default) or "From the download" brings back the supplied bitmaps (`user:pgw_<stem>`, unchanged on disk and refreshed by every sync as before). A set whose icon the user picked keeps it either way. The setting is in the settings backup (`cameraIcons`).  
  - The same drawing is used for the map marker, the car alert icon, list rows and the phone's set list and icon picker. The direction arrow under a camera (§8.1) is unchanged.  
- **User icons**: a bitmap image (PNG, BMP, JPEG, anything `BitmapFactory` decodes; SVG is not supported as built) picked through the Storage Access Framework or found in a POI zip. It's scaled to 256 px wide, saved under `filesDir/icons/` and its id is `user:<uuid>`.  
- **Rendering**: `IconRepository` makes and caches two bitmaps per icon:  
  - **map marker**: 48 dp. **A camera is drawn with its icon alone, never with a speed-limit badge**, at the usual icon size (80% of the marker: drawn larger, at 95%, it covered the head of the flat direction arrow under it on the tilted map, which hard rule 1 needs; bench, 2026-10-23, owner: "speed camera have lost the directional maker"): the PocketGPSWorld download icon (`user:pgw_…`, which shows the limit itself) or, where there's none, the built-in camera icon (`builtin:camera_…`, e.g. My reports) (owner, 2026-10-23: "only use the large icon if 2 icons are presented for a POI", "am getting the icon and a little speed limit in the bottom corner on the map icon", "would prefer you to use the supplied icon only for the camera POIs"). Other POIs with a speed limit get the badge (red circle with the number), cached per (icon, speed). `IconRepository.isCameraIcon` decides.  
  - **CarIcon**: 64 dp, for alerts, list rows and the notification.  
  - **Phone list rows** (the POIs tab's sets and the Cameras tab's camera groups): **64 dp square**, drawn at that size in pixels so they stay sharp (owner, 2026-10-25: "POI icons in the menu should be 64px square", then 64 dp when asked; was 40 dp from a 96 px bitmap).  
- Cache: an LRU of 96 bitmaps (as built).  
**7.2 Template placeholders**  
  
|  |  |  
| - | - |  
| **Placeholder** |  **Value** |  
| `{category}` |  Category name, or the set name if the POI has no category |  
| `{speed}` |  Speed limit converted to the user's units (number only) |  
| `{units}` |  On screen "mph" / "km/h"; spoken "miles per hour" / "kilometres per hour" (as built, `AlertTemplateRenderer`) |  
| `{distance}` |  Distance spoken in the user's units, rounded: "400 yards", "a quarter of a mile", "300 metres" |  
| `{direction}` |  "ahead" / "on your left" / "on your right", from the bearing to the POI relative to your heading |  
  
   
- **Rendering rules**:  
  - When a placeholder's value is missing, any sentence piece that depends on it is dropped. For example `"{category} ahead, {speed} limit"` with no speed becomes "Fixed camera ahead".  
  - Blank spaces and commas left behind are tidied up.  
- Each POI has three alert templates, one per stage (§11.1):  
  - **1st**: `{category} ahead, {speed} limit`  
  - **2nd**: `{category}, {distance}`  
  - **Passing** (5 s ahead, ≥ 50 yd): `{category} now`  
- Zone enter/leave/over have their own templates: "Entering average speed zone, {speed} limit", "Leaving average speed zone" and "Average speed zone, {speed} limit, you are over the limit". {speed} is the zone's limit (§11 step 8).  
- The display text and the spoken text come from the same template. Display uses short units ("30 mph") and speech uses full words.  
  
---  
**8. Car UI**  
All screens use **NavigationTemplate-family** templates, so the map always stays on screen and split-screen with media keeps working.  
  
|  |  |  |  
| - | - | - |  
| **Screen** |  **Template** |  **Content** |  
| Home / free-drive |  `NavigationTemplate` (no RoutingInfo) |  Map, speed panel (§8.4), the map buttons. No message card for the next camera: the alert banner (§12.1) is the only alert surface on the map (one element per job, the hard rule below; 2026-10-13) |  
| Search |  `SearchTemplate` |  Places autocomplete (debounced 300 ms, biased to your location); favourites and recents (including Google Maps imports) when the box is empty (§8.2). **Voice** (2026-10-12): the host delivers spoken input through `onSearchSubmitted` (Assistant's "navigate to …" arrives as the navigate intent, §9.1); both paths are handled and logged to `debug-nav` (`Search textChanged/submitted/voice len=`, `Places textSearch n= ms= status=`, `NavigateIntent`). `submit()` shows "Searching…", then the results or "No results for …", never a silent empty list; a contacts-only submit searches contacts and Places |  
| Recents |  `ListTemplate` (as built; designed as `PlaceListNavigationTemplate` with markers) |  Recents and favourites as name and address rows; delete action on each row, plus Clear all (§8.2) |  
| Place detail |  `MessageTemplate` (as built, older hosts only; designed as `MapWithContentTemplate` / `PaneTemplate`) |  Navigate · Remove from recents (Favourite: designed, not built) |  
| Contacts |  `ListTemplate` (`ContactsScreen`) |  Contacts with a postal address to pick from, recently used first; one row per contact ("Home · 12 High St", with the known distance); a last "Search contacts…" row opens the typed search (§8.3) |  
| Results |  rows of the `SearchTemplate` (as built; a separate `PlaceListNavigationTemplate` with map markers was designed, not built) |  Up to 6 places with their address |  
| Route preview |  `RoutePreviewNavigationTemplate` |  Up to 3 alternative routes (ETA, distance, traffic delay); "Go". **Back** clears the destination (`abandonPreview()`) (2026-10-12; before, the route stayed drawn with no Stop action), also while the route is still loading: a route the SDK finishes after Back is cleared, never left drawn (code review, 2026-10-23). **A preview while guiding** (owner, 2026-10-13): the new destination's route is drawn in place of the guided one; **Go** switches guidance to it; **Back** re-routes to the destination being guided (its route token when it had one, else the SDK's route with the tolls option), restores its route choices and note, and logs `preview abandoned (restored guided route)`. Before, Back left the preview's route as the live one. **Go** first remembers the destination in Recents from the app scope (`NonCancellable`, awaited before the screen pops: a `lifecycleScope` insert was cancelled by `popToRoot()`, so Recents stayed empty after a real drive, 2026-10-12; logged `Places remember "<title>"`); Search and Recents reload their lists on resume |  
| Navigating |  `NavigationTemplate` + `RoutingInfo` + `TravelEstimate` |  Maneuver icon, distance, road, lanes, next step; ETA, remaining time and distance |  
| Arrival |  `CarToast` |  **Arrival ends guidance at once** (owner, 2026-10-13): on the final destination's arrival event, while guiding, `stopGuidance(ARRIVED)` runs and a toast says "You have arrived at |  
  
   
