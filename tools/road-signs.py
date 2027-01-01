#!/usr/bin/env python3
# Copyright 2026 Damien Dye
# SPDX-License-Identifier: Apache-2.0
"""
Makes the charging zones' and level crossings' icons from the official road signs (DESIGN.md §6.6 "Icons", §6.7): an SVG of each in
docs/signs/, and the same shape as an Android vector drawable, since Android can't draw an SVG itself. Needs pdftocairo.

- Clean air zone (S 68, the cloud with the zone's class): the shapes in the Department for Transport's authorisation of
  Bristol's signs, 22 May 2020, last page.
- Low emission zone (S 69 (S)): the shapes in Transport Scotland's working drawing, May 2022.
- Congestion charge (the C): drawn here from the proportions the Department for Transport's drawing NS 67 gives, 20, 15 and
  8 stroke widths across with a 60 degree opening. Its colour is the red GOV.UK publishes for sign images.

- Level crossings: the Department for Transport's drawings P 770, with a gate or barrier, drawn from the measurements it gives, and
  P 771, without one, its engine's outline taken from the drawing; both on the P 500 triangle.

Each round one has the white border, half a stroke width, that the drawings ask for on a dark background. Nothing is PocketGPSWorld's.
"""
import math, pathlib, re, subprocess, tempfile
from open_data import fetch, outlines

ROOT = pathlib.Path(__file__).resolve().parent.parent
CAZ = ("https://assets.dft.gov.uk/trafficauths/case-4905.pdf", 37)
LEZ = ("https://www.transport.gov.scot/media/51876/working-drawing-s69.pdf", 1)
RED = "#E31017"
# Ten units to a stroke width: the symbol is 20 across, and the border half of one all round.
SIZE, RADIUS = 210, 100


def shapes(source):
    """The filled paths of one page of an official PDF: (colour, path data)."""
    url, page = source
    with tempfile.TemporaryDirectory() as d:
        pdf, svg = pathlib.Path(d, "in.pdf"), pathlib.Path(d, "out.svg")
        pdf.write_bytes(fetch(url))
        subprocess.run(["pdftocairo", "-svg", "-f", str(page), "-l", str(page), str(pdf), str(svg)], check=True, stderr=subprocess.DEVNULL)
        text = re.sub(r"<defs>.*?</defs>", "", svg.read_text(), flags=re.S)
    for tag in re.findall(r"<path\b[^>]*?/>", text, re.S):
        a = dict(re.findall(r'([\w-]+)="([^"]*)"', tag))
        if a.get("fill", "none") != "none":
            r, g, b = (round(float(v) * 2.55) for v in re.findall(r"[\d.]+(?=%)", a["fill"]))
            yield f"#{r:02X}{g:02X}{b:02X}", a["d"]


def box(d):
    n = [float(v) for v in re.findall(r"-?\d+\.?\d*", d)]
    return min(n[::2]), min(n[1::2]), max(n[::2]), max(n[1::2])


def symbol(source, disc):
    """The [disc]th coloured disc on the page and the white shapes in it, moved and scaled to our square."""
    all_shapes = list(shapes(source))
    discs = [(c, box(d)) for c, d in all_shapes if c != "#FFFFFF" and 90 < box(d)[2] - box(d)[0] < 300 and abs((box(d)[2] - box(d)[0]) - (box(d)[3] - box(d)[1])) < 3]
    colour, (x0, y0, x1, y1) = discs[disc]
    k, cx, cy = 2 * RADIUS / (x1 - x0), (x0 + x1) / 2, (y0 + y1) / 2

    def moved(d):
        pair = iter(range(10 ** 9))
        return re.sub(r"-?\d+\.?\d*", lambda m: f"{((float(m[0]) - (cy if next(pair) % 2 else cx)) * k + SIZE / 2):.2f}", d).strip()

    inside = [moved(d) for c, d in all_shapes if c == "#FFFFFF" and x0 < box(d)[0] and box(d)[2] < x1 and y0 < box(d)[1] and box(d)[3] < y1]
    return colour, inside


def congestion():
    def at(r, sign):
        return f"{SIZE / 2 + r * math.cos(math.radians(30)):.2f} {SIZE / 2 + sign * r * math.sin(math.radians(30)):.2f}"
    return RED, [f"M {at(75, -1)} A 75 75 0 1 0 {at(75, 1)} L {at(40, 1)} A 40 40 0 1 1 {at(40, -1)} Z"]


def circle(r):
    return f"M {SIZE / 2 - r:g} {SIZE / 2:g} A {r} {r} 0 1 0 {SIZE / 2 + r:g} {SIZE / 2:g} A {r} {r} 0 1 0 {SIZE / 2 - r:g} {SIZE / 2:g} Z"


MEDIA = "https://assets.publishing.service.gov.uk/media/"
P771 = MEDIA + "5ef092e786650c113b90e4a2/traffic-sign-drawing-schedule-02-part-02-item-52-p771.pdf"
# The 600 mm triangle of P 500: corner radius 45, border 60; on a square as wide as it is, in the middle.
TRIANGLE = 679


