#!/usr/bin/env python3
"""Rebuild Scriflow’s chalk lettering and lunar brush fonts with FontTools."""
from math import ceil, cos, dist, hypot, pi, radians, sin, tan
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
from desktop_cycle_strokes import CYCLE_STROKES


ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "app/src/main/res"
JAVA = ROOT / "app/src/main/java/org/eink/inkprobe/notebook"
SVG = "http://www.w3.org/2000/svg"
LUNAR_FONTS = (
    ("desktop-lunar-glyphs.svg", "scriflow_lunar_calligraphy.ttf", "Scriflow Lunar Calligraphy", "2.1", "mi"),
    ("desktop-lunar-yan-glyphs.svg", "scriflow_lunar_yan.ttf", "Scriflow Lunar Yan Zhenqing", "1.1", "yan"),
    ("desktop-lunar-zhao-glyphs.svg", "scriflow_lunar_zhao.ttf", "Scriflow Lunar Zhao Mengfu", "1.1", "zhao"),
)


def lunar_font(characters, source_name, destination, family, version, style):
    source = ET.parse(Path(__file__).with_name(source_name)).getroot()
    artwork = {glyph.attrib["id"]: glyph for glyph in source.findall(f"{{{SVG}}}g")}
    cmap = {ord(character): f"uni{ord(character):04X}" for character in sorted(characters)}
    missing = [chr(code) for code, name in cmap.items() if name not in artwork and chr(code) not in CYCLE_STROKES]
    if missing:
        raise SystemExit(f"Missing lunar brush glyphs in {source_name}: {''.join(missing)}")

    glyphs = {name: TTGlyphPen(None).glyph() for name in (".notdef", "space")}
    metrics = {".notdef": (1000, 0), "space": (240, 0)}
    for code, name in cmap.items():
        if name in artwork:
            contour = artwork[name].find(f"{{{SVG}}}path").attrib["d"]
            advance = int(artwork[name].attrib["data-advance"])
        else:
            contour = cycle_outline(chr(code), style)
            advance = 1000
        pen = TTGlyphPen(None)
        # The 1000-unit artwork cells use a downward axis and a baseline at 880.
        parse_path(contour, TransformPen(Cu2QuPen(pen, max_err=1.0), (1, 0, 0, -1, 0, 880)))
        glyph = pen.glyph()
        glyph.recalcBounds(None)
        glyphs[name] = glyph
        metrics[name] = (advance, glyph.xMin)

    save_font(cmap, glyphs, metrics, family, version, destination)


def save_font(cmap, glyphs, metrics, family, version, destination, ascent=880, descent=-120):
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
    ("M24 59 C23 54 15 53 10 58 C3 63 1 73 3 80 C4 87 11 91 18 87 C23 85 28 80 31 75", 4.5, 4.35),
    ("M25 82 C30 77 34 69 36 62 C37 58 37 56 39 56 C42 57 38 68 37 74 L34 87", 4.4, 4.35),
    ("M36 81 C39 73 42 62 47 60 C51 58 53 61 54 64 C55 66 60 65 65 61", 4.2, 4.25),
    ("M65 61 C63 69 60 78 62 84 C64 92 73 87 83 74", 4.6, 4.2),
    ("M78 81 C89 70 96 56 100 43 C104 29 107 17 102 17 C97 17 92 28 90 41"
     " C87 59 89 74 84 91 C81 102 76 110 71 109 C66 108 68 103 74 98 C82 91 94 88 104 79", 4.55, 4.35),
    ("M81 63 C89 62 97 63 105 59", 3.1, 3.85),
    ("M101 82 C111 73 121 57 126 43 C130 31 131 20 127 19 C122 18 116 32 113 50"
     " C110 64 110 80 116 85 C121 90 130 86 138 75", 4.45, 4.28),
    ("M152 60 C145 55 136 60 133 69 C130 78 132 87 139 88"
     " C147 89 154 81 156 73 C158 66 155 61 152 61 C148 61 149 65 153 67"
     " C158 69 164 67 169 63", 4.35, 4.25),
    ("M168 64 C165 73 164 83 169 87 C175 92 184 83 187 70"
     " C188 66 190 65 190 68 C189 74 186 83 191 87 C197 91 205 82 209 72"
     " C211 66 214 62 218 63", 4.25, 4.30),
)

CHALK_DOT = "M-3.7 1 C-4.1 -1.3 -2.7 -3.5 -.3 -4 C2.1 -4.4 4.3 -2.6 3.9 -.1 C3.3 2.3 1.7 4 -1.1 3.7 Q-3.4 3.4 -3.7 1Z"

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

