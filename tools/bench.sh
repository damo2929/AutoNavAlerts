#!/usr/bin/env bash
# Copyright 2026 Damien Dye
# SPDX-License-Identifier: Apache-2.0
#
# Test bench: phone emulator (Google Play image) + Android Auto Desktop Head Unit.
# See TESTING.md §3. Usage:
#   tools/bench.sh setup      # one-time: SDK packages + create the "auto-bench" emulator
#   tools/bench.sh phone      # start the phone emulator and wait for it to boot
#   tools/bench.sh install    # build (if needed) and install the debug APK on the emulator
#   tools/bench.sh car [cfg]  # start the head unit (cfg: bench (default), mg, WxH@dpi, default_sensors, …)
#                             # right-hand drive unless BENCH_DRIVER=left (the app is for the UK, DESIGN.md §1.3)
#   tools/bench.sh all        # phone + install + car
#   tools/bench.sh dhu <cmd>  # send a command to the head unit's console (screenshot <file>, dpad down/click/back, day, night…)
#   tools/bench.sh stop       # stop the head unit and the emulator
set -euo pipefail
cd "$(dirname "$0")/.."

ANDROID_HOME=${ANDROID_HOME:-$HOME/Android/Sdk}
SM=$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager
AVDM=$ANDROID_HOME/cmdline-tools/latest/bin/avdmanager
EMU=$ANDROID_HOME/emulator/emulator
ADB=$ANDROID_HOME/platform-tools/adb
DHU_DIR=$ANDROID_HOME/extras/google/auto
IMAGE="system-images;android-36;google_apis_playstore;x86_64"
CORES=${BENCH_CORES:-3}   # vCPUs for the emulator (owner, 2026-11-01: 3; override with BENCH_CORES=n)
# GPU mode. Default: host GPU with guest Vulkan disabled. Why:
#  - "-gpu host" with Vulkan on crashes on AMD Raven + Mesa 26.2: SIGSEGV in radeonsi
#    si_resource_from_memobj, via gfxstream ColorBufferGl::importMemory (Vulkan→GL memory import).
#  - "-gpu swiftshader_indirect" (software) needs writable+executable heap for its JIT, which
#    SELinux blocks unless selinuxuser_execheap is on (off by default on Fedora). The owner turned
#    it on for this bench on 2026-10-25 (`sudo setsebool -P selinuxuser_execheap 1`), so the
#    software modes work: BENCH_GPU=swiftshader_indirect BENCH_GPU_FLAGS= tools/bench.sh phone.
# Override with BENCH_GPU=… and BENCH_GPU_FLAGS=…
GPU=${BENCH_GPU:-host}
GPU_FLAGS=${BENCH_GPU_FLAGS:--feature -Vulkan}
AVD=auto-bench
LOGDIR=${TMPDIR:-/tmp}/autonav-bench
mkdir -p "$LOGDIR"

# BENCH_SERIAL=emulator-5562 names the one to use when several run; else the first.
serial() { [ -n "${BENCH_SERIAL:-}" ] && { echo "$BENCH_SERIAL"; return; }; $ADB devices | awk '/^emulator-/{print $1; exit}'; }

setup() {
  yes | $SM --sdk_root="$ANDROID_HOME" --licenses >/dev/null || true
  $SM --sdk_root="$ANDROID_HOME" "platform-tools" "emulator" "extras;google;auto" "$IMAGE"
  if ! $EMU -list-avds | grep -qx "$AVD"; then
    echo no | $AVDM create avd -n "$AVD" -k "$IMAGE" -d pixel_8 --force
    # Enough RAM and a hardware keyboard make the Play image much more usable.
    cfg="$HOME/.android/avd/$AVD.avd/config.ini"
    sed -i 's/^hw.ramSize=.*/hw.ramSize=4096/; s/^hw.keyboard=.*/hw.keyboard=yes/; s/^hw.cpu.ncore=.*/hw.cpu.ncore='"$CORES"'/' "$cfg"
    grep -q '^hw.cpu.ncore' "$cfg" || echo "hw.cpu.ncore=$CORES" >> "$cfg"
    grep -q '^hw.ramSize' "$cfg" || echo 'hw.ramSize=4096' >> "$cfg"
    grep -q '^hw.keyboard' "$cfg" || echo 'hw.keyboard=yes' >> "$cfg"
  fi
  if ldd "$DHU_DIR/desktop-head-unit" | grep -q "not found"; then
    echo "The head unit needs the LLVM C++ runtime:  sudo dnf install libcxx libcxxabi   (Debian/Ubuntu: libc++1 libc++abi1)"
  fi
}

