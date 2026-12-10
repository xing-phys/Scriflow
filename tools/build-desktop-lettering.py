#!/usr/bin/env python3
"""Rebuild Scriflow’s lunar brush fonts and SVG lettering with FontTools."""
from math import ceil, cos, dist, hypot, radians, sin, tan
from pathlib import Path
from random import Random
import xml.etree.ElementTree as ET

from fontTools.fontBuilder import FontBuilder
from fontTools.misc.bezierTools import cubicPointAtT, linePointAtT, quadraticPointAtT
from fontTools.misc.timeTools import timestampSinceEpoch
from fontTools.pens.basePen import BasePen
from fontTools.pens.boundsPen import BoundsPen
from fontTools.pens.cu2quPen import Cu2QuPen
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
from fontTools.pens.ttGlyphPen import TTGlyphPen
from fontTools.svgLib.path import parse_path


ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "app/src/main/res"
JAVA = ROOT / "app/src/main/java/org/eink/inkprobe/notebook"
SVG = "http://www.w3.org/2000/svg"
LUNAR_FONTS = (
    ("desktop-lunar-glyphs.svg", "scriflow_lunar_calligraphy.ttf", "Scriflow Lunar Calligraphy", "2.0"),
    ("desktop-lunar-yan-glyphs.svg", "scriflow_lunar_yan.ttf", "Scriflow Lunar Yan Zhenqing", "1.0"),
    ("desktop-lunar-zhao-glyphs.svg", "scriflow_lunar_zhao.ttf", "Scriflow Lunar Zhao Mengfu", "1.0"),
)


def lunar_font(characters, source_name, destination, family, version):
    source = ET.parse(Path(__file__).with_name(source_name)).getroot()
    artwork = {glyph.attrib["id"]: glyph for glyph in source.findall(f"{{{SVG}}}g")}
    cmap = {ord(character): f"uni{ord(character):04X}" for character in sorted(characters)}
    missing = [chr(code) for code, name in cmap.items() if name not in artwork]
    if missing:
        raise SystemExit(f"Missing lunar brush glyphs in {source_name}: {''.join(missing)}")

    glyphs = {name: TTGlyphPen(None).glyph() for name in (".notdef", "space")}
    metrics = {".notdef": (1000, 0), "space": (240, 0)}
    for name in cmap.values():
        contour = artwork[name].find(f"{{{SVG}}}path").attrib["d"]
        pen = TTGlyphPen(None)
        # The 1000-unit artwork cells use a downward axis and a baseline at 880.
        parse_path(contour, TransformPen(Cu2QuPen(pen, max_err=1.0), (1, 0, 0, -1, 0, 880)))
        glyph = pen.glyph()
        glyph.recalcBounds(None)
        glyphs[name] = glyph
        metrics[name] = (int(artwork[name].attrib["data-advance"]), glyph.xMin)

    ascent, descent = 880, -120
    postscript = family.replace(" ", "")
    font = FontBuilder(1000, isTTF=True)
    epoch = timestampSinceEpoch(0)
    font.setupHead(created=epoch, modified=epoch)
    font.font.recalcTimestamp = False
    font.setupGlyphOrder(list(glyphs))
    font.setupCharacterMap({ord(" "): "space", **cmap})
    font.setupGlyf(glyphs)
    font.setupHorizontalMetrics(metrics)
    font.setupHorizontalHeader(ascent=ascent, descent=descent)
    font.setupNameTable({"familyName": family, "styleName": "Regular",
                         "fullName": family, "psName": postscript,
                         "uniqueFontIdentifier": f"{postscript}-{version}"})
    font.setupOS2(version=4, sTypoAscender=ascent, sTypoDescender=descent,
                  usWinAscent=ascent, usWinDescent=-descent, fsSelection=0xC0)
    font.setupPost()
    font.save(RES / "font" / destination)


