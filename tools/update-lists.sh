#!/usr/bin/env bash
# Copyright 2026 Damien Dye
# SPDX-License-Identifier: Apache-2.0
#
# Fetches every list that comes with the app again, from the bodies that publish them (DESIGN.md §6.5b "Updating the lists").
# A list that hasn't changed is left alone. Then build, run the tests, look at `git diff --stat`, and say so in CHANGELOG.md.
# One that fails doesn't stop the rest; the last line says which.
cd "$(dirname "$0")/.." || exit 1
failed=()
run() { echo "== $*"; python3 "$@" || failed+=("$*"); }
for source in network-rail highland perth-and-kinross northern-ireland london; do run tools/bridge-heights.py "$source"; done
run tools/tunnels.py
# Heritage after Network Rail: it leaves out what is in Network Rail's.
run tools/level-crossings.py network-rail
run tools/level-crossings.py heritage
run tools/osm-cameras.py
run tools/zone-outlines.py
git status --short core/src/main/resources
if [ ${#failed[@]} -gt 0 ]; then printf 'FAILED: %s\n' "${failed[@]}"; exit 1; fi
echo "All fetched."
