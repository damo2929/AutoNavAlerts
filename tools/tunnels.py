#!/usr/bin/env python3
# Copyright 2026 Damien Dye
# SPDX-License-Identifier: Apache-2.0
"""
Builds the app's road tunnels with a height limit (DESIGN.md §6.5c). Nobody publishes one list, so each height is from the law or the
operator's own page, and is looked for there again on every run: the tool stops if a page no longer says it. The entrances and
the way in are OpenStreetMap's, by way number, so the file is under its licence. No PocketGPSWorld data is read. Needs pdftotext.

    tools/tunnels.py
"""
import html, json, math, re, subprocess, sys, tempfile, urllib.parse
from open_data import fetch, write_list

DARTFORD = "https://www.legislation.gov.uk/uksi/2014/2949/made/data.html"
TFL = "https://tfl.gov.uk/modes/driving/river-crossing-restrictions"
MERSEY = "https://www.merseytravel.gov.uk/help-and-support/t-flow-and-mersey-tunnels/"
TYNE = "https://www.tt2.co.uk/content/uploads/2026/11/Tyne-Tunnels-Hazardous-Goods-Abnormal-Loads-and-Breakdown-Recovery-Document.pdf"
# Whose each page is: the card the tunnel is under on the Safety tab.
SOURCES = {TFL: "Transport for London", MERSEY: "Merseytravel", TYNE: "TT2, Tyne Tunnels", DARTFORD: "UK legislation"}
# name, height as published, where, what the page says, entrances: (OpenStreetMap way, True when the way in is from its end)
TUNNELS = [
    ("Rotherhithe Tunnel", "6ft 6in", TFL, r"Rotherhithe Tunnel 2\.00m \(6'6\"\)", [(2815677, False), (2815677, True)]),
    ("Mersey Queensway Tunnel", "3.9m", MERSEY, r"\(Queensway\) Tunnel then the maximum permitted vehicle dimensions are 3\.9m in height", [(620102120, False), (670179640, True)]),
    # The lower of its two directions, for both, so that a vehicle can go back the way it came (owner, 2026-12-31). Southbound is 15'6".
    ("Blackwall Tunnel", "13ft", TFL, r"Blackwall Tunnel northbound 4m \(13'0\"\)", [(5026614, False), (4420390, False)]),
    ("Dartford west Tunnel", "4.8m", DARTFORD, r"Overall height 4\.80 metres 5\.03 metres", [(23185690, False)]),
    ("Tyne Tunnel", "16ft", TYNE, r"Over Height Vehicle Detection is set at 4\.87m \(16.\)", [(54571935, False), (918003804, False)]),
    ("Mersey Kingsway Tunnel", "5m", MERSEY, r"\(Kingsway\) Tunnel then the maximum permitted vehicle dimensions are 5m in height", [(4227015, False), (192794541, False)]),
    ("Dartford east Tunnel", "5.03m", DARTFORD, r"Overall height 4\.80 metres 5\.03 metres", [(1881115, False)]),
    ("Silvertown Tunnel", "16ft 6in", TFL, r"Silvertown Tunnel 5\.03m \(16'6\"\)", [(1096402450, False), (1096402452, False)]),
]


def words(url):
    data = fetch(url)
    if data[:4] == b"%PDF":
        with tempfile.NamedTemporaryFile(suffix=".pdf") as f:
            f.write(data); f.flush()
            text = subprocess.run(["pdftotext", "-layout", f.name, "-"], capture_output=True, text=True, check=True).stdout
    else:
        text = html.unescape(re.sub(r"<[^>]+>", " ", re.sub(r"<(script|style).*?</\1>", "", data.decode("utf8", "replace"), flags=re.S)))
    return re.sub(r"\s+", " ", text)


def way_in(line):
    """The first point and the way the road goes from it over 40 m, whole degrees."""
    a = line[0]
    for b in line[1:]:
        x, y = (b["lon"] - a["lon"]) * math.cos(math.radians(a["lat"])), b["lat"] - a["lat"]
        if math.hypot(x, y) * 111_200 >= 40:
            break
    return str(a["lat"]), str(a["lon"]), str(round(math.degrees(math.atan2(x, y))) % 360)


def main():
    pages = {u: words(u) for u in {t[2] for t in TUNNELS}}
    gone = [f"{n} on {u}" for n, _, u, says, _ in TUNNELS if not re.search(says, pages[u])]
    if gone:
        sys.exit("The page no longer gives the height: " + "; ".join(gone) + ". Read it, then correct the tool.")
    ids = sorted({w for t in TUNNELS for w, _ in t[4]})
    query = "[out:json][timeout:60];way(id:" + ",".join(map(str, ids)) + ");out geom;"
    data = json.loads(fetch("https://overpass-api.de/api/interpreter?" + urllib.parse.urlencode({"data": query})))
    shapes = {e["id"]: e["geometry"] for e in data["elements"]}
    if missing := [w for w in ids if w not in shapes]:
        sys.exit(f"OpenStreetMap no longer has the ways {missing}: find the tunnels' entrances again.")
    kinds, sets = [], {}
    for name, h, url, _, ways in TUNNELS:
        key = f"{SOURCES[url]}/{name}"
        kinds.append((key, f"{name} - {h}", "bridge"))
        sets[key] = [(*way_in(shapes[w][::-1] if back else shapes[w]), name) for w, back in ways]
    sets = {k: [(lat, lon, n, deg) for lat, lon, deg, n in v] for k, v in sets.items()}
    write_list("tunnels.txt", "tunnels.py", ("Road tunnels: entrances from OpenStreetMap, heights from the law and the operators", "OpenStreetMap contributors", "Open Database Licence 1.0",
               "https://opendatacommons.org/licenses/odbl/1-0/", "https://www.openstreetmap.org/copyright", "(c) OpenStreetMap contributors. Heights: legislation.gov.uk (Open Government Licence), Transport for London, Merseytravel, TT2"),
               data["osm3s"]["timestamp_osm_base"][:10], [f"{n}, {h}: {u}" for n, h, u, _, _ in TUNNELS] + ["Each entrance has the way in, degrees, after its name: a tunnel is told only to a car going into it."], kinds, sets)


if __name__ == "__main__":
    main()