# Hand-drawn centerlines in the compact chalk hand of the approved wordmark.
LETTER_STROKES = (
    ("M24 59 C23 54 15 53 10 58 C3 63 1 73 3 80 C4 87 11 91 18 87 C23 85 28 80 31 75", 4.5),
    ("M25 82 C30 77 34 69 36 62 C37 58 37 56 39 56 C42 57 38 68 37 74 L34 87", 4.4),
    ("M36 81 C39 73 42 62 47 60 C51 58 53 61 54 64 C55 66 60 65 65 61", 4.2),
    ("M65 61 C63 69 60 78 62 84 C64 92 73 87 83 74", 4.6),
    ("M67 47 L68 45", 4.1),
    ("M78 81 C89 69 95 56 99 44 C105 27 105 15 100 17 C94 19 91 32 89 45 C88 57 88 73 84 91"
     " C82 100 78 108 73 109 C68 110 67 105 71 100 C77 94 91 89 104 79", 4.9),
    ("M79 63 C88 62 98 63 106 58", 3.5),
    ("M101 82 C111 73 121 57 125 46 C131 31 131 18 126 19 C120 21 115 38 113 54"
     " C111 68 110 83 118 87 C124 90 132 83 138 76", 4.8),
    ("M151 59 C144 53 136 59 133 67 C129 75 131 86 138 88 C147 90 154 81 156 72"
     " C158 65 155 58 150 57 C146 55 145 61 149 65 C154 70 162 67 169 62", 4.5),
    ("M166 64 C165 75 165 87 171 88 C178 90 185 78 187 63 C185 77 184 86 190 87"
     " C198 88 204 77 207 67 C208 64 210 62 213 62", 4.4),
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

    minimum_width = 1.9
    pressure_slant = 0
    edge_noise = .24
    taper_start = .38
    taper_step = .3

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
            pressure = max(0, (dy - dx * self.pressure_slant) / length)
            radius = (self.minimum_width + (self.thick - self.minimum_width) * pressure) / 2
            radius *= min(1, self.taper_start + min(i, last - i) * self.taper_step)
            for edge, sign in ((left, 1), (right, -1)):
                offset = (radius + self.random.uniform(-self.edge_noise, self.edge_noise)) * sign
                edge.append((x + normal[0] * offset, y + normal[1] * offset))
            self._add_grain(i, x, y, normal, radius)
        self._polygon(self.outline, left + list(reversed(right)))

    def _add_grain(self, index, x, y, normal, radius):
        if self.random.random() < .06:
            offset = (radius + .6) * self.random.choice((-1, 1))
            gx, gy = x + normal[0] * offset, y + normal[1] * offset
            self._polygon(self.grain, ((gx, gy - .17), (gx + .24, gy + .08), (gx - .2, gy + .19)))

    @staticmethod
    def _polygon(pen, points):
        points = [(round(x, 2), round(y, 2)) for x, y in points]
        pen.moveTo(points[0])
        for point in points[1:]:
            pen.lineTo(point)
        pen.closePath()


class WordmarkChalkStroke(ChalkStroke):
    minimum_width = 4.35
    pressure_slant = .12
    edge_noise = .32
    taper_start = .54
    taper_step = .17

    def _add_grain(self, index, x, y, normal, radius):
        if index % 7 == 0 and self.random.random() < .19:
            offset = (radius + self.random.uniform(.33, 1.0)) * self.random.choice((-1, 1))
            gx, gy = x + normal[0] * offset, y + normal[1] * offset
            self._polygon(self.grain, (
                (gx - .41, gy - .22), (gx + .38, gy - .13), (gx + .23, gy + .29), (gx - .22, gy + .13),
            ))


def wordmark():
    icon = ET.parse(ROOT / "assets/branding/scriflow-symbol.svg").getroot().find(f"{{{SVG}}}path")
    icon_bounds = BoundsPen(None)
    parse_path(icon.get("d"), icon_bounds)
    icon_left, icon_top, _, icon_bottom = icon_bounds.bounds

    outline, grain = SVGPathPen(None), SVGPathPen(None)
    random = Random(1041)
    for stroke, width in LETTER_STROKES:
        parse_path(stroke, WordmarkChalkStroke(outline, grain, width * 1.25, random))

    ET.register_namespace("", SVG)
    root = ET.Element(f"{{{SVG}}}svg", {"width": "326", "height": "124", "viewBox": "0 0 326 124"})
    ET.SubElement(root, f"{{{SVG}}}title").text = "Scriflow"
    ET.SubElement(root, f"{{{SVG}}}desc").text = (
        "Scriflow symbol and original chalk lettering. Copyright 2026 Xing. See LICENSE-ICON.md."
    )
    icon_scale = 97 / (icon_bottom - icon_top)
    mark = dict(icon.attrib)
    mark["transform"] = (
        f"translate({7 - icon_left * icon_scale:.5f} {7 - icon_top * icon_scale:.5f}) "
        f"scale({icon_scale:.6f})"
    )
    ET.SubElement(root, f"{{{SVG}}}path", mark)
    bounds = BoundsPen(None)
    path = outline.getCommands()
    parse_path(path, bounds)
    lean = tan(radians(7))
    # Lean around the baseline and leave a 6.5% gap at the lower curl.
    letters = ET.SubElement(root, f"{{{SVG}}}g", {
        "transform": f"translate(93.81 0) matrix(1 0 {-lean:.6f} 1 {87 * lean - bounds.bounds[0]:.4f} 7.5)",
    })
    ET.SubElement(letters, f"{{{SVG}}}path", {"fill": "#000000", "d": path})
    ET.SubElement(letters, f"{{{SVG}}}path", {"fill": "#000000", "opacity": ".67", "d": grain.getCommands()})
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
    lunar_source = "".join((JAVA / name).read_text() for name in (
        "NotebookDesktopLunarCalendar.java", "NotebookDesktopClock.java",
    ))
    han = {character for character in lunar_source if "\u3400" <= character <= "\u9fff"}
    for source_name, destination, family, version in LUNAR_FONTS:
        lunar_font(han, source_name, destination, family, version)
    dial_numerals()
    wordmark()
    print(f"Generated the dial, {len(LUNAR_FONTS)} fonts with {len(han)} lunar glyphs each, and the SVG wordmark.")


if __name__ == "__main__":
    main()