phone() {
  if [ -n "$(serial)" ]; then echo "Emulator already running: $(serial)"; return; fi
  # setsid: fully detached, so closing the terminal or tool that started it doesn't kill it.
  # shellcheck disable=SC2086  # GPU_FLAGS is intentionally word-split
  setsid nohup "$EMU" -avd "$AVD" -cores "$CORES" -gpu "$GPU" $GPU_FLAGS -no-snapshot-save -netdelay none -netspeed full \
    -timezone Europe/London "$@" \
    >"$LOGDIR/emulator.log" 2>&1 < /dev/null &
  echo "Starting emulator (log: $LOGDIR/emulator.log)…"
  $ADB -e wait-for-device
  until [ "$($ADB -e shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; do sleep 3; done
  # British English and a UK position (owner, 2026-12-30): the voice, units and searches follow them. The language stays once set.
  if [ "$#" = 0 ] && [ "$($ADB -s "$(serial)" shell getprop persist.sys.locale | tr -d '\r')" != en-GB ]; then
    echo "Setting British English (one more start)…"; stop; phone -no-snapshot-load -change-locale en-GB; return
  fi
  $ADB -s "$(serial)" emu geo fix -0.1276 51.5072 >/dev/null
  free_keys
  echo "Emulator booted: $(serial)"
}
# The desktop can believe Home is still held after a lost release (2026-12-30). Other windows ignore that, but the emulator gets
# a stream of Home presses: the app drawer closes, the assistant opens, first setup loops. Tapping Home on the PC clears it;
# this releases it inside the emulator after a start.
held_home() { $ADB -s "$(serial)" shell 'for d in /dev/input/event*; do getevent -lp $d 2>/dev/null; done' | grep -q 'KEY_HOME\*'; }
free_keys() {
  sleep 2; held_home || return 0
  local ini port
  ini=$(ls -t "/run/user/$(id -u)"/avd/running/pid_*.ini 2>/dev/null | head -1); port=$(sed -n 's/^grpc.port=//p' "$ini")
  # KeyboardEvent { codeType: Evdev, eventType: keyup, keyCode: 102 }, framed for gRPC. The token never goes on a command line.
  curl -sS -o /dev/null -m 5 --http2-prior-knowledge -H 'content-type: application/grpc' -H 'te: trailers' -K <(printf 'header = "authorization: Bearer %s"\n' "$(sed -n 's/^grpc.token=//p' "$ini")") \
    --data-binary @<(printf '\0\0\0\0\6\10\1\20\1\30\146') "http://localhost:$port/android.emulation.control.EmulatorController/sendKey" || true
  sleep 1; if held_home; then echo "Home is still held down: tap Home on the PC keyboard once"; else echo "Released a stuck Home key"; fi
}

install() {
  apk=app/build/outputs/apk/debug/app-debug.apk
  [ -f "$apk" ] || ./gradlew :app:assembleDebug
  # -i com.android.vending records the Play Store as installer; Android Auto hides a sideloaded app without it (DESIGN.md §16 row 10).
  $ADB -s "$(serial)" install -r -g -i com.android.vending "$apk"
  echo "Installed AutoNavAlerts (runtime permissions pre-granted with -g, Play Store recorded as installer)."
}

car() {
  cfg=${1:-bench}
  # "bench": the 1080p screen with touch AND a rotary controller, so "bench.sh dhu dpad …" can drive it.
  if [ "$cfg" = bench ]; then
    sed 's/^controller = false/controller = true/' "$DHU_DIR/config/default_1080p.ini" >"$DHU_DIR/config/bench.ini"
  fi
  # "mg": the owner's MG, 1920×720 at 240 dpi (debug-nav, 2026-12-26). "WxH@dpi": any size (TESTING.md U14),
  # as margins inside the next video size up, which is how a car with an odd screen does it.
  [ "$cfg" = mg ] && cfg=1920x720@240
  if [[ $cfg =~ ^([0-9]+)x([0-9]+)@([0-9]+)$ ]]; then
    w=${BASH_REMATCH[1]} h=${BASH_REMATCH[2]} dpi=${BASH_REMATCH[3]} video=
    for v in 800x480 1280x720 1920x1080; do
      [ "${v%x*}" -ge "$w" ] && [ "${v#*x}" -ge "$h" ] && { video=$v; break; }
    done
    [ -n "$video" ] || { echo "No head unit video size holds $cfg"; exit 1; }
    sed "s/^controller = false/controller = true/; s/^dpi = .*/dpi = $dpi/; s/^resolution = .*/resolution = $video/; s/^\[general\]/&\nmarginwidth = $((${video%x*} - w))\nmarginheight = $((${video#*x} - h))/" \
      "$DHU_DIR/config/default_1080p.ini" >"$DHU_DIR/config/size.ini"
    cfg=size
  fi
  # Every profile runs in the driver's seat asked for, right by default (owner, 2026-12-26); written to a copy.
  sed "/^driverposition/d; s/^\[general\]/&\ndriverposition = ${BENCH_DRIVER:-right}/" "$DHU_DIR/config/$cfg.ini" >"$DHU_DIR/config/run.ini"
  $ADB -s "$(serial)" forward tcp:5277 tcp:5277
  echo "Starting head unit with config/$cfg.ini, ${BENCH_DRIVER:-right}-hand drive (log: $LOGDIR/dhu.log). In Android Auto on the phone: ⋮ → Start head unit server first."
  # The DHU's console exits on end of input, so feed it from a file that never ends (tail -f); lines
  # appended by "bench.sh dhu <command>" reach the console. Its own process group lets stop() end both.
  : >"$LOGDIR/dhu.in"
  ( cd "$DHU_DIR" && setsid sh -c 'echo $$ >"$1"; tail -f "$2" | ./desktop-head-unit -c "config/$0.ini"' \
      run "$LOGDIR/dhu.pid" "$LOGDIR/dhu.in" >"$LOGDIR/dhu.log" 2>&1 </dev/null & )
}

# Load a new build cleanly (owner, 2026-10-23: "when you load new versions start and stop properly"):
# the head unit first, then the app, then install, then the head unit again. Reinstalling under a
# connected car screen restarted the app mid-session and left the map flat or the car out of place.
# A running tools/drive.py keeps going; the app picks the drive up again when it starts.
reload() {
  stop_dhu
  sleep 2
  $ADB -s "$(serial)" shell am force-stop uk.damiendye.autonav
  echo "App stopped."
  install
  sleep 2
  car "${1:-}"
  echo "Head unit started: the app starts with the car screen. Check its place: tools/bench.sh dhu screenshot <file>."
}

# Send one command to the running DHU's console, e.g. "screenshot /tmp/car.png", "dpad down", "dpad click", "day".
dhu() {
  [ -f "$LOGDIR/dhu.in" ] || { echo "The head unit isn't running (tools/bench.sh car)."; exit 1; }
  echo "$*" >>"$LOGDIR/dhu.in"
}

# Stops the head unit by its pid file, then any left over (a stale pid file would otherwise leave one running).
# Match the real binaries only (the [d]/[q] trick stops pkill matching this shell's own command line).
stop_dhu() {
  [ -f "$LOGDIR/dhu.pid" ] && { kill -- -"$(cat "$LOGDIR/dhu.pid")" 2>/dev/null || true; rm -f "$LOGDIR/dhu.pid"; }
  pkill -f '[d]esktop-head-unit -c' || true
  echo "Head unit stopped."
}

stop() {
  stop_dhu
  s=$(serial)
  [ -n "$s" ] && $ADB -s "$s" emu kill >/dev/null 2>&1 || true
  pkill -TERM -f '[q]emu/linux-x86_64/qemu-system' || true
  for _ in $(seq 1 30); do pgrep -f '[q]emu/linux-x86_64/qemu-system' >/dev/null || { echo "Emulator stopped."; return; }; sleep 1; done
  echo "Emulator still shutting down; check with: pgrep -af qemu-system"
}

case "${1:-}" in
  setup) setup ;;
  phone) phone ;;
  install) install ;;
  reload) reload "${2:-}" ;;
  car) car "${2:-}" ;;
  all) phone; install; car "${2:-}" ;;
  stop) stop ;;
  dhu) shift; dhu "$@" ;;
  *) sed -n '5,14p' "$0"; exit 1 ;;
esac
