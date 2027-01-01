# Testing AutoNavAlerts on a bench (no car needed)

This guide covers testing the whole app at a desk. Android Auto's **Desktop Head Unit (DHU)** stands in for the car screen, and the app's **Simulate** drive moves the car along a route so the camera alerts fire.

There are two bench set-ups:

| Set-up | You need | Good for |
|---|---|---|
| **A. Real phone + DHU** (recommended) | An Android phone (Android 10+) with Google Play, a USB cable, a Linux/macOS/Windows PC | Everything: real GPS, real Android Auto, speech and audio ducking with music |
| **B. Emulator + DHU** | A PC with hardware virtualisation (KVM on Linux) | Testing without a spare phone, and **free-drive** testing using the emulator's route playback |

> **Safety:** a debug build talks to real services. **Sync now** downloads from PocketGPSWorld with your login, and **Send** on the Reports tab submits a **real** camera report to PocketGPSWorld. When testing reports, use **Discard** or **Open in browser** unless you mean to submit.

---

## 1. One-time PC set-up

### 1.1 Android SDK
If you built the project, you already have it at `~/Android/Sdk` (see README). You also need the DHU package:

```bash
export ANDROID_HOME=$HOME/Android/Sdk
$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager --sdk_root=$ANDROID_HOME \
  "platform-tools" "extras;google;auto"
export PATH=$ANDROID_HOME/platform-tools:$PATH
```

### 1.2 DHU libraries (Linux)
On Linux the DHU needs the LLVM C++ runtime. On **Fedora**:
```bash
sudo dnf install libcxx libcxxabi
```
On Debian/Ubuntu: `sudo apt install libc++1 libc++abi1`.

Check that nothing is missing:
```bash
ldd $ANDROID_HOME/extras/google/auto/desktop-head-unit | grep "not found"   # should print nothing
```

### 1.3 Build the debug APK
```bash
./gradlew :core:test :app:testDebugUnitTest   # JVM unit tests, including the Robolectric tier
./gradlew :app:assembleDebug
# → app/build/outputs/apk/debug/app-debug.apk
```
The app's unit tests include a **Robolectric** tier (car templates, Room, workers, notifications, views, speech; DESIGN.md §15.1). It runs Android SDK 36 on the JVM (`@Config(sdk = [36])`, as Robolectric 4.17 has no SDK 37 yet) and needs the `--add-exports`/`--add-opens` flags that `app/build.gradle.kts` passes to the test task on JDK 21. The first run downloads the SDK 36 android-all jar (about 200 MB) into `~/.m2`.
Use a **debug** build for bench testing. Only debug builds have the **Simulate** button and the Bench testing settings.

---

## 2. Set-up A: real phone + DHU

### 2.1 Phone: developer options and USB debugging
1. **Settings → About phone →** tap **Build number** 7 times.
2. **Settings → System → Developer options →** turn on **USB debugging**.
3. Connect the phone by USB and accept the "Allow USB debugging?" prompt.
4. Check it's visible: `adb devices` should list the phone as `device`.

### 2.2 Phone: Android Auto developer mode
1. Open **Android Auto settings**. On Android 10+ it's built in: **Settings → Connected devices → Connection preferences → Android Auto** (the path varies by phone; search Settings for "Android Auto").
2. Scroll to the bottom and tap **Version** about 10 times, then accept the prompt. Developer mode is now on.
3. Open the **⋮ menu → Developer settings** and turn on **Unknown sources**. That's required because the bench build is sideloaded rather than installed from Play (a phone with the Play internal-test build needs none of this, DESIGN.md §13.3 "Google Play"). On a real phone also install with `-i com.android.vending` (the Play Store recorded as installer). Don't use the phone's Customise Launcher as a check: a sideloaded Car App Library app isn't kept there (DESIGN.md §16 row 10, 2026-10-24); the head unit is the check.
4. In the same **⋮ menu**, tap **Start head unit server**. A notification confirms it's running. Do this again after each phone reboot.

