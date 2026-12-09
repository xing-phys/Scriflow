#!/usr/bin/env python3
"""Generate the lunar brush font subset and the original SVG lettering."""
import argparse
from hashlib import sha256
from math import ceil, cos, dist, hypot, radians, sin
from pathlib import Path
from random import Random
import xml.etree.ElementTree as ET

from fontTools import subset
from fontTools.misc.bezierTools import cubicPointAtT, linePointAtT, quadraticPointAtT
from fontTools.pens.basePen import BasePen
from fontTools.pens.boundsPen import BoundsPen
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.svgLib.path import parse_path
from fontTools.ttLib import TTFont


ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "app/src/main/res"
JAVA = ROOT / "app/src/main/java/org/eink/inkprobe/notebook"
SVG = "http://www.w3.org/2000/svg"
BRUSH_FONT_SHA256 = "6d2546bb189c732a8ca29af9e22457b152387d158aa459e4ac2ce1e51788b7fb"


def verify(path, checksum):
    if sha256(path.read_bytes()).hexdigest() != checksum:
        raise SystemExit(f"Unexpected SHA-256 for {path}; use the pinned source in THIRD_PARTY_NOTICES.md.")


def font_subset(source, characters, family, destination):
    with TTFont(source, recalcTimestamp=False) as font:
        missing = sorted(set(characters) - {chr(code) for code in font.getBestCmap()})
        if missing:
            raise SystemExit(f"Missing glyphs in {source}: {''.join(missing)}")
        options = subset.Options()
        options.name_IDs = ["*"]
        options.name_languages = ["*"]
        subsetter = subset.Subsetter(options=options)
        subsetter.populate(text=characters)
        subsetter.subset(font)
        names = font["name"]
        postscript = family.replace(" ", "")
        replaced_ids = {1, 2, 3, 4, 6, 16, 17, 18, 20, 21, 22, 25}
        names.names = [record for record in names.names if record.nameID not in replaced_ids]
        for key, value in ((1, family), (2, "Regular"), (3, postscript), (4, family), (6, postscript)):
            names.setName(value, key, 3, 1, 0x409)
        font.save(destination)


# Hand-drawn centerlines for each letter and swash. The points share one
# baseline and follow an oblique hand, with upstrokes linking neighboring letters.
LETTER_STROKES = (
    ("M26 52 C29 45 20 46 14 50 C8 54 3 63 3 72 C2 80 7 84 14 82 C21 80 26 76 32 70", 5.6),
    ("M28 74 C34 68 40 56 44 48 C42 57 39 72 35 82", 5.7),
    ("M37 77 C43 64 50 50 56 51 C60 52 54 58 55 62 C57 66 62 65 68 60", 4.8),
    ("M64 63 C70 59 74 53 77 49 C74 60 67 73 69 79 C71 85 80 78 88 71", 5.7),
    ("M80 40 Q82 38 83 35", 4.8),
    ("M84 75 C96 62 98 40 111 21 C120 8 131 8 129 17 C127 29 112 40 101 47", 4.0),
    ("M114 21 C105 42 101 68 91 91 C84 107 75 111 73 104 C72 99 78 95 85 92", 6.3),
    ("M89 58 C100 59 110 56 122 49", 3.7),
    ("M114 73 C125 60 132 45 141 26 C149 10 158 11 154 21 C150 33 136 44 129 53 C123 62 118 73 122 80 C125 85 135 78 142 71", 5.6),
    ("M164 51 C161 45 153 48 147 54 C139 62 135 75 141 81 C148 87 160 76 165 66 C169 58 168 51 163 50 C155 49 157 60 165 61 C173 62 180 56 185 51", 5.5),
    ("M181 55 L189 48 C183 62 177 76 181 81 C188 86 199 72 208 53 C203 65 196 78 201 82 C209 87 222 72 229 56 C233 46 237 43 240 45 C243 48 239 55 235 59", 5.8),
)

