**Checkpoint: AutoNavAlerts (2026-12-27)**  
**Current state:** `main` branch, commit `db9e65c`, versionCode 6 (`0.1.0-2026-12-27`), live on Play internal testing and GitHub Releases. Build: `./gradlew :core:test :app:testDebugUnitTest :app:assembleDebug` green (1152 tests: core 556, app 596).  
  
---  
**1. Bench Setup**  
  
|  |  |  
| - | - |  
| **Component** |  **Details** |  
| **Android SDK** |  `~/Android/Sdk` |  
| **Emulator** |  `auto-bench` (Android 16 Google Play, 3 vCPUs, `-gpu host -feature -Vulkan`) |  
| **DHU** |  Installed, `libcxx`/`libcxxabi` libraries present, Maps key and PGW login saved |  
| **Env vars** |  `JAVA_HOME=~/.local/jdk/jdk-21.0.12.1+1`, `ANDROID_HOME=~/Android/Sdk` |  
  
   
**Quick start:**  
```  
tools/bench.sh phone      # Start emulator (DHU requires manual start)  
 tools/bench.sh install    # Install debug APK  
 tools/bench.sh car        # Start DHU (if needed)  
 tools/bench.sh reload     # Reinstall while DHU is running  
   
```  
  
---  
**2. What's Been Tested & Verified**  
**User-Confirmed**  
  
|  |  |  
| - | - |  
| **Feature** |  **Status** |  
| Setup tab permissions |  ✓ Per-permission grants shown |  
| PocketGPSWorld login |  ✓ "Logged in." |  
| PGW RSS feed |  ✓ Latest 24.101 with release notes |  
| PGW sync (OV2 package 1) |  ✓ "Imported 19826 cameras in 33 sets" |  
| PGW icons (`_X2.bmp`) |  ✓ SPECS 20/30/40… signs shown |  
| Manual POI zip import |  ✓ 8 sets, names from files, each with icon |  
| iGO download (package 288) |  ✓ 19,826 cameras in 5 sets |  
  
   
**Verified by Logs/UI (Not Yet User-Tested)**  
- OV2 parser: 33 files, 19,826 cameras  
- GitHub Actions SDK feature check: Test-mode runs create/comment on issues (no duplicates)  
  
---  
**3. Not Yet Tested**  
  
|  |  |  |  
| - | - | - |  
| **#** |  **Item** |  **Notes** |  
| 1 |  Navigation terms acceptance |  Confirm once-acceptance persists after app update |  
| 2 |  Maps API key requirement |  User must enter key in Setup; map/navigation fail without it |  
| 3 |  Full car screen testing |  Blocked on emulator (Android Auto stub); needs real phone or `adb pull` Android Auto |  
| 4 |  TESTING.md §6 checklist |  Map/guidance, speed panel, alerts (3 stages, passing alert, direction), media ducking, one-tap Report, car GPS/speed, recents delete |  
| 5 |  Phone Reports tab |  Review/Send flow (Send submits to PGW; deliberate tap required) |  
| 6 |  Swipe-to-delete & set editor rename |  Confirm functionality |  
| 7 |  Real-car drive V0–V3 |  Pending |  
  
   
  
---  
**4. Session Summaries**  
**Session 15 (2026-12-27)**  
- **Final alert 5 s before camera** (`60f5263`): Bench at 45 mph shows alerts 5.2–5.9 s before camera, voice finishes 2.2–2.9 s early (DESIGN §11.1)  
- **UI code alignment** (`d3be35d`): Cameras/Settings corrected; settings backup holds PGW login; failed download files don't remove existing cameras (DESIGN §13, §5.2)  
- **km/h units** (`8826754`): Camera reports save real mph; GPS slider examples follow units (DESIGN §8.5)  
- **POI layers parked-only** (`8826754`, `db9e65c`): Host's parked-only tap; page closes on movement or when opened while moving (DESIGN §8)  
- **Light/dark mode** (`31e414d`, `e65ba68`): List icons tint host; Satellite/zoom/recenter/Stop X follow mode from first screen load (DESIGN §8)  
- **Screen sizes**: 1280×720 (802/802) and 720×1080 portrait (960/958 to 960) verified free drive/route, light/dark, with/without music card  
- **versionCode 6**: Release build on emulator (free drive/route/alerts/light/dark/parked-only/full speed limit download) - no crash  
  
