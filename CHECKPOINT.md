# Checkpoint: 2027-01-01, the Mapbox version, 0.2.2 after the first drives

> Read this first when resuming. It says where the work stands; [DESIGN.md](DESIGN.md) says what the app must do, [TESTING.md](TESTING.md) how to test it, [ISSUES.md](ISSUES.md) what is open.
> Commits are by `Damien Dye <damien@damiendye.uk>`. **Never use the croit email in this repo.** The code is AI-assisted (Claude).
> The diary of the Google version's sessions, 2026-10-11 to 2026-12-27, is [this file at commit 5653c72](https://github.com/damo2929/AutoNavAlerts/blob/5653c72/CHECKPOINT.md).

## 1. Where things stand

- **0.2.2-2027-01-01, versionCode 11, is on GitHub Releases** (owner, 2027-01-01), from a clean clone at `3de8e78`, without Network Rail's bridges, 50.49 MB. All tests passed there. That APK itself was not started; the Play build of the same code was, on the Google emulator, phone and car screen, with no crash.
  - **Google Play's internal testers have versionCode 13, `0.2.2-2027-01-01.3`, since 2027-01-01**, from a clean clone at `269d4c7`, all tests passed there and its release APK started on the emulator, with five more zones for its testers (owner, 2027-01-01; DESIGN §6.6) and Network Rail's bridges. Bundle in `dist/google-play-0.2.2-vc13/`, the only build kept in `dist/` (owner, 2027-01-01: no old builds where the wrong one could be picked). The owner has to pick the file in the Console: it is too big for the browser tool. **The closed test (Alpha) is set up**, UK only, same tester list, with versionCode 13 promoted to it from internal testing; the forms are done and it was **sent to Google for review on 2027-01-01**; it goes live by itself once approved. Builds only ever move up by promotion: internal, closed, then public beta (DESIGN §13.3). versionCode 11 is in Play's library too, uploaded by mistake and never released. For a build: clean clone, then copy in both git-ignored files, `network-rail-bridges.txt` and `zone-outlines-testers.txt`. Not on the owner's phone yet.
- **0.2.1-2026-12-31, versionCode 10, is out** (owner, 2026-12-31), both builds from a clean clone at `0c768a9`:
  - **GitHub Releases:** the APK, without Network Rail's bridges. 50.48 MB, over the 50 MB rule (ISSUES V13).
  - **Google Play, internal testing:** live from that evening until versionCode 13 replaced it, with Network Rail's bridges in it (owner: "for the google build include network rail as its a close group of testers"). A wider Play track needs the permission (ISSUES V17), or a bundle without them. For the next one: clean clone at the release's commit, copy the bridges' file in, `:app:bundleRelease`. The bundle is too big for Claude's Chrome tool (10 MB), so the owner picks the file; Claude can do the rest of the page.
- **`main` has it all:** the owner merged pull request #8 (`01bd602`). Work goes on in `mapbox-navigation`. The Google version is at `a844f27`, kept by the branch `Old_Googlemaps_SDK_version_runs`.
- **Don't delete `mapbox-navigation` yet:** Google Play's privacy link points at the copy there. It can be moved to the one on `main` now; the owner does that in the Console.
- **What is in 0.2.1:** CHANGELOG. §2 items 7 and 8 say how it was checked.
- **Tests:** 499 in `:core` (4 skipped, they need real files) and 682 in `:app`, all passing on 2027-01-01, with the two git-ignored lists and without. **Run them with both files in before a Play build**: without the files, Network Rail's bridges and the testers' five zones are not tested. 0.2.1 itself had 495 and 673, at `f8b96bd`.
- **The release file itself** was started on the Google emulator, phone and car screen, with no crash. All the drives were on the debug build.
- **The offline cache is built** (DESIGN §19.5c) and passed on the Google Android 16 emulator with the network really off, in three areas (TESTING X20). Not tried at night or on /e/OS. The network of `eos-a16` may still be off from an earlier test: `svc wifi enable; svc data enable`.
- **Google Play's saved form for location all the time** is no longer true: the app stopped asking for it, so never send that form. DESIGN §13.3 has what a public test still needs.
- **The first drives with it** (owner, 2027-01-01): two in the MG, no route, no camera near enough to alert, no crash. Two faults, both traced, fixed and replayed on the bench, in 0.2.2: the map jumped once a second, because the phone's animations were off (now on again; the app no longer needs them, DESIGN §19.5); and limits told for roads not taken and in the wrong order after a turn (§8.4a, §19.6a, §19.6c).
- **Never tried:** guidance in a real car, or a real phone without Google.
- **Waiting on the owner:** Mapbox's licence for in-vehicle apps (ISSUES D11), before anyone else uses this.