# Each letter has an advance and hand-drawn centerlines on the wordmark's
# baseline. The lowercase exit strokes meet the next letter near that line.
HEADING_LETTERS = {
    "A": (53, ("M1 84 C12 88 22 64 34 36 C40 23 45 18 47 22 C48 25 42 49 41 69 C40 81 43 90 53 76",
               "M12 68 C24 61 40 62 47 64")),
    "D": (51, ("M13 36 C17 25 28 17 40 23 C55 31 53 55 44 70 C37 82 17 91 6 86 C2 84 5 80 12 80",
               "M26 29 C24 47 22 68 13 84 C26 88 43 80 51 76")),
    "E": (47, ("M40 35 C52 20 31 14 20 23 C7 33 18 50 27 51 C8 51 2 66 7 77 C12 89 31 90 47 76",)),
    "L": (43, ("M9 63 C22 54 35 34 32 24 C29 13 18 22 17 35 C15 48 23 64 13 77 C9 83 5 84 1 83"
               " C9 77 18 82 27 86 C33 88 39 82 43 76",)),
    "N": (55, ("M1 83 C10 87 18 48 22 29 C23 24 26 24 28 30 C34 46 36 66 46 84",
               "M46 84 C46 65 45 31 54 23 C58 19 62 22 58 29",
               "M43 78 C46 85 49 86 55 76")),
    "R": (51, ("M16 25 C12 47 14 68 7 85",
               "M9 34 C21 21 41 16 46 29 C51 44 29 52 17 52 C28 49 32 57 35 69 C38 83 43 87 51 76")),
    "T": (42, ("M2 33 C11 17 32 31 53 24", "M29 28 C26 49 23 70 16 83 C23 89 35 84 42 76")),
    "a": (29, ("M0 76 C5 71 6 56 18 55 C28 54 26 69 22 79 C17 90 7 87 7 76 C7 67 12 59 21 58",
               "M25 57 C22 70 20 84 24 86 C27 88 29 81 29 76")),
    "b": (31, ("M0 76 C8 67 17 46 18 31 C19 18 12 17 8 30 C4 47 3 71 7 82"
               " C10 90 21 86 25 74 C29 63 25 56 20 59 C15 62 16 68 21 73 Q25 77 31 76",)),
    "c": (25, ("M0 76 Q6 71 7 62 C12 54 20 52 22 58 C12 54 5 68 6 78 C7 89 17 91 25 76",)),
    "d": (32, ("M0 76 C5 71 8 56 19 56 C28 56 25 69 20 79 C15 88 7 88 7 79 C7 69 12 59 22 58",
               "M22 76 C27 63 32 42 33 28 C34 16 29 18 26 29 C22 42 19 78 24 85 Q27 91 32 76")),
    "e": (23, ("M0 76 C7 72 20 66 18 59 C16 52 7 61 5 69 C1 80 8 94 23 76",)),
    "g": (30, ("M0 76 C6 71 8 56 20 55 C29 54 27 70 21 80 C16 88 8 86 8 77 C8 67 13 57 22 58",
               "M26 56 C23 73 21 93 14 105 C8 115 1 111 4 104 C8 95 23 87 30 76")),
    "i": (16, ("M0 76 Q4 70 8 60 C7 70 1 87 8 87 Q13 86 16 76",)),
    "k": (29, ("M0 76 C10 66 16 43 17 30 C18 16 11 17 8 31 C4 48 5 70 3 87",
               "M5 78 C12 67 22 57 24 60 C27 65 17 72 10 74 C19 72 19 86 24 86 Q28 86 29 76")),
    "n": (30, ("M0 76 C4 71 8 62 8 56 C9 65 6 78 4 87 C11 69 16 56 22 58"
               " C27 59 24 72 23 79 C23 89 27 88 30 76",)),
    "o": (29, ("M0 76 C4 70 8 56 18 55 C28 55 28 70 22 80 C15 92 3 88 5 77 C5 65 14 55 20 57"
               " C24 58 18 62 21 68 Q24 74 29 76",)),
    "s": (23, ("M0 76 C5 70 9 60 13 56 C13 62 15 68 18 74 C22 83 16 89 8 86 Q2 81 7 80"
               " C11 80 14 86 23 76",)),
    "t": (23, ("M0 76 C7 64 12 47 14 36 C13 51 4 74 9 84 C12 90 19 84 23 76",
               "M3 57 Q12 55 21 56")),
    "-": (18, ("M4 69 Q9 67 14 69",)),
    " ": (19, ()),
}

