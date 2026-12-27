# Changelog

All notable changes to AutoNavAlerts will be documented in this file.

## [Unreleased]

### 2026-12-27

- **Version:** 0.1.0-2026-12-27, versionCode 6
- **AI Integration:** Qwen3.5 4B (local NPU) added alongside Claude for code review and testing
- **Navigation SDK:** Upgraded to 8.2.0 (Car App Library 1.8.0)
- **Deprecation Fix:** Replaced `FollowMyLocationOptions` with new `setOnFollowMyLocationCallback` API
- **PGW Data Handling:** Qwen3.5 4B verified all PocketGPSWorld data paths comply with DESIGN.md rules
- **Alert Timing:** Final alert now 5s before camera (≥50 yd minimum)
- **Car Self-Centre:** Hard rule implemented - car centres itself regardless of Android Auto reports
- **Screen Sizes:** Tested on 800×480 (MG), 1080p (MG), and 1280×720
- **Units:** km/h support added (camera reports save real mph)
- **POI Layers:** Parked-only by default (opens when parked)
- **Light/Dark Mode:** UI elements follow host theme from first load

### 2026-12-26

- **Version:** versionCode 6 (pre-release)
- **Alert Timing:** 5s passing alert implemented (was 3s/20yd)
- **Alerts in Turn:** Cards follow voice; passing alert cuts in when less important being spoken
- **Right-Hand Drive:** Default orientation; bench tested on MG (10", 1920×720) and 1080p
- **Map Zoom:** Start at 16 (was 17), cap at 17.5 (traffic visible at 17.5)
- **Speed Panel:** Always shows limit next to speed; grey dot for unknown limits
- **Car Position:** Centred on map middle, free drive and guidance
- **Speed Limit Download:** Full UK download (29 MB, 1.3M roads) via Geofabrik

### 2026-12-24

- **Version:** versionCode 5
- **Alerts One-After-Another:** Cards follow voice; PASSING cuts in when less important spoken
- **Car Self-Centre:** Implemented (DESIGN §8); car in middle of map in all scenarios
- **SDK 8.2 Port:** Navigation SDK 8.0.0 → 8.2.0; Places 6.0.2 → 6.1.0
- **arm64-v8a Only:** Release and debug builds arm64-only (25.1 MB vs 58.7 MB)
- **Five-Row Menu:** More menu reduced from 10+ to 5 rows
- **B8 Fixed:** More → Alerts crash fixed
- **B14 Fixed:** ListScreensTest flake fixed
- **Map FPS:** Optimised to 20fps (was 60fps, 57% CPU)

### 2026-11-01

- **Version:** 0.1.0-2026-11-01, versionCode 3
- **Route Ready:** Guidance starts only on `RouteStatus.OK`
- **Follow Watchdog:** SDK location events logged; padding sent only on change
- **3 vCPUs:** Emulator raised to 3 cores (was 2, caused saturation)
- **Google Issue #578578614:** Repro for follow zoom/traffic at zoom 18
- **Drive Route:** `drive.py --route app` uses app's route, not OSRM
- **Limit Announcements:** Kept on map (chevron), removed marker
- **Low Bridges:** Built and tested (not yet downloaded)
- **Vehicle Height Save:** Now always pressable with feedback

### 2026-10-27

- **Version:** versionCode 2
- **Alert Timing:** 3s passing alert, ≥50 yd (was 1s/20yd)
- **Two Alerts:** One after another, most important first
- **Contact Addresses:** Drive to contact postal addresses (optional READ_CONTACTS)
- **Route Preview:** Green tick, traffic info, projected queue
- **Home/Work:** Removed (Google API not working)
- **Route Options:** Avoid tolls (default on), Energy-efficient (EV)
- **GPS Rate:** Phone rate (never forced)
- **OSM Speed Limits:** Downloaded via Geofabrik (29 MB)

### 2026-10-25

- **Version:** versionCode 1 (debug), Play route planned
- **Reuse Pass:** 7.2% code reduction (11,816 → 10,971 lines)
- **Test Tier:** Achieved test parity (11,823 test lines vs 10,971 prod lines)
- **Robolectric:** Added test tier (SDK 36, 36 vCPUs)
- **Icons:** Camera icons fixed (icon only, no limit badge)
- **Free Drive:** Road-ahead check for mobile sites
- **Limit Changes:** Joins at forks (20-40m gaps)
- **Pending Mobile Sites:** Now alert by default

### 2026-10-24

- **Version:** versionCode 1 (Play route setup)
- **Play Route:** Developer account created, shared key uploaded
- **Maps Key:** Users must create their own via Google Cloud
- **Signing Key:** Shared key in private repo (SHA-1: 6C:48:A1:E5...)
- **Application ID:** Changed to `uk.damiendye.autonav`
- **Easy Read:** Reader-facing docs rewritten
- **DESIGN Update:** Section 3 regenerated from source tree
- **Source Comments:** Added KDoc/inline comments (90 files, +3,100 lines)
- **Voice:** Changed to "We speak directions" (SDK silent)

### 2026-10-25 (Evening)

- **Reuse Pass:** 50% code reduction achieved
- **Test Equivalence:** Fixed test arithmetic, added seams tests
- **Unreachable Code:** Removed incident reporting, PlacesSearch.setKind, etc.
- **More Screen:** Fixed template crash on build
- **Banner Text:** Fixed px-to-dp conversion
- **Contacts:** Allow contacts button, address geocaching

### 2026-10-24 (Afternoon)

- **Voice Decision:** "We speak directions" (SDK silent)
- **Car Screen:** Host cards hidden (Google's X only)
- **One Cancel:** Our Stop X under turn card (not Google's X)
- **GPS Rate:** Phone rate, never forced (1 Hz request)
- **Emulator:** 3 vCPUs, selinuxuser_execheap on
- **Maps Key:** User must create own via Google Cloud

### 2026-10-23

- **Voice Implementation:** `DirectionsSpeaker` via `NavTts`
- **Limit Marker:** Light-grey squares on map (removed chevron)
- **Route Matcher:** Fixed U-turn bug (car pinned to wrong leg)
- **Bench:** Verified with DHU screenshots
- **Google Look:** Turn card teal, speed pill white, buttons right-side

### 2026-10-13

- **Phase II:** Guidance/Map/Session/Screens (Agent D)
- **Phase II:** Location/Alerts/Speech/Markers (Agent E)
- **Contracts:** Public APIs unchanged (AlertCoordinator, PoiMarkerLayer, etc.)
- **Guidance Start:** Only on `RouteStatus.OK`
- **Location Source:** `AdaptiveLocationSource` (phone rate)
- **Alert Dispatch:** Verdict-driven, direction hard rule
- **Speech Scheduler:** Watchdog, language fallback
- **Markers:** Verdict-driven emphasis, WRONG_DIRECTION dimmed
- **List Screens:** Live GPS row, Alerts row, Recents reload

### Earlier Sessions

- **Session 1-4:** Foundation, importers, basic alerts
- **Session 5-8:** Car UI, speed panel, map buttons
- **Session 9-12:** Code reduction, test parity
- **Session 13-15:** Deprecation review, PGW audit

---

*This changelog is maintained by Qwen3.5 4B (NPU) and Claude. All technical decisions have been reviewed and approved.*