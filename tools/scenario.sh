#!/usr/bin/env bash
# Copyright 2026 Damien Dye
# SPDX-License-Identifier: Apache-2.0
#
# Scripted bench drives (TESTING.md §3 step 5, "Scenarios"). Each one runs tools/drive.py with the
# realism options, drives the car screen through the debug BenchReceiver where the scenario needs it,
# and prints the TESTING.md rows and the debug-nav / alert-debug lines to look for (§7). The test
# cameras are invented, on real roads near the A61 bench route (Clay Cross – Stretton – Higham) so
# there are real limits to show: tools/scenarios/<name>.gpx, plus wrong-way.csv for the both-ways camera.
# Import them on the phone's POIs tab first (the script pushes them to the emulator's Download folder).
#
#   tools/scenario.sh one-drive        # A16–A19, A22 in one drive of about 4 minutes, and says PASS or FAIL for each itself
#   tools/scenario.sh parked-then-go   # A16, M20: park 60 s with noise, preview, Go, drive 4.9 km
#   tools/scenario.sh bend-camera      # A17: a 90° bend with a camera 80 m past the apex, 30 then 50 mph, --noise 5
#   tools/scenario.sh turn-in          # A17a: a camera down a side road: silent going past, three alerts once turned in
#   tools/scenario.sh wrong-way        # A18: a ONE_WAY camera driven against its bearing, then a BOTH camera; then back
#   tools/scenario.sh crawl            # A19: 3 mph and 6 mph past a camera
#   tools/scenario.sh two-cameras      # A22, A27: a camera's passing alert during the next camera's 1st or 2nd
#   tools/scenario.sh handover         # C7: car feed on (DHU on default_sensors), dropping out 5 s every 60 s
#
# Needs the bench up (tools/bench.sh all; "car default_sensors" for handover) with the car screen on
# AutoNavAlerts, and a debug build for the BENCH broadcasts. SCENARIO_DRY_RUN=1 prints the commands
# instead of running them. drive.py's output goes to $TMPDIR/autonav-bench/drive.log, its pid to drive.pid.
set -euo pipefail
cd "$(dirname "$0")/.."

ANDROID_HOME=${ANDROID_HOME:-$HOME/Android/Sdk}
ADB=$ANDROID_HOME/platform-tools/adb
LOGDIR=${TMPDIR:-/tmp}/autonav-bench
mkdir -p "$LOGDIR"
DRY=${SCENARIO_DRY_RUN:-}
PKG=uk.damiendye.autonav

# The A61 south of Clay Cross (single carriageway, 30/40/50 mph), lon,lat. CLAY is on the A61 just south
# of the Holmgate Road junction; MID is 1.7 km south on the straight; HIGHAM is at the Higham end (4.9 km).
CLAY="-1.41555,53.16479"
MID="-1.41305,53.14987"
HIGHAM="-1.40781,53.12542"
# The bend: A61 southbound from the north end of the straight, left onto the B6014 Morton Road, east to Stretton Road.
BEND_FROM="-1.41446,53.15729"
BEND_TO="-1.40246,53.14066"

run() { if [ -n "$DRY" ]; then echo "+ $*" >&2; else "$@"; fi; }
pause() { echo "… ${2:-waiting} $1 s"; [ -n "$DRY" ] || sleep "$1"; }
# The action keeps the code's namespace (io.autonav.alerts) while the package is the application ID: the
# application-ID change of 2026-10-24 renamed the action here too, so no scenario reached the app until 2026-11-01.
bench() { echo "+ bench: $*"; run "$ADB" -s "${ANDROID_SERIAL:-emulator-5554}" shell am broadcast -a io.autonav.alerts.BENCH -p $PKG "$@"; }

