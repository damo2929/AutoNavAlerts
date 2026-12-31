#!/usr/bin/env python3
# Copyright 2026 Damien Dye
# SPDX-License-Identifier: Apache-2.0
"""
Builds the app's official low bridges (DESIGN.md §6.5b) from the bodies that publish them, one file per source and one set per
signed height, named with whose it is. Positions, heights and names are the publisher's own; a bridge in two sources is in both
files. No PocketGPSWorld data is read, nor OpenStreetMap's. Needs pdftotext.

    tools/bridge-heights.py             all of them
    tools/bridge-heights.py highland    one, by its name in SOURCES

Network Rail's file is in .gitignore until there is permission to give it out.
"""
import collections, json, re, subprocess, sys, tempfile, urllib.parse
from open_data import OGL, fetch, newest, saved, sheet, write_list

UNKNOWN = "Unknown Height"


def features(layer):
    """Every point of an ArcGIS layer, in latitude and longitude as its own server converts them."""
    q = urllib.parse.urlencode({"where": "1=1", "outFields": "*", "outSR": 4326, "f": "geojson"})
    return json.loads(fetch(f"{layer}/query?{q}"))["features"]


def pdf_lines(data):
    with tempfile.NamedTemporaryFile(suffix=".pdf") as f:
        f.write(data); f.flush()
        return subprocess.run(["pdftotext", "-layout", f.name, "-"], capture_output=True, text=True, check=True).stdout.split("\n")


def height(feet, metres=""):
    """A set's name from a signed height: feet and inches as given, else metres as given, else unknown."""
    f = re.fullmatch(r"\s*(\d+)\s*['’]\s*-?\s*(?:(\d+)\s*(?:[\"”’']|'')?)?\s*", feet or "")
    if f and int(f[1]) > 0:
        return f"{int(f[1])}ft" + (f" {int(f[2])}in" if f[2] and int(f[2]) else "")
    m = re.fullmatch(r"\s*(\d+(?:\.\d+)?)\s*m?\s*", metres or "")
    return f"{float(m[1]):g}m" if m and float(m[1]) > 0 else UNKNOWN


def highland():
    for f in features("https://services-eu1.arcgis.com/tc4hh050NPZgWq0B/arcgis/rest/services/Bridges_with_Height_Restrictions_-_open_data/FeatureServer/0"):
        p, (lon, lat) = f["properties"], f["geometry"]["coordinates"][:2]
        yield height(p["Signed_Headroom"], p["Signed_Headroom"]), lat, lon, p["Bridge_Name"]


def perth():
    for f in features("https://utility.arcgis.com/usrsvcs/servers/b4daceceb3504cfa8858b289ff29aea0/rest/services/Overbridges/FeatureServer/6"):
        p, (lon, lat) = f["properties"], f["geometry"]["coordinates"][:2]
        yield height(p["SIGNED_CLEARANCE_FT"], str(p["SIGNED_CLEARANCE_M"])), lat, lon, p["BRIDGE_NAME"]


def northern_ireland():
    for l in pdf_lines(fetch("https://www.nidirect.gov.uk/sites/default/files/2023-06/low-bridges-in-northern-ireland.pdf")):
        m = re.search(r"(.*?)\s+(\d+\s*['’]\s*\d+\s*[\"”’']?)\s+([\d.]+)\s+[\d.]+\s+[\d.]+\s+(-\d+\.\d+)\s+(\d+\.\d+)\s*$", l)
        if m:
            yield height(m[2], m[3]), m[5], m[4], ", ".join(re.split(r"\s{2,}", m[1].strip())[:3])
        elif re.search(r"-\d\.\d+\s+5\d\.", l):
            sys.exit("not read: " + l)


def london():
    # A band of heights, not one: the set is the band, in the publisher's words.
    for r in list(sheet(fetch("https://roads.data.tfl.gov.uk/BridgesRestrictions/height-restrictions-in-london.xlsx"), 1))[1:]:
        band = re.sub(r"(\d+)'(\d+)\"", lambda m: f"{m[1]}ft" + (f" {m[2]}in" if m[2] != "0" else ""), r["B"])
        yield band, r["F"], r["G"], ", ".join(v.strip() for v in (r.get("I", ""), r.get("J", ""), r.get("H", "")) if v.strip())


STRIKES = "https://www.networkrail.co.uk/running-the-railway/looking-after-the-railway/bridges-tunnels-and-viaducts/the-risk-of-bridge-strikes/prevention-of-bridge-strikes/"


