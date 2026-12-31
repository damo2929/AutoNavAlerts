#!/usr/bin/env python3
# Copyright 2026 Damien Dye
# SPDX-License-Identifier: Apache-2.0
"""
Builds the list of OpenStreetMap's cameras that comes with the app (DESIGN.md §6.8), under the Open Database Licence. The query, the
direction of the traffic and what is left out are the app's own code, `OsmCameras`, run here by Gradle, so that the phone's Update
now gives the same. No PocketGPSWorld data is read. Needs JAVA_HOME.

    tools/osm-cameras.py
"""
import pathlib, subprocess, tempfile
from open_data import write_list

ROOT = pathlib.Path(__file__).resolve().parent.parent


def main():
    with tempfile.TemporaryDirectory() as d:
        out = pathlib.Path(d, "list.txt")
        subprocess.run([ROOT / "gradlew", "-q", ":core:osmCameras", f"--args={out}"], cwd=ROOT, check=True)
        lines = [l.split("\t") for l in out.read_text().splitlines()]
    kinds, sets, date = [], {}, ""
    for l in lines:
        if l[0] == "date":
            date = l[1]
        elif l[0] == "note":
            print(l[1])
        elif l[0] == "set":
            kinds.append(tuple(l[1:]))
            sets[l[1]] = []
        else:
            sets[kinds[-1][0]].append(tuple(l[1:]))
    write_list("osm-cameras.txt", "osm-cameras.py",
               ("Speed and red light cameras", "OpenStreetMap contributors", "Open Database Licence 1.0", "https://opendatacommons.org/licenses/odbl/1-0/", "https://www.openstreetmap.org/copyright", "(c) OpenStreetMap contributors"),
               date,
               ["Through https://overpass-api.de/api/interpreter, with the query in OsmCameras. This file is available under the same licence.",
                "After the name (the road's): the way the traffic it watches goes, in degrees, worked out and never the camera's own `direction`; then the limit, mph."],
               kinds, sets)


if __name__ == "__main__":
    main()