DIGIT_STROKES = (
    ("M13 3 C5 1 1 13 2 22 C3 30 10 30 15 25 C20 20 21 9 17 5 Q15 2 13 3",),
    ("M4 10 Q10 8 15 3 C14 10 9 19 9 26",
     "M4 28 Q11 25.8 16 26.5"),
    ("M3 8 C8 1 20 2 19 9 C18 16 7 22 2 27 C9 25 13 29 20 25",),
    ("M4 6 C10 1 19 3 17 9 C16 12 12 14 8 14 C23 10 22 29 8 28 Q4 28 2 24",),
    ("M15 3 Q9 10 2 19 Q9 20 20 18",
     "M16 6 Q13 15 11 28"),
    ("M5 13 Q7 8 8 4 Q13 5 20 3",
     "M5 13 C14 8 20 12 17 22 C15 28 7 30 2 24"),
    ("M20 3 C13 3 5 12 3 20 C1 30 13 31 17 23 C21 15 11 11 5 18",),
    ("M3 6 C9 2 15 6 21 3 Q11 13 7 29",
     "M6 15 Q11 13 16 14"),
    ("M13 3 C5 1 2 7 7 12 C11 15 23 19 16 26 C9 33 -2 27 3 20 C8 14 18 13 19 7 Q19 3 13 3",),
    ("M16 13 C11 20 1 17 4 9 C7 1 17 1 18 8 C20 17 14 26 6 29",),
)


class ChalkStroke(BasePen):
    """Turn a pen centerline into solid vector chalk with pressure and irregular edges."""

    def __init__(self, outline, grain, thick, random):
        super().__init__(None)
        self.outline = outline
        self.grain = grain
        self.thick = thick
        self.random = random
        self.points = []

    def _moveTo(self, point):
        self.points = [point]

    def _segment(self, interpolate, *points):
        length = sum(dist(a, b) for a, b in zip(points, points[1:]))
        steps = max(1, ceil(length / 1.1))
        self.points.extend(interpolate(*points, step / steps) for step in range(1, steps + 1))

    def _lineTo(self, point):
        self._segment(linePointAtT, self._getCurrentPoint(), point)

    def _qCurveToOne(self, control, point):
        self._segment(quadraticPointAtT, self._getCurrentPoint(), control, point)

    def _curveToOne(self, first, second, point):
        self._segment(cubicPointAtT, self._getCurrentPoint(), first, second, point)

    def _endPath(self):
        left, right = [], []
        last = len(self.points) - 1
        for i, (x, y) in enumerate(self.points):
            a = self.points[max(0, i - 1)]
            b = self.points[min(last, i + 1)]
            dx, dy = b[0] - a[0], b[1] - a[1]
            length = hypot(dx, dy)
            if not length:
                continue
            normal = (-dy / length, dx / length)
            pressure = max(0, dy / length)
            radius = (1.9 + (self.thick - 1.9) * pressure) / 2
            radius *= min(1, .38 + min(i, last - i) * .3)
            for edge, sign in ((left, 1), (right, -1)):
                offset = (radius + self.random.uniform(-.24, .24)) * sign
                edge.append((x + normal[0] * offset, y + normal[1] * offset))
            if self.random.random() < .06:
                offset = (radius + .6) * self.random.choice((-1, 1))
                gx, gy = x + normal[0] * offset, y + normal[1] * offset
                self._polygon(self.grain, ((gx, gy - .17), (gx + .24, gy + .08), (gx - .2, gy + .19)))
        self._polygon(self.outline, left + list(reversed(right)))

    @staticmethod
    def _polygon(pen, points):
        points = [(round(x, 2), round(y, 2)) for x, y in points]
        pen.moveTo(points[0])
        for point in points[1:]:
            pen.lineTo(point)
        pen.closePath()