def network_rail():
    """One entry a bridge, at the lowest of its spans (owner, 2026-12-31)."""
    data = fetch(newest(STRIKES, r"Bridge-Height-Data[^\"]*\.xlsx"))
    dates["network-rail"] = saved(data)
    spans = [("I", "J", "K", "L"), ("N", "O", "P", "Q"), ("S", "T", "U", "V"), ("X", "Y", "Z", "AA"), ("AC", "AD", "AE", "AF"),
             ("AH", "AI", "AJ", "AK"), ("AM", "AN", "AO", "AP"), ("AR", "AS", "AT", "AU"), ("AW", "AX", "AY", "AZ")]
    lowest = {}
    for r in list(sheet(data, 2))[3:]:
        for i, (ft, m, lat, lon) in enumerate(spans):
            h = height(r.get(ft), r.get(m))
            if h == UNKNOWN or not (re.match(r"-?\d", r.get(lat, "")) and re.match(r"-?\d", r.get(lon, ""))):
                continue
            bridge = f"{r.get('A')}/{r.get('B')}"
            if bridge not in lowest or size(h) < size(lowest[bridge][0]):
                lowest[bridge] = (h, r[lat], r[lon], f"{r.get('E', '').strip()} ({bridge} span {'ABCDEFGHI'[i]})")
    return lowest.values()


def size(h):
    if h.endswith("m"):
        return float(h[:-1]) / 0.3048
    feet, inches = re.search(r"(\d+)ft(?: (\d+)in)?", h).groups()
    # "Up to 9ft 10in" is before "Between 9ft 10in and 11ft 6in".
    return int(feet) + int(inches or 0) / 12 - (0.01 if h.startswith("Up to") else 0)


# The dates the lists give themselves, for those that say so nowhere a tool can read: look at their pages when updating.
dates = {"highland": "2026-04", "perth-and-kinross": "", "northern-ireland": "2021-03", "london": "2019-10-14"}
LONDON = ("Transport Data Service licence, based on the Open Government Licence v2.0", "https://tfl.gov.uk/corporate/terms-and-conditions/transport-data-service")
# name: whose, short, in front of each set's name; who; licence and its address; where from; copyright line; reader
SOURCES = {
    "network-rail": ("NR", "Network Rail", ("Its website's terms; permission asked for", "https://www.networkrail.co.uk/terms-and-conditions/"), STRIKES, "-", network_rail),
    "highland": ("Highland", "Highland Council", OGL, "https://map-highland.opendata.arcgis.com/datasets/b33b145fd16c40c9a97bb2c49307ff14_0/about", "Contains Highland Council information licensed under the Open Government Licence 3.0.", highland),
    "perth-and-kinross": ("Perth", "Perth & Kinross Council", OGL, "https://open-data-perth-kinross.hub.arcgis.com/datasets/b4daceceb3504cfa8858b289ff29aea0_6", "Contains Ordnance Survey data (c) Crown copyright and database rights (2025)", perth),
    "northern-ireland": ("NI", "Department for Infrastructure, Northern Ireland", (OGL[0], "https://www.nidirect.gov.uk/articles/crown-copyright"), "https://www.nidirect.gov.uk/publications/location-low-bridges-northern-ireland", "Crown copyright, nidirect", northern_ireland),
    "london": ("TfL", "Transport for London", LONDON, "https://data.london.gov.uk/dataset/bridges-tunnels-road-barriers-height-restrictions-epowr/", "Powered by TfL Open Data. Contains OS data (c) Crown copyright and database rights 2016 and Geomni UK Map data (c) and database rights [2019]", london),
}


# London's tunnels go in a file and a group of their own (DESIGN.md §6.5c); those with an exact height are in tunnels.py.
TUNNEL = re.compile(r"\btunnel\b|limehouse link", re.I)
EXACT = re.compile(r"rotherhithe tunnel|blackwall tunnel", re.I)


def build(name):
    short, who, licence, where, rights, reader = SOURCES[name]
    sets, tunnels, left = collections.defaultdict(list), collections.defaultdict(list), 0
    for h, lat, lon, what in reader():
        if h == UNKNOWN or not (49.8 < float(lat) < 60.9 and -8.7 < float(lon) < 1.9):
            left += 1
            continue
        point = (str(lat), str(lon), re.sub(r"\s+", " ", what or "").strip() or "Low bridge")
        if name == "london" and EXACT.search(point[2]):
            continue
        (tunnels if name == "london" and TUNNEL.search(point[2]) else sets)[h].append(point)
    kinds = [(h, f"{short} Bridge - {h}", "bridge") for h in sorted(sets, key=size)]
    write_list(f"{name}-bridges.txt", "bridge-heights.py", ("Low bridges", who, *licence, where, rights), dates[name],
               ["Positions, heights and names are as published. No OpenStreetMap data." + (" A bridge of several spans is at its lowest." if name == "network-rail" else ""), f"Left out for having no signed height or no position in the UK: {left}."], kinds, sets)
    if tunnels:
        kinds = [(h, f"{short} Tunnel - {h}", "bridge") for h in sorted(tunnels, key=size)]
        write_list(f"{name}-tunnels.txt", "bridge-heights.py", ("Road tunnels", who, *licence, where, rights), dates[name], ["Positions, heights and names are as published. No OpenStreetMap data."], kinds, tunnels)


if __name__ == "__main__":
    if set(sys.argv[1:]) - set(SOURCES):
        sys.exit(__doc__)
    for n in sys.argv[1:] or SOURCES:
        build(n)
