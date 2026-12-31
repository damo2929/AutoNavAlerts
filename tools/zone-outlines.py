#!/usr/bin/env python3
# Copyright 2026 Damien Dye
# SPDX-License-Identifier: Apache-2.0
"""
Builds the app's official charging zones (DESIGN.md §6.6 "Official zones") from government data only.

No PocketGPSWorld data is read, used or needed here, and none may ever be added: a zone is either wholly official or
wholly PocketGPSWorld's (owner, 2026-12-31). Only what a council or Transport for London publishes itself, and only where
it says it is under the Open Government Licence. Each outline is copied whole: every ring, every corner, in the figures
the publisher's own server gives. Run it by hand when a zone changes, look at the difference, then run the tests:

    tools/zone-outlines.py            write the file
    tools/zone-outlines.py --check    only say what would change
"""
import datetime, json, pathlib, sys, urllib.parse, urllib.request

OUT = pathlib.Path(__file__).resolve().parent.parent / "core/src/main/resources/io/autonav/alerts/core/nav/zone-outlines.txt"
# The zone's name, its road sign (tools/zone-signs.py; a clean air zone's class is GOV.UK's,
# https://www.gov.uk/guidance/driving-in-a-clean-air-zone), the publisher, and the publisher's own service: the only data used.
ZONES = [
    ("London Congestion Charge", "zone_congestion", "Transport for London", "https://services1.arcgis.com/YswvgzOodUvqkoCN/arcgis/rest/services/Congestion_Charge_Zone/FeatureServer/8"),
    ("Birmingham Clean Air Zone", "zone_clean_air_d", "Birmingham City Council", "https://maps.tfwm.org.uk/server/rest/services/Hosted/Clean_Air_Zone/FeatureServer/0"),
    ("Bradford Clean Air Zone", "zone_clean_air_c", "City of Bradford Metropolitan District Council", "https://gis.bradford.gov.uk/server/rest/services/Open_Data/Clean_Air_Zone_Boundary/MapServer/0"),
    ("Bristol Clean Air Zone", "zone_clean_air_d", "Bristol City Council", "https://services2.arcgis.com/a4vR8lmmksFixzmB/arcgis/rest/services/Clean_air_zone_hosted/FeatureServer/0"),
    ("Sheffield Clean Air Zone", "zone_clean_air_c", "Sheffield City Council", "https://sheffieldcitycouncil.cloud.esriuk.com/server/rest/services/AGOL/OpenData/MapServer/28"),
    ("Edinburgh Low Emission Zone", "zone_low_emission", "City of Edinburgh Council", "https://services-eu1.arcgis.com/FgpikkYuSUOuITxp/arcgis/rest/services/Low_Emission_Zone/FeatureServer/59"),
    ("Glasgow Low Emission Zone", "zone_low_emission", "Glasgow City Council", "https://www.mapping.glasgow.gov.uk/arcgis_web/rest/services/OPEN_DATA/Low_Emission_Zone/MapServer/0"),
]

def get(url, **query):
    url += "?" + urllib.parse.urlencode(query)
    request = urllib.request.Request(url, headers={"User-Agent": "zone-outlines/1.0"})
    return json.load(urllib.request.urlopen(request, timeout=60))


# The credit a publisher asks for in its own words, where it gives one.
CREDITS = {"Glasgow Low Emission Zone": "© Crown copyright and database right 2022, OS licence 100023379"}


def main():
    lines = [
        "# The app's official charging zones (DESIGN.md §6.6). Written by tools/zone-outlines.py: don't edit by hand.",
        "# WHERE THIS CAME FROM: only the publishers' own services named on the zone lines below.",
        "# No PocketGPSWorld data was used to build this file, nor any from OpenStreetMap.",
        "# Contains public sector information licensed under the Open Government Licence v3.0:",
        "# https://www.nationalarchives.gov.uk/doc/open-government-licence/version/3/",
        "# Contains OS data © Crown copyright and database rights.",
        "# The outlines are as published: every ring and corner, in WGS84 degrees from the publisher's own server.",
        "# zone: name, road sign, publisher, the publisher's last edit (- when not given), address, the credit it asks for (- for none). ring: lat,lon pairs; one inside another is a hole.",
    ]
    for name, sign, owner, url in ZONES:
        about = get(url, f="json")
        edited = (about.get("editingInfo") or {}).get("lastEditDate")
        found = get(url + "/query", where="1=1", outFields="*", outSR=4326, f="geojson")
        rings = []
        for feature in found["features"]:
            shape = feature["geometry"]
            for polygon in shape["coordinates"] if shape["type"] == "MultiPolygon" else [shape["coordinates"]]:
                rings += polygon
        if not rings:
            sys.exit(f"{name}: no outline came back")
        when = str(datetime.date.fromtimestamp(edited / 1000)) if edited else "-"
        lines.append("\t".join(["zone", name, sign, owner, when, url, CREDITS.get(name, "-")]))
        lines += ["ring\t" + " ".join(f"{p[1]},{p[0]}" for p in r) for r in rings]
        print(f"{name}: {len(rings)} ring(s), {sum(map(len, rings))} corners, edited {when}")
    lines.insert(1, f"# Fetched {datetime.date.today()}.")
    text = "\n".join(lines) + "\n"
    # Only the date being new is no change.
    same = OUT.exists() and [l for l in OUT.read_text().split("\n") if not l.startswith("# Fetched")] == [l for l in text.split("\n") if not l.startswith("# Fetched")]
    print("No change" if same else f"{len(text) // 1024} KB, changed")
    if not same and "--check" not in sys.argv:
        OUT.parent.mkdir(parents=True, exist_ok=True)
        OUT.write_text(text)


if __name__ == "__main__":
    main()