## 2. In hand, in this order

1. **The next drive, with the fixes of 2027-01-01**, a route and a camera on the way, Diagnostics and Drive recording on; then its logs. Before a release, B39 too.
2. **Still not run:** `handover`; `two-cameras` with the final alert at 20 s, and muted; a camera both PocketGPSWorld and OpenStreetMap have (TESTING OC2); an update asked for with a route running (OC3); the 30-to-60 junction where a limit was said twice (unit-tested only); saved zoom on two head units; the no-shake burst. `parked-then-go` ran only in `ScenarioDrivesTest`.
3. **The manual's pictures** of the car's map, the More menu, route options and the Alerts settings show the screens before 0.2: take them again.
4. **The size of the app** (ISSUES V13): find what to trim, or ask the owner to change the rule.
5. **More unit tests**: `GuidanceController`, `RoadAheadFeed`, `MapboxLocationFeed` and `MainActivity` have few or none. The phone screens and `NavSession` have theirs since 2026-12-31.
6. **Carry on testing on /e/OS 16** (§4).
7. **In 0.2.1, how it was checked:** charging zones with their own tab, the PocketGPSWorld login on Settings, and the bridge download taken from the form's reply (DESIGN §6.5 step 3, §6.6). A zone has not been driven past in a car yet (ISSUES V15). The manual's phone pictures show five tabs: take them again with item 3. Since then: each route on the preview names the charging zones it goes through (DESIGN §6.6), seen on the head unit for Bath, Birmingham, Edinburgh and Sheffield; the reroute's own words only unit-tested. Seven zones are our own, built only from government data (`tools/zone-outlines.py`), and with their official signs; PocketGPSWorld's zones are no longer downloaded and are removed from phones that had them; an electric car is told only of a congestion charge, and that charge is red on the card. Later the same day: every bridge has the height limit sign (§6.5b), the Bridges tab is Safety, and the level crossings of Network Rail and heritage railways are on it (§6.7), with five official low bridge lists, used over PocketGPSWorld's (§6.5b; Network Rail's: their file is git-ignored, item 9), seen on the emulator. With no route, nothing on another road alerts before the turn onto it (§19.6a), driven at Burneside.
8. **In 0.2.1, built later that day:** road tunnels with a height limit, grouped by source (DESIGN §6.5c); every height in the driver's unit (§6.5a); OpenStreetMap's cameras, on from the start, with **Update now** (§6.8). Ten scripted drives past bridges and tunnels alerted as they should. Then Lufop's cameras, which the user fetches (§6.8a); the bottom row on one line on big screens (§12.1); and the final alert measured along the road (§11.1). Driven past OpenStreetMap's and Lufop's cameras both ways, and both lists fetched for real. **Not done:** the same with PocketGPSWorld's on (TESTING OC2), and an update asked for with a route running (OC3). Two official camera lists were tried and taken out again, and other UK-wide lists were looked at (§6.9).
9. **Network Rail's bridges go to the Play internal testers, and nowhere public**, until there is permission (owner, 2026-12-31; ISSUES V17). Their file is ignored by git, so a build from a fresh clone is without them.

## 3. The documents: what is true and what isn't

The nine before the manual were gone through on 2026-12-30, against the code. **How sure that is:** `tools/check-docs.py` checks the class names in code marks, the source files in DESIGN §3, the links and the § numbers. The words were only read by eye, so a wrong sentence can still be there: DESIGN §4 to §8 had stale class names after being called done, and only the check found them.

| File | State |
|---|---|
| `DESIGN.md` | §1 to §9, §10 to §19 and the appendices rewritten or corrected. Google's parts are out, and linked at `a844f27` where they explain something. §19.10 is the table of what is built |
| `TESTING.md` | §6 rewritten row by row for this version. **Most rows have not been run**: §4 below says which have |
| `docs/MANUAL.md` | New, 2026-12-30. Its pictures are in `docs/images/manual`, taken on `eos-a16` with made-up cameras and bridges. |
| `AGENTS.md` | Rules and pointers name what exists now. New §3.4: the md check |
| `ISSUES.md` | Rewritten. New: D12 (when the speed turns red) |
| `docs/SETTINGS.md`, `docs/INSTALLATION.md`, `README.md` | Read line by line. SETTINGS had five wrong statements, among them a microphone and four tabs |
| `CHANGELOG.md` | Right for 2026-12-30; older days are about the Google version |