# drive.py in the background, logging like bench.sh does; wait_drive blocks until the lap is done.
drive() {
  echo "+ drive.py $*"
  [ -n "$DRY" ] && return
  nohup python3 -u tools/drive.py "$@" >>"$LOGDIR/drive.log" 2>&1 &
  echo $! >"$LOGDIR/drive.pid"
}
wait_drive() {
  [ -n "$DRY" ] && return
  local pid; pid=$(cat "$LOGDIR/drive.pid")
  # A signal makes "wait" return early (the trap below then stops drive.py); keep waiting while it's alive.
  while kill -0 "$pid" 2>/dev/null; do wait "$pid" 2>/dev/null || true; done
  rm -f "$LOGDIR/drive.pid"
}
# Not after a dry run: it stopped the real drive that was going on beside it (2026-12-31).
stop_drive() { [ -z "$DRY" ] || return 0; if [ -f "$LOGDIR/drive.pid" ]; then kill "$(cat "$LOGDIR/drive.pid")" 2>/dev/null || true; rm -f "$LOGDIR/drive.pid"; fi; }
trap stop_drive EXIT
trap 'stop_drive; exit 130' INT TERM   # Ctrl+C or kill stops drive.py too

cameras() {
  # Imported through the debug bench hook (BenchReceiver --es import), from the app's own files/bench/
  # folder: a debug app can't read /sdcard/Download without a storage grant, but run-as can write there.
  # Re-running replaces the set of the same name. Course/heading = direction of travel (TESTING.md §4).
  echo "Cameras: tools/scenarios/$1.gpx$([ -f "tools/scenarios/$1.csv" ] && echo " and $1.csv") → imported by the bench hook"
  run "$ADB" -s "${ANDROID_SERIAL:-emulator-5554}" shell run-as $PKG mkdir -p files/bench
  for f in "$1.gpx" "$1.csv"; do
    [ -f "tools/scenarios/$f" ] || continue
    # A set is named after its file, and an import replaces the set of the same name: the .csv took the .gpx's
    # camera away, so wrong-way drove past no one-way camera at all and seemed to pass (2026-12-30).
    to=${f/%.csv/-both.csv}
    run "$ADB" -s "${ANDROID_SERIAL:-emulator-5554}" push "tools/scenarios/$f" "/data/local/tmp/$to" >/dev/null
    run "$ADB" -s "${ANDROID_SERIAL:-emulator-5554}" shell run-as $PKG cp "/data/local/tmp/$to" "files/bench/$to"
    bench --es import "$to" >/dev/null   # a .csv uses columns lat,lon,name,speed,heading,dir
    pause 3 "importing $f for"
  done
  # Each file must still have its set once all are in; a drive past missing cameras proves nothing.
  if [ -z "$DRY" ]; then
    names=$("$ADB" -s "${ANDROID_SERIAL:-emulator-5554}" logcat -d -s Bench:I 2>/dev/null | grep "Import " | tail -"$(ls tools/scenarios/"$1".gpx tools/scenarios/"$1".csv 2>/dev/null | wc -l)" | grep -oE 'Import [^:]+: [1-9]' | sort -u | wc -l)
    [ "$names" = "$(ls tools/scenarios/"$1".gpx tools/scenarios/"$1".csv 2>/dev/null | wc -l)" ] || { echo "Test cameras missing: not driving"; exit 1; }
  fi
  [ -n "$DRY" ] || "$ADB" -s "${ANDROID_SERIAL:-emulator-5554}" logcat -d -s Bench:I 2>/dev/null | grep "Import " | tail -2
}