HEADING_TITLES = {
    "agenda": "Agenda",
    "recent_notes": "Recent Notes",
    "recent_ebooks": "Recent Ebooks",
    "todo": "To-Do List",
}

DATE_LETTERS = {
    "F": (42, ("M2 34 C11 19 32 20 47 23", "M25 23 C24 42 17 73 9 86 Q27 84 42 76",
               "M11 55 Q25 49 37 52")),
    "J": (40, ("M10 31 Q22 18 43 23", "M31 24 C29 44 26 77 15 85 C7 91 -2 86 0 76 C2 70 10 72 12 77"
               " Q24 89 40 76")),
    "M": (65, ("M0 84 C9 86 16 46 23 25 C25 20 29 21 30 29 L33 73"
               " C39 62 47 30 57 24 C62 20 60 28 58 35 C54 51 49 83 55 86 Q61 89 65 76",)),
    "O": (50, ("M40 28 C35 18 21 20 12 35 C0 53 0 77 12 85 C24 93 42 72 47 52"
               " C51 33 43 24 36 25 C31 26 35 36 43 37",
               "M26 84 Q39 84 50 76")),
    "S": (44, ("M38 33 C50 24 35 18 23 23 C10 29 9 42 19 49 C25 54 37 59 37 68"
               " C36 81 18 91 7 86 C1 83 1 78 7 75 C14 73 22 86 32 84 Q40 82 44 76",)),
    "W": (63, ("M1 34 C8 22 17 21 16 36 C15 54 8 83 15 86 C23 89 32 56 36 30"
               " C34 50 27 84 35 87 C46 92 57 56 59 33 C59 27 57 24 54 26",
               "M50 77 Q56 81 63 76")),
    "h": (30, ("M0 76 C8 66 18 42 18 27 C18 17 12 18 8 32 C5 45 4 68 4 86"
               " C10 70 15 58 21 59 C27 59 24 70 22 79 C21 87 26 90 30 76",)),
    "l": (19, ("M0 76 C7 67 17 41 18 28 C19 17 13 17 9 31 C4 45 1 73 5 82 Q9 93 19 76",)),
    "m": (43, ("M0 76 Q7 69 8 57 C10 66 5 78 4 87 C11 67 17 57 22 59 C27 61 21 76 20 83"
               " C28 63 33 57 37 61 C42 66 34 80 37 85 Q40 88 43 76",)),
    "p": (30, ("M0 76 C5 71 9 63 11 58 C11 72 5 92 3 104",
               "M8 75 C15 54 24 54 26 63 C29 76 19 89 10 85 C18 86 24 83 30 76")),
    "r": (22, ("M0 76 C5 71 8 63 9 56 C12 56 10 64 7 74 L5 86 C10 74 13 60 17 62 Q19 64 22 76",)),
    "u": (29, ("M0 76 Q6 67 11 57 C9 68 3 83 8 87 C15 91 23 71 25 59 C23 70 19 83 23 86 Q27 88 29 76",)),
    "v": (26, ("M0 76 Q6 67 9 58 C10 63 5 80 10 86 C17 89 24 67 23 59 Q19 65 26 76",)),
    "y": (30, ("M0 76 Q6 65 11 56 C9 67 3 80 8 85 C14 90 24 72 26 58 C22 77 19 98 12 107"
               " C4 117 -2 110 4 101 C10 92 24 85 30 76",)),
}