def wordmark():
    icon = ET.parse(ROOT / "assets/branding/scriflow-symbol.svg").getroot().find(f"{{{SVG}}}path")
    icon_bounds = BoundsPen(None)
    parse_path(icon.get("d"), icon_bounds)
    icon_left, icon_top, icon_right, icon_bottom = icon_bounds.bounds

    outline, grain = SVGPathPen(None), SVGPathPen(None)
    random = Random(20)
    for stroke, width in LETTER_STROKES:
        parse_path(stroke, ChalkStroke(outline, grain, width, random))

    padding = 3
    icon_height = 97
    icon_scale = icon_height / (icon_bottom - icon_top)
    icon_width = (icon_right - icon_left) * icon_scale
    # Tuck the c beside the lower curl, with its top level with the waist of the S.
    lettering_x = padding + icon_width - 13
    lettering_y = padding + icon_height / 2 - 46
    width = ceil(lettering_x + 246)
    height = ceil(lettering_y + 112)
    ET.register_namespace("", SVG)
    root = ET.Element(f"{{{SVG}}}svg", {"width": str(width), "height": str(height),
                                       "viewBox": f"0 0 {width} {height}"})
    ET.SubElement(root, f"{{{SVG}}}title").text = "Scriflow"
    ET.SubElement(root, f"{{{SVG}}}desc").text = (
        "Scriflow symbol and original chalk lettering. Copyright 2026 Xing. See LICENSE-ICON.md."
    )
    mark = dict(icon.attrib)
    mark["transform"] = (
        f"translate({padding - icon_left * icon_scale:.3f} {padding - icon_top * icon_scale:.3f}) "
        f"scale({icon_scale:.6f})"
    )
    ET.SubElement(root, f"{{{SVG}}}path", mark)
    transform = f"translate({lettering_x:.3f} {lettering_y:.3f})"
    ET.SubElement(root, f"{{{SVG}}}path", {
        "fill": "#000000", "transform": transform, "d": outline.getCommands(),
    })
    ET.SubElement(root, f"{{{SVG}}}path", {
        "fill": "#000000", "fill-opacity": ".64", "transform": transform, "d": grain.getCommands(),
    })
    ET.indent(root)
    ET.ElementTree(root).write(RES / "raw/scriflow_wordmark.svg", encoding="utf-8", xml_declaration=True)


def dial_numerals():
    ET.register_namespace("", SVG)
    root = ET.Element(f"{{{SVG}}}svg", {"width": "120", "height": "120", "viewBox": "0 0 120 120"})
    ET.SubElement(root, f"{{{SVG}}}title").text = "Scriflow brush numerals"
    random = Random(29)
    digits = []
    for strokes in DIGIT_STROKES:
        outline, grain = SVGPathPen(None), SVGPathPen(None)
        for stroke in strokes:
            parse_path(stroke, ChalkStroke(outline, grain, 4.6, random))
        path = outline.getCommands() + grain.getCommands()
        bounds = BoundsPen(None)
        parse_path(path, bounds)
        digits.append((path, bounds.bounds))

    for number in range(1, 13):
        angle = radians(number * 30)
        x, y = 60 + sin(angle) * 41, 60 - cos(angle) * 41
        forms = [digits[int(digit)] for digit in str(number)]
        group = ET.SubElement(root, f"{{{SVG}}}g", {
            "transform": f"translate({x:.3f} {y:.3f}) scale(.43)",
        })
        left = -(sum(box[2] - box[0] for _, box in forms) + 2 * (len(forms) - 1)) / 2
        for path, (xmin, ymin, xmax, ymax) in forms:
            ET.SubElement(group, f"{{{SVG}}}path", {
                "transform": f"translate({left - xmin:.3f} {-(ymin + ymax) / 2:.3f})",
                "d": path,
            })
            left += xmax - xmin + 2
    ET.indent(root)
    ET.ElementTree(root).write(RES / "raw/scriflow_dial_numerals.svg", encoding="utf-8", xml_declaration=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("brush_font", type=Path)
    args = parser.parse_args()
    verify(args.brush_font, BRUSH_FONT_SHA256)
    lunar_source = "".join((JAVA / name).read_text() for name in (
        "NotebookDesktopLunarCalendar.java", "NotebookDesktopClock.java",
    ))
    han = {character for character in lunar_source if "\u3400" <= character <= "\u9fff"}
    font_subset(args.brush_font, " " + "".join(sorted(han)), "Scriflow Lunar Calligraphy",
                RES / "font/scriflow_lunar_calligraphy.ttf")
    dial_numerals()
    wordmark()
    print(f"Generated the calligraphic dial, {len(han)} lunar glyphs, and the Scriflow SVG wordmark.")


if __name__ == "__main__":
    main()