# Line counts of the two debug logs, so the end of the run can show just this scenario's lines.
log_count() { { "$ADB" -s "${ANDROID_SERIAL:-emulator-5554}" shell run-as $PKG cat "files/diag/$1" 2>/dev/null || true; } | wc -l; }
log_mark() { [ -n "$DRY" ] && return; NAV0=$(log_count debug-nav.log); ALERT0=$(log_count alert-debug.log); }
log_show() {  # $1 = file, $2 = line count at the start, $3 = grep -E pattern
  [ -n "$DRY" ] && return
  echo "--- $1 since the start of the scenario, lines matching: $3"
  "$ADB" -s "${ANDROID_SERIAL:-emulator-5554}" shell run-as $PKG cat "files/diag/$1" 2>/dev/null | tail -n +"$(($2 + 1))" | grep -E "$3" || echo "(nothing yet; the last 15 s block may not be written: wait and re-run the cat)"
}
how_to_read() {
  cat <<EOF
Read the logs (§7):
  $ADB -e shell run-as $PKG cat files/diag/debug-nav.log
  $ADB -e shell run-as $PKG cat files/diag/alert-debug.log
  tools/bench.sh dhu screenshot /tmp/car.png      # the car screen (markers, arrows, dimmed cameras)
EOF
}

parked_then_go() {
  cat <<EOF
== parked-then-go (TESTING.md A16, M20): park 60 s with 4 m of wander on the A61 at Clay Cross, route to
   Higham (preview showing 15 s), press Go, then drive the 4.9 km at 30 mph (about 6 minutes) past 3 cameras.
Pass when:
  M20  debug-nav: no "Guidance stop" for the whole drive (5 minutes); "watchdog skip (preview)" while the
       preview is up, then "watchdog skip (guiding)" once moving; "eco re-ask skip (grace)" in the first
       minute with EV routes on
  A16  alert-debug: while parked, no "stage" lines and no "suppressed reason=notMoving" for the 3 cameras
       passed later; debug-nav: engine speed under 0.5 m/s and "heading src=none" while parked; once moving,
       every camera gets "stage FIRST", "stage SECOND", "stage PASSING" and a "PASSED poi=…" line with all three
EOF
  cameras parked-then-go
  log_mark
  drive --via "$CLAY;$HIGHAM" --mph 30 --hold 60 --noise 4 --once
  pause 10 "parked; letting the app see the parked fix for"
  bench --es geo "53.12542,-1.40781"            # route preview to the Higham end of the drive
  pause 15 "preview showing for"
  bench --ez go true                             # Go: guidance starts while still parked
  echo "… driving (about 6 minutes; drive.py log: $LOGDIR/drive.log)"
  wait_drive
  log_show debug-nav.log "${NAV0:-0}" 'Guidance (start|stop)|watchdog|eco re-ask|heading src=|Location source'
  log_show alert-debug.log "${ALERT0:-0}" 'stage |suppressed|PASSED|enter|leave'
  how_to_read
}

bend_camera() {
  cat <<EOF
== bend-camera (TESTING.md A17): A61 southbound, left onto the B6014 Morton Road at Stretton (191° → 106°
   over about 120 m) with a camera 80 m past the apex (course 139), at 30 mph then at 50 mph, --noise 5.
Pass when, per pass:
  A17  alert-debug: nothing for the camera from the A61 (it is on the road we turn into; owner, 2026-12-30, §19.6a);
       one "enter" in or after the turn, then "stage PASSING" spoken. It is only 80 m on, so FIRST and SECOND may be
       skipped (turn-in has the full three)
EOF
  cameras bend-camera
  log_mark
  for mph in 30 50; do
    echo "… pass at $mph mph (2.4 km)"
    drive --via "$BEND_FROM;$BEND_TO" --mph "$mph" --noise 5 --once
    wait_drive
    pause 20 "letting the camera's state clear and the log block flush for"
  done
  log_show alert-debug.log "${ALERT0:-0}" 'enter|leave|stage |suppressed|hide|unhide|PASSED'
  how_to_read
}