def triangle():
    """The red triangle and its white middle, and where its apex and centre line are: (paths, centre, top)."""
    r, c, top = 45, TRIANGLE / 2, (TRIANGLE - 600) / 2
    side = 2 * 465 * math.tan(math.radians(30))
    half, e, foot = side / 2 + 30 * math.sin(math.radians(60)), r * math.cos(math.radians(30)), top + 600
    f = lambda v: f"{v:.1f}"
    red = (f"M {f(c - e)} {f(top + r / 2)} A {r} {r} 0 0 1 {f(c + e)} {f(top + r / 2)} L {f(c + half + e)} {f(foot - r * 1.5)} A {r} {r} 0 0 1 {f(c + half)} {f(foot)} "
           f"L {f(c - half)} {f(foot)} A {r} {r} 0 0 1 {f(c - half - e)} {f(foot - r * 1.5)} Z")
    return [(RED, red), ("#FFFFFF", f"M {f(c)} {f(top + 75)} L {f(c + side / 2)} {f(top + 540)} L {f(c - side / 2)} {f(top + 540)} Z")], c, top


def gate():
    """P 770: five pales and two rails, all measured on the drawing."""
    paths, c, top = triangle()
    x, foot = c - 153, top + 520
    d = [f"M {x + 10 + 62 * i:.1f} {foot:.1f} V {foot - 152:.1f} L {x + 29 + 62 * i:.1f} {foot - 176:.1f} L {x + 48 + 62 * i:.1f} {foot - 152:.1f} V {foot:.1f} Z" for i in range(5)]
    d += [f"M {x:.1f} {foot - up:.1f} H {x + 306:.1f} V {foot - up + 24:.1f} H {x:.1f} Z" for up in (48, 138)]
    return paths + [("#000000", " ".join(d))]


def engine():
    """P 771: the engine, 312 wide and 286 high, 20 above the border."""
    paths, c, top = triangle()
    _, shapes = outlines(P771)
    box = lambda s: (min(x for x, _ in s), min(y for _, y in s), max(x for x, _ in s), max(y for _, y in s))
    # The largest closed shape inside the sheet is the triangle; the engine's parts are inside its lower half.
    big = max((s for s in shapes if 200 < box(s)[2] - box(s)[0] < 420 and box(s)[3] - box(s)[1] > 250), key=lambda s: box(s)[2] - box(s)[0])
    x0, y0, x1, y1 = box(big)
    k, mid = 600 / (y1 - y0), (x0 + x1) / 2
    parts = [s for s in shapes if s is not big and x0 + 60 < box(s)[0] and box(s)[2] < x1 - 60 and y0 + 80 < box(s)[1] and box(s)[3] < y1 - 30 and box(s)[2] - box(s)[0] > 15 and len(s) > 8]
    d = " ".join("M " + " L ".join(f"{c + (x - mid) * k:.1f} {top + (y - y0) * k:.1f}" for x, y in s[:-1]) + " Z" for s in parts)
    return paths + [("#000000", d)]


def write(name, title, size, paths):
    note = f"{title}. Crown copyright, Open Government Licence v3.0. Made by tools/road-signs.py"
    svg = "\n".join(f'  <path fill="{c}" d="{d}"/>' for c, d in paths)
    (ROOT / "docs/signs").mkdir(exist_ok=True)
    (ROOT / f"docs/signs/{name}.svg").write_text(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {size} {size}">\n  <!-- {note} -->\n  <title>{title}</title>\n{svg}\n</svg>\n')
    xml = "\n".join(f'    <path android:fillColor="{c}" android:pathData="{d}" />' for c, d in paths)
    (ROOT / f"app/src/main/res/drawable/ic_{name}.xml").write_text(
        f'<?xml version="1.0" encoding="utf-8"?>\n<!-- {note} from docs/signs/{name}.svg -->\n<vector xmlns:android="http://schemas.android.com/apk/res/android" '
        f'android:width="48dp" android:height="48dp" android:viewportWidth="{size}" android:viewportHeight="{size}">\n{xml}\n</vector>\n')
    print(name, len(paths), "paths")


def main():
    for name, title, (colour, white) in [
        ("zone_congestion", "Congestion charge symbol, to the proportions of DfT drawing NS 67", congestion()),
        ("zone_clean_air_b", "Clean air zone symbol, class B, DfT drawing S 68", symbol(CAZ, 1)),
        ("zone_clean_air_c", "Clean air zone symbol, class C, DfT drawing S 68", symbol(CAZ, 2)),
        ("zone_clean_air_d", "Clean air zone symbol, class D, DfT drawing S 68", symbol(CAZ, 3)),
        ("zone_low_emission", "Low emission zone symbol, Transport Scotland drawing S 69 (S)", symbol(LEZ, 0)),
    ]:
        write(name, title, SIZE, [("#FFFFFF", circle(SIZE // 2)), (colour, circle(RADIUS))] + [("#FFFFFF", d) for d in white])
    write("crossing_gate", "Level crossing with gate or barrier, DfT drawing P 770", TRIANGLE, gate())
    write("crossing_open", "Level crossing without gate or barrier, DfT drawing P 771", TRIANGLE, engine())


if __name__ == "__main__":
    main()