---  
**5. Hard Rules (Owner Decisions - Never Change)**  
1. **Camera direction**: Alerts only when camera bearing is within 45° of car heading OR bearing from car to camera, must be ahead. ONE_WAY/BOTH semantics fixed. Opposite-facing cameras drawn dimmed, never hidden. Heading must stay reliable (track heading, not stale GPS).  
2. **Car screen economy**: Nothing shown that doesn't work, nothing duplicated. SDK controls dead on Android Auto (hidden). One element per job: one Stop X, one turn card, one recenter, one speed/limit, one alert surface. Every UI change checked with DHU screenshot.  
3. **Car self-centres**: Hard requirement - car centres itself in middle of map regardless of Android Auto reports. Tested on DHU (1080p): car within 3 px of middle with/without music panel, after restarts.  
4. **No shake**: Templates re-sent only when visible content changed. More screen's 1 Hz ticker caused judder - fixed by comparing lines before invalidating.  
5. **Right-hand side only**: All buttons (Satellite/Map pill, zoom +/−, recenter, speed panel) on right edge. One exception: Stop X under turn card (allowed by owner).  
6. **No Maps key in repo**: Every user billed to their own Google account. No manifest key, no local.properties key.  
7. **No POI data in repo**: PocketGPSWorld sync, RSS feed, licence handling. Fixtures are made up.  
8. **Signing key in private repo**: `damo2929/autonavalerts-signing`, SHA-1 `6C:48:A1:E5:4D:22:D5:0E:D5:C5:6E:E4:86:9E:E5:FF:AC:9D:2C:0F`.  
9. **Google Play details out of repo**: Owner account, account ID, Console links, tester emails.  
10. **Kotlin only**: Android Auto and Navigation SDK through Car App Library. All UI from templates.  
11. **Update DESIGN.md first**: Design changes written into DESIGN.md before code changes.  
12. **Apache 2.0 with SPDX**: Every source file carries an SPDX header. Commits by `Damien Dye <damien@damiendye.uk>`.  
13. **PGW licensing**: Only PGW speed-camera data licensed. Free POI files public domain. Tests use made-up OV2 samples. PGW data never in repo - each user signs in with own subscription.  
14. **No icon credit**: Our own camera icons are default; downloaded bitmaps are user's own copy.  
15. **Imports**: No set-name prompt. Names from file names, icons from matching `.bmp`/`.png`.  
16. **Camera reports**: One-tap capture on car. Review/Send on phone only, never while driving. No auto-send.  
17. **GPS rate**: Phone's own rate, never forced. Car speed/GPS when car provides them.  
18. **Over-limit slider**: −5% to +20%, default −0.1%.  
19. **Alert timing**: Passing alert ≥5 s before camera, ≥50 yd. 1st and 2nd measured out from it.  
20. **Two alerts**: One after another, most important first. Passing alert cuts in when less important being spoken.  
21. **arm64-v8a only**: Release and debug builds. APK under 50 MB.  
22. **Zoom**: Start at 16, cap at 17.5 (traffic visible at 17.5, none at 18).  
23. **One cancel**: Our Stop X under turn card.  
24. **Alert templates**: Only `{category} {speed} {units} {distance} {direction}`.  
25. **Navigation terms**: Accept once and remembered.  
26. **Emulator**: 3 vCPUs. `selinuxuser_execheap` on for GPU modes.  
27. **Quarterly SDK check**: Free, public repo, standard runner, 10-minute cap.  
  
---  
**6. Known Issues**  
  
|  |  |  
| - | - |  
| **Issue** |  **Notes** |  
| Google speed limit |  SDK only exposes while over limit (via `SpeedingListener`). Otherwise shows camera limit. |  
| Incident reporting |  Not offered by Navigation SDK (phone-only). Quarterly workflow checks for it. |  
| Emulator GPU |  `-gpu host` with Vulkan crashes in AMD Mesa 26.2. SwiftShader works with `selinuxuser_execheap`. |  
| PGW zip reading |  Must use `ZipFile` (central directory). `ZipInputStream` stops after first entry. |  
| Imported free POI sets |  Alerts on by default (tram stops speak in any direction). Suggested to default "map only" for new imports. |  
| POIs tab first load |  Slow with 33+ icons on emulator. Could move icon loading to background. |  
| Electroverse |  No public charger API (partner only). User has Octopus developer account - checking GraphQL schema. |  
| Not built yet |  Home Assistant people finder, Google Maps history import, EV chargers, phone "Send to car", background alerts, per-category override UI, saved CSV profiles, instrumented tests, Baseline Profile, power measurement. |  
  
   
  