# Only a camera on the road we are on is in scope (owner, 2026-12-30). Says pass or fail itself.
turn_in() {
  cat <<EOF
== turn-in (TESTING.md A17a): a camera 460 m down the B6014, facing our way. First straight on along the A61, past
   the junction; then the same road again, turning into the B6014. 30 mph, no route set.
Pass when:
  straight on  the camera is never ahead: no "enter" and no "stage" line for it
  turning in   it comes into scope only after the turn (452 m or less away), then FIRST, SECOND and PASSING, all spoken
EOF
  cameras turn-in
  log_mark
  echo "… straight on (1.9 km)"
  drive --via "$BEND_FROM;-1.41409,53.14010" --mph 30 --once
  wait_drive
  pause 20 "letting the log block flush for"
  local straight; straight=$(log_show alert-debug.log "${ALERT0:-0}" '(enter|stage [A-Z]+) .*set="turn-in"' | grep ' poi=' || true)
  log_mark
  echo "… turning in (2.4 km)"
  drive --via "$BEND_FROM;$BEND_TO" --mph 30 --once
  wait_drive
  pause 20 "letting the log block flush for"
  local turned; turned=$(log_show alert-debug.log "${ALERT0:-0}" '(enter|stage [A-Z]+|PASSED|suppressed) .*set="turn-in"' | grep ' poi=' || true)
  log_show alert-debug.log 0 'roadAhead' | tail -3
  echo "--- straight on:"; echo "${straight:-(nothing: silent)}"; echo "--- turning in:"; echo "$turned"
  [ -n "$DRY" ] && return
  local bad=0 d
  [ -z "$straight" ] || { echo "FAIL: in scope from the A61 without turning"; bad=1; }
  d=$(grep -m1 ' enter ' <<<"$turned" | grep -oE ' d=[0-9]+' | tr -dc 0-9 || true)
  if [ -z "$d" ]; then echo "FAIL: never came into scope"; bad=1; elif [ "$d" -gt 460 ]; then echo "FAIL: in scope at $d m, before the turn"; bad=1; fi
  for k in FIRST SECOND PASSING; do grep -qE "PASSED .*$k d=[0-9]+ spoken" <<<"$turned" || { echo "FAIL: $k not spoken"; bad=1; }; done
  [ $bad = 0 ] && echo "PASS turn-in: silent from the A61, in scope $d m away once on the B6014, all three alerts spoken"
  return $bad
}

wrong_way() {
  cat <<EOF
== wrong-way (TESTING.md A18): A61 southbound past a ONE_WAY camera that faces NORTH (course 354) — against
   its bearing — then past a BOTH camera (wrong-way.csv, heading 177, Dir both); then the same 1.7 km back
   north, which passes the BOTH camera again and the ONE_WAY camera the right way (the HARD RULE control).
Pass when:
  A18  southbound: the ONE_WAY camera gives NO "stage" line, "suppressed reason=direction …" with the heading
       and bearing figures, and is drawn DIMMED with its arrow (tools/bench.sh dhu screenshot /tmp/car.png);
       the BOTH camera gets its three stages
       northbound: the BOTH camera alerts again, and the ONE_WAY camera now gets three stages and a
       "PASSED poi=…" with all three spoken (V-table "Direction HARD RULE")
EOF
  cameras wrong-way
  log_mark
  echo "… southbound (against the ONE_WAY camera), 30 mph"
  drive --via "$CLAY;$MID" --mph 30 --once
  pause 60 "take the DHU screenshot while the car is near the first camera: waiting"
  wait_drive
  pause 20 "letting the state clear and the log block flush for"
  echo "… northbound (the right way), 30 mph"
  drive --via "$MID;$CLAY" --mph 30 --once
  wait_drive
  pause 20 "flushing for"
  log_show alert-debug.log "${ALERT0:-0}" 'enter|stage |suppressed|hide|unhide|PASSED'
  how_to_read
}