### 2.3 Install and set up the app
```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
Open **AutoNavAlerts** on the phone. It opens on **Settings** until setup is done; complete the setup sections at the top:
1. **Mapbox account** → **Log in to Mapbox**, create a token, then **Paste token**.
2. **Permissions → Allow**. For location, "While using the app".

Optional, for camera tests (see §4):
3. **Settings** tab: enter your PocketGPSWorld login → **Save and test**. **Cameras** tab → **Sync now**.

### 2.4 Start the DHU
```bash
adb forward tcp:5277 tcp:5277
$ANDROID_HOME/extras/google/auto/desktop-head-unit
```
A car screen window opens. Tap the app launcher (the grid icon) and choose **AutoNavAlerts**. If it isn't listed, check that **Unknown sources** is on (§2.2).

Different screen layouts, using the configs in `$ANDROID_HOME/extras/google/auto/config/`:
```bash
cd $ANDROID_HOME/extras/google/auto
./desktop-head-unit -c config/default_1080p.ini     # 1920×1080 widescreen (split-screen with media)
./desktop-head-unit -c config/default_720p.ini      # common 1280×720 head unit
./desktop-head-unit -c config/default.ini           # 800×480 small screen
./desktop-head-unit -c config/default_sensors.ini   # car sensors: speed, location, night mode
./desktop-head-unit -c config/rotary.ini            # rotary-controller car (no touch)
```
To test the **instrument cluster**, copy a config and set `instrumentcluster = true` in its `[general]` section, then start the DHU with that file. A second window shows the cluster.

The terminal the DHU runs in is also a console: type `help` there for its commands (day/night mode, driving restrictions, key presses and more).

---

## 3. Set-up B: emulator + DHU

> **Data partition size:** set `disk.dataPartition.size` (e.g. `12884901888` for 12 GB) in the AVD's `config.ini` **before its first boot**. Android cannot grow the encrypted `/data` filesystem later (no root on the Play image), so growing it means `emulator -avd auto-bench … -wipe-data` and redoing the set-up below; save the app's data first with `adb exec-out "run-as uk.damiendye.autonav tar -cf - databases files/datastore files/osm files/icons" > sandbox.tar` and put it back after the reinstall with `run-as uk.damiendye.autonav tar -xf`. The default 6 GB fills up with Play, Maps and Android Auto updates in a couple of weeks (2026-10-23: installs failed with `INSTALL_FAILED_INSUFFICIENT_STORAGE`).

1. Install a **Google Play** system image and create an emulator:
   ```bash
   SM=$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager
   $SM --sdk_root=$ANDROID_HOME "emulator" "system-images;android-36;google_apis_playstore;x86_64"
   $ANDROID_HOME/cmdline-tools/latest/bin/avdmanager create avd -n auto-bench \
     -k "system-images;android-36;google_apis_playstore;x86_64" -d pixel_8
   $ANDROID_HOME/emulator/emulator -avd auto-bench
   ```
   On Linux, KVM must be available (`ls /dev/kvm`).
2. In the emulator, install **Android Auto** (no Google sign-in is needed when it is copied as below). Then do §2.2 steps 2–4 (developer mode, Unknown sources, Start head unit server).
   - Recent emulator images only ship a stub of Android Auto, and Play says it "isn't compatible". Copy it from a real phone instead (USB debugging on, both devices listed by `adb devices`; the emulator translates ARM code):
     ```bash
     mkdir -p /tmp/aa && cd /tmp/aa
     for f in $(adb -s <phone-serial> shell pm path com.google.android.projection.gearhead | sed 's/package://'); do adb -s <phone-serial> pull "$f" .; done
     adb -s emulator-5554 install-multiple -r -d *.apk
     ```
     Don't fetch it from third-party APK sites.
   - **Check** it took: `adb -s emulator-5554 shell dumpsys package com.google.android.projection.gearhead | grep versionName` shows the phone's version (e.g. `17.9.664004-release`), not `…-stub`. A phone's split set is usually `base.apk`, `split_config.arm64_v8a.apk`, a language split and a density split; install them all together.
   - **Android Auto's settings** have no launcher icon on the emulator. Open them with:
     `adb -s emulator-5554 shell am start -n com.google.android.projection.gearhead/.companion.settings.DefaultSettingsActivity`
   - **Developer mode:** scroll to the bottom, tap **Version** about 10 times, then **OK** on "Allow development settings?". The **⋮** menu then has **Developer settings**, **Start head unit server** and **Quit developer mode**.
   - **Developer settings → Unknown sources** on (the tick box near the bottom of the list), or our sideloaded app won't appear on the car.
   - **Notification access**, or the car screen only says it is needed (2026-12-30): `adb -s emulator-5554 shell "cmd notification allow_listener 'com.google.android.projection.gearhead/com.google.android.gearhead.notifications.SharedNotificationListenerManager\$ListenerService'"` (the `$` must reach the phone).
   - **Taps on the car screen:** `tools/bench.sh dhu "tap X Y"`, in the head unit's own pixels (2026-12-30).
   - **⋮ → Start head unit server**. A notification "Android Auto Developer · Head unit server running" stays while it runs, and the emulator listens on port 5277.
   - **First connection only:** when the DHU first connects, the emulator shows **"Welcome to Android Auto"**: tap **Continue**. Android Auto then waits for **notification access** ("Notification read, reply & control"). Turn it on for Android Auto there, or with
     `adb -s emulator-5554 shell cmd notification allow_listener 'com.google.android.projection.gearhead/com.google.android.gearhead.notifications.SharedNotificationListenerManager$ListenerService'`
     then go back. The car screen then shows Android Auto (Google Maps first, until you pick AutoNavAlerts).
3. Install the APK and do the app set-up (§2.3), using `adb -e install -r -i com.android.vending …` (`tools/bench.sh install` does this). On the emulator also grant car speed if you skip the prompt: `adb -e shell pm grant uk.damiendye.autonav com.google.android.gms.permission.CAR_SPEED`.
4. Start the DHU with `tools/bench.sh car` (it does the `adb forward` and keeps the DHU's console open). **To load a new build while the DHU is up, use `tools/bench.sh reload`**, never a bare `adb install -r`: it stops the head unit, stops the app, installs, and starts the head unit again (owner, 2026-10-23: "when you load new versions start and stop properly"; a reinstall under a connected car screen left the map flat with the car centred, then with the car mid-screen). A running `tools/drive.py` carries on. After a reload take a screenshot and check the car's place. **The head unit is right-hand drive by default** (the app is for the UK; owner, 2026-12-26, DESIGN.md §1.3, §15.3): `BENCH_DRIVER=left tools/bench.sh car` for left-hand drive, `tools/bench.sh car mg` for the owner's MG's screen (1920×720 at 240 dpi, needed for U13), `tools/bench.sh car WxH@dpi` for any other size (U14). With the phone attached too, set `ANDROID_SERIAL=emulator-5554`. The default `bench` profile is the 1080p screen with touch **and** a rotary controller, so it can be driven from scripts:
   - `tools/bench.sh dhu screenshot /tmp/car.png` saves the car screen (GNOME blocks desktop screenshots)
   - `tools/bench.sh dhu dpad up|down|left|right|click|back` moves and presses the rotary focus (the DHU has no tap command)
   - Restarting the DHU (`bench.sh stop` is the whole bench; to restart only the DHU, kill it and run `bench.sh car` again) reopens the last navigation app.
   - **How it works:** the DHU reads console commands from its standard input and **quits when that input ends**, which is what happens to any program started in the background. `bench.sh car` therefore runs it as `tail -f /tmp/autonav-bench/dhu.in | ./desktop-head-unit -c config/bench.ini` in its own process group (`setsid`), writes the group id to `/tmp/autonav-bench/dhu.pid`, and `bench.sh dhu <command>` appends a line to `dhu.in`. `bench.sh stop` kills the whole group. The DHU's output goes to `/tmp/autonav-bench/dhu.log`; a good start ends with `connected.` and `SSL negotiation finished successfully`.
   - `config/bench.ini` is made fresh on each start from the DHU's `default_1080p.ini` with `controller = true`. Pass another profile name to use it as is: `tools/bench.sh car default_sensors` (car speed and GPS, §6.4a), `default_720p`, `default`, `rotary`.
   - **Screenshots** are 1920×1080 PNGs of the car screen only (no window frame). The DHU writes the file a moment after the command; wait about 2 s before reading it.
   - **Rotary focus** is invisible until the first `dpad` press. With touch also on, the focus ring may not show at all; if you can't see where it is, restart the DHU instead of guessing.
   - **`dpad` can run off our lists into Android Auto's launcher, whose Exit ends the session.** Open our screens with the bench hooks of step 5a instead.
   - **Never uninstall an app while the head unit is connected**: Android Auto's projection dies and the DHU closes (2026-10-27). Stop the DHU first.
5. **Moving the car along real roads:** `tools/drive.py` drives the emulator's GPS along a road route at a steady speed, looping until stopped (Ctrl+C, or kill it).
   - **Options:** `--via "lon,lat;lon,lat;…"` waypoints (**longitude first**; default: a ~20 km loop around central London: Trafalgar Square, Tower Bridge, the City, King's Cross, Baker Street, Hyde Park Corner, Buckingham Palace), `--mph` (default 30), `--hz` positions a second (default 5), `--once` to stop after one lap, `--serial` (default `emulator-5554`, or `$ANDROID_SERIAL`).
   - **Driving under, at and over the limit (`--limits`):** the posted limit of each road comes from OpenStreetMap (`maxspeed`, one Overpass query over the route's bounding box, retried if Overpass is busy). The car takes turns **under** (limit − 6 mph, at least 10), **at** (the limit) and **over** (limit × 1.1 + 4 mph), changing every `--stint` metres (default 1500); `--pattern` sets the order (default `under,at,over`, e.g. `--pattern over,at`). Only roads within 20 m running the car's way count (not side roads at a junction); with no known limit it keeps the last one. Speed changes ramp at about 1.5 m/s². Each change is logged: `13:03:57   0.0 km  53.37854,-1.46344  limit 30  under -> 24 mph`.
   - **Sheffield → Derby on the A61** (58 km: 41.7 km A61, 15.6 km where it runs with the A38): `--via "-1.46344,53.37854;-1.47367,53.32638;-1.44422,53.27323;-1.42256,53.25212;-1.42389,53.22839;-1.41853,53.20159;-1.41658,53.17270;-1.41308,53.15087;-1.40781,53.12542;-1.39192,53.09387;-1.45958,52.94868;-1.46574,52.93094" --limits --once`. Waypoints were taken from the A61's OSM geometry; a waypoint on the wrong carriageway makes OSRM loop round (check the legs' lengths).
   - **An average-speed zone:** pick a stretch in your own download and drive it with `--via "<start>;<far end>;<start>" --limits --pattern over,at --stint 5000 --once`: through its cameras over the limit, then back through them at it. Keep the waypoints out of the repo (PGW data).
   - **Driving the app's own route (`--route app`):** set the route in the app (route preview or guidance, DHU up, debug build), then `tools/drive.py --route app --limits --once`. It asks the app for its current route (the bench hook `--ez route true`, step 5a, writes `files/bench/route.csv`) and drives exactly that, so the drive never leaves the guided route. Without it the drive follows OSRM's route, which can differ completely from Mapbox's, and Mapbox keeps rerouting. `--route FILE` drives a saved copy (`lat,lon` per line); keep exported routes out of the repo. Order: route preview → wait for `routeStatus=OK` in `debug-nav` → Go → `drive.py --route app`.
   - **Route:** fetched once at start from the public OSRM demo router (`router.project-osrm.org`), driving profile, full geometry. Only the waypoints are sent. It's a free demo service: fine for a bench, not for heavy use. "Routing failed" means OSRM couldn't route between the points (usually a waypoint off the road network).
   - **Positions:** every `mph × 0.447 / hz` metres along the route, sent with `adb emu geo fix <lon> <lat> 20 12 <knots>` (altitude 20 m, 12 satellites, speed in knots). The emulator takes no heading. Its `gps` location reports `bear=0.0` (north) on every fix, while the fused one has a bearing worked out from the movement (`dumpsys location`). The app now ignores a GPS bearing more than 60° from the track it has moved along (DESIGN.md §11); before that, every camera on a road heading away from north failed the direction check on the bench. `adb emu geo nmea` is accepted but **ignored** by current emulator images, so NMEA can't add a heading.
   - **Check it's moving:** `adb -e shell dumpsys location | grep 'last location=Location\[gps'` should show the position changing and `vel=` near your speed in m/s (13.4 at 30 mph).
   - **Running it in the background:** `nohup python3 -u tools/drive.py … > /tmp/autonav-bench/drive.log 2>&1 &` (the `-u` makes its one-line summary appear in the log straight away).
   - **Passing real cameras:** the camera database is in the app's private storage. On a debug build copy it out with `adb -e exec-out run-as uk.damiendye.autonav cat databases/poi.db > poi.db` (also `poi.db-wal` and `poi.db-shm`, or recent changes are missing), and keep it **out of the repo** (PGW data). For each chosen camera, add a waypoint about **120 m before it** (opposite its `bearing`) and one **on it**, so OSRM drives through it in the enforced direction; then check the route really passes them (within 25 m, heading within 45° of the bearing). Keep the waypoints out of the repo too: they give the cameras' places away.
   - **Jumps:** starting a new route far from the last position makes the car "teleport". The car map used to stay stuck where it was; it now follows again on its own within about 5–10 s (DESIGN.md §8, follow watchdog). A jump of more than 1 km between fixes now ends any average-speed zone (DESIGN.md §11 step 8).
   - **Realism options** (a clean centreline at a steady rate is the one thing a real phone never gives you):
     - `--noise M`: position wander of about M metres, drifting slowly like a real receiver (AR(1)), not white jitter. `--noise 6` is a fair phone on a dashboard.
     - `--speed-noise P`: the reported speed varies by ±P%.
     - `--dropout S,EVERY`: no fixes for S seconds every EVERY seconds (a tunnel, a bridge).
     - `--rate-jitter`: irregular fix spacing around `--hz`, as a real phone delivers it.
     - `--hold N`: sit at the start point for N seconds before moving (a parked car; add `--noise` for parked wander).
     - `--stop-at "lon,lat" --for N`: stop at that point on the route for N seconds, then carry on.
     - `--crawl-mph N --from "lon,lat" --to "lon,lat"`: crawl at N mph between those two points (queueing past a camera), the normal `--mph` elsewhere.
     - `--car-speed` / `--car-location` (with the DHU started on the `default_sensors` profile, §6.4a): feeds the DHU's sensor console in lockstep with the emulator's GPS, so the app gets a real car feed and a real car↔phone handover. `--car-lag MS` delays the car feed; `--car-noise M` gives it its own wander. `--car-dropout S,EVERY` drops only the car feed (the `handover` scenario uses it; plain `--dropout` drops the phone's fixes); `--car-only` feeds the head unit and not the emulator.
     - `--record out.csv`: writes every fix sent, in the app's drive-recording layout.
     - `--replay file (at X× the reported speed is scaled by X too, so motion and the time-based alert distances agree).csv [--speed X]`: drives the emulator from a phone **drive recording** (Settings → Diagnostics, docs/SETTINGS.md §1.8) at real time or X×. Only position and speed can be injected; bearing and accuracy are covered by the JVM replay (G10).
     - `--bearing` (**experimental**): tries to send a heading through the emulator's gRPC `setGps`; falls back to `geo fix` (no heading) if the image doesn't take it.
   - **All the scenarios at once, without an emulator:** `./gradlew :core:test --tests "*ScenarioDrivesTest*"`, a few seconds. Run it after any change to the alerts; the scripts below are for the car screen, the voice and Mapbox's road ahead (DESIGN.md §15.1).
   - **Several scenarios in one drive** (owner, 2026-12-31): `tools/scenario.sh one-drive`, about 4 minutes, for A16–A19, A22 and A27 together; it prints PASS or FAIL for each, and takes pictures by day and at night. The single scenarios are for looking into one that failed.
   - **Scenarios:** `tools/scenario.sh <name>` imports the scenario's test cameras through the bench hook (`--es import`, step 5a), runs a scripted drive with the options above and says what to look for in the logs (§7):
     | Scenario | What it does | Pass when |
     |---|---|---|
     | `parked-then-go` | Parks 60 s with noise, routes somewhere (preview), presses Go (`--ez go true`), then drives | No `Guidance stop` in `debug-nav` for 5 minutes; `watchdog skip (preview)` then `skip (guiding)` |
     | `bend-camera` | An ~85° bend over ~120 m (B6014 at Stretton) with a camera 80 m past the apex, at 30 then 50 mph, `--noise 5` | One `enter`, three stages, at most one verdict change per pass |
     | `wrong-way` | A ONE_WAY camera driven against its bearing, then a BOTH camera | ONE_WAY: no stage, drawn dimmed with its arrow; BOTH: alerts |
     | `crawl` | 3 mph and 6 mph past a camera (either side of the 2 m/s moving gate) | PASSING fires in both, once the camera was ahead and valid |
     | `two-cameras` | 30 mph past two pairs of cameras 134 m and 122 m apart, so one's PASSING comes with, or during, the next one's 2nd alert | A27: PASSING spoken and shown at once, the other alert after it (`cutIn`, then its `start` again, or stale) |
     | `handover` | Car feed on, dropping out 5 s every 60 s | `Location source car→phone` within 2 s of each dropout, and back when it returns |
5a. **Driving the car screen from adb (debug builds):** the DHU's window can't be clicked from a script and its `dpad`/`dpad rotate` commands don't move focus into the app's screens, so debug builds have a bench hook, `BenchReceiver` (in `app/src/debug`, so release builds don't have it; protected by the DUMP permission, which only adb's shell holds). Always add `-p uk.damiendye.autonav` (Android only delivers explicit broadcasts to manifest receivers):
   - `adb -e shell am broadcast -a io.autonav.alerts.BENCH -p uk.damiendye.autonav --es q "Mum"`: opens Search with "Mum" typed in (the same navigate intent Assistant sends)
   - `… --es geo "53.38,-1.47"`: route preview to that point
   - `… --es contact "Mum"`: as if the first matching contact row was tapped (locate, cache, route preview); logcat `Bench: Contact Mum (Home): Found(…)`
   - `… --es zoom -2`: like tapping − twice; logcat `Bench: Zoom now 15.5`
   - `… --es banner "'Speed camera'"`: a test alert banner for 8 s; logcat `Bench: Banner at x=… y=… W×H in W×H`
   - `… --ez go true`: presses **Go** on the route preview that's showing (so a script can start guidance), only once its route is there, as the screen does; while it's loading logcat says `Go not pressed: the route … is still loading` and nothing happens (2026-11-01: a Go 0.2 s after the destination started guidance with no route, so no turn card and the car mid-screen). Wait for `Guidance routeStatus=OK` first
   - `… --ez route true`: writes the app's current route to the app's `files/bench/route.csv` (`lat,lon` per point; logcat `Bench: Route: 1912 points to …`), for `tools/drive.py --route app` (step 5)
   - `… --es tap 40,200`: a tap on the map at that surface pixel, as the host delivers it (the DHU has no tap command); `debug-nav` `Map tap … hit=` says what it hit
   - `… --es import "'Demo fixed cameras.csv'"` and `--es bridges demo_bridges.zip --ei vehicle 310` (files put in `files/bench/`): made-up cameras and low bridges, with the vehicle height in cm. Screenshots for the public use these, never PocketGPSWorld's data (hard rule 6)
   - `… --ez more true` / `--ez records true` / `--ez recents true` / `--ez layers true` / `--ez search true`: opens More / More → Alerts / Recents / More → POI layers (each set with its map icon) / the empty Search screen, for screenshots
   - `… --ez engine true`: writes the alert engine's snapshot to `alert-debug` and logcat (the same as Settings → Diagnostics → Engine now: last fix, stats, cache, route state, mutes, the 5 nearest POIs with their verdicts, the speech queue)
   - `… --ez diag true`: prints the last 100 lines of each debug log to logcat
   - `… --es import "<file>"`: imports a POI file from the app's own `files/bench/` folder (a debug app can't read `/sdcard/Download` without a storage grant). Put it there first: `adb -e push f.gpx /data/local/tmp/ && adb -e shell run-as uk.damiendye.autonav mkdir -p files/bench && adb -e shell run-as uk.damiendye.autonav cp /data/local/tmp/f.gpx files/bench/`. A `.csv` uses the scenario layout `lat,lon,name,speed,heading,dir` (override with `--es csvcols "0,1,2,3,4,5"`). Re-importing a file replaces its set. logcat `Bench: Import f.gpx: 3 imported, 0 skipped, set=36`. `tools/scenario.sh` imports its cameras this way, so no phone-side import is needed
   - The DHU's `screenshot` command shows the result. Taps by a person on the DHU window work as normal.
6. **Or with the emulator's own controls:** open the emulator's **Extended controls (⋯) → Location → Routes**, plan a route (or load a GPX/KML under **Single points → Load GPX/KML**), set the playback speed, and press **Play route**. The phone's GPS then moves along it, so camera alerts work in **free drive**, without the Simulate button.

---

### 3.1 A phone without Google: /e/OS (2026-12-30)
- The emulator images are x86 and can't run ARM code: build with `./gradlew :app:assembleDebug -PbenchX86` (debug only) and install that.
- As they come they have no car screen: Android Auto is ARM only. They test the phone app, the logins, the downloads and the voice. §3.2 adds Android Auto to /e/OS 16.
- Its speech engine is eSpeak, which has no voice for the first few seconds after a fresh install (ISSUES B26): Settings shows the red **Speech** card, then it goes by itself. Then a set's **Test speak** speaks British English. To see it again: `adb shell pm clear com.reecedunn.espeak`.
- **Every test phone is English (United Kingdom) only** (owner, 2026-12-30). The Android 16 emulator ignores `-change-locale`: add it in Settings → Languages, then remove English (United States).

### 3.2 Android Auto on /e/OS 16 (2026-12-30)
Works on the `eos-a16` emulator with Android Auto 18.3 and microG: the car screen, the map, and speech from eSpeak. A real /e/OS phone is ARM, so it needs only step 5 (docs/INSTALLATION.md §4).

**What stands in the way**
- The emulator is x86 with no ARM translator, so Android Auto won't install (`INSTALL_FAILED_NO_MATCHING_ABIS`). Google's image of the **same Android version** has one. The Android 16 files don't load on /e/OS 14.
- Android Auto won't start without the Google app, Google Maps and Google's speech app: "Something went wrong. To use Android Auto, first download these apps to your phone".

**This turns off the emulator's system protection.** Do it only on a test emulator, never on a phone. Copy `~/.android/avd/eos-a16.avd` and its `.ini` first, with the emulator stopped.

1. **Unlock.** Start it with `-writable-system` (always, from now on). Turn on Developer options → **Rooted debugging**. Then:
   ```bash
   E="adb -s emulator-5562"
   $E root && $E remount && $E reboot        # after the restart: root and remount once more
   ```
2. **Get the files** from the Google image in the SDK. Its second partition is `super`; the laptop can't open its file system, but the emulator can:
   ```bash
   G=$ANDROID_HOME/system-images/android-36/google_apis_playstore/x86_64
   dd if=$G/system.img of=super.img bs=1M skip=2 count=2222
   lpunpack -p system super.img . && lpunpack -p product super.img .
   $E push system.img product.img /data/local/tmp/
   $E shell 'cd /data/local/tmp; mkdir -p g mp; mount -t erofs -o loop,ro system.img g; mount -t erofs -o loop,ro product.img mp'
   ```
3. **Add the translator** (about 13 MB), in `$E shell`:
   ```bash
   G=/data/local/tmp/g/system
   cp -a $G/lib64/libndk_translation* $G/lib64/libberberis* $G/lib64/arm64 /system/lib64/
   cp -a $G/bin/arm64 $G/bin/ndk_translation_program_runner_binfmt_misc_arm64 /system/bin/
   mkdir -p /system/etc/binfmt_misc; cp -a $G/etc/binfmt_misc/arm64_* /system/etc/binfmt_misc/
   cp -a $G/etc/cpuinfo.arm64.txt $G/etc/ld.config.arm64.txt /system/etc/; cp -a $G/etc/init/ndk_translation.rc /system/etc/init/
   for f in /system/build.prop /vendor/build.prop /vendor/odm/etc/build.prop; do
     sed -i -E 's/^(ro\.[a-z]+\.product\.cpu\.abilist(64)?)=x86_64$/\1=x86_64,arm64-v8a/; s/^ro.dalvik.vm.native.bridge=0/ro.dalvik.vm.native.bridge=libndk_translation.so/' $f
   done
   printf '\nro.dalvik.vm.isa.arm64=x86_64\nro.enable.native.bridge.exec=1\nro.berberis.version=16.0.0\nro.berberis.flags=accurate-sigsegv\n' >> /system/build.prop
   ```
   Restart. `getprop ro.product.cpu.abilist` must say `x86_64,arm64-v8a`.
   **After every start** root has to read the translator's files once, or Android Auto closes at once ("unable to open the file /system/bin/arm64/app_process64: Permission denied" in `logcat -b crash`): the overlay `remount` made lets apps at a file only when root has looked at it since the start.
   ```bash
   $E root; $E shell 'find /system/bin/arm64 /system/lib64/arm64 -type f -exec head -c1 {} \; >/dev/null'
   ```
4. **Install Android Auto**, copied from a phone or from `auto-bench` as in §3 step 2, with `$E install-multiple -r *.apk`.
5. **Install the three apps it asks for**, keeping eSpeak as the voice:
   ```bash
   $E shell settings put secure tts_default_synth com.reecedunn.espeak
   $E shell 'cd /data/local/tmp/mp; for f in app/GoogleTTS/GoogleTTS.apk app/Maps/Maps.apk priv-app/Velvet/Velvet.apk; do cat $f | pm install -S $(stat -c %s $f); done'
   ```
6. **Connect** as in §3: notification access, developer mode, Unknown sources, Start head unit server. Our app there is the `-PbenchX86` build. Then:
   ```bash
   BENCH_SERIAL=emulator-5562 tools/bench.sh car bench
   ```
   `BENCH_SERIAL` names the emulator when several run; without it `bench.sh` takes the first.

## 4. Test data: getting POIs on your test route
Alerts only fire for POIs that are **on the road you're driving** (within 40 m of your path in free drive, widening to 12° off-axis beyond 192 m so bends don't lose the 1st alert, or 50 m of the route ahead when navigating) and that **face your direction of travel**. Use one of these:

| Option | How | Notes |
|---|---|---|
| **PocketGPSWorld data** | Cameras tab → **Sync now**. Plan a test route along a road you know has cameras (e.g. a SPECS average-speed stretch, or a road with fixed cameras). | The most realistic. Needs your subscription. |
| **Report-then-replay** | Start a Simulate drive (§5), and at a few points tap the **camera with a plus**, then **Fixed**. Then simulate the **same route again**. | The **My reports** set now has POIs exactly on the route, facing your direction. This also tests the report flow. Mobile reports expire after 24 h; use **Fixed**. |
| **A hand-made GPX file** | Make a file like the one below and import it on the **POIs** tab | You control everything. Put each point on the **centre of the road** and set `course` to the **direction of travel** (0 = north, 90 = east). Get coordinates by long-pressing the road in any map app. |

```xml
<?xml version="1.0" encoding="UTF-8"?>
<gpx version="1.1" creator="bench-test">
  <!-- Replace with points on your test route. course = direction of travel in degrees. -->
  <wpt lat="53.80000" lon="-1.55000"><name>Test camera 30</name><course>90</course><type>Fixed</type></wpt>
  <wpt lat="53.80100" lon="-1.54000"><name>Test camera 40</name><course>90</course><type>Fixed</type></wpt>
  <wpt lat="53.80200" lon="-1.53000"><name>Both ways 30</name><type>Fixed</type></wpt>
