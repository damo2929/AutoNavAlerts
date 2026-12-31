#!/usr/bin/env python3
# Copyright 2026 Damien Dye
# SPDX-License-Identifier: Apache-2.0
"""
Draws the official height limit sign for any low bridge, as SVG (DESIGN.md §6.5b "Signs"): the Highway Code's "No vehicles over
height shown". Only the height changes; the rest is the Department for Transport's drawing P 629.2A, to its measurements on the
750 mm sign. The app draws the same sign itself (BridgeSign.kt): change both together.

The figures are the Transport Heavy alphabet (TH 2, TH 3), taken from the drawings into app/src/main/assets/transport-heavy.json.

    tools/bridge-signs.py "14ft 6in" 4.4m out.svg     both units, as on a sign put up today
    tools/bridge-signs.py "14ft 6in" out.svg          one unit: when that is all the source gives. Never converted: the
                                                            official rule works each out from the measured height by itself
    tools/bridge-signs.py --fetch                           reads the alphabet from the drawings again; needs pdftocairo
"""
import collections, json, math, pathlib, re, sys
from open_data import outlines

ROOT = pathlib.Path(__file__).resolve().parent.parent
ALPHABET = ROOT / "app/src/main/assets/transport-heavy.json"
MEDIA = "https://assets.publishing.service.gov.uk/media/"
TH2 = MEDIA + "5eb2bde5e90e0708302da3da/traffic-sign-drawing-schedule-17-part-02-th2.pdf"
TH3 = MEDIA + "5eb2bdf186650c279a4c1ca8/traffic-sign-drawing-schedule-17-part-02-th3.pdf"
# The red GOV.UK gives for sign images.
RED = "#E31017"


# --- The alphabet, from the drawings -------------------------------------------------------------

def tile_edges(lines, y0, y1, x0, x1):
    """The dotted tiles' sides in that part of the sheet, left to right, and their top."""
    dots = {(round((s[0][0] + s[1][0]) / 2, 1), round(s[0][1], 1)) for s in lines
            if len(s) == 2 and .3 < abs(s[0][0] - s[1][0]) < 1 and abs(s[0][1] - s[1][1]) < .05 and y0 <= s[0][1] <= y1 and x0 <= s[0][0] <= x1}
    column = collections.Counter(x for x, _ in dots)
    return sorted(x for x, n in column.items() if n >= 15), min(y for _, y in dots)


def fetch():
    """Each character as its tile's width and its outlines, in stroke widths from the tile's left and the line it stands on."""
    sheets, out = {u: outlines(u) for u in (TH2, TH3)}, {}
    for url, names, area in ((TH3, "123456", (112, 181, 35, 370)), (TH3, "7890", (209, 280, 35, 300)), (TH2, "m", (212, 282, 165, 240)),
                             (TH2, ".", (407, 478, 265, 296)), (TH2, "-\"", (400, 478, 465, 560))):
        lines, shapes = sheets[url]
        xs, top = tile_edges(lines, *area)
        assert len(xs) == 2 * len(names), (names, xs)
        # Eight stroke widths to a tile, 8.5 points each on these sheets; characters stand two up from its foot.
        sw, base = 8.5, top + 6 * 8.5
        for i, n in enumerate(names):
            l, r = xs[2 * i], xs[2 * i + 1]
            inside = [s for s in shapes if l - 3 < min(x for x, _ in s) and max(x for x, _ in s) < r + 3 and top - 5 < min(y for _, y in s) and max(y for _, y in s) < top + 69]
            assert inside, f"nothing read for {n}"
            out[n] = {"width": round((r - l) / sw, 2), "shapes": [[[round((x - l) / sw, 3), round((y - base) / sw, 3)] for x, y in s[:-1]] for s in inside]}
    ALPHABET.write_text(json.dumps({"_": "Transport Heavy, from the Department for Transport's drawings TH 2 and TH 3. Crown copyright, Open Government Licence. In stroke widths. '-' is the feet mark with its hyphen.", **out}, separators=(",", ":")) + "\n")
    print({k: (v["width"], len(v["shapes"])) for k, v in out.items()})


# --- The signs -------------------------------------------------------------------------------------

def line(parts, centre, letters):
    """Characters on their tiles, the line centred on [centre]: parts are (text, x-height, baseline, gap before in stroke widths)."""
    width = sum(gap * xh / 4 + sum(letters[c]["width"] for c in t) * xh / 4 for t, xh, _, gap in parts)
    x, d = centre - width / 2, []
    for text, xh, base, gap in parts:
        sw = xh / 4
        x += gap * sw
        for c in text:
            for s in letters[c]["shapes"]:
                d.append("M" + "L".join(f"{x + px * sw:.1f} {base + py * sw:.1f}" for px, py in s) + "Z")
            x += letters[c]["width"] * sw
    return "".join(d)


def sign(feet=None, metres=None):
    """The SVG for (feet, inches) and/or metres as a figure like "4.4"."""
    letters = json.loads(ALPHABET.read_text())
    imperial = f"{feet[0]}-{feet[1]}\"" if feet else None
    metric = metres.split(".") if metres else None
    c, tip = 375, 55 * math.sqrt(3)
    marks = f"M320 100H430L{c} {100 + tip:.1f}ZM320 650H430L{c} {650 - tip:.1f}Z"
    text = ""
    if metric:
        base = c - 40 if imperial else c + 70
        text += line([(metric[0] + ".", 100, base, 0), (metric[1], 80, base, 0), ("m", 80, base, 1.5)], c, letters)
    if imperial:
        text += line([(imperial, 80, c + 160, 0) if metric else (imperial, 100, c + 70, 0)], c, letters)
    said = " / ".join(v for v in (f"{feet[0]}ft {feet[1]}in" if feet else "", f"{metres} m" if metres else "") if v)
    return (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 750 750">\n<!-- To DfT drawing P 629.2A, by tools/bridge-signs.py. '
            f'Traffic signs are Crown copyright, Open Government Licence. -->\n<title>No vehicles over {said}</title>\n'
            f'<circle cx="{c}" cy="{c}" r="{c}" fill="{RED}"/>\n<circle cx="{c}" cy="{c}" r="300" fill="#FFF"/>\n<path fill-rule="evenodd" d="{marks}{text}"/>\n</svg>\n')


def main(a):
    if a == ["--fetch"]:
        return fetch()
    if len(a) < 2:
        sys.exit(__doc__)
    feet = metres = None
    for v in a[:-1]:
        i, m = re.fullmatch(r"(\d+)\s*ft(?:\s*(\d+)\s*in)?", v), re.fullmatch(r"(\d+(?:\.\d)?)\s*m", v)
        if i: feet = (int(i[1]), int(i[2] or 0))
        elif m: metres = m[1] if "." in m[1] else m[1] + ".0"
        else: sys.exit(f"Not a height a sign can show: {v}")
    pathlib.Path(a[-1]).write_text(sign(feet, metres))


if __name__ == "__main__":
    main(sys.argv[1:])
