# Copyright 2026 Damien Dye
# SPDX-License-Identifier: Apache-2.0
"""What the tools that read published data and drawings share: a download, a page's link to the newest file, a spreadsheet's
rows and date, a drawing's outlines, and the one way the app's lists are written."""
import datetime, hashlib, io, math, pathlib, re, subprocess, tempfile, urllib.request, zipfile
import xml.etree.ElementTree as ET


def fetch(url):
    return urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "open-data/1.0"}), timeout=90).read()


def sheet(data, index):
    """The rows of one sheet of an .xlsx, each a dict by column letter."""
    m = "{http://schemas.openxmlformats.org/spreadsheetml/2006/main}"
    z = zipfile.ZipFile(io.BytesIO(data))
    words = ["".join(t.text or "" for t in s.iter(m + "t")) for s in ET.fromstring(z.read("xl/sharedStrings.xml"))]
    for row in ET.fromstring(z.read(f"xl/worksheets/sheet{index}.xml")).iter(m + "row"):
        cells = {}
        for c in row:
            v = c.find(m + "v")
            if v is not None:
                cells[re.sub(r"\d", "", c.get("r"))] = words[int(v.text)] if c.get("t") == "s" else v.text
        yield cells


def outlines(url):
    """The stroked lines of a drawing, in points on the page: (all of them, the closed shapes they join into)."""
    with tempfile.TemporaryDirectory() as d:
        pdf, svg = pathlib.Path(d, "a.pdf"), pathlib.Path(d, "a.svg")
        pdf.write_bytes(fetch(url))
        subprocess.run(["pdftocairo", "-svg", str(pdf), str(svg)], check=True, stderr=subprocess.DEVNULL)
        text = svg.read_text()
    lines = []
    for tag in re.findall(r"<path\b[^>]*?/>", text, re.S):
        a = dict(re.findall(r'([\w-]+)="([^"]*)"', tag))
        if a.get("fill") != "none":
            continue
        m = [float(v) for v in re.findall(r"-?[\d.]+(?:e-?\d+)?", a.get("transform", "matrix(1,0,0,1,0,0)"))]
        cur = []
        for c, x, y in re.findall(r"([MLZ])\s*(?:(-?[\d.]+) (-?[\d.]+))?", a["d"]):
            if c == "Z":
                cur.append(cur[0]); lines.append(cur); cur = [cur[0]]; continue
            x, y = float(x), float(y)
            p = (m[0] * x + m[2] * y + m[4], m[1] * x + m[3] * y + m[5])
            if c == "M":
                if len(cur) > 1: lines.append(cur)
                cur = [p]
            else:
                cur.append(p)
        if len(cur) > 1: lines.append(cur)
    near = lambda a, b: abs(a[0] - b[0]) < .35 and abs(a[1] - b[1]) < .35
    left, shapes = [s for s in lines if len(s) != 2 or not .3 < abs(s[0][0] - s[1][0]) < 1], []
    while left:
        c = left.pop(0)
        joined = True
        while joined and not (near(c[0], c[-1]) and len(c) > 3):
            joined = False
            for k, s in enumerate(left):
                if near(s[0], s[-1]) and len(s) > 3: continue
                if near(c[-1], s[0]): c = c + s[1:]
                elif near(c[-1], s[-1]): c = c + s[::-1][1:]
                elif near(c[0], s[-1]): c = s + c[1:]
                elif near(c[0], s[0]): c = s[::-1] + c[1:]
                else: continue
                left.pop(k); joined = True; break
        # The 5 on TH 3 has a break in its outline, a sixth of a stroke width: closed with a straight line.
        if len(c) > 20 and not near(c[0], c[-1]) and math.dist(c[0], c[-1]) < 1.6: c = c + [c[0]]
        if near(c[0], c[-1]) and len(c) > 3: shapes.append(c)
    return lines, shapes


LISTS = pathlib.Path(__file__).resolve().parent.parent / "core/src/main/resources/io/autonav/alerts/core/poi"
OGL = ("Open Government Licence", "https://www.nationalarchives.gov.uk/doc/open-government-licence/version/3/")


def newest(page, pattern):
    """The address on [page] that matches [pattern]: publishers put each new file at a new one."""
    found = re.findall(r'(?:href|link)="([^"]*' + pattern + r'[^"]*)"', fetch(page).decode("utf8", "replace"))
    if not found:
        raise SystemExit(f"No file like {pattern} on {page} any more. Look at the page, then correct the tool.")
    return found[0]


def saved(data):
    """The day a spreadsheet was last saved, by its own record."""
    return re.search(r"<dcterms:modified[^>]*>(\d{4}-\d\d-\d\d)", zipfile.ZipFile(io.BytesIO(data)).read("docProps/core.xml").decode())[1]


def mark(body):
    """Eight characters that change with the list, so the app sees two of the same day as different."""
    return hashlib.sha256("\n".join(body).encode()).hexdigest()[:8]


def write_list(name, tool, credit, dated, notes, kinds, sets):
    """
    One list as the app reads it (`SuppliedPoints`). [credit]: what it is, who publishes it, licence, its address, where it is
    from, copyright line or "-"; the build puts it in the app's own list of data. [kinds]: key, name, icon of each set. A list
    that hasn't changed is left as it is, so the app and git see no change either.
    """
    path = LISTS / name
    body = []
    for key, title, sign in kinds:
        body.append(f"set\t{key}\t{title}\t{sign}")
        body += ["at\t" + "\t".join(p) for p in sets[key]]
    old = path.read_text().splitlines() if path.exists() else []
    was = [l for l in old if l.startswith(("set\t", "at\t"))]
    count = sum(map(len, sets.values()))
    if was == body and "credit\t" + "\t".join(credit) in old:
        print(f"{name}: {count}, no change")
        return
    today = datetime.date.today()
    head = [f"# {credit[0]}, from {credit[1]}. Made by tools/{tool} (DESIGN.md §6.5b to §6.8).", f"# From: {credit[4]}", f"# Licence: {credit[2]}, {credit[3]}"]
    head += ["# No PocketGPSWorld data was used to build this file."] + [f"# {n}" for n in notes]
    head += ["# credit: what, who, licence, its address, where from, copyright. date: the list's own, when it was fetched, and a mark that changes with it. set: key, name, icon. at: latitude, longitude, name, the way it applies to in degrees when it has one ('both' after it: and the other way), and a limit in mph.",
             "credit\t" + "\t".join(credit), f"date\t{dated + ', ' if dated else ''}fetched {today} · {mark(body)}"]
    path.write_text("\n".join(head + body) + "\n")
    before = sum(l.startswith("at\t") for l in was)
    print(f"{name}: {count} in {len(kinds)} sets, was {before}; {len(set(body) - set(was))} lines new, {len(set(was) - set(body))} gone")