</gpx>
```
- A number in `<name>` such as "30" becomes the speed limit.
- A point without `<course>` applies in **any** direction.
- For a "both directions" point, use a CSV with a Dir column (`both`) instead.

---

## 5. Running a simulated drive
1. On the phone: **Settings → Bench testing → Simulate speed**. **1×** (real time) is the most realistic for alerts. Use 2× or 4× for long routes.
2. On the DHU: **Search** (magnifier) → type a destination a few miles away → pick a result.
3. On the route preview, press **Simulate** (top right) instead of **Go**.
4. The car drives the route. The turn cards update, the voice speaks, markers update, and POI alerts fire as you pass them.
5. Press **Stop** at the end of the trip, bottom left, to end the drive early; on arrival guidance ends by itself with a toast. On the DHU, Android Auto's own "auto drive" developer option also starts a simulation if a route is set.

> While simulating, the alert engine uses the **simulated** position instead of the phone's GPS. The phone itself stays still.

---

## 6. Test checklist
> Rewritten for the Mapbox version on 2026-12-30, from the code. **Most of it has not been run on this version yet**: CHECKPOINT.md §4 says what has.

Work through these and tick off each expected result. "DHU" means the car screen and "phone" means the AutoNavAlerts phone app.

### 6.1 Setup and error states
| # | Steps | Expected |
|---|---|---|
| S1 | Phone Settings → Mapbox account: **Log out**, then open the app on the DHU | The car says "Finish setup on your phone: Log in to Mapbox in the phone app's Settings." and no map is made |
| S3 | Log in again on the phone | The map loads and follows your position, with traffic shown |
| S3a | With the DHU showing the set-up card, log in on the phone; **don't** reconnect. Then log out | The card clears within a second or two and the map loads; after logging out the card comes back, still without a reconnect (DESIGN.md §1.4, owner 2026-10-25) |
| S5 | Fresh install (not logged in), open the phone app | No crash. It opens on Settings, with **Log in to Mapbox** at the top |
| S6 | Fresh install, not logged in, open the app on the DHU | No crash. The car screen says to log in on the phone.
| S6a | Type a wrong token, and one starting `sk.` (made up) | Each is refused in plain words and nothing is saved; a secret one is never sent (DESIGN.md §19.7a) |
| S7a | Phone locked with a PIN and its screen off, location allowed "While using the app", car connected, drive past a camera with the map up; again with music in front | The map keeps moving on the car display and all three alerts come. Settings never offers "all the time" |
| S7 | Settings → Permissions → **Allow** | The prompts include car speed; the "Car speed" line turns ✓ |
| S8 | Settings → Backup → **Save settings backup…** → save to Downloads | Toast "Settings backup saved". `adb -e shell cat /sdcard/Download/autonavalerts-settings-*.json` shows `"app": "AutoNavAlerts"`, `"format": 1`, the settings, `secrets` with the Mapbox token and PGW login, and one entry per set. (Don't paste its output anywhere: it has both.) |
| S9 | Change a few settings (e.g. Units km/h), then **Restore from backup…** → pick the file | A dialogue lists the backup's date, "Mapbox token: included", "PocketGPSWorld login: included (name)", and "Set settings: N sets, N of them match sets on this phone". **Cancel** changes nothing; **Restore** puts the settings back and says "Restored settings, Mapbox login, PGW login and N sets." |
| S10 | Restore a file that isn't a backup (any other JSON or text file) | "This isn't an AutoNavAlerts settings backup"; nothing changes |
| S11 | Fresh install (uninstall/reinstall) → Restore → allow the permissions → Cameras → download → Restore again | Both logins come back on the first restore and the car map works; after the download the second restore matches every PGW set |

### 6.2 Map, search and guidance
| # | Steps | Expected |
|---|---|---|
| M1 | Drag on the map, then tap **recentre** (⊕) | It pans, then snaps back to following the car, tilted |
| M2 | **Zoom +/−**, then a pinch gesture on the DHU | It zooms in and out |
| M3 | **Search** with the box empty | Recent places are listed (after M5) |
| M4 | Type 3+ letters | Suggestions appear with distances, nearest first |
| M5 | Pick a result → preview → **Go** | The preview shows the time, distance and traffic. After Go: Mapbox's turn at the top left with its lanes, and at the bottom left the time, distance and arrival with Stop |
| M6 | During guidance, open a media app (§6.5) | The turn info shows in Android Auto's rail/widget |
| M7 | With the cluster config (§2.4) | The cluster shows the next turn |
| M8 | Simulate to the end of the route | Guidance ends by itself: "You have arrived" is spoken and shown, the turn and the trip with its Stop go; `debug-nav`: `Guidance arrived` then `stop caller=ARRIVED` (DESIGN.md §8 "Arrival") |
| M9 | Search (empty) → **All recents** → the delete icon on a row (car API 6+) | The row is removed. On older hosts, tap the row → **Remove from recents**. |
| M10 | All recents → **Clear all recents** → Yes | All recents are removed; favourites stay |
| M11 | Switch DHU day/night (DHU console `help` lists the command) | The map switches between day and night styles |
| M13 | Phone Settings → Permissions → **Allow contacts**; add a contact with a Home address (`adb -e shell am start -a android.intent.action.INSERT -t vnd.android.cursor.dir/contact -e name "Test Mum" -e postal "10 Downing Street, London SW1A 2AA"`, then Save) | The Contacts line turns ✓ and **Clear contact locations** appears |
| M14 | Car → Search → type "test" (or "mum") | "Test Mum" is the first row (contact icon, "Home · 10 Downing Street, London SW1A 2AA"), above the places found |
| M15 | Pick the contact row | Route preview to 10 Downing Street titled "Test Mum (Home)"; Recents now has "Test Mum (Home)" with the address |
| M16 | Search "test" again | The contact row now shows its distance (the location is cached); picking it doesn't look the address up again |
| M17 | Car → Search (empty) → **Contacts** → type a name | Contacts only, no other places |
| M18 | A contact address that matches several places with no postcode match (e.g. "High Street") | The list shows "Which address for <name>?" rows; picking one routes there and remembers it |
| M19 | Revoke contacts in Android settings, then search | No contact rows and no Contacts entry; places are found as before |
| M12 | During a free drive, restart `tools/drive.py` with a route a few km away | The car map jumps to the car (`debug-nav` `view jump …`) |
| M20 | Park (`tools/drive.py --hold 60 --noise 4`), Search → a destination → leave the preview showing for 15 s → **Go** → the car moves | The route **stays** for the whole drive; no `Guidance stop` in `debug-nav` |
| M21 | While guiding, tap **Stop** at the end of the trip, bottom left; separately, start a route in another navigation app on the DHU (the host stops ours) | Both: the turn and the trip go. `debug-nav`: `Guidance stop caller=DRIVER`; and `Session hostStopNavigation` then `Guidance stop caller=HOST` |
| M22 | Route preview → **Back** without pressing Go; again with **Back** while the preview is still loading | `debug-nav`: `preview abandoned`; no route is left drawn |
| M22a | While guiding, Search → another destination → preview → **Back** | The guided route is as it was, same destination. Repeat with **Go** instead: guidance switches to the new destination |
| M24 | Arrive (M8) with a camera report drafted on the way | The arrival toast, then the phone's "N camera reports to check" notification; nothing left on the car screen to clear |
| M25 | Route → **Go** → **Stop**, then open **Search** (empty) | It lists the destination you just went to; `debug-nav`: `Guidance Places remember …` |
| M26 | **Voice destination:** tap the **mic** on the search box and say a town (or Assistant: "navigate to <town>") | A results list or the route preview, or "No results for …". Never a silent empty list. `debug-nav`: `Search submitted len=…` then `Search searchbox n=… status=…`, or `NavigateIntent …` for Assistant |
| M27 | **Contacts list:** Search (empty) → **Contacts** | A pickable list of contacts with addresses, recently used first then A–Z, within the host's list limit, each row "Name — Home · 12 High St · 3.2 mi". Tapping one locates it and opens the route preview. The last row, **Search contacts…**, opens the typed search (M17). |

| U1 | **Hard rule, after every UI change:** `tools/bench.sh dhu screenshot` during guidance (route → Go → driving) | **Nothing dead on screen, nothing shown twice**: one turn (top left), one speed and limit (bottom right, over the road's name), one trip with its Stop (bottom left), one road name, one alert surface, and on the right sound, traffic report and overview under Search, camera and More. None of Android Auto's own cards. Mapbox's logo is over the trip (DESIGN.md §19.5a) |
| U2 | **Hard rule, any screen with a ticker or a collector:** open it with the car parked (`--ez more true`, the home map, Alerts, GPS) and take six screenshots 0.7 s apart (`for i in 1 2 3 4 5 6; do tools/bench.sh dhu screenshot /tmp/s$i.png; sleep 0.7; done`), then diff consecutive pairs | **Every pair identical** (no rows drawn twice or shifted; `debug-nav` shows no refresh churn). A judder once a second means a template is being re-sent with unchanged content: fix it, don't accept it |
| U3 | Guidance on the DHU (route → Go) | Mapbox's turn with the road and its shield, lanes when they matter; the limit in a red ring beside the speed, which is **red over the limit**; the trip and the road's name along the bottom. Tap each button: `debug-nav` `Map tap … hit=sound`, `report` |
| U4 | `tools/bench.sh dhu night`, then `day` | The map and every panel and button follow: dark by night, light by day, the turn too; `debug-nav` `Map dark=true` / `false`. Nothing redraws while it holds still (U2) |
| U5 | Screenshot free drive, then the same spot in guidance, then guidance with `--es banner "'Speed camera'"` | The car is centred across the map at the **same pixel (±10 px)** in free drive and guidance, and sits **above** the camera alert, never under it (DESIGN.md §8 "Where the car sits"). Also **right after a fresh start, before any route**: tilted, car in the same place |
| U7 | Free drive past PGW cameras, then a built-in-icon POI with a limit; DHU screenshot | every camera marker (PGW download icon, or the built-in camera icon for a report) is the icon alone, with **no** small limit badge in the corner, and its direction arrow's head shows past the icon; a non-camera POI with a limit keeps its badge; a facing-away camera is dimmed with its arrow (DESIGN.md §7, owner 2026-10-23) |
| U9 | During guidance, press **Stop**; screenshots before and 1 s and 3 s after | Same zoom, tilt, map type and car place before and after (DESIGN.md §8, owner 2026-10-23) |
| U10 | Open the DHU's media panel (tap the YouTube Music rail icon) so the map shares the screen; screenshot; close it; screenshot | The car is centred across the map area each time (±10 px of its horizontal middle), same height as before; `debug-nav` shows `visible Rect(…)` changing and the car moving with it (DESIGN.md §8 "Where the car sits", owner 2026-10-23) |
| U10a | With the media panel up, `tools/bench.sh reload` (Android Auto 18.0 sends no area to a restarted app), a camera alert or `--es banner`, screenshots in free drive and in guidance; again without the media panel | Within 2 s of the map appearing the car is at the horizontal middle of the map shown (±10 px: 688 on the split DHU, 1000 full width), with every panel and button of ours inside the map and the alert on the car's middle where it fits; `debug-nav` shows `layout probe opened`, `visible Rect(…)`, `layout probe closed (report)`, then `centre ok` (hard rule 13, DESIGN.md §8 "The car centres itself") |
| U9a | During guidance on a long bench drive along the app's own route (`tools/drive.py --route app --limits --hz 1 --once`), check the car's place in a screenshot every few seconds for ten minutes | The car never leaves its spot (within a tenth of the screen each way), reroutes included; `debug-nav` has no `centre again`
| U9a | Start the car screen with no position yet, at 800×480, the MG's size and 1080p | The whole UK in the visible part of the map, then the car at once with the first position (DESIGN.md §19.5). Passed 2026-12-30 at all three, with the music card |
| U9c | With the music card beside the map: open More and go back, twice; the same with Search | Mapbox's logo is at the bottom left of the visible map each time (DESIGN.md §19.5). Passed 2026-12-30 at 1080p |
| U9b | Open Search, More and the camera list and come back, six screenshots 0.5 s apart from the moment the map is back | The map faces the way the car goes from its first picture, and doesn't turn. The same after a minute parked: the last direction (DESIGN.md §19.5, owner 2026-12-30) |
| U12 | Free drive on the motorway at 55 mph (`drive.py`), screenshot; set the same destination, Go, screenshot at the same spot; press − twice, screenshot; Stop, screenshot | The road scale and the car's pixel are the same with and without the route; after − − both show the same wider view; the route preview shows the whole route; Stop leaves the view as it was; recentre after a pan comes back at the chosen zoom (DESIGN.md §8 "One view with and without a route", owner 2026-10-24) |
| U13 | **Right-hand drive, the default** (`tools/bench.sh car mg`, the owner's car's screen). Free drive, a route preview and guidance, each full width and beside the media panel; open and close the panel in free drive and during guidance; then eight fresh connections, every other one after `am force-stop uk.damiendye.autonav`. Then once with `BENCH_DRIVER=left` | The car is at the middle of the map shown every time (±16 px): **1203** beside the panel (map 630–1776), **894** full width (12–1776). `debug-nav`: beside the panel `panel Span(left=630, right=1776)`, `layout probe opened (…)` at most once per change of layout, then `centre ok x=1203`. Judge by the screenshot and the last `visible Rect`, not by `centre ok` alone: it measures against the app's own idea of the middle (hard rule 13, DESIGN.md §8 "The car centres itself" 6) |
| U14 | **Any screen size** (owner, 2026-12-26): `tools/bench.sh car` at `800x480@160`, `1280x720@160`, `mg` and `1920x1080@120` (1080p is the largest size taken; owner, 2026-12-26); free drive and then guidance on each, moving, a screenshot a second for half a minute | On each the car is at the same pixel (±10) in free drive and in guidance, in the middle of the map shown, just above where the alert banner shows, and stays there while the map moves; no two of our buttons and panels overlap (DESIGN.md §1.3, §8 "The car's height is the same") |
| U15 | **Mandatory with every car-screen change: light and dark** (owner, 2026-12-26; the car goes dark when its headlights come on). Moving, on a route: `tools/bench.sh dhu day`, screenshot, `dhu night`, screenshot; the same in free drive, switching both ways | The map and the host's buttons change colour, and all of ours with them, on the first picture after opening too; the alert and the turn stay readable; the car is at the same pixel (±10) before and after each switch, with no rebuild in `debug-nav` (DESIGN.md §8, §15.3) |
| U16 | **Mandatory with every car-screen change: with and without the music card** (owner, 2026-12-26), at `800x480@160`, `mg` and `1920x1080@160`. Android Auto's layout button (the four dots or tiles on its bar) opens and closes the card. In each: free drive and a route, light and dark (U15), with a camera alert up | The car is in the middle of the map's own part (±16 px; the middle of the last `visible Rect` with no card of ours up) and just above the alert; the alert, the panels and the buttons all lie inside that part and none overlaps another (DESIGN.md §8, §12.1, §15.3) |
| U17 | **Every button, at `800x480@160`, `mg` and `1920x1080@160`, light and dark, map alone and beside the music card** (owner, 2026-12-30) | Search, camera report, the 3 dots, sound, traffic report and recentre are one size and shape, light by day and dark at night, none overlapping; + and − stand in a second column. Each tap is in `debug-nav` (`tap … hit=…`), the first one too unless the map is the smaller half (ISSUES L9) |
| U18 | On a route, at 25 mph into a turn, a picture every 3 s | The car stays at the same place on the screen right up to the turn, above the alert |
| U11 | With the media panel up, set a destination (route preview); screenshot. Then Go and Simulate (guidance); screenshot. Close the media panel; screenshot; open it again | The car stays at the horizontal middle of the map's own part (±10 px); the preview shows the whole route in what the host's card leaves free |

### 6.3 POI alerts (simulate past test POIs from §4)
| # | Steps | Expected |
|---|---|---|
| A1 | Drive towards a camera facing your direction | **Passing alert** 5 to 6 s before the camera at your current speed, at least 50 yd (67 m at 30 mph, 156 m at 70 mph, and up to one fix more; owner 2026-12-26, it was 3 s), its words finished before the camera; **2nd alert** passing + 7.5 s (at least 142 m / 155 yd; ~391 m at 70 mph), **1st alert** passing + 15 s (at least 242 m / 265 yd; ~626 m at 70 mph). An average-speed zone still opens and closes at its cameras. `alert-debug`: `stage FIRST poi=… d=… spd=… expectedD=…` with `d` matching speed × seconds, then `Tts … spoken`. Each is a card on the DHU and a spoken alert. |
| A2 | Look at the alert | At the **bottom** of the map, on the car's middle where it fits beside the trip and the road's name, which moves up a line, with the limit and speed, when it doesn't: the POI icon, the text from the set's template and, under it, the distance and the limit. It comes in place, with no slide |
| A2a | Let the 2nd and passing alerts fire for the same camera | The same alert changes in place; it goes after 8 s (7 s for passing) |
| A2b | Tap the alert | It's dismissed |
| A3 | Set editor: change the 1st alert to "Distance 800 yd", save, drive again | The 1st alert now fires at about 800 yd |
| A4 | Set editor: switch the **2nd alert** off | Only the 1st and passing alerts fire |
| A5 | Set editor: turn **Sound** off | Cards only. **No** speech, and no passing alert. |
| A6 | Simulate the **opposite** direction past a one-way camera | **No** alert |
| A7 | A camera on a parallel road or slip road | **No** alert |
| A8 | Two cameras close together at 2×–4× speed | Both passing alerts are spoken; neither is skipped |
| A9 | Average-speed (SPECS) stretch from your own PGW download (§3 step 5) | "Entering average speed zone, 50 mph limit" at the **first** camera, then "Leaving average speed zone" **at the last** camera (not 5 km later). Zone alerts show the set's own icon (SPECS 50) and the limit in the subtitle. |
| A9a | Drive over the limit inside the zone (`--pattern over`) | "Average speed zone, 50 mph limit, you are over the limit", at most every 15 s; the speed panel shows the zone's limit |
| A9b | Pass a single SPECS camera, or join a zone part-way and pass only its last camera | **No** zone starts (no camera ahead to time you against) |
| A9c | Inside a zone, restart `tools/drive.py` a few km away (a jump) | The zone ends silently; no more over-the-limit alerts |
| A9d | Drive a southbound or westbound road on the emulator | Cameras still alert. The emulator's GPS reports bearing 0 on every fix; the app now uses the track instead (DESIGN.md §11). Before this fix, nothing alerted unless you were heading roughly north. |
| A10 | Over-limit: with the default **−0.1%**, drive at or just over a camera's limit (higher simulate speed) | "…you are over the limit" is added to the spoken alert |
| A11 | Settings → **Voice** off | Cards still show, **including the passing card**, with no speech; `alert-debug` has the stages with `spoken=false reason=mute` |
| A12 | The **sound** button on the map | Silent cards for 30 minutes, the passing card included. Tap it again: speech is back. |
| A13 | Before the map has loaded (e.g. right after opening the app), an alert fires | Android Auto's own alert card is used instead, with **Dismiss** and **Mute 30 min**; **Mute 30 min** silences only that set |
| A14 | **More → POI layers**, parked: switch a set off. Then `tools/bench.sh dhu "restrict all"` and tap it again; `restrict none`, open it, and start `tools/drive.py` | Its markers disappear and its alerts stop. Restricted: "Not available while driving". Driving off: the page closes to More |
| A15 | Capture a camera (the button, then a type), then keep driving past the spot | **No** "My reports now" alert on this pass (it's quiet until you're 300 m away); on a later pass it alerts normally |
| A16 | `tools/scenario.sh parked-then-go` (60 s parked with noise, then drive past cameras) | While parked: `alert-debug` has no `stage` lines and no `suppressed reason=notMoving` for the cameras passed later; the engine speed stays under 0.5 m/s and the heading goes to none (`heading src=none`). Once moving, every camera gets its three stages. |
| A17 | `tools/scenario.sh bend-camera` (camera 80 m past a 90° bend, 30 and 50 mph, `--noise 5`) | Silent from the first road; in scope in or after the turn, then PASSING spoken. Only 80 m on, so the 1st and 2nd may be skipped (DESIGN.md §19.6a, owner 2026-12-30; A17a has all three) |
| A17a | `tools/scenario.sh turn-in` (a camera 460 m down a side road, facing our way; no route set) | Straight on past the junction: never in scope, no alert. Turning in: in scope only after the turn, then all three alerts spoken. The script prints PASS or FAIL (DESIGN.md §19.6a, owner 2026-12-30) |
| A18 | `tools/scenario.sh wrong-way` | ONE_WAY camera driven against its bearing: **no** alert, no `stage`, drawn **dimmed with its arrow** (DHU screenshot), `suppressed reason=direction` with the heading/bearing figures. The BOTH camera on the same road alerts both ways. |
| A19 | `tools/scenario.sh crawl` (3 and 6 mph past a camera) | **PASSING fires in both** once the camera has been ahead-and-valid; the 1st and 2nd fire at their metre floors |
| A20 | A straight road at 30 mph with `--noise 6` | All three stages still fire, and there's no `suppressed reason=direction` for a camera facing our way on a straight road |
| A21 | Settings → Alerts → **Alert lead time** 5 s, then 20 s while connected, at 50 mph | At 5: PASSING at about 112 m, SECOND 279 m, FIRST 447 m. At 20: PASSING at about 447 m, SECOND 615 m, FIRST 782 m, with no reconnect |
| A22 | Two cameras facing our way **less than 200 m apart** | **Four** stage events (FIRST and SECOND for the second camera may be clamped together), all `spoken=true` within 8 s; nothing lost in `Tts`: a stage cut off by a PASSING shows `cutIn` and is then spoken, `replaced` or `dropped reason=stale` (A27) |
| A23 | Mute (the sound button, or Voice off), then pass a camera | The **passing card** still shows; nothing is spoken (`spoken=false reason=mute`) |
| A24 | Markers on the DHU, zoomed in on a mix of cameras (screenshot) | Every camera **with a bearing** shows an arrow pointing the way the data file gives (ONE_WAY single-headed, BOTH double-headed, rotating with the map); cameras **without** a bearing have none |
| A25 | **One voice** (DESIGN.md §12.3): a guided drive past a camera | The directions and the alerts are the **same voice**, the phone's default (change it in Android's text-to-speech settings and both change). `debug-nav` `Directions start`, then `Directions say kind=prepare … text="In 300 yards, turn …"` and `kind=now`; `alert-debug` `Tts ready … voice=<the phone's default>` and `Tts start GUIDANCE` |
| A26 | **Directions timing**: town (30 mph) and fast road (60–70 mph) turns; a long straight; a reroute; the sound button; a camera PASSING at a turn; no speech engine (A26a) | Town: "In 300 yards, …" then the instruction about 5 s before the turn; fast road: "In half a mile, …"; a step over 3 km starts with "Continue for N miles"; nothing while rerouting; Mute silences the cameras, not the directions; PASSING is spoken first and the direction straight after (or dropped as stale once past); arrival says "You have arrived". With no speech: `Directions off reason=ttsUnhealthy`, and the turn still shows |
| A26a | **No speech engine** (DESIGN.md §12.3): turn it off with `adb shell pm disable-user --user 0 com.google.android.tts`, `tools/bench.sh reload`, then pass a camera. Turn it back on with `pm enable` | No crash. The car says "No speech engine on your phone. Alerts will show and beep." once; the phone's Settings has a red **Speech** card. The alert shows and beeps. After turning it on, the voice is back within a minute and the card goes |
| A27 | **Two alerts at once** (`tools/scenario.sh two-cameras`; DESIGN.md §12.1, §12.3, owner 2026-12-24): one camera's PASSING comes while the next one's 1st or 2nd is being spoken. Repeat muted (the sound button), and on a route with a direction being spoken | The passing alert is spoken **at once** (`Tts cutIn … by=PASSING`, then `start PASSING`), and the cut-off alert is said again after it, or `dropped reason=stale`. A DHU screenshot burst shows the passing card first, never covered by the other camera's, then the other card as its words start. Muted: the same order with no speech, the passing card for its full 7 s |

