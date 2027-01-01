#!/usr/bin/env python3
# Copyright 2026 Damien Dye
# SPDX-License-Identifier: Apache-2.0
"""
Builds the app's official charging zones (DESIGN.md §6.6 "Official zones") from government data only.

No PocketGPSWorld data is read, used or needed here, and none may ever be added: a zone is either wholly official or
wholly PocketGPSWorld's (owner, 2026-12-31). Only what a council or Transport for London publishes itself, and only where
it says it is under the Open Government Licence. Each outline is copied whole: every ring, every corner, in the figures
the publisher's own server gives.

Five more, which their councils publish with no licence, go in a file of their own that git ignores, for the Play internal
testers only until each council says yes (owner, 2027-01-01). Run it by hand when a zone changes, look at the difference, then run the tests:

    tools/zone-outlines.py            write the file
    tools/zone-outlines.py --check    only say what would change
    tools/zone-outlines.py --testers  only the testers' five
"""
import ast, datetime, json, pathlib, sys, urllib.parse, urllib.request
import xml.etree.ElementTree as ET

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

# No licence stated; permission asked for on 2026-12-31 (ISSUES V16).
TESTERS_OUT = OUT.with_name("zone-outlines-testers.txt")
TESTERS = [
    ("Aberdeen Low Emission Zone", "zone_low_emission", "Aberdeen City Council", "https://services5.arcgis.com/0sktPVp3t1LvXc9z/arcgis/rest/services/LEZ_Low_Emission_Zone/FeatureServer/52"),
    ("Dundee Low Emission Zone", "zone_low_emission", "Dundee City Council", "https://services.arcgis.com/GlZ1P6ksdiXNYhvC/arcgis/rest/services/LEZ_Boundary/FeatureServer/425"),
    ("Bath Clean Air Zone", "zone_clean_air_c", "Bath & North East Somerset Council", "https://data.bathnes.gov.uk/geoserver/ows"),
    ("Newcastle and Gateshead Clean Air Zone", "zone_clean_air_c", "Newcastle City Council and Gateshead Council", "https://www.google.com/maps/d/kml?mid=1JDl2Gqr5Weue6fO1beFjtL7Wk9vRhdM"),
    ("Portsmouth Clean Air Zone", "zone_clean_air_b", "Portsmouth City Council", "https://cleanerairportsmouth.co.uk/wp-json/wpgmza/v1/polygons/"),
]


def fetch(url, **query):
    url += ("&" if "?" in url else "?") + urllib.parse.urlencode(query)
    request = urllib.request.Request(url, headers={"User-Agent": "zone-outlines/1.0"})
    return urllib.request.urlopen(request, timeout=60)


def get(url, **query):
    return json.load(fetch(url, **query))


def geojson_rings(found):
    rings = []
    for feature in found["features"]:
        shape = feature["geometry"]
        for polygon in shape["coordinates"] if shape["type"] == "MultiPolygon" else [shape["coordinates"]]:
            rings += polygon
    return rings


def outline(url):
    """(the last edit or "-", the rings as lon, lat) from whichever kind of map the publisher has."""
    if "/geoserver/" in url:
        return "-", geojson_rings(get(url, service="WFS", version="2.0.0", request="GetFeature", typeNames="mapdata:bath_clean_air_zone", outputFormat="application/json", srsName="EPSG:4326"))
    if "google.com/maps/d/" in url:
        k = "{http://www.opengis.net/kml/2.2}"
        return "-", [[tuple(map(float, c.split(",")[:2])) for c in x.text.split()] for p in ET.parse(fetch(url, forcekml=1)).iter(k + "Polygon") for x in p.iter(k + "coordinates")]
    if "/wpgmza/" in url:
        shapes = [p["polydata"] for p in get(url)["polygons"]]
        return "-", [[(float(c["lng"]), float(c["lat"])) for c in (ast.literal_eval(s) if isinstance(s, str) else s)] for s in shapes]
    edited = (get(url, f="json").get("editingInfo") or {}).get("lastEditDate")
    return str(datetime.date.fromtimestamp(edited / 1000)) if edited else "-", geojson_rings(get(url + "/query", where="1=1", outFields="*", outSR=4326, f="geojson"))


# The credit a publisher asks for in its own words, where it gives one.
CREDITS = {"Glasgow Low Emission Zone": "© Crown copyright and database right 2022, OS licence 100023379"}


def main():
    if "--testers" not in sys.argv: write(OUT, ZONES, [
        "# The app's official charging zones (DESIGN.md §6.6). Written by tools/zone-outlines.py: don't edit by hand.",
        "# WHERE THIS CAME FROM: only the publishers' own services named on the zone lines below.",
        "# No PocketGPSWorld data was used to build this file, nor any from OpenStreetMap.",
        "# Contains public sector information licensed under the Open Government Licence v3.0:",
        "# https://www.nationalarchives.gov.uk/doc/open-government-licence/version/3/",
        "# Contains OS data © Crown copyright and database rights.",
        "# The outlines are as published: every ring and corner, in WGS84 degrees from the publisher's own server.",
        "# zone: name, road sign, publisher, the publisher's last edit (- when not given), address, the credit it asks for (- for none). ring: lat,lon pairs; one inside another is a hole.",
    ])
    write(TESTERS_OUT, TESTERS, [
        "# Charging zones for the Play internal testers only (DESIGN.md §6.6). Written by tools/zone-outlines.py: don't edit by hand.",
        "# NOT LICENSED: the councils state no licence, and were asked for permission on 2026-12-31. Never in the repository or a public release.",
        "# WHERE THIS CAME FROM: only the councils' own public maps named on the zone lines below.",
        "# No PocketGPSWorld data was used to build this file, nor any from OpenStreetMap.",
        "# The lines are as in zone-outlines.txt.",
    ])


def write(out, zones, lines):
    for name, sign, owner, url in zones:
        when, rings = outline(url)
        if not rings:
            sys.exit(f"{name}: no outline came back")
        lines.append("\t".join(["zone", name, sign, owner, when, url, CREDITS.get(name, "-")]))
        lines += ["ring\t" + " ".join(f"{p[1]},{p[0]}" for p in r) for r in rings]
        print(f"{name}: {len(rings)} ring(s), {sum(map(len, rings))} corners, edited {when}")
    lines.insert(1, f"# Fetched {datetime.date.today()}.")
    text = "\n".join(lines) + "\n"
    # Only the date being new is no change.
    same = out.exists() and [l for l in out.read_text().split("\n") if not l.startswith("# Fetched")] == [l for l in text.split("\n") if not l.startswith("# Fetched")]
    print("No change" if same else f"{len(text) // 1024} KB, changed")
    if not same and "--check" not in sys.argv:
        out.parent.mkdir(parents=True, exist_ok=True)
        out.write_text(text)


if __name__ == "__main__":
    main()