## 4. Testing

**Done on this version**

| What | Where | Result |
|---|---|---|
| Scripted drives `wrong-way`, `bend-camera`, `two-cameras`, `crawl`, `parked-then-go`, `turn-in` | Google Android 16 | Pass. Each needs an empty camera database |
| `tools/scenario.sh one-drive`: several of those in one drive of about 4 minutes, marked by the script | Google Android 16, 1080p | Pass, 2026-12-31, with the final alert measured along the road |
| The same with the phone's animations off, and the map gliding then (TESTING X37) | Google Android 16, 1080p; the map also at the MG's size and 800×480 | Pass, 2027-01-01 |
| The testers' zones (TESTING CZ9): twelve on the Zones tab; a drive into Bath's, three alerts, each once | Google Android 16, 1080p | Pass, 2027-01-01; taking them off again only in `AlertDriveTest` |
| The zones drawn on the map (TESTING CZ10): Bath's, in free drive, on the preview and on a route | Google Android 16; MG day and night, 800×480 by day | Right, 2027-01-01. Not looked at with the music card or at 1080p |
| A street with a roundabout, off a road with another limit (TESTING X38) | Google Android 16, MG | Pass, 2027-01-01 |
| The bottom row with a camera alert, on a route | 1080p by day and at night, with music; MG and 800×480 by day, with music; full width at night with a test alert | Right. At 800×480 and in the narrowest view the alert takes the row |
| Buttons, day and night, with and without the music card | 800×480, MG, 1080p | Right |
| The car keeps its place into a turn, and while a message shows | 800×480; 1080p | Right |
| Capturing a camera: three types, nothing kept without one, Undo, the review on the phone | 1080p | Works |
| Search opens from the map | /e/OS 16, 1080p | Works |
| Speech with no engine: message in the car, card in Settings, beep, no crash | Google 16, /e/OS 14 | Works |
| Speech from eSpeak | /e/OS 14, 15, 16 | Works, by the log; nobody has listened |
| Android Auto with microG: map, limit changes, first and second camera alerts | /e/OS 16 | Works |
| Mapbox's logo beside the music card | /e/OS 16 | Fixed today |
| The map's direction after a list closes, driving and parked | /e/OS 16, 1080p | Fixed today |

**Next, on `eos-a16`:** capturing a camera at 800×480 and the MG's size · the no-shake burst (U2) · the camera round a bend at about 12 mph, for the 5 s warning (B31) · `two-cameras` muted · `handover` · low bridges, and a route going round one · then the rest of TESTING §6.

## 5. Decisions and rules the user has set (don't undo these)

- **British English is a hard requirement for all wording; never an Americanism** (owner, 2026-12-30; DESIGN §1.3). Test phones: English (United Kingdom) only, US English removed. On Android 16 the emulator's `-change-locale` does nothing: use the phone's language settings.
- **Never a built-in or fallback map token.** Each user logs in to their own Mapbox account and is billed on it; the maintainer never pays for other users. No token in any file, test or commit: local git hooks refuse one, and a new clone needs them again (§7).
- **Signing key is shared through the private repo `damo2929/autonavalerts-signing`**, never this public repo. **The same goes for the Google Play developer account** (owner account, account ID, Console links, tester lists): never in this repo; notes about it live in that private repo's folder (owner, 2026-10-24). **Play rules (DESIGN §13.3 "Google Play"):** app signing key = the shared key, never Google's; automatic protection off (owner); `versionCode` bumped for every Play upload; release bundles carry native debug symbols (NDK pinned in Gradle); the opt-in link is the only Play detail in the public docs.
- **Kotlin only.** Android Auto goes through the Car App Library. What the driver sees on the map is Mapbox's own views (owner, 2026-12-30; DESIGN §19.5a); lists and search are the library's templates.
- **Update DESIGN.md first** for design changes. The full design comes before any code.
- **Apache 2.0**, with an SPDX header in every source file. README says the code is AI-assisted.
- **Licensing:**
  - **PGW's speed cameras and low bridges (and its charging zones, no longer used) are licensed, Premium data** (owner, 2026-10-25, corrected 2026-12-30); their free tram and metro POI files are public domain. Tests still use made-up OV2 samples (`Ov2Samples`, owner's choice), the real zip only through `OV2_POI_ZIP` locally (DESIGN §6.4).
  - PGW data is never put in the repo or the app. Each user signs in with their **own** subscription, and the data stays in private storage that is excluded from backup.
  - **No icon credit or licence in the app** (owner, 2026-10-25): our own camera icons are the default and a download's bitmaps are the user's own copy (DESIGN §5.2a). Their artwork still never enters the repo (hard rule 6).