crawl() {
  cat <<EOF
== crawl (TESTING.md A19): A61 southbound at 30 mph, crawling from 100 m before a camera to 60 m past it,
   first at 3 mph (1.3 m/s, under the 2 m/s moving gate) then at 6 mph (2.7 m/s, over it).
Pass when, in both runs:
  A19  alert-debug: "stage FIRST" and "stage SECOND" at their metre floors (242 m and 142 m, reached at 30 mph
       before the crawl), then "stage PASSING" WHILE crawling (d ≤ 91 m), once the camera was ahead and valid;
       the "PASSED poi=…" line lists all three. No "suppressed reason=notMoving" that costs the PASSING.
EOF
  cameras crawl
  log_mark
  for mph in 3 6; do
    echo "… run at $mph mph through the crawl (about 2 min at 30 mph + the crawl)"
    drive --via "$CLAY;$MID" --mph 30 --crawl-mph "$mph" --from "-1.41338,53.15358" --to "-1.41317,53.15214" --once
    wait_drive
    pause 20 "letting the state clear and the log block flush for"
  done
  log_show alert-debug.log "${ALERT0:-0}" 'enter|stage |suppressed|PASSED'
  how_to_read
}

two_cameras() {
  cat <<EOF
== two-cameras (TESTING.md A22, A27): A61 southbound at 30 mph past two pairs of cameras, all facing our way.
   In the first pair the second camera is 134 m on, so its 2nd alert (180 m) and the first's PASSING (46 m) come
   on about the same fix; in the second pair it is 122 m on, so the PASSING comes about 1 s into the 2nd alert.
Pass when:
  A27  alert-debug: at each pair the PASSING starts at once ("cutIn … by=PASSING" when something was being said,
       then "start PASSING … waited=" of a few ms), and what was cut off is started again after it, or
       "dropped … reason=stale"; on the car screen the passing card is never covered by the other camera's,
       which then shows as its words start (take a burst: tools/bench.sh dhu screenshot)
  A22  every stage of all four cameras is spoken, replaced by a later one of its own camera, or stale
Run it again muted (More → Mute): the same order, nothing spoken.
EOF
  cameras two-cameras
  log_mark
  drive --via "$CLAY;$MID" --mph 30 --once
  wait_drive
  pause 20 "letting the state clear and the log block flush for"
  log_show alert-debug.log "${ALERT0:-0}" 'stage |Dispatch|Tts|PASSED'
  how_to_read
}

handover() {
  cat <<EOF
== handover (TESTING.md C7, C3a): A61 northbound from Higham to Clay Cross at 40 mph with the car feed on
   (speed and location to the head unit's sensor console, in lockstep with the emulator's GPS), the car feed
   dropping out for 5 s every 60 s. Needs the DHU on the sensors profile: tools/bench.sh car default_sensors.
Pass when:
  C7   debug-nav: "Location source car→phone" within 2 s of each dropout and "phone→car" when it returns, each
       with "track reset reason=handover"; the speed panel and the alerts never stall (the 3 cameras all get
       their stages in alert-debug)
  C3a  the phone stays at "Requested 10 Hz" as the backup; More → GPS says location from car between dropouts
EOF
  [ -n "$DRY" ] || [ -f "$LOGDIR/dhu.in" ] || { echo "The head unit isn't running: tools/bench.sh car default_sensors"; exit 1; }
  cameras handover
  log_mark
  drive --via "$HIGHAM;$CLAY" --mph 40 --car-speed --car-location --car-dropout 5,60 --once
  echo "… driving (about 4.5 minutes, 4 dropouts)"
  wait_drive
  log_show debug-nav.log "${NAV0:-0}" 'Location source|track reset|CarData|gap ms='
  log_show alert-debug.log "${ALERT0:-0}" 'stage |PASSED'
  how_to_read
}