### 6.4 Map extras
| # | Steps | Expected |
|---|---|---|
| X1 | Zoom to 11 or closer near POIs | Markers with icons and speed badges. Up to 200, nearest first. |
| X2 | Watch markers during the drive | Cameras **ahead** facing you are full colour, others faded, and the one being alerted is **larger with a red halo**. They update on every GPS fix. |
| X3 | The speed, bottom right over the road's name | Your speed in mph or km/h, updating smoothly. It's the car's speedometer figure when the car provides speed (§6.4a). |
| X4 | Go over the road limit | The speed turns **red**; the limit stays beside it |
| X5 | During a camera alert, on a road with no known limit | The camera's limit appears |
| X6 | Settings → Speed panel off | The panel disappears |
| X7 | **More → GPS**, parked and moving | "Requested 1 Hz" at every speed (`debug-nav` `Location request interval=1000ms min=0`, once at start; the phone's own rate, faster fixes accepted, DESIGN.md §10.2 owner 2026-10-24). "Actual" shows what's delivered (about 5 Hz with `tools/drive.py`'s default `--hz 5`). |
| X8 | Phone Settings | There is no GPS rate card; the car's More → GPS row shows 1 Hz requested and the actual rate delivered |
| X9 | Look at the right of the car map | Search, camera and More along the top; under them sound and traffic report (and recentre once the map is dragged, with a route and without; never while it follows the car). Nothing of ours at the bottom right but the road's name. At `800x480@160` beside the music card all eight buttons are ours, in two columns at the top right, the 3 dots in the corner and Android Auto's own nowhere; the bottom row has the full width, and an alert's words are whole. Close the music card: its 3 dots are back at the top, ours gone. With the card, the limit and speed are over the road's name and clear of the buttons and of an alert. The trip card, the road's name and the alert are the same size with the card and without it |
| X10 | Look for satellite: the map, More, the phone's Settings; then restore a backup that has `"satelliteMap": true` | None of them offers it, and the map stays the road map |
| X11 | While driving, press **−** a few times, wait 30 s | The map stays at your zoom and keeps following the car. Debug: `--es zoom -3` |
| X11a | Press − twice, then More → **Save current zoom as default**; disconnect and connect the car again | The row says "Now 15 · default 17"; back on the map with "Zoom saved for this car"; the next connection of the same head unit starts at 15, and one with another screen (`bench.sh car 800x480@160`) at 17 |
| X12 | Look for + and − in free drive, on a route and after a tap on the map | Always there, at the right-hand edge under the sound, over nothing else; a tap on the bare map changes nothing |
| X14 | Road map while following, then **+** as far as it goes | Traffic colours (green/amber/red) on the roads at every zoom; the map stops zooming in at 17.5 (debug: `adb -e shell am broadcast -a io.autonav.alerts.BENCH -p uk.damiendye.autonav --es zoom 3`) |
| X19 | Open the car map right after connecting (before touching anything) | **Hard rule:** every button is on the right, under the host's More, from the first picture; on the left only the turn, the trip with Stop, and Mapbox's logo |
| X20 | More → **Route options**: Avoid tolls on (default) → route somewhere with a toll road on the fastest way (e.g. the M6 Toll) | The route goes round the toll road. Off: it takes it
| X20a | Turn on several options at once, motorways too, and preview a long route | The route changes with them; when it can't avoid all, the preview says "Can't avoid everything you chose" (DESIGN.md §19.6e) |
| X23 | In a preview with two or three routes, pick another, then Go | The picked row has a green tick (the others an empty circle), each row its traffic and queues, with the route's name on the title line; the map's route changes with it and guidance follows it |
| X24 | Preview a long route with obvious choices (town to town, 100 miles or more) | Up to three rows, each naming its main road, the fastest picked; a route with one sensible way shows one
| X25 | The traffic report button | Six rows; Back sends nothing. **Never pick one on the bench**: it would go to Mapbox (DESIGN.md §19.5b). With "Share usage statistics" off, as it is on a new install, no button; turning it on brings it at once |
| X27 | Parked on a road, and on open ground with no road | On the road its limit shows; with no road the sign shows "–": the sign is always next to the speed |
| X28 | Install over a version that had downloaded speed limits (make `files/osm/` with a file in it on the bench), then start the app | `debug-nav`: `App old speed limits removed=true`; `files/osm` is gone; Settings has no speed-limit card (DESIGN.md §19.6c) |
| X29 | Drive a long route with motorway and towns (`tools/drive.py --via "LON,LAT;LON,LAT" --mph 60 --once`) | logcat `NavSession: Panel limit …` lines follow the roads; "–" only where Mapbox has no limit, and never blinking at junctions |
| X30 | Same drive; watch a stretch with a pending mobile site that faces the other way and turn on map display for "PGW pending mobile sites" | The westbound-only camera isn't drawn while we drive the other way past it (and doesn't alert); cameras for our direction, and those on other roads, are still drawn. Core test `camerasForTheOtherWayOnOurRoadAreFacingAway` |
| X20 | A route in an area the phone has never seen; after 1 to 3 minutes `adb shell "svc wifi disable; svc data disable"` (aeroplane mode leaves Wi-Fi on); drive on, leave the route, then ask for a route to a place just driven past | The map stays drawn with roads and names, the car reroutes, a new route comes and says nothing about traffic; `debug-nav` has `from=OFFLINE` and at most one `map errors` line a minute (DESIGN.md §19.5c). Turn the network on again afterwards. Passed 2026-12-30, 1080p, day map |
| X33 | **More → GPS**, left open while `tools/drive.py` runs, then with the car parked | The row **updates once a second** without reopening: requested/actual Hz, engine speed and dial speed with their sources, heading and its source. Parked, with nothing changing, the list **holds still**: no once-a-second flicker of the rows (the template is only re-sent when a line changed). **Driving, the unchanged rows may fade at a change but never move** (a burst of 90 DHU screenshots 0.1 s apart; DESIGN §8 "no shake") |
| X34 | `tools/drive.py --hz 5 --rate-jitter --dropout 3,45` | More → GPS "Actual" and the `debug-nav` `Location fix … hz=` samples agree with the real rate; each 3 s dropout gives a `Location gap ms=…` line of about 3000 |
| X35 | Limit change ahead on a drive with `--limits` | `alert-debug`: `limitAhead new=… d=… via=…` before each change the panel later shows, the limit in a white, red-ringed round sign on the road ahead (six frames 0.7 s apart while parked near a change are identical, U2), then `limitChanged 50→30` when the panel flips, and "Speed limit changes to thirty ahead" spoken **once** per change. Turning onto a road with another limit: "Speed limit thirty" (`limitTurnedInto`) |
| X37 | `adb shell settings put global animator_duration_scale 0`, then `tools/drive.py --hz 1`, and 30 screenshots 0.2 s apart; then the same with 1, and parked with each | The map has moved in nearly every picture, as much with 0 as with 1; `debug-nav` says `Map animations off`, then `on`. Parked, the pictures are the same. On 2027-01-01 0.2.1 stood still in four of five with 0 |
| X38 | No route: turn off a road into a street with a small roundabout in it and another limit, at 20 mph | The street's limit is spoken, and not the one of the road just left. `debug-nav`: `Horizon junctions: <street> comes back` |
| X36 | Settings → Alerts → **Speed limit lead time**: 20 s, then 10 s; the announcement switched off | `limitAhead announce … d=` is about speed × the seconds, at once, with no reconnect; the camera alerts don't move; the slider is hidden while it is off |

### 6.4b Fuel type and EV mode (DESIGN.md §10.6b)
| # | Do | Expect |
|---|---|---|
| F1 | Settings → Permissions → **Allow**, then connect the DHU set to an electric car | `debug-nav`: `CarData fuel types=[10] … fuel=ELECTRIC`; Settings → Vehicle says "Your car says Electric, so that is used." |
| F2a | Settings → Vehicle → Fuel type **Petrol**, with that DHU connected | Still "Your car says Electric, so that is used." With a DHU that reports no fuel, the setting decides |
| F3 | In each real car | Note whether the car reports a fuel at all: `CarData fuel types=…` or `status=` |

### 6.4c A new vehicle's height (DESIGN.md §6.5a)
The first DHU connection of a fresh install asks; answer it once before other checks.
| # | Do | Expect |
|---|---|---|
| V1 | Connect, stopped, no route, vehicle not seen before | After a few seconds "How tall is your …?" over the map, with **Feet and inches**, **Metres**, **Same as now: …** (when a height is set) and **Don't ask for this vehicle**; light and dark, RHD, all three sizes |
| V2 | **Feet and inches**, type "5 4"; on another vehicle **Metres**, type "1.62" | "Save 5ft 4in" and "Save 1.62 m"; tapping it returns to the map, and Settings → Low bridges shows it |
| V3 | Connect again | Not asked |
| V4 | A new vehicle, and drive off with the question showing | It closes; asked again at the next connection; nothing is asked while moving or with a route |
| V5 | Units **By country**: drive south over the Irish border (made-up GPS), then back | About 10 s after the border the panel, its sign and the alerts change to km/h, then back to mph; `Session units=… (by country)` once each way. With **mph** picked, nothing changes |

### 6.4a Car speed and car GPS (start the DHU with `-c config/default_sensors.ini`)
| # | Steps | Expected |
|---|---|---|
| C1 | DHU started with `default_sensors.ini`, no simulation running | **More → GPS** shows "Location from car · speed from car". The speed panel shows the speed the DHU reports. (Change the DHU's speed and location with its console; type `help` for the sensor commands.) |
| C2 | Settings → **Speed and location source → Phone only** | **More → GPS** shows "Location from phone · speed from phone" |
| C3 | DHU with the default config (no sensors) | Falls back: "Location from phone · speed from phone" |
| C3a | With car GPS in use, look at the log (`debug-nav` `Location …` lines) | The phone stays at "Requested 1 Hz" as the backup. Quit the DHU sensor feed or switch to Phone only: within about 3 s phone fixes drive the alerts again (`Location source car→phone`, `TRACK_RESET reason=`). |
| C3b | Set the DHU's car location onto a road with a test camera, then move it along the road | Alerts fire from the car's position |
| C4 | Car speed at 50+ mph (DHU sensor) | **More → GPS** shows "Requested 1 Hz" (the phone's own rate, whatever the speed) and "speed from car" matching the DHU's figure |
| C5 | During a **Simulate** drive | The simulated speed is used (car speed is ignored), so alerts follow the simulated car |
| C6 | Put the car's GPS **1 km from the phone's**: `tools/bench.sh dhu "location <lat> <lon> 5 20 0 0"` while `tools/drive.py` moves the emulator | **More → GPS** says location from car; the map and the alerts both follow the car's position (DESIGN.md §19.4) |
| C7 | `tools/scenario.sh handover` (car feed dropping 5 s every 60 s) | `Location source car→phone` within 2 s of each dropout and `phone→car` when it returns, each with a `TRACK_RESET`; the speed panel and alerts never stall |

In a real car: compare the speed panel with your dashboard (they should match), and check **More → GPS** says "Speed from car".

### 6.5 Living alongside media
| # | Steps | Expected |
|---|---|---|
| D1 | On the DHU, start music (YouTube Music or Spotify on the phone) while navigating, on `default_1080p.ini` | Split screen: the map stays visible with a media card beside it. The car marker and turn card aren't covered. |
| D2 | A POI alert during music | The music **ducks** (gets quieter) during speech and **doesn't pause**, then returns to full volume |
| D3 | An alert at the same moment as a direction | The direction plays first, then a 1st or 2nd alert; a passing alert cuts in at once and the direction is said again after it |
| D4 | Make the media app full screen, then pass a camera | The alert appears as a **notification card** over the media screen, with speech |
| D5 | Narrow screen (`default.ini`) and portrait layouts | Everything stays usable; the speed panel stays inside the visible area |

### 6.6 Reporting cameras (capture in the car, review and send only on the phone)
| # | Steps | Expected |
|---|---|---|
| R1 | While driving, tap the **camera with a plus**, drive on for a few seconds, then pick **Fixed** | "Which camera?" with Fixed, Mobile and Specs. After the pick the map is back with "Fixed camera saved", your speed and heading, and **Undo**. The saved place is where you tapped the button |
| R1a | Tap it and press Back; tap it again and wait 20 s | Nothing is saved either time; the second says "Camera not saved: no type picked." |
| R2 | Open that report on the phone after disconnecting | The type you picked, position, **Your speed … (not sent)** and direction of travel are those of the moment you tapped |
| R3 | Phone Settings → Permissions, and Android's own app page | No microphone |
| R4 | **Undo** within 5 s | The report and its marker are removed |
| R6 | Capture a camera while a camera alert is showing | The limit says *from camera data* |
| R7 | Stop the drive / disconnect the DHU | The phone shows "N camera reports to check". Tapping it opens the Reports tab. |
| R8 | Reports tab, while the DHU is still connected | **Send** is disabled, with the red "Disconnect from Android Auto first…" message |
| R9 | Disconnect, wait 2 min still. Check one report: type, nudge position, set the limit, rotate the direction and pick One way / Both, type a comment | All edits stick |
| R10 | Set a report to **Not there** and **Save**, then simulate past the camera you'd passed | That camera no longer alerts |
| R11 | Report **Fixed**, review, then simulate the same road again | The "My reports" marker alerts in your direction |
| R12 | **Discard** / **Browser** | Discard removes it. Browser copies the details and opens PGW's submission page. |
| R13 | **Send** (only if you mean to submit a **real** report) | Status goes queued → sent. **This submits to PocketGPSWorld.** |

### 6.7 POI import and editing (phone)
| # | Steps | Expected |
|---|---|---|
| I1 | **Import file**: any iGO camera file (first line `X,Y,Type,Speed,DirType,Direction`) | Refused: "iGO camera files are no longer supported. Use the TomTom OV2 version." No set is made (DESIGN.md §5.2) |
| I2 | Import the GPX from §4, a KML file, an OV2 file, and a zip containing one of them | Each imports, with the right counts |
| I2a | Import PGW's free POI zip (tram and metro stops, clean air zones, level crossings: `*_PGPSW.ov2` with a `.bmp` each) | One set per file, each with its icon and a non-zero count (2026-10-25 zip: 22 sets, 2,953 POIs); no "Import failed: 0 bad rows out of 0" (DESIGN.md §5.6 skippers) |
| I2b | Cameras tab → **Import file** with a zip of an OV2 and a GPX file (not from PocketGPSWorld) | The same import dialogue as the POIs tab; the sets appear on the Cameras tab, not POIs; the same zip imported on the POIs tab makes separate POI sets (DESIGN.md §13 item 8) |
| I3 | Import a CSV and set the columns | The preview shows the first rows; the import reports its count |
| I4 | A file with >20% bad rows | "Import failed: N bad rows out of M"; no set is created |
| I5 | Set editor: 2nd alert at 100 yd | An error is shown and **Save** is disabled |
| I6 | Change a template and press **Test speak** on each of the three | It speaks through the phone's navigation audio what that stage would say for one of the set's own cameras: its category, its limit, the stage's real distance (1st further than 2nd, passing about 73 yd at 30 mph) (DESIGN.md §13 item 7) |
| I7 | **Choose** an icon, or **From file** | The icon updates on the card and on the map markers |
| I8 | **Delete set** | Asks to confirm; the set and its markers are gone |

### 6.8 PocketGPSWorld sync (phone)
| # | Steps | Expected |
|---|---|---|
| P1 | Settings: PocketGPSWorld login → **Save and test** | "Logged in." A wrong password gives "Login failed…" |
| P2 | **Sync now** | "Installed" shows the version (e.g. 24.101); two sets appear (cameras + pending mobile sites, both with alerts on). You get a notification with the release summary. |
| P3 | **Sync now** again | "Already up to date" |
| P4 | **Force re-download** | Downloads again; your icon and text choices on the sets are kept |
| P5 | Start a drive, then **Force re-download** | The sync waits until guidance ends and then completes |
| P6 | **Forget login**, then Sync | The buttons are disabled |

### 6.8a Low bridges (phone, then the car)
| # | Test | Expected |
|---|---|---|
| LB1 | Safety tab → **Download low bridges** (PGW login saved, not navigating) | "Updated to Low Bridges {…}: Imported N low bridges in 47 sets"; the sets listed lowest first, Unknown Height last. `logcat -s PgwClient PgwImport`: the POI page's file count and the zip's entry names only (§6.4) |
| LB2 | Press it again | "Already up to date (Low Bridges {…})"; Settings → **Force re-download low bridges** downloads again |
| LB3 | Start guidance, then press Download | "Not while navigating …"; nothing changes |
| LB4 | Settings → Low bridges: vehicle height 13 ft, safety 8 cm | Safety tab: the heights up to 13ft 3in alert; drive at a 13ft bridge: three stages spoken as for a camera; at a 14ft bridge: marker only, nothing spoken (`alert-debug` `cache … alertable=`) |
| LB4a | Listen to a bridge alert | The height in words: "Bridge 12 foot 9 inches now", "Bridge 3.9 metres now" (DESIGN.md §7.2). Checked by unit test only, not by ear |
| LB5 | Clear the vehicle height | No bridge alerts; markers still drawn |
| LB6 | Vehicle height above a bridge on a route (e.g. 4.2 m), route preview through it | The route row's second line: "Low bridge 13ft 6in in 3.2 mi" (or "N low bridges, first in …, lowest …"), the distance along the route to the first; none with no vehicle height |
| LB7 | Guide on that route, drive off it so it reroutes through another alerting bridge | Toast "Rerouted. Low bridge … in …" and one spoken line in words ("Rerouted. Low bridge, 13 foot 6 inches, in 2 miles"); `debug-nav` `Guidance bridges on the new route: …`; a reroute with the same bridges says nothing
| LB8 | Preview a route past a known low bridge with the vehicle height below it, then above it | Above: another road is chosen if Mapbox knows the bridge; if no road is high enough, "No route found that avoids low bridges" and the warnings as usual (DESIGN.md §19.6). Note which: Mapbox gives no UK figure |
| LB9 | Safety tab; then drive under a bridge that is in Network Rail's list and PocketGPSWorld's; switch that NR card off and drive it again | A group for each source, the official ones first, with 204 cards in them, all with height signs. One sign on the map and one set of alerts, with Network Rail's height; then PocketGPSWorld's. Unit-tested (`anOfficialBridgeIsUsedOverPocketGpsWorldsUntilItIsSwitchedOffOrTakenOut`); not driven yet |
| LC2 | No route: `tools/drive.py --via "-2.7745,54.35720;-2.76877,54.35646;-2.7670,54.3563" --mph 30 --once` (a track, a turn onto Sharps Lane, its level crossing); then `--via "-2.7662,54.3548;-2.7668,54.3580"`, the main road past it | First: nothing until the car is on Sharps Lane, then the crossing. Second: nothing. `debug-nav`: `road ahead ends at a turn onto another road` |
| LB10 | `tools/update-lists.sh` | Every list "no change", or how many lines are new and gone; "All fetched." |
| TN1 | Vehicle height 4.9 m. Drive into the Dartford west tunnel, then out past the entrance southbound; Safety tab | "Dartford west Tunnel 4.8 metres …" going in, nothing the other way; under "Tunnels", four cards by source with eight tunnels and London's ranges. Unit-tested; not driven yet |
| LB11 | Settings → Show heights in → Metres, then Feet and inches, with a bridge and a tunnel on the car map | Every sign, card, alert and route warning in that unit: 13ft 6in is 4.1 m, 3.9 m is 12ft 9in |
| OC1 | Cameras tab, **OpenStreetMap cameras** on, as they start, PocketGPSWorld's off; drive past one with a direction both ways, and one in "(direction not known)" both ways | The first alerts one way only; the second both ways; "Fixed camera ahead", with no "OSM" said. Passed 2026-12-31 on the Google emulator |
| OC3 | **Update now** on the Cameras tab, then again with a route running | "Updated: … cameras, was …" and the switches kept; "Not while navigating" the second time. The first half passed 2026-12-31 |
| OC4 | **Get cameras** under Lufop on the Cameras tab, then restart the app | "Updated: … cameras, was 0"; the card stays; one is drawn only where OpenStreetMap's and your own have none |
| OC2 | The same with PocketGPSWorld's on, at a camera both have | One marker and one alert |
| LC1 | Safety tab, at the top; then drive over a crossing with barriers and one without | Two groups, Network Rail's and heritage railways', closed until tapped; seven cards in them with their road signs and counts, 1,418 from Network Rail and 152 from OpenStreetMap, none deletable. Three alerts each, "Level crossing with barriers …", without "NR" or "OSM"; the sign on the map. Data, storage and speech are unit-tested (DESIGN.md §6.7); not driven yet |

### 6.8b Charging zones (phone, then the car)
| # | Do | Expect |
|---|---|---|
| CZ1 | A phone that had PocketGPSWorld's zones: install this version, then open the Zones tab | Seven cards, each with its road sign and publisher; nothing to download. No PocketGPSWorld zone in the POI lists, none of their icons in `files/icons` (`imp_*_zone_pgpsw.png`) |
| CZ2 | Settings → **Force re-download low bridges** | The bridges only. `logcat -s PgwClient`: `cache=DYNAMIC`, never `HIT` (DESIGN.md §6.5 step 3) |
| CZ3 | Drive into a zone past a camera inside it | Three alerts for the zone, once; the camera alerts as ever. Unit-tested (`aChargingZoneIsToldOnceAndItsCamerasAsEver`) |
| CZ4 | Settings → **Forget login** | The Cameras and Safety tabs' buttons are disabled at once, and each tab says where to log in |
| CZ5 | During a route: **Download low bridges**, **Sync now**, and **Import file** | Nothing changes. The first two say they wait for the route to end; Import is disabled and says why (DESIGN.md §6.2). The downloads are unit-tested, a route begun half-way included; Import not tried |
| CZ6 | Preview a route into a city with a zone, then one round it on its ring road. Then guide and drive off the route so that it reroutes through a zone | Each row names the zones its route goes through and how far they are, picked or not; round it, no zone. London's congestion charge is red; Kensington to Hammersmith names nothing. The reroute: a toast and one spoken line, once (DESIGN.md §6.6) |
| CZ7 | Settings → Vehicle → Electric, then drive and preview into a clean air zone and into London's congestion charge; then the same with Petrol | Electric: only the congestion charge alerts and is on the card. Petrol: both (DESIGN.md §6.6). Unit-tested |
| CZ8 | No PocketGPSWorld login: `tools/drive.py` from outside Birmingham's zone to the centre and out again | Birmingham Clean Air Zone is told once in its three stages before the ring road, and not on the way out (DESIGN.md §6.6). Unit-tested for London |
| CZ9 | A build with `zone-outlines-testers.txt`, then one without it over the top | The Zones tab has twelve zones, the five with their sign, and says they are for testing. Without the file it has seven, and the five are gone. `AlertDriveTest` drives into every zone and under Network Rail's lowest, middle and highest bridges, when the build has the files |
| CZ10 | The map by a zone, in free drive, on the preview and on a route, day and night; then with the fuel Electric; then **Show on map** off in the zone's card | A purple tint and edge, the zone's road sign along it, our route and markers on top. The same with Electric, though nothing is said. Off, it goes from the map and is still told to a car that isn't electric. Parked, the pictures are the same |

### 6.8c Third-party software and data (phone)
| # | Do | Expect |
|---|---|---|
| SB1 | Settings → Third-party software and data (SBOM) → **Show** | The PocketGPSWorld versions and licence, then the data and artwork in the app (seven zones, Northern Ireland's border, three signs, Material Icons), then every library with its version, under its licence; a licence opens in the browser. Look at it in a release build too |

### 6.9 Navigation from other apps
| # | Steps | Expected |
|---|---|---|
| N1 | On the DHU, use the Assistant mic: "Navigate to *a place*" (with AutoNavAlerts chosen as the navigation app) | AutoNavAlerts opens the route preview or search for that place |

---

## 6.11 Diagnostics (G)
The two debug logs are on unless Diagnostics is off (docs/SETTINGS.md §1.8). `run-as` works on debug builds only; on a release build use Save or Share.

| # | Steps | Expected |
|---|---|---|
| G1 | Car screen open, parked, for a minute; then `adb -e shell run-as uk.damiendye.autonav cat files/diag/debug-nav.log` and `… alert-debug.log` | Both files grow in **15 s blocks**: headers `--- HH:MM:SS–HH:MM:SS fixes=N src=phone hz=… ---` 15 s apart, each with its fix count; one `App start build=<commit> …` line per process in each file |
| G2 | Phone Settings → **Diagnostics** | A status line per file (size, oldest entry); **Show last 200 lines** shows the end of each, matching the `run-as` output |
| G3 | **Save debug-nav…** / **Save alert-debug…** to Downloads | `adb -e shell ls /sdcard/Download/` lists `autonavalerts-debug-nav-<date>.log` and `autonavalerts-alert-debug-<date>.log`, complete up to the last flushed block |
| G4 | **Share** | The Android share sheet opens with the file attached (pick Drive or an email app and check it arrives) |
| G5 | **Clear** | Both status lines go to 0 bytes; the next block written starts a fresh file (`App start` isn't repeated; the first new header follows within 15 s) |
| G6 | During a drive: `adb -e shell am force-stop uk.damiendye.autonav`, reopen the app on the DHU | The files end at the last complete block (**at most 15 s** missing) and the next line is a new `App start`; nothing earlier is lost |
| G7 | `adb -e shell am broadcast -a io.autonav.alerts.BENCH -p uk.damiendye.autonav --ez engine true` near cameras | logcat and `alert-debug` show the snapshot: last fix, stats, cache, route state, mutes, the **5 nearest POIs** with distance, bearing-to, off-axis, camera bearing and verdict, and the speech queue |
| G8 | Settings → Diagnostics → **Drive recording** on, drive for a few minutes, then once more on another day | `files/diag/drive-YYYYMMDD-HHMM.csv` grows while driving (`t_ms,kind,src,used,lat,lon,…` rows for every fix, phone and car); only the newest **3** recordings are kept; **Save drive recording…** exports the latest |
| G8a | Settings → Diagnostics → **switch off** during a drive, wait 30 s, then on again; once more with the app restarted while it is off | Off: neither file grows, no `AutoNav` lines in logcat, no drive CSV; alerts still speak. On: lines start again. Save, Share and Clear work throughout |
| G9 | Pull a recording and `tools/drive.py --replay drive-….csv --speed 2` | The emulator drives the recorded track; the app's alerts fire at the same cameras as on the recorded drive |
| G10 | `DRIVE_CSV=/path/drive.csv DRIVE_POIS=/path/pois.csv ./gradlew :core:test --tests DriveReplayTest` | The test prints the verdict/stage timeline for the drive and **reproduces its stages** (same cameras, distances within the replay tolerance); without the env vars it's skipped |

## 6.12 Real-car re-test (V)
The bench can't produce a real receiver, a real head unit or Android Auto's audio handling, so each fix is only accepted after a drive in the car. Protocol:

| # | Step |
|---|---|
| V0 | Install the release APK with `-i com.android.vending` (the Mapbox version isn't on Play, DESIGN.md §13.3). Settings → Diagnostics → **Clear**, **Drive recording** on. Phone on the dash with a clear view of the sky. Note the phone's clock against the car's. Pick a route with **at least 10 cameras**, including **3 or more ONE_WAY cameras passed in both directions**, and a gentle bend. |
| V1 | Drive it. At every anomaly (an alert that didn't speak, a marker that vanished, a route that cleared), **say the time aloud** or tap the **camera with a plus** and go back without picking a type: the taps land in the logs as timestamps you can find afterwards, and nothing is saved. |
| V2 | Afterwards, with the car off: Settings → Diagnostics → **Save** both logs and **Save drive recording…**; `adb pull` them from Downloads. Keep them **out of the repo** (they contain your route and PGW camera ids). |
| V3 | Build a POI CSV of the cameras you passed (from `poi.db`, §3 step 5, "Passing real cameras") and run **G10** with the recording; then read the logs against the table below. |

Acceptance, per bug. "Lines" are in `alert-debug` unless they're navigation lines (`debug-nav`).

| Bug | Lines to look for | Pass when |
|---|---|---|
| 1 Route cleared on drive-off | `debug-nav`: `Guidance stop caller=`, `Trip navigationEnded`, `App start`, `Session create/destroy`, `Location source` in the preceding 30 s | A 10-minute guided drive from parked shows **no** `Guidance stop` before your own Stop (`caller=DRIVER`) or the arrival |
| 2 Dead controls | `debug-nav`: `Map tap x,y hit=`, `Session create api=` | Every button on the map answers its tap; nothing on the screen is dead or shown twice; **Stop** ends the route |
| 3 Alert timing | `stage FIRST/SECOND/PASSING poi= d= spd= expectedD= late=`, `Tts start waited=`, `Tts done` | For ≥ 90% of FIRST/SECOND, \|d − expectedD\| ≤ speed × 0.5 s + 10 m; FIRST ≥ 0.9 × (lead s × speed, floor 242 m), SECOND ≥ 0.9 × (half lead × speed, floor 142 m), PASSING at least 5 s ahead and never under 50 yd; no `late=true` on a straight approach; stage → speech ≤ 1.5 s; G10 reproduces the distances |
| 4 Markers vanish | `dim`/`undim` with `bearingDiff`/`headingAcc`, `suppressed reason=`, `verdict` changes, `debug-nav` `heading src=` | No camera drawn AHEAD within 300 m then dimmed or hidden without a stage unless its bearing mismatch is > 45°; heading accuracy ≤ 6° above 30 mph for ≥ 95% of fix samples; no heading-source flapping faster than 10 s; `TRACK_RESET` only at handovers and gaps |
| 5 Alerts not spoken | `Tts queued/start/done/replaced/dropped/interrupted/stuck/error`, `spoken=` on each stage, the `PASSED` line per camera | Every stage has `spoken=true` (except under mute); no `dropped`, `stuck` or `error`; every `PASSED` line for a camera facing our way lists all three stages spoken; two cameras < 200 m apart give four stage events all spoken within 8 s |
| Direction HARD RULE | `PASSED … NOT ALERTED reason=direction(…)`, `stage` | Every ONE_WAY camera passed against its bearing: **zero** stage events, drawn dimmed with its arrow; the same camera passed the right way: three stages |
| Parked / stopped | `heading src=`, `stage`, `suppressed reason=notMoving` while stopped | Parked ≥ 2 min and every stop > 30 s: engine speed < 0.5 m/s, heading goes to none, no `stage` and no `notMoving` suppression for a camera that alerts correctly later |
| Speed sources | `debug-nav` `Location … speed src=`, More → GPS | Engine speed and dial speed within 5% of each other and of the dashboard |
| Limit changes ahead (Part D) | `limitAhead new= d= via=`, `limitChanged` | For ≥ 80% of changes, `limitChanged` follows its `limitAhead` within the predicted distance ± 60 m; spoken once each; errors in the map's data (a 30 where the sign says 20) are noted, not counted |
| 7 Recents | `debug-nav` `Guidance Places remember …` | Every destination you went to is in Recents after the drive |

These were the Google version's bugs on its first drive; this version has never been in a car. Bug 5 counts as fixed only when every `PASSED` summary confirms all three stages for every camera facing our way.

---

## 7. Logs and diagnostics
The record of what the app did is in **two files on the phone**, written in 15-second blocks (docs/SETTINGS.md §1.8):

| File | Holds |
|---|---|
| `files/diag/debug-nav.log` | Session, guidance and routes, Mapbox and its road ahead, directions said, the map and taps, location and car data, the limit shown, search (never the words typed), `Bench <command>` |
| `files/diag/alert-debug.log` | What the engine decided about each camera, the limit changes, what was shown and what was spoken, and the **`PASSED` line per camera** |

Every tag and its lines: DESIGN.md §15.5.

Reading them:
```bash
# debug builds (emulator or phone):
adb shell run-as uk.damiendye.autonav cat files/diag/debug-nav.log
adb shell run-as uk.damiendye.autonav cat files/diag/alert-debug.log
# release builds: Settings → Diagnostics → Save (or Share), then
adb pull /sdcard/Download/autonavalerts-debug-nav-<date>.log
```
Each 15 s block starts with `--- HH:MM:SS–HH:MM:SS fixes=N src=car/phone hz=… ---`. A header gap means the app wasn't running (look for the next `App start build=… model=… android=… pid=`); up to the last 15 s before a hard kill is lost. The previous rotation is `*.1.log`.

The line that answers "what happened at that camera" is the one `PASSED` line written as its state clears:
```
PASSED poi=101 set="PGW fixed cameras · 30 mph" dir=ONE_WAY camBrg=90 ourHdg=92±5 approach: enter d=512 → FIRST d=466 spoken(+0.8 s) → SECOND d=218 spoken → PASSING d=88 spoken
PASSED poi=102 set="PGW pending mobile sites" dir=ONE_WAY camBrg=270 ourHdg=88±4 NOT ALERTED reason=direction(178°) dimmed at d=240
```

**logcat is only a mirror** of these lines (tag `AutoNav`, plus the older component tags), handy on the emulator bench; some phones, the OPPO among them, drop app log lines entirely, so never rely on it from a car drive:
```bash
adb logcat -s AutoNav AlertCoordinator NavSession MapSurface TripPublisher PgwFeedCheck AndroidRuntime
```
- `--ez diag true` (§3 step 5a) prints the last 100 lines of each file to logcat; `--ez engine true` writes the engine snapshot

For a full bug report add `adb bugreport autonav-bugreport.zip` (battery and GPS history) to the two saved files.

## 8. Troubleshooting
| Symptom | Fix |
|---|---|
| `desktop-head-unit: error while loading shared libraries: libc++.so.1` | Install the C++ runtime (§1.2) |
| Emulator window opens, then the emulator disappears (crash) | Check `coredumpctl list`. On **AMD GPUs with Mesa 26.x**, `-gpu host` crashes in `radeonsi si_resource_from_memobj`: start with **`-gpu host -feature -Vulkan`**, which `tools/bench.sh` does by default. |
| SELinux alert "preventing RenderThread from using the execheap access" | Caused by `-gpu swiftshader_indirect` (software rendering needs executable heap memory) while `selinuxuser_execheap` is off. The owner's bench has it on (2026-10-25): `sudo setsebool -P selinuxuser_execheap 1`; or use `-gpu host -feature -Vulkan` instead. |
| DHU says it's waiting for the phone | On the phone: **⋮ → Start head unit server** (again after a reboot). Then run `adb forward tcp:5277 tcp:5277` again. Check `adb devices`. |
| AutoNavAlerts isn't in the DHU launcher | Android Auto developer settings → **Unknown sources** on. Reinstall the APK. |
| DHU log ends with `connected.` then the DHU quits | Its console input ended (it was started in the background without `bench.sh`). Use `tools/bench.sh car`, which keeps it open. |
| DHU log shows `Received ByeBye 1 from phone.` and the DHU quits | The head-unit server dropped the session (often after the previous DHU was killed mid-session). Force-stop Android Auto (`adb -e shell am force-stop com.google.android.projection.gearhead`), **Start head unit server** again, then `bench.sh car`. |
| Emulator shows "Welcome to Android Auto" / car screen stays on "Connect a vehicle" | First connection: tap **Continue**, allow Android Auto's notification access (§3 step 2), go back. |
| Play Store says Android Auto "isn't compatible with your device" (emulator) | Expected on current emulator images: copy it from a phone (§3 step 2) |
| Car screen: "AutoNavAlerts has encountered an unexpected error" | Read the cause with `adb -e logcat -b crash`. The host keeps showing this screen after a fix is installed: press **Exit** or restart the DHU. |
| Car map frozen while the speed panel still changes | Look in `debug-nav` for `Map error` and `no map`. Restart the DHU and report it with the log |
| No app lines in logcat at all (OPPO/ColorOS and some other phones) | The phone drops app log output. Use the files instead: `adb shell run-as uk.damiendye.autonav cat files/diag/debug-nav.log` on a debug build, or Settings → Diagnostics → Save/Share on release (§7). |
| Speed panel shows 0 while the car moves | The GPS feed has no speed. `tools/drive.py` sends it; `adb emu geo fix <lon> <lat>` on its own doesn't. |
| Host log: `The car app does not have the required permission: …CAR_SPEED` | Phone Settings → Permissions → **Allow** (car speed), or `pm grant` it on the emulator |
| DHU shows "Finish setup on your phone" | Do what the message says in the setup sections of the phone's Settings tab (§2.3) |
| No **Simulate** button | You installed a release build; use `app-debug.apk` |
| The car moves but no alerts fire | Check that the set's **Alerts** are on, the POI is on the road and faces your direction (§4), and the log shows `Cache: N POIs` with N > 0. In free drive (no route) the phone's own GPS must be moving; use set-up B's route playback or a mock-location app. |
| Alerts show but nothing is spoken | Settings → **Voice** on. The map's sound button on. The set's **Sound** on. Phone media volume up. Then check `alert-debug` for the stage's `Tts` lines: `dropped reason=`, `stuck` or `error status=` say which part of the speech path failed. |
| No turn cards (map only) | Make sure you pressed **Go** or **Simulate**, not just viewed the preview. Check the network connection. |
| Sync says "Subscription required" | Your PocketGPSWorld subscription has lapsed |
| Sync says "Site changed" | PocketGPSWorld changed their pages. Use **Open download page** and import by hand, and report it. |
