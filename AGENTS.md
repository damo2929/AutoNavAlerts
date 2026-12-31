# AGENTS.md — how to work in this repo

This file is for AI agents and anyone else picking the project up cold. It says where the information lives and what you must check before and after changing anything.

## 1. Read in this order

| Read | Why | When |
|---|---|---|
| [CHECKPOINT.md](CHECKPOINT.md) | Where the work stands right now: last commit, what's tested, what's in flight, the bench state, and the owner's standing rules (§5) | **Always first** when resuming |
| [DESIGN.md](DESIGN.md) | **The source of truth.** Every behaviour, rule, data format, threshold and decision. Nothing is built that isn't designed here first | Before any change; again before you commit |
| [TESTING.md](TESTING.md) | The bench: Desktop Head Unit, emulator, `tools/drive.py`, scenarios, the debug broadcast hooks, the full checklist (§6) and the real-car protocol (§6.12) | Before testing or claiming something works |
| [docs/SETTINGS.md](docs/SETTINGS.md) | Every user-facing setting explained | When touching settings, the phone UI or the backup file |
| [docs/INSTALLATION.md](docs/INSTALLATION.md) | The tester's guide: the Play internal-testing link (the adb route only for developers), phone setup, Android Auto, the car, sending logs | When the install, setup or Android Auto steps change, or a tester reports a setup problem |
| [docs/MANUAL.md](docs/MANUAL.md) | Every main screen in pictures, for the user. Pictures only with made-up cameras and bridges | When a screen changes: take its picture again |
| [docs/PRIVACY.md](docs/PRIVACY.md) | The privacy policy, which Google Play links to: what the app reads and who gets it. A promise to users, so it must stay true | When a permission, a server, a log or anything sent off the phone changes |
| [README.md](README.md) | The public overview, build steps, licensing | For orientation and when user-facing behaviour changes |
| [CHANGELOG.md](CHANGELOG.md) | What changed for the user, by day, with the DESIGN.md section for each | When reporting a change; add a line for anything the user will notice |
| [ISSUES.md](ISSUES.md) | Outstanding bugs, decisions waiting on the owner, what isn't verified yet, what isn't built | When picking the next thing up, and to move an item out when it's done |

Do not rely on a summary of these files from memory or from an earlier session. The design changes on most working days and the dated amendments ("owner, 2026-10-12") override older text in the same section.

## 2. Finding things

**By topic in DESIGN.md** (section numbers are stable; search for `## N.` or `### N.N`):

| Topic | Section |
|---|---|
| Goals, decisions table, prerequisites | §1 |
| Architecture, threads, process model; the component diagram and the fix-to-speech sequence | §2 |
| Package layout: which class does what, `:core` vs `:app` (regenerated from the source tree; keep it in step when adding or renaming a class) | §3 |
| Room entities, icon/template resolution, grid cells, staging swap | §4 |
| Importers (OV2, KML, GPX, CSV, zip) and the PGW file formats | §5 |
| PocketGPSWorld sync, RSS feed, licence handling | §6 |
| Icons and alert templates | §7 |
| Car UI: screens, action strip, map buttons, markers, contacts, speed panel, camera reports | §8 |
| Being the navigation app: intents, background guidance, `stopGuidance` | §9 |
| Location: GPS at the phone's own rate, car speed/GPS, `FixEstimator` heading and speed | §10 |
| **Alert engine maths and the direction hard rule** | §11 |
| Alert stages and their defaults | §11.1 |
| Alert dispatch, banner, notification, speech policy, cluster | §12 |
| Phone app, signing key and Google Play, settings backup | §13 |
| Power budget | §14 |
| Testing strategy, diagnostics logs, drive recorder, replay | §15 |
| Open questions and risks | §16 |
| Not yet built: Home Assistant people finder, EV chargers | §17, §18 |
| **Mapbox: wins where an older section disagrees.** Map §19.5, car screen §19.5a, traffic reports §19.5b, routes §19.6, route options §19.6e, which cameras are on our road §19.6a, speed limits §19.6c, login §19.7a, what is built §19.10 | §19 |
| What isn't built; where the history is | Appendix A, B |

**Diagrams** (Mermaid, rendered by GitHub): components and the alert sequence (§2), the Room entities (§4.1), the staging swap (§4.4), the import pipeline (§5), the PGW sync (§6.1), the car screen graph and the map surface composition (§8), the location feeds (§10), the alert engine's decision per candidate (§11), alert dispatch (§12) and the speech scheduler (§12.3). They are drawn from the code's real class names and call paths; a change to either side updates the diagram.

