"""Adds the Greek letters to Twangle's own font (core/designsystem/src/main/res/font/nunito.ttf).

Nunito draws no Greek but five letters as maths signs (Δ Σ Ω μ π), so until 2026-12-21 Greek came from the phone's own
font. On phones whose maker's font has those few signs and no other Greek (Motorola's and Lenovo's Rookery), each came
from there, one thin weight in the middle of a bold word. So the letters are in the file now, from Roboto Flex (SIL OFL
1.1, as Nunito), and Greek looks the same on every phone.

    python -I scripts/greek-letters.py RobotoFlex-Regular.ttf nunito.ttf out.ttf

RobotoFlex-Regular.ttf: from google/fonts (ofl/robotoflex) or Android's /system/fonts. nunito.ttf: Nunito with or
without these letters (a newer one from google/fonts too: the five signs are replaced). Needs fontTools
(python -I -m pip install fonttools).

At each of Nunito's weights in MASTERS the letters are cut at the Roboto Flex weight whose I is as thick as Nunito's,
at Nunito's x-height and capital height; between them they change with the weight axis as Nunito's own letters do.
"""
import sys
from io import BytesIO

from fontTools import subset
from fontTools.pens.recordingPen import DecomposingRecordingPen
from fontTools.pens.ttGlyphPen import TTGlyphPen
from fontTools.ttLib import TTFont
from fontTools.ttLib.tables._g_l_y_f import GlyphCoordinates
from fontTools.ttLib.tables.TupleVariation import TupleVariation
from fontTools.varLib import instancer
from fontTools.varLib.hvar import add_HVAR
from fontTools.varLib.models import VariationModel, normalizeValue, piecewiseLinearMap

# The modern (monotonic) letters with their accents, and the accents on their own.
LETTERS = [0x384, 0x385, 0x386, *range(0x388, 0x38B), 0x38C, *range(0x38E, 0x3A2), *range(0x3A3, 0x3CF)]
# Greek's question mark and raised dot are Nunito's own ; and ·.
SAME_AS = {0x37E: 0x3B, 0x387: 0xB7}
# Nunito's weights the letters are cut at (its default, 200, first).
MASTERS = [200, 400, 700, 1000]


def instance(font, **place):
    axes = {axis.axisTag: axis.defaultValue for axis in font["fvar"].axes}
    return instancer.instantiateVariableFont(font, {**axes, **place}, inplace=False)


def reopened(font):
    data = BytesIO()
    font.save(data)
    data.seek(0)
    return TTFont(data)


def only(path, letters):
    font = TTFont(path)
    cut = subset.Subsetter(subset.Options(layout_features=[], notdef_outline=True, glyph_names=True))
    cut.populate(unicodes=letters)
    cut.subset(font)
    return reopened(font)


def bounds(font, char):
    glyph = font["glyf"][font.getBestCmap()[ord(char)]]
    glyph.recalcBounds(font["glyf"])
    return glyph


def stem(font):
    """How thick the upright of a capital I is, a share of the em."""
    i = bounds(font, "I")
    return (i.xMax - i.xMin) / font["head"].unitsPerEm


def height(font, char):
    return bounds(font, char).yMax / font["head"].unitsPerEm


def matching_weight(flex, thickness, place):
    low, high = 100.0, 1000.0
    for _ in range(12):
        middle = (low + high) / 2
        if stem(instance(flex, wght=middle, **place)) < thickness:
            low = middle
        else:
            high = middle
    return round((low + high) / 2)


def outline(font, name, scale):
    """The glyph's points with its accents drawn in, in [scale] of its units, with its advance and left bearing."""
    pen = TTGlyphPen(None)
    recording = DecomposingRecordingPen(font.getGlyphSet())
    font.getGlyphSet()[name].draw(recording)
    recording.replay(pen)
    glyph = pen.glyph(dropImpliedOnCurves=False)
    points = [(x * scale, y * scale) for x, y in glyph.coordinates]
    return glyph, points, font["hmtx"][name][0] * scale