# English date labels use a subset, with numerals for the calendar year.
DATE_SAMPLES = (
    "January February March April May June July August September October November December "
    "Monday Tuesday Wednesday Thursday Friday Saturday Sunday Today"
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
    minimum_width = 6.6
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


def smoothstep(value):
    value = min(1.0, max(0.0, value))
    return value * value * (3 - 2 * value)

class RoundedChalkStroke(WordmarkChalkStroke):
    """Round each tip and vary pressure over a short window along the stroke."""

    def _endPath(self):
        if len(self.points) < 2:
            return
        distance = [0.0]
        for a, b in zip(self.points, self.points[1:]):
            distance.append(distance[-1] + dist(a, b))

        def tangent(index):
            # Sample around the point so pressure eases through tight turns.
            first = last = index
            while first > 0 and distance[index] - distance[first] < 3.25:
                first -= 1
            while last + 1 < len(distance) and distance[last] - distance[index] < 3.25:
                last += 1
            (x1, y1), (x2, y2) = self.points[first], self.points[last]
            dx, dy = x2 - x1, y2 - y1
            norm = hypot(dx, dy)
            return (dx / norm, dy / norm) if norm else (1.0, 0.0)

        left, right, ends = [], [], []
        for index, ((x, y), length) in enumerate(zip(self.points, distance, strict=True)):
            dx, dy = tangent(index)
            nx, ny = -dy, dx
            pressure = smoothstep(.48 + .45 * (dy - .14 * dx))
            taper = .70 + .30 * smoothstep(min(length, distance[-1] - length) / 9.5)
            radius = (self.minimum_width + (self.thick - self.minimum_width) * pressure) * taper / 2
            shift = .12 * sin(length * .78 + x * .07) + .05 * sin(length * 1.10)
            left.append((x + nx * (radius + shift), y + ny * (radius + shift)))
            right.append((x - nx * (radius - shift), y - ny * (radius - shift)))
            if index in (0, len(distance) - 1):
                ends.append((x + nx * shift, y + ny * shift, dx, dy, nx, ny, radius))
            self._add_grain(index, x, y, (nx, ny), radius)

        def cap(end, sign):
            x, y, dx, dy, nx, ny, radius = end
            result = []
            for i in range(1, 10):
                angle = pi * i / 10
                along, across = sign * sin(angle), sign * cos(angle)
                result.append((x + radius * (dx * along + nx * across),
                               y + radius * (dy * along + ny * across)))
            return result

        self._polygon(self.outline, left + cap(ends[-1], 1) + right[::-1] + cap(ends[0], -1))


class HeadingChalkStroke(WordmarkChalkStroke):
    minimum_width = 4.75


# Scale and slant the new brush forms to fit their existing calligraphy faces.
# The three inks differ in contrast, pressure direction and taper at the lifts.
CYCLE_STYLES = {
    "mi": (1.01, 1.00, -.13, 3.2, 10.1, .39),
    "yan": (1.03, .98, -.01, 4.3, 10.7, .68),
    "zhao": (.97, 1.00, -.067, 3.4, 8.6, .52),
}


def cycle_outline(character, style):
    x_scale, y_scale, shear, thin, thick, taper = CYCLE_STYLES[style]
    outline, grain = SVGPathPen(None), SVGPathPen(None)
    random = Random(ord(character))
    cell = TransformPen(outline, (10, 0, 0, 9.2, 0, 36))
    for stroke in CYCLE_STROKES[character]:
        brush = ChalkStroke(cell, grain, thick, random)
        brush.minimum_width = thin
        brush.pressure_slant = -.17 if style == "mi" else .12
        brush.taper_start = taper
        brush.taper_step = .23
        parse_path(stroke, TransformPen(brush, (x_scale, 0, shear, y_scale,
                                              50 * (1 - x_scale - shear), 50 * (1 - y_scale))))
    return outline.getCommands()


HEADING_LEAN = -tan(radians(2.5))
HEADING_STRETCH = 1.12
DATE_LEAN = -tan(radians(5))
DATE_STRETCH = 1.09


def headings():
    ET.register_namespace("", SVG)
    for name, title in HEADING_TITLES.items():
        outline, grain = SVGPathPen(None), SVGPathPen(None)
        random = Random(1041)
        offset = 0
        for letter in title:
            advance, strokes = HEADING_LETTERS[letter]
            placement = (1, 0, HEADING_LEAN, 1, offset - 85 * HEADING_LEAN, 0)
            for stroke in strokes:
                pen = HeadingChalkStroke(outline, grain, 6.4, random)
                parse_path(stroke, TransformPen(pen, placement))
            if letter == "i":
                parse_path(CHALK_DOT, TransformPen(TransformPen(outline, placement), (.9, 0, 0, .9, 10.5, 44)))
            offset += advance
        path, dust = outline.getCommands(), grain.getCommands()
        bounds = BoundsPen(None)
        parse_path(path + dust, bounds)
        left, _, right, _ = bounds.bounds
        width = ceil((right - left) * HEADING_STRETCH) + 4
        root = ET.Element(f"{{{SVG}}}svg", {
            "width": str(width), "height": "103", "viewBox": f"{left * HEADING_STRETCH - 2:.2f} 14 {width} 103",
        })
        ET.SubElement(root, f"{{{SVG}}}title").text = title
        lettering = ET.SubElement(root, f"{{{SVG}}}g", {"transform": f"scale({HEADING_STRETCH} 1)"})
        ET.SubElement(lettering, f"{{{SVG}}}path", {"fill": "#000000", "d": path})
        ET.SubElement(lettering, f"{{{SVG}}}path", {"fill": "#000000", "opacity": ".67", "d": dust})
        ET.indent(root)
        ET.ElementTree(root).write(RES / f"raw/scriflow_heading_{name}.svg", encoding="utf-8", xml_declaration=True)


def date_font():
    forms = {**HEADING_LETTERS, **DATE_LETTERS}
    digits = "0123456789"
    alphabet = sorted(set(DATE_SAMPLES + digits) - {" "})
    glyphs = {name: TTGlyphPen(None).glyph() for name in (".notdef", "space")}
    metrics = {".notdef": (380, 0), "space": (round(230 * DATE_STRETCH), 0)}
    cmap = {}
    for letter in alphabet:
        outline, grain = SVGPathPen(None), SVGPathPen(None)
        random = Random(ord(letter))
        if letter in digits:
            advance, strokes = 40, DIGIT_STROKES[int(letter)]
            transform = (1.66, 0, 0, 1.87, 3, 29)
        else:
            advance, strokes = forms[letter]
            transform = (1, 0, DATE_LEAN, 1, -85 * DATE_LEAN, 0)
        for stroke in strokes:
            pen = HeadingChalkStroke(outline, grain, 6.4, random)
            parse_path(stroke, TransformPen(pen, transform))
        if letter == "i":
            parse_path(CHALK_DOT, TransformPen(TransformPen(outline, transform), (.9, 0, 0, .9, 10.5, 44)))
        target = TTGlyphPen(None)
        parse_path(outline.getCommands() + grain.getCommands(),
                   TransformPen(Cu2QuPen(target, max_err=1.0), (10 * DATE_STRETCH, 0, 0, -10, 0, 860)))
        glyph = target.glyph()
        glyph.recalcBounds(None)
        name = f"uni{ord(letter):04X}"
        glyphs[name] = glyph
        metrics[name] = (round(advance * 10 * DATE_STRETCH), glyph.xMin)
        cmap[ord(letter)] = name
    save_font(cmap, glyphs, metrics, "Scriflow Chalk Dates", "1.2", "scriflow_chalk_dates.ttf",
              ascent=750, descent=-300)


def wordmark():
    icon = ET.parse(ROOT / "assets/branding/scriflow-symbol.svg").getroot().find(f"{{{SVG}}}path")
    icon_bounds = BoundsPen(None)
    parse_path(icon.get("d"), icon_bounds)
    icon_left, icon_top, _, icon_bottom = icon_bounds.bounds

    outline, grain = SVGPathPen(None), SVGPathPen(None)
    random = Random(1041)
    for stroke, width, minimum in LETTER_STROKES:
        brush = RoundedChalkStroke(outline, grain, width * 1.70, random)
        brush.minimum_width = minimum
        parse_path(stroke, brush)
    parse_path(CHALK_DOT, TransformPen(outline, (1.36, 0, 0, 1.36, 67.5, 45.5)))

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
    path = outline.getCommands()
    lean = tan(radians(7))
    # Anchor the lettering at the approved distance from the lower curl of the S.
    letters = ET.SubElement(root, f"{{{SVG}}}g", {
        "transform": f"translate(93.81 0) matrix(1 0 {-lean:.6f} 1 12.3523 7.5)",
    })
    ET.SubElement(letters, f"{{{SVG}}}path", {"fill": "#000000", "d": path})
    ET.SubElement(letters, f"{{{SVG}}}path", {"fill": "#000000", "opacity": ".67", "d": grain.getCommands()})
    ET.indent(root)
    ET.ElementTree(root).write(RES / "raw/scriflow_wordmark.svg", encoding="utf-8", xml_declaration=True)

    _, _, icon_right, _ = icon_bounds.bounds
    width = ceil(14 + (icon_right - icon_left) * icon_scale)
    symbol = ET.Element(f"{{{SVG}}}svg", {"width": str(width), "height": "124",
                                        "viewBox": f"0 0 {width} 124"})
    ET.SubElement(symbol, f"{{{SVG}}}path", mark)
    ET.indent(symbol)
    ET.ElementTree(symbol).write(RES / "raw/scriflow_header_symbol.svg", encoding="utf-8", xml_declaration=True)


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
    for source_name, destination, family, version, style in LUNAR_FONTS:
        lunar_font(han, source_name, destination, family, version, style)
    dial_numerals()
    wordmark()
    headings()
    date_font()
    print(f"Generated the dial, {len(LUNAR_FONTS)} fonts with {len(han)} lunar glyphs each, and the chalk titles and dates.")


if __name__ == "__main__":
    main()