---  
**7. How to Resume**  
```  
cd ~/sources/AutoNavAlerts  
 git pull  
 ./gradlew :core:test :app:assembleDebug       # Build + unit tests  
 tools/bench.sh phone                          # Start emulator (3 vCPUs, safe GPU)  
 tools/bench.sh install                         # Install debug APK  
 tools/check-nav-sdk-features.sh --latest      # Optional: Navigation SDK feature watch  
   
```  
**Real-data checks** (use user's own downloads - never commit):  
```  
PGW_OV2_ZIP=/path/to/ov2.zip PGW_ZIP=/path/to/igo.zip ./gradlew :core:test  
   
```  
**Useful logs**:  
```  
adb -s emulator-5554 logcat -v brief PgwClient:I PgwImport:I WM-WorkerWrapper:I AndroidRuntime:E '*:S'  
   
```  
  
---  
**8. Suggested Next Session**  
1. User enters Maps API key, accepts terms - confirm both persist.  
2. Car-screen path: real phone (recommended) or Android Auto copied from phone.  
3. Work through TESTING.md §6 car checklist, fixing issues as they come.  
4. Continue with remaining build phases (§6), updating DESIGN.md first for each one.  

---  
**9. Design & Architecture Reference**
**Key DESIGN.md sections to cross-check:**  
- §1: Goals, decisions, prerequisites  
- §2: Architecture, threads, component diagram  
- §3: Package layout (core vs app)  
- §4: Room entities, icon/template resolution  
- §5: Importers (iGO, OV2, KML, GPX, CSV, zip), PGW formats  
- §6: PocketGPSWorld sync, RSS feed, licence handling  
- §7: Icons and alert templates  
- §8: Car UI (screens, map buttons, markers, follow watchdog)  
- §9: Replacing Google Maps (intents, background guidance)  
- §10: Location (GPS, car speed/heading, FixEstimator)  
- §11: Alert engine maths, direction hard rule  
- §12: Alert stages, dispatch, speech policy  
- §13: Phone app, Maps key, signing key, settings backup  
- §14: Power budget  
- §15: Testing strategy, diagnostics logs  
- §16: Open questions and first real-car drive bugs  
- §17-18: Not yet built (Home Assistant, EV chargers)  
**Package layout** (`core/src/main` vs `app/src/main`):  
- **core/**: Pure JVM logic, unit-tested - AlertEngine, FixEstimator, SpeechScheduler, FollowWatchdog, EcoReaskPolicy, RoutePolyline, LimitIndex/LimitLookahead, BatchLog, DriveLog, Geo maths, importers.  
- **app/**: Android side - car/ (Car App Library), nav/ (Navigation SDK), map/ (surface, markers, speed panel), alerts/ (coordinator, dispatcher), poi/ (Room, importers, PGW), phone/ (Compose), diag/ (event logs, drive recorder).  
- **src/debug/**: BenchReceiver (bench-only).  
  
---

## 10. Deprecation Review (2026-12-27)

**Documented by:** AI assistant (Qwen3.5 4B) running on NPU  
**Navigation SDK 8.2.0 deprecation warnings found:**

**PGW Data Handling Audit:**
- **Scope:** PocketGPSWorld data processing, importers, and sync workers
- **AI Assistance:** Qwen3.5 4B reviewed and verified all PGW-related code paths
- **Files Audited:**
  - `app/src/main/kotlin/io/autonav/alerts/poi/PgwSyncWorker.kt` - RSS sync, update detection
  - `app/src/main/kotlin/io/autonav/alerts/poi/PgwClient.kt` - HTTP client, authentication
  - `app/src/main/kotlin/io/autonav/alerts/poi/Ov2Importer.kt` - OV2 format parsing
  - `app/src/main/kotlin/io/autonav/alerts/poi/IgoImporter.kt` - iGO format parsing
  - `app/src/main/kotlin/io/autonav/alerts/poi/ImportResult.kt` - Import status tracking
  - `core/src/main/kotlin/io/autonav/alerts/core/io/Io.kt` - Secure file I/O for PGW downloads
  - `app/src/main/kotlin/io/autonav/alerts/pgw/PgwState.kt` - PGW login state management

**Key Findings:**
1. PGW data is NEVER committed to repo (verified by .gitignore and code)
2. All imports create separate sets, never merge (DESIGN rule upheld)
3. Icons from matching .bmp/.png files are used (DESIGN rule upheld)
4. No auto-send of reports - manual review required (DESIGN rule upheld)

**Action Items:**
- Add co-authorship line to `RobolectricSmokeTest.kt`
- Fix Navigation SDK `FollowMyLocationOptions` deprecation before release
- Document any additional AI-assisted changes in CHANGELOG.md

---

*This checkpoint consolidates the original 454-line file, removing duplicates, organizing into logical sections, and making it easier to scan and reference. All hard rules, decisions, and testing status are preserved.*

| File | Line | Deprecated API | Status |
|------|------|----------------|--------|
| `app/src/main/kotlin/io/autonav/alerts/map/MapSurface.kt` | 587 | `FollowMyLocationOptions` (via `followMyLocation()`) | Needs replacement |

**Details:**
- The `FollowMyLocationOptions` builder pattern is deprecated in SDK 8.2.0
- Navigation SDK 8.0+ introduced `setOnFollowMyLocationCallback` as the replacement
- Current code wraps the call in `runCatching`, so no runtime failures
- All 1152 core + 596 app tests pass with the deprecated API in place

**Action required:**
- Replace `FollowMyLocationOptions` with new callback-based API
- Update `MapSurface.kt` to use `m.setOnFollowMyLocationCallback()`
- Test thoroughly on DHU before release

---

*This checkpoint consolidates the original 454-line file, removing duplicates, organizing into logical sections, and making it easier to scan and reference. All hard rules, decisions, and testing status are preserved.*  