def main(flex_path, nunito_path, out_path):
    nunito = TTFont(nunito_path)
    # Read whole now: once letters are added, a table read later no longer matches the count of glyphs.
    nunito.ensureDecompiled()
    for glyph in nunito.getGlyphOrder():
        nunito["gvar"].variations.get(glyph)
    em = nunito["head"].unitsPerEm

    flex = only(flex_path, LETTERS + [ord(c) for c in "IxH"])
    stems = only(flex_path, [ord("I")])

    regular = instance(nunito, wght=400)
    place = {"YTLC": round(height(regular, "x") * 1000), "YTUC": round(height(regular, "H") * 1000)}
    cuts = []
    for weight in MASTERS:
        own = instance(nunito, wght=weight)
        flex_weight = matching_weight(stems, stem(own), place)
        cut_font = instance(flex, wght=flex_weight, **place)
        print(f"Nunito {weight}: Roboto Flex {flex_weight}, stem {stem(own):.3f} / {stem(cut_font):.3f},"
              f" x {height(own, 'x'):.3f} / {height(cut_font, 'x'):.3f}, H {height(own, 'H'):.3f} / {height(cut_font, 'H'):.3f}")
        cuts.append(cut_font)

    axis = next(a for a in nunito["fvar"].axes if a.axisTag == "wght")
    curve = nunito["avar"].segments["wght"]
    model = VariationModel([
        {"wght": piecewiseLinearMap(normalizeValue(w, (axis.minValue, axis.defaultValue, axis.maxValue)), curve)} if w != axis.defaultValue else {}
        for w in MASTERS
    ])

    names = cuts[0].getBestCmap()
    order = nunito.getGlyphOrder()
    for code in LETTERS:
        name = f"greek{code:04X}"
        drawn = [outline(font, names[code], em / font["head"].unitsPerEm) for font in cuts]
        assert len({(tuple(g.endPtsOfContours), tuple(g.flags)) for g, _, _ in drawn}) == 1, f"U+{code:04X}: outlines differ"
        # The points, then where the glyph starts and ends (its advance), top and bottom, as gvar wants them.
        shapes = [[*points, (0, 0), (advance, 0), (0, 0), (0, 0)] for _, points, advance in drawn]
        pairs = [[(round(x), round(y)) for x, y in delta] for delta in model.getDeltas([GlyphCoordinates(shape) for shape in shapes])]

        glyph = drawn[0][0]
        for i, point in enumerate(pairs[0][:-4]):
            glyph.coordinates[i] = point
        glyph.coordinates.toInt()
        # Roboto Flex's strokes overlap: drawn as one shape, not with their crossings cut out.
        if len(glyph.flags):
            glyph.flags[0] |= 0x40
        if name not in order:
            order.append(name)
        nunito["glyf"].glyphs[name] = glyph
        glyph.recalcBounds(nunito["glyf"])
        nunito["hmtx"][name] = (pairs[0][-3][0], glyph.xMin)
        nunito["gvar"].variations[name] = [
            TupleVariation(support, delta) for support, delta in zip(model.supports[1:], pairs[1:]) if any(d != (0, 0) for d in delta)
        ]
        for table in nunito["cmap"].tables:
            table.cmap[code] = name
    for table in nunito["cmap"].tables:
        for code, own in SAME_AS.items():
            table.cmap[code] = table.cmap[own]
    nunito.setGlyphOrder(order)
    nunito["glyf"].glyphOrder = order

    # Widths by weight, worked out afresh with the new letters in.
    del nunito["HVAR"]
    nunito = reopened(nunito)
    add_HVAR(nunito)

    nunito["OS/2"].ulUnicodeRange1 |= 1 << 7  # Greek and Coptic
    credit = "Greek: Copyright 2017 The Roboto Flex Project Authors (https://github.com/TypeNetwork/Roboto-Flex)"
    for record in nunito["name"].names:
        if record.nameID == 0 and credit not in record.toUnicode():
            record.string = f"{record.toUnicode()}. {credit}"
    nunito.save(out_path)
    print("wrote", out_path, len(order), "glyphs")


if __name__ == "__main__":
    main(*sys.argv[1:4])