- **PGW:**
  - Default download is **TomTom OV2, "UK speed zoned complete" (package 1)**, the only one since iGO was dropped on 2026-12-30.
  - **Every file in a download becomes its own set. Never merge**. The same applies to manual zip imports.
  - Sync is automatic: a daily RSS conditional GET, and when a new release appears the app logs in and downloads. A swap is held while you're navigating. Free POI files are loaded by hand only.
- **Imports:** **no set-name prompt**. Names come from the file names, and icons from matching `.bmp`/`.png` files in the zip.
- **Camera reports:**
  - The button takes position, speed and direction; then **Fixed, Mobile or Specs** saves it. **Without a type nothing is saved** (owner, 2026-12-30). No voice comment, no microphone. Your speed is never sent.
  - **Review and Send happen on the phone only, never while driving.**
  - No auto-send.
- **GPS rate:** the rate the phone offers, never forced (asked at 1 Hz, faster fixes accepted; owner, 2026-10-24, after a forced 10 Hz bench feed made the car stutter; was always 10 Hz from 2026-10-12, and before that 1–10 Hz by speed). **Car speed and car GPS** are used when the car provides them.
- **Over-limit warning:** a slider from −5% to +20%, **default −0.1%**.
- **HARD RULE: a camera's direction matters.** A camera alerts only when it faces your direction of travel (its bearing and one-way/both-ways type from the PGW/OV2 data, and the same for reports and average-speed zones). **Amendment (owner, 2026-10-12):** "direction of travel" is the car's current heading **or** the bearing from the car to the camera (for cameras just past a bend); the camera must still be ahead, the 45° tolerance and the ONE_WAY/BOTH semantics are unchanged, and an opposite-facing camera can pass neither test. Cameras facing the other way are **drawn dimmed with their arrow**, never hidden, and never alert. Never drop, loosen or bypass the direction check, never default a camera to "any direction" when the data gives one, and keep the car's heading reliable (track heading, not a stale GPS bearing). Any change to alerts, importers, reports or zones must keep and test this.
- **HARD RULE: nothing on the car screen that doesn't work, and nothing shown twice** (user, 2026-10-13: "nothing should be showing on the UI that doesn't function"; "ensure you're not placing duplicate functionality on the display as the screen estate [is] to be maintained"). No touch reaches the map view on Android Auto, so its own controls are not made (DESIGN §8); one element per job (one stop, one turn panel, one recentre, one speed/limit, one alert surface); every UI change is checked on a DHU screenshot during guidance by whoever makes it, without being asked.
- **HARD RULE: the car centres itself in the middle of the map, regardless of what Android Auto reports** (owner, 2026-10-27, and 2026-12-24: "its a hard requirement that it self centres regardless"). DESIGN §8 "The car centres itself".
- **HARD RULE: no shake on the car screen** (user, 2026-10-13: "make sure it's a hard requirement not to cause the shake"): never re-send a template or redraw a view on a timer with unchanged content; invalidate only when a visible line changed (the More screen's 1 Hz ticker did it and the rows juddered while parked).
- **HARD RULE: nothing from the owner's drives goes into the repo** (owner, 2026-12-26: "ensure data about my drives doesn't get into the repo, only 1 minute around the cameras"). Not in code, tests, docs, commit messages or issues: no logs, recordings, positions, place or road names, clock times, trip lengths, stops, or where the car was parked. **The one exception: what happened within one minute either side of a camera**, and then only speeds, distances and seconds to the camera, never which camera, where or when. Screen sizes and area reports are about the car's screen, not the drive. Drive logs stay in a scratch folder outside the repo.
- **HARD RULE: one cancel on the car screen** (owner, 2026-10-13): **Stop on the trip panel**, bottom left. With Mapbox's logo it is the only thing of ours allowed on the left. DESIGN §8, §19.5a.
- **Every panel and button follows light and dark, in one shape and size on every screen** (owner, 2026-12-30). DESIGN §8, §19.5a.
- **POI settings can't be changed in the car while moving** (owner, 2026-12-26). DESIGN §8.
- **Alert lead time is the final (passing) alert's own time, 5–30 s, default 5; the 1st and 2nd are 15 s and 7.5 s earlier** (owner, 2026-12-30). DESIGN §11.1.
- **Passing alert at least 5 s before the camera, ≥ 50 yd** (owner, 2026-12-26), fired on the last fix before the mark; 1st and 2nd measured out from it. Was 3 s (owner, 2026-11-01: "it needs to fire at 50 yards at 10mph and then work out my speed there after", "the rest of the alert stages should then work out from that"; chose 50 yd floor + time to speak, and passing + N s / N/2 s). Was 1 s, ≥ 20 yd. DESIGN §11.1.
- **Two alerts at once: one after another, most important first** (owner, 2026-12-24): the cards follow the voice, and a passing alert cuts in at once on anything less important being spoken, which is then said again if it still matters. DESIGN §12.1, §12.3.
- **arm64-v8a only**, release and debug (owner, 2026-12-24: "only build for arm64"); APK under 50 MB. DESIGN §14.
- **Zoom starts at 17 or what the driver saved for that car (More), cap 17.5** (cap: owner, 2026-11-01). It was 16 on Google's map; 17 is near Mapbox's own. DESIGN §19.5a.
- **HARD RULE: every on-screen button on the car map is on the right-hand side only** (owner, 2026-10-12), Stop excepted. Check every layout change with a DHU screenshot.
- **Alert templates:** only `{category} {speed} {units} {distance} {direction}`. There's no name, set or road.
- **Emulator:** **3 vCPUs** (owner, 2026-11-01: "raise the emulator to have 3 cores"; it was 2, and with the DHU up those were saturated and Robolectric tests timed out when a build ran beside it). **`selinuxuser_execheap` is on** (owner, 2026-10-25: "fix selinux so any graphics mode can be used"; it was kept off until then because it lets every user process execute heap memory). Don't change any other SELinux boolean.
- **The quarterly SDK check must stay free:** public repo, standard Linux runner, 10-minute cap.
- **Right-hand drive is the default**; every layout is checked at 800×480, the MG's size and 1080p, light and dark, with and without the music card, in free drive and with a route (owner, 2026-12-26). DESIGN §1.3, §15.3.
- **No deprecated calls, nothing pay-as-you-go**, and no patch without a traced cause (owner). If taking a deprecated call out loses a feature, say so and ask; never put it back quietly (owner, 2026-10-28).
- **Never send a traffic report or a camera report from a pretend drive.** Discard test drafts on the phone.
- **Forum posts** are filled in, previewed and posted in Chrome with the tab left open, so the owner sees them. Pictures and posts use made-up cameras only.
- **Decisions left open by the Google version are void** (owner, 2026-12-30). Decided ones stand. DESIGN §19.2.
- **The md files are kept true, not only added to** (owner, 2026-12-30, after being told they were up to date when they weren't). Before saying so, check them against the code: §3. The git hook makes every commit say what was done about each of them (AGENTS §3.4).

## 6. The bench

| Emulator | Port | State on 2027-01-01 (`auto-bench`), 2026-12-31 (the others) |
|---|---|---|
| `eos-a16` | 5562 | Stopped. /e/OS 16 with Android Auto 18.3 and the car screen (TESTING §3.2). Both logins saved, real cameras downloaded. Root debugging on |
| `eos-a15`, `eos-a14` | 5560, 5556 | Stopped. /e/OS, phone app only: no car screen, no logins |
| `auto-bench` | 5554 | **Running, the one in use** (owner: "use the google android"), with the head unit at 1080p. **It has the 0.2.2 release build, versionCode 13, with Network Rail's bridges: no bench hooks, no `run-as`.** Before any scripted drive put the debug build back: build it, then `BENCH_SERIAL=emulator-5554 tools/bench.sh reload bench`. OpenStreetMap's and Lufop's cameras are on, the scenarios' test sets off |

- **`eos-a16` must be started with `-writable-system`**, or Android Auto's translator is not there:
  `emulator -avd eos-a16 -port 5562 -cores 3 -gpu host -feature -Vulkan -no-snapshot -writable-system -timezone Europe/London`
  Then **root must read the translator's files once after each start**, or Android Auto closes by itself: `adb -s emulator-5562 root`, then the `find` line in TESTING §3.2 step 3.
  Then Android Auto's settings → ⋮ → Start head unit server.
- The copy from before Android Auto went on is `~/.android/avd/eos-a16-backup-2026-12-30.avd.saved`.
- **Name the emulator when several run:** `BENCH_SERIAL=emulator-5562 tools/bench.sh …`, `ANDROID_SERIAL=…` for `tools/scenario.sh`, `--serial` for `tools/drive.py`.
- **Builds:** /e/OS needs `-PbenchX86`; `auto-bench` takes the ordinary build. `bench.sh reload` and `install` put on whatever was built last.
- **Several scenarios in one drive:** `tools/scenario.sh one-drive`, about 4 minutes, marks itself; the alert rules alone, in a second: `./gradlew :core:test --tests "*ScenarioDrivesTest*"`. Try these before the single scenarios (owner, 2026-12-31).
- **Scripted drives need an empty camera database.** Switch the other camera sets off on the phone's Cameras tab and back on afterwards, or move `databases/poi.db*` aside in the app's own folder first and back afterwards, or the real cameras alert too.
- **Left over:** one or two test camera reports may still be in Reports on `eos-a16`: discard them, never send. About 2.2 GB of temporary images on `eos-a14` and 2 GB on `eos-a16`, in `/data/local/tmp`. Harmless.
- `events.mapbox.com` is blocked on the bench's network, so no traffic report can leave it.
- **The PC:** JDK 21 in `~/.local/jdk` (not on the path), Android SDK in `~/Android/Sdk`. 3 cores an emulator. `-gpu host` needs `-feature -Vulkan`: with Vulkan it crashes in AMD's Mesa driver.

## 7. How to resume

```bash
cd ~/sources/AutoNavAlerts && git fetch && git status
export JAVA_HOME=~/.local/jdk/jdk-21.0.12.1+1
./gradlew :core:test :app:testDebugUnitTest :app:assembleDebug -PbenchX86
```
1. Read §2 and carry on from the first item not done.
2. Use `auto-bench` (§6): `BENCH_SERIAL=emulator-5554 tools/bench.sh reload bench`, or `car bench` when the head unit is down. For /e/OS, start `eos-a16` as §6 says.
3. **A new clone needs the git hooks again:** `pre-commit`, `commit-msg` and `pre-push` in `.git/hooks` refuse a Mapbox token. They are not in the repo. The first two also call the md check: `python3 tools/check-docs.py --staged` and `python3 tools/check-docs.py --message "$1"`.
4. A new PC needs the signing key: DESIGN §13.3.

**Logs of a drive:** `files/diag/debug-nav.log` and `files/diag/alert-debug.log` on the phone, written every 15 s.

## 8. Notes worth keeping

| Item | Notes |
|---|---|
| PGW zip reading | Must use `ZipFile` (the central directory). `ZipInputStream` stops after the first entry of PGW zips. See `ZipEntries.kt` |
| Imported free POI sets | Alerts are **on** by default, so tram stops speak, in any direction |
| Head unit taps | At the MG's size the picture has 180 px of black above it: tap positions are the picture's own, black included |
| Our map as the small half | Android Auto keeps the first tap to enlarge it (ISSUES L9) |
| Mapbox views | The logo takes new margins without asking for a layout; `coordinateBoundsForRect` is wrong on a turned map (DESIGN §19.5) |
| Contracts between parts of the code | `AlertCoordinator`'s public members, `PoiMarkerLayer`'s constructor and `NavTts.speak(…)`: add, don't rename |
| Forum | Thread t=100497 on PocketGPSWorld. Its pictures are `docs/images/mapbox-1…8` on the branch **`mapbox-navigation`**: don't delete that branch or rename them, or the post loses them. They show the dark buttons from before 2026-12-30's change. **Pictures of 0.2.1** are `docs/images/release-0.2.1-1…4`, for post 651825, under the same rule: made-up cameras on the A170, OpenStreetMap's on the Sheffield preview, none of PocketGPSWorld's data or Network Rail's bridges |

## 9. Commits of this version

`452f087` groundwork, login and design → `d1cc90d` location without Google, heights and units → `7d896fd` map, routes, guidance and search; Google out → `92134b0` only cameras on our road, traffic reports, route options, British English → `7644e15` forum pictures → `ee11f65` camera capture by type, matching buttons, the car keeps its place → `5653c72` speech checks, voice on /e/OS, Android Auto on /e/OS 16 → `16a2937` merged to `main` → the logo fix, the md files and their check.