# Several scenarios' cameras on one drive (owner, 2026-12-31: "make multiple test use a single drive"). Marks each itself.
one_drive() {
  cat <<EOF
== one-drive (TESTING.md A16-A19, A22, A27): parked 10 s, then the A61 southbound at 30 mph past the wrong-way, both-ways
   and two-cameras cameras, down to 3 mph before the third of those, then left onto the B6014 past the bend-camera and turn-in ones.
   No longer than the tests need: it starts 250 m before the first camera and ends 140 m after the last (an approach
   is closed 100 m past). The head unit goes to night on the way; look at the pictures in $LOGDIR/one-drive/.
   Not in it: straight on past the junction (turn-in), the way back north (wrong-way), the bend at 50 mph. ScenarioDrivesTest has them.
EOF
  local set; for set in wrong-way two-cameras bend-camera turn-in; do cameras "$set"; done
  log_mark
  # Slowing from 30 mph takes 60 m, so the crawl starts 125 m before the camera: at 3 mph the final alert is 46 m before it.
  drive --via "-1.41522,53.16253;-1.40708,53.14233" --mph 30 --hold 10 --crawl-mph 3 --from "-1.41343,53.15380" --to "-1.41327,53.15303" --once
  echo "… driving (about 4 minutes)"
  if [ -z "$DRY" ] && [ -f "$LOGDIR/dhu.in" ]; then
    mkdir -p "$LOGDIR/one-drive"
    local n; tools/bench.sh dhu day
    for n in $(seq -w 1 60); do
      kill -0 "$(cat "$LOGDIR/drive.pid")" 2>/dev/null || break
      [ "$n" != 22 ] || tools/bench.sh dhu night
      tools/bench.sh dhu screenshot "$LOGDIR/one-drive/$n.png" >/dev/null; sleep 4
    done
    tools/bench.sh dhu day
  fi
  wait_drive
  pause 20 "letting the log block flush for"
  [ -n "$DRY" ] && return
  local log bad=0; log=$(log_show alert-debug.log "${ALERT0:-0}" 'enter|stage [A-Z]+|suppressed|PASSED' | grep ' poi=' || true)
  of() { grep -F "set=\"$1\"" <<<"$log" || true; }
  # $1 = the test, $2 = what was found, $3 = what it should be
  mark() { if [ "$2" = "$3" ]; then echo "PASS $1"; else echo "FAIL $1: $2, not $3"; bad=1; fi; }
  all_three() { of "$1" | grep -cE 'PASSED .*FIRST d=.*SECOND d=.*PASSING d=[0-9]+ spoken' || true; }
  first_seen() { of "$1" | grep -m1 ' enter ' | grep -oE ' d=[0-9]+' | tr -dc 0-9 || true; }
  within() { local d; d=$(first_seen "$1"); [ -n "$d" ] && [ "$d" -le "$2" ] && echo yes || echo "first in scope at ${d:-no} m"; }
  mark "parked: no alert standing still" "$(grep -cE 'stage [A-Z]+ .* spd=0\.' <<<"$log" || true)" 0
  mark "wrong way: the camera facing the other way is silent" "$(of wrong-way | grep -cE 'stage [A-Z]+' || true)" 0
  mark "wrong way: and its direction is the reason" "$(of wrong-way | grep -q 'suppressed reason=direction' && echo yes || echo no)" yes
  mark "both ways: all three alerts" "$(all_three wrong-way-both)" 1
  mark "two cameras, twice: all three alerts at each of the four" "$(all_three two-cameras)" 4
  mark "crawl: a final alert at 3 mph" "$(of two-cameras | grep -cE 'stage PASSING .* spd=1\.' || true)" 1
  mark "bend: silent until the turn" "$(within bend-camera 85)" yes
  mark "bend: the final alert spoken" "$(of bend-camera | grep -cE 'PASSED .*PASSING d=[0-9]+ spoken' || true)" 1
  mark "side road: silent until the turn" "$(within turn-in 460)" yes
  mark "side road: all three alerts" "$(all_three turn-in)" 1
  grep -E 'stage [A-Z]+|PASSED' <<<"$log" | cut -c1-260
  [ $bad = 0 ] && echo "PASS one-drive" || echo "FAIL one-drive"
  return $bad
}

case "${1:-}" in
  one-drive) one_drive ;;
  parked-then-go) parked_then_go ;;
  bend-camera) bend_camera ;;
  turn-in) turn_in ;;
  wrong-way) wrong_way ;;
  crawl) crawl ;;
  two-cameras) two_cameras ;;
  handover) handover ;;
  *) sed -n '12,19p' "$0"; exit 1 ;;
esac
