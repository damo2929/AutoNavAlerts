#!/usr/bin/env python3
# Copyright 2026 Damien Dye
# SPDX-License-Identifier: Apache-2.0
"""
Builds the app's level crossings (DESIGN.md §6.7), in two files that are never mixed. No PocketGPSWorld data is read.

    tools/level-crossings.py network-rail   Network Rail's own list, Open Government Licence: those a public road goes over
                                            and that are open; the newest spreadsheet PAGE links to
    tools/level-crossings.py heritage       heritage and narrow gauge railways, from OpenStreetMap, Open Database Licence:
                                            those on a public road, but not one already in Network Rail's file

Positions and names are as published.
"""
import collections, io, json, math, re, sys, urllib.parse, zipfile
from open_data import LISTS, OGL, fetch, newest, sheet, write_list

OUT = LISTS / "level-crossings.txt"
PAGE = "https://www.networkrail.co.uk/who-we-are/safety-in-the-community/level-crossing-safety/active-level-crossings/"
# Network Rail's type codes, by what a driver meets; meanings from published lists of them (DESIGN.md §6.7).
KINDS = [
    ("barriers", "NR Level crossing with barriers", "crossing_gate", {"CCTV", "MCBOD", "MCB/MB", "MCBR", "MBW", "TMOB", "TOB", "AFBCL"}),
    ("half", "NR Level crossing with half barriers", "crossing_gate", {"AHB", "AHB-X", "ABCL", "ABCL-X", "AOCLB"}),
    ("gates", "NR Level crossing with gates", "crossing_gate", {"MGH", "MGW", "MG", "TMOG", "TOG"}),
    ("open", "NR Level crossing with no barrier", "crossing_open", {"AOCL", "AOCR", "OC"}),
]
# Private roads, footpaths and stations, by how their codes begin or are.
NOT_ROADS = ("UW", "FP", "MWL", "MSL", "MBWM", "SPC", "SBC", "SBW", "SMWL", "SIND", "WIND", "WG", "WAG")


OVERPASS = "https://overpass-api.de/api/interpreter"
# Railways OpenStreetMap calls preserved, for tourism, or narrow gauge; their crossings; the roads and rails through each.
QUERY = """[out:json][timeout:170];area["ISO3166-1"="GB"][admin_level=2]->.a;
(way(area.a)["railway"="preserved"];way(area.a)["railway"~"^(rail|narrow_gauge|light_rail)$"]["usage"="tourism"];
way(area.a)["railway"~"^(rail|narrow_gauge)$"]["railway:preserved"="yes"];way(area.a)["railway"="narrow_gauge"];)->.h;
node(w.h)["railway"="level_crossing"]->.n;.n out body;way(bn.n)->.w;.w out body;"""
ROADS = {"motorway", "trunk", "primary", "secondary", "tertiary", "unclassified", "residential", "living_street"}
HERITAGE_KINDS = [
    ("heritage_barriers", "OSM Heritage level crossing with barriers", "crossing_gate"),
    ("heritage_open", "OSM Heritage level crossing with no barrier", "crossing_open"),
    ("heritage_unknown", "OSM Heritage level crossing", "crossing_open"),
]


def metres(a, b):
    return math.hypot((a[0] - b[0]) * 111_200, (a[1] - b[1]) * 111_200 * math.cos(math.radians(a[0])))


def heritage():
    data = json.loads(fetch(OVERPASS + "?" + urllib.parse.urlencode({"data": QUERY})))
    nodes, through = {}, collections.defaultdict(list)
    for e in data["elements"]:
        if e["type"] == "node":
            nodes[e["id"]] = e
    for e in data["elements"]:
        if e["type"] == "way":
            for n in e["nodes"]:
                if n in nodes:
                    through[n].append(e.get("tags", {}))
    public = lambda t: t.get("highway", "").removesuffix("_link") in ROADS and not {t.get("access"), t.get("motor_vehicle")} & {"private", "no"}
    official = [tuple(map(float, l.split("\t")[1:3])) for l in OUT.read_text().splitlines() if l.startswith("at\t")]
    sets, taken, known, doubled = {k[0]: [] for k in HERITAGE_KINDS}, [], 0, 0
    for i in sorted(nodes):
        n, at = nodes[i], (nodes[i]["lat"], nodes[i]["lon"])
        if not any(public(t) for t in through[i]):
            continue
        if any(metres(at, o) < 40 for o in official):
            known += 1
            continue
        # OpenStreetMap has one for each track: one crossing to a driver.
        if any(metres(at, o) < 25 for o in taken):
            doubled += 1
            continue
        taken.append(at)
        barrier = n.get("tags", {}).get("crossing:barrier")
        kind = "heritage_unknown" if barrier is None else "heritage_open" if barrier == "no" else "heritage_barriers"
        line = next((t["name"] for t in through[i] if "railway" in t and "name" in t), "Heritage railway")
        sets[kind].append((str(at[0]), str(at[1]), " ".join(n.get("tags", {}).get("name", line).split())))
    write_list("heritage-crossings.txt", "level-crossings.py",
               ("Level crossings of heritage railways", "OpenStreetMap contributors", "Open Database Licence 1.0", "https://opendatacommons.org/licenses/odbl/1-0/", "https://www.openstreetmap.org/copyright", "(c) OpenStreetMap contributors"),
               data["osm3s"]["timestamp_osm_base"][:10],
               [f"Through {OVERPASS}, with the query in the tool. This file is available under the same licence.", "Positions and names are as in OpenStreetMap; a crossing's second track is left out."],
               HERITAGE_KINDS, sets)
    print("already in Network Rail's:", known, "second tracks:", doubled)


def network_rail():
    url = newest(PAGE, r"[Ll]evel-crossing[^\"]*\.xlsx")
    data = fetch(url)
    rows = list(sheet(data, 1))
    # The sheet is named with the day the list was taken, 20-07-2025.
    day, month, year = re.search(r'<sheet [^>]*name="(\d\d)-(\d\d)-(\d{4})"', zipfile.ZipFile(io.BytesIO(data)).read("xl/workbook.xml").decode()).groups()
    head = {v: k for k, v in rows[0].items()}
    col = lambda r, n: r.get(head[n], "").strip()
    sets, closed = {k[0]: [] for k in KINDS}, 0
    for r in rows[1:]:
        kind = next((k[0] for k in KINDS if col(r, "Crossing Type") in k[3]), None)
        if kind is None:
            if not col(r, "Crossing Type").startswith(NOT_ROADS):
                sys.exit(f"A type this tool doesn't know: {col(r, 'Crossing Type')}")
            continue
        if col(r, "Overall Status") != "Open":
            closed += 1
            continue
        lat, lon = col(r, "Latitude"), col(r, "Longitude")
        assert 49.8 < float(lat) < 60.9 and -8.7 < float(lon) < 1.9, r
        sets[kind].append((lat, lon, " ".join(col(r, "Crossing Name").split())))
    write_list(OUT.name, "level-crossings.py", ("Level crossings on public roads", "Network Rail", *OGL, "https://www.data.gov.uk/dataset/level-crossings-data", "-"), f"{year}-{month}-{day}",
               [f"The spreadsheet: {url}", "Positions and names are as published. No OpenStreetMap data.", "Left out: private roads, footpaths, stations, and crossings closed for now."],
               [k[:3] for k in KINDS], sets)
    print("closed for now:", closed)


if __name__ == "__main__":
    if sys.argv[1:2] == ["network-rail"]:
        network_rail()
    elif sys.argv[1:] == ["heritage"]:
        heritage()
    else:
        sys.exit(__doc__)