**In the code:**
- `core/src/main/kotlin/io/autonav/alerts/core/` is pure JVM logic, unit-tested: geo maths, importers, `AlertEngine`, `FixEstimator`, `SpeechScheduler`, `CarPlace`, `RoutePolyline`, `RoadAheadMatcher`, `BatchLog`, `DriveLog`.
- `app/src/main/kotlin/io/autonav/alerts/` is the Android side: `car/` (Car App Library session and screens), `nav/` (Mapbox navigation, guidance, the road ahead, location sources), `map/` (surface, Mapbox's panels, markers, camera alert), `alerts/` (coordinator, dispatcher, TTS), `poi/` (Room, importers, PGW), `phone/` (Compose), `diag/` (event logs, drive recorder).
- `app/src/debug/` holds the bench-only `BenchReceiver`; release builds don't have it.
- `tools/` has the bench scripts: `bench.sh`, `drive.py`, `scenario.sh`, `scenarios/*.gpx`; and `check-docs.py` (§3.4).
- DESIGN.md §3 maps every class to its job. If a class isn't listed there, check whether it should be before adding it.

**Finding out what happened on a drive:** the two logs on the phone (on unless Settings → Diagnostics is off), `files/diag/debug-nav.log` and `files/diag/alert-debug.log` (DESIGN.md §15.5, TESTING.md §7). logcat is only a mirror and the owner's phone drops it.

## 3. Mandatory: cross-check DESIGN.md on every change

DESIGN.md is not documentation of the code. It is the specification the code must match, and it carries rules the owner has set that must never be broken. **Before you change code and again before you report a change as done, re-read the DESIGN.md sections that cover what you touched and confirm the change keeps every mandatory element.** If the design and the code disagree, the design wins unless the owner says otherwise.

### 3.1 Hard rules (owner-set; never drop, loosen, bypass or default around)

1. **Camera direction** (DESIGN.md §1.3, §11 step 3; CHECKPOINT.md §5). A camera alerts only when it faces the car's direction of travel: its bearing within 45° of the car's heading **or** of the bearing from the car to the camera, and it must still be ahead. ONE_WAY/BOTH semantics are fixed. A camera with a bearing in its data is never treated as "any direction". Opposite-facing cameras are drawn dimmed with their arrow, never hidden, and never alert. The heading must stay reliable (track heading, not a stale GPS bearing). Any change to alerts, importers, reports, zones, heading or markers must keep this and keep its tests passing (`camera_30DegBend_directionPassesViaBearingToCamera`, `oppositeCameraStillRejectedOnABend`, the wrong-way scenario).
2. **Nothing is shown on the car screen that doesn't work, and no function is shown twice** (§1.3, §8; owner, 2026-10-13). No touch reaches a view on Android Auto, so every tap is found by `MapSurface.onClick`, and a view that would need its own touch isn't shown. One element per job, so the screen estate is kept: one stop (on the trip, bottom left), one turn (top left), one trip with its time, distance and arrival, one recentre, one speed/limit display, one alert surface on the map. Android Auto's own turn and travel-estimate cards are not sent while guiding (§19.5a). After any change to the car map or its screens, take a DHU screenshot during guidance (`tools/bench.sh dhu screenshot`) and check it yourself, before reporting done. Don't wait to be told.
3. **No shake on the car screen** (§1.3, §8; owner, 2026-10-13). A template is re-sent (`invalidate()`) and a view of ours redrawn only when visible content changed, never on a timer with unchanged content: the host animates every refresh, so a 1 Hz re-send of an identical template made the More screen judder. Live rows compare their lines first. Check any screen with a ticker or collector by a burst of DHU screenshots (consecutive frames identical while nothing changes, TESTING.md U2).
4. **Every on-screen button on the car map is on the right-hand side only** (§8). Search, camera, sound, traffic report, recentre, zoom, anything added later: along the top right and down the right edge. No button of ours on the left, with two exceptions by the owner: Stop on the trip (2026-10-27), and Mapbox's logo, which is not a button (2026-12-30). Check every layout change with a DHU screenshot.
5. **Never a built-in or fallback map key or token** (§1.4, §19.7a). Each user's map use is billed to their own account: their own Mapbox login. No token in the manifest, `local.properties`, a test or a commit (local git hooks refuse one), and nothing of Mapbox's touched before `MapboxNav.applyToken()`.
6. **PocketGPSWorld data never enters the repo, the app build, tests or fixtures** (§5.2, §6.4). Each user downloads their own watermarked copy with their own login. Fixtures are made up. **It is never changed, corrected or mixed with other data** (owner, 2026-12-31): use it as it is, or build something wholly new from other sources and record where those came from (§6.6).
7. **Signing key stays in the private repo** `damo2929/autonavalerts-signing`, never here (§13.3). **The Google Play developer account's details** (owner account, account ID, Console links, tester emails) stay out of this repo too (CHECKPOINT §5; owner, 2026-10-24).
8. **Review and Send of camera reports happen on the phone only, never in the car or while driving.** The car only captures: the button, then Fixed, Mobile or Specs, and without a type nothing is saved (owner, 2026-12-30); no auto-send (§8.5).
9. **Every file in a PGW or zip download becomes its own set; never merge.** No set-name prompt on import; names from file names, icons from matching `.bmp`/`.png` (§5, §5.2a).
10. **Kotlin only**; Android Auto through the Car App Library, lists and search from its templates. The turn, trip, speed and alert on the map are Mapbox's own views (owner, 2026-12-30; §1.3, §19.5a).
11. **Design first.** Any design change is written into DESIGN.md before the code changes, with the date and "owner" where it was the owner's decision.
12. **Apache 2.0 with an SPDX header in every source file**; commits by `Damien Dye <damien@damiendye.uk>`, never the croit address.
13. **The car centres itself in the middle of the map, free drive and with a route, whatever Android Auto reports** (§1.3, §8 "The car centres itself"; owner, 2026-10-27 and 2026-12-24). Never make it depend on the host having sent the map's area, and never let a card or a new screen teach the map panel. **Right-hand drive is the default** (§1.3; owner, 2026-12-26): design, test and bench every layout in RHD first, LHD second. **Every car-screen check is done in light and dark, with and without the music card, in free drive and with a route, at 800×480, the MG's size and 1080p** (§15.3; owner, 2026-12-26). After any change to the map, its padding or the car screens, take DHU screenshots in free drive and guidance, with and without the media panel, and check the arrow sits at the map's middle (TESTING.md U5, U10, U10a, U13, U14, U15, U16).
14. **Nothing from the owner's drives goes into the repo** (CHECKPOINT §5; owner, 2026-12-26): no logs, positions, places, clock times, trip lengths or stops, in any file, test or commit message. Only what happened within one minute of a camera, as speeds, distances and seconds, never which camera, where or when.
15. **British English everywhere, never an Americanism** (§1.3; owner, 2026-12-30): what the app shows and says, documents, comments, commit messages and release notes. Yards, not feet, for road distances. Names from libraries stay as they are. `BritishEnglishTest` checks the app; check the rest yourself before you commit.
16. **Speed-limit and camera alerts share one path** (§1.3, §8.4a; owner, 2026-12-30): the same fixes, the same road ahead, the same distance rule (`AlertEngine.passingTriggerM`) with the same kind of setting, the same speech queue. Only the setting's value is each one's own. Never give either a timer, a distance rule, a road or a voice of its own. `LimitSharesCameraTimingTest` checks the timing; keep it passing.
17. **Reuse classes as much as possible** (the second hard rule in DESIGN §1.3; owner, 2026-12-30), for clean, easily maintained code and less memory and storage. Look in DESIGN §3 before adding a class, a timer, a cache, a copy of data or a library; extend or join what is there, and take out what nothing uses. (It is 17 here because the code and the documents cite these rules by number.)

### 3.2 Other fixed behaviours to preserve

- Phone GPS taken at the rate the phone offers, never forced faster (asked at 1 Hz, any faster fix accepted; owner, 2026-10-24); car GPS at `UPDATE_RATE_FASTEST` and car speed as fast as the host sends it (the speed listener has no rate parameter) when the car provides them (§10).
- Three alert stages: the **compulsory passing (final) alert N s before the camera at the current speed, N being the global Alert lead time, 5–30 s, default 5 (owner, 2026-12-30), never less than 50 yd, whenever sound is on** (owner, 2026-12-26), and the 1st and 2nd worked backwards from it (15 s and 7.5 s earlier, floors 242 m and 142 m); the trigger ratchets and never shrinks on an approach; events are never dropped, PASSING is never dropped (§11, §11.1, §12.3).
- Average-speed zones only start with a same-limit camera ahead and end at the last camera (§11 step 8).
- Over-limit slider −5% to +20%, default −0.1% (§11 step 9).
- Alert templates use only `{category} {speed} {units} {distance} {direction}` (§7.2).
- Media is ducked, never paused (§12.3). Mute silences speech only; cards still show.
- Traffic layer always on; map zoom capped at 17.5, starting at 17 or at the zoom the driver saved for that car (§8, §19.5a; cap: owner, 2026-11-01).
- Speed limit always shown next to the speed: Mapbox, then camera/zone, else "–" (§8.4, §8.4a, §19.6c).
- No POIs are updated while navigating: cameras, bridges or hand imports, checked again just before storing (owner, 2026-12-31; §6.2).
- Big data streamed from disk, never held whole in RAM (§1.3 Memory).
- Any GitHub workflow stays free: public repo, standard runner, 10-minute cap (§15.6).
- Google Play (§13.3 "Google Play"): Play App Signing stays on the shared key (never let Google generate or rotate it); automatic protection stays off; every Play upload bumps `versionCode`; release bundles carry native debug symbols; the tester opt-in link is the only Play detail that belongs in the public docs.
- Emulator: 3 vCPUs (owner, 2026-11-01), `-gpu host -feature -Vulkan` by default. `selinuxuser_execheap` is on (owner, 2026-10-25) so the software modes (`swiftshader_indirect`, `guest`) can be used too; change no other SELinux boolean.

### 3.3 The cross-check procedure

1. Identify every DESIGN.md section your change touches (use the table in §2 of this file and `grep -n` for the class or setting name).
2. Read those sections in full, including dated amendments and the §16 rows that mention the area.
3. List the mandatory elements they contain. Compare against your diff line by line.
4. Run the relevant tests: `./gradlew :core:test` always; `:app:testDebugUnitTest` for app JVM tests; the matching TESTING.md checklist rows on the bench when the change is visible on the car screen or affects alerts.
5. If your change alters behaviour, update DESIGN.md **first** (the section, the decisions table in §1.3 if it's a decision, Appendix B status), then TESTING.md's checklist, then docs/SETTINGS.md and README.md if the user sees it.
6. Record anything learned on the bench or in the car in CHECKPOINT.md with the date.
7. In your report, say which DESIGN.md sections you checked and confirm the hard rules in §3.1 still hold. If you could not verify one, say so explicitly rather than implying it passed.

### 3.4 The md check on every commit (owner, 2026-12-30: "add a precommit hook to git that requires you to check the MD files are updated properly")
`tools/check-docs.py`, called by the local `pre-commit` and `commit-msg` hooks. Run it by hand at any time.
- **It refuses a commit** when a source file is missing from DESIGN.md §3 or one listed there is gone; when a md file names, in `code marks`, something that is nowhere in the code; or when a link or a DESIGN.md section it points at isn't there. A right name that isn't in our code (a library's, something planned) goes in `tools/docs-known-names.txt` with the reason.
- **Any change to the app, `:core`, `tools/` or the build** needs two lines at the end of its commit message, naming all eleven md files between them:
  ```
  Docs-updated: DESIGN, CHANGELOG
  Docs-unchanged: AGENTS, CHECKPOINT, INSTALLATION, ISSUES, MANUAL, PRIVACY, README, SETTINGS, TESTING
  ```
  Without them the commit is refused, with a list of where each changed file is named. **Read those places before writing a file under "unchanged"**: the hook can't tell whether the words are right.
- Never go round it with `--no-verify`.

Interface contracts between parallel agents (when CHECKPOINT.md lists them, e.g. §4c) are mandatory elements too: add, don't rename; keep the listed signatures.

## 4. Working conventions

- Build: `./gradlew :core:test :app:testDebugUnitTest :app:assembleDebug`. The app tests include a Robolectric tier (Android code on the JVM, pinned to SDK 36; DESIGN.md §15.1). JDK 21 is downloaded by Gradle; the Android SDK is at `~/Android/Sdk` (`sdk.dir` in `local.properties`, never committed).
- Bench: `tools/bench.sh phone` (emulator), `tools/bench.sh install`, `tools/bench.sh car` (DHU), `tools/bench.sh reload` (a new build while the DHU is up: stops the head unit and app, installs, starts again; never a bare `adb install -r` under a connected car screen, TESTING.md §3 step 4), `tools/drive.py` for a GPS drive, `tools/scenario.sh <name>` for scripted cases, `tools/bench.sh dhu screenshot <file>` to look. Debug broadcasts are in TESTING.md §3 step 5a.
- Debug builds only have `Simulate`, the bench hooks and `run-as` log access. The owner's phone runs a release build; check release-only paths (R8, §14) when updating Mapbox's libraries.
- Don't `pkill -f` a pattern that matches your own shell; kill by PID from `/tmp/autonav-bench/*.pid`.
- **A rule or decision of the owner's goes in DESIGN.md, this file or CHECKPOINT.md §5, and nowhere else** (owner, 2026-12-30: "stop adding dunplicates like this"). An assistant's own memory holds only what these files don't: never a second copy of a rule, which goes out of date.
- Don't push, commit or create issues unless asked. Commit messages end with the `Co-Authored-By: Claude` trailer the README mentions.
- Every source file carries a KDoc that names its DESIGN.md section, the thread it runs on and the hard rule it upholds; keep that true when you add or change a class, and keep comments on their own lines.
- Keep this file, CHECKPOINT.md and DESIGN.md in step: if you add a rule or a pointer here, it must already exist in DESIGN.md or CHECKPOINT.md §5. This file points; it never originates design.
