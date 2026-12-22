"""Draw Twangle's launcher icon (2.0, Phase 79) as Android vector drawables.

The mark is one moment of a plucked string's first three harmonics (the owner's pick from
docs/design/logo-v2-preview/, round 8's "A" in round 10's colours, "Richer overlaps"): mode n of a string fixed at both ends swings as sin(n*pi*u),
u along the string (Fletcher & Rossing, The Physics of Musical Instruments, ch. 2). The whole string is amber,
the halves blue, the thirds green, each half and a third as tall as the whole, so no harmonic ever rises above
the whole's arch (|sin(n*x)| <= n*sin(x) on 0..pi).

In the mock-up the three colours are see-through and add up like light ("screen" blending), each overlap then
made more colourful and a little deeper (round 10: added up alone, the overlaps above the string all came out
nearly white, the halves and the thirds hard to tell apart in a small icon). A vector drawable can't blend, so
this script works out each overlap's final colour on the icon's background and paints flat shapes. Each shape runs from the string out to its own edge and the shapes overlapping more are painted later,
so every edge inside the mark is a later shape's edge over an earlier one: no seams where two colours meet.

Writes, for the phone app and the watch app:
  res/drawable/ic_launcher_foreground.xml   the icon (on @color/ic_launcher_background)
  res/drawable/ic_launcher_monochrome.xml   the themed icon: the three harmonics in one colour, three strengths
wear/src/main/res/drawable/ic_twangle_mark.xml, the watch tile's and watch face shortcut's white mark,
wear/src/main/res/drawable/ic_twangle_mark_colour.xml, the mark in its colours in the middle of the watch tile,
app/src/main/res/drawable/widget_mark.xml, the mark at the start of the phone's home-screen widget,
core/designsystem/src/main/res/drawable/twangle_icon_plucked.xml and website/twangle-icon.svg, the icon beside the
name (TwangleName.kt, the website's top bar), plucked as the opening screen's, website/twangle-hero.svg, the home
page's large mark, plucked the same way but slower, and
app/src/main/res/drawable/ic_opening_animated.xml, the phone's opening screen icon (Android 12 and up play it):
the string is plucked, each harmonic swinging at its own speed (the thirds three times as fast as the whole) and
settling into the icon's pose, every overlap in the icon's own colour all the while. Android 8 to 11 show it
still: its resting state is the icon. The watch's opening screen shows the launcher icon itself, still and
48 dp (Google's Wear OS quality rule WO-V15; wear/src/main/res/drawable/splash_icon.xml), so it has none.

    python -I scripts/launcher-icon.py [--preview out.svg]
"""

import colorsys
import math
import pathlib
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent

BACKGROUND = "#0E1116"                       # Ink dark (StylePalettes.kt, InkDark.background)
STRING_Y = 57.0                              # the (unseen) string, a little under the canvas's centre
X0, X1 = 17.0, 91.0                          # the string's two ends on the 108-unit canvas
# (harmonic, height above the string at its peak, which way it swings first, colour, strength)
HARMONICS = [
    (1, 28.0, 1, "#FFB648", 0.85),           # the whole: Ink's amber (far off)
    (2, 14.0, -1, "#5FC4FF", 0.78),          # the halves: Ink's blue (the accent)
    (3, 28.0 / 3, 1, "#3DDC84", 0.95),       # the thirds: Ink's green (in tune)
]
MONO_ALPHA = [0.5, 0.75, 1.0]                # the themed icon's strengths, whole to thirds
# Round 10's "Richer overlaps": an overlap's saturation raised by this much (up to the cap) and its lightness
# lowered, two waves' overlap more than all three's, which stays the lightest (HSL, as the mock-up's toHsl).
OVERLAP_SATURATION, OVERLAP_SATURATION_CAP = 0.25, 0.85
OVERLAP_DARKER = {2: 0.10, 3: 0.03}
# Overlaps whose added-up colour hardly showed in a small icon, painted in a colour of their own instead (owner,
# 2026-11-05): the whole and the halves in the light mint all three add up to, which stands out on the amber, all
# three in a stronger pink, and the halves and the thirds under the string a paler cyan, lighter than their blue
# and green.
OVERLAP_COLOURS = {(0, 1): "#DBFADB", (0, 1, 2): "#F48FB1", (1, 2): "#A6FAFF"}
SAMPLES = 1500
TOLERANCE = 0.01                             # how far a simplified edge may stray, in canvas units
# The launcher icon (and the themed icon) draw the mark at this size about the canvas's centre, so it sits inside
# the 66-unit safe zone with room around it like other apps' symbols (owner, 2026-11-05: at full width it ran to
# the edge of the watch's round icon, and round launchers cut the string's ends off). The opening screen and the
# tile's cropped marks keep the full size (owner, 2026-11-05).
MARK_SCALE = 0.75
# The mark on its own beside the name (the owner, 2026-11-05: the mark and the name apart, not the name on the
# string): the harmonics cropped to themselves with a unit round them, as (x, y, width, height) on the 108-unit
# canvas. The whole swings only above the string (PHASES) and no harmonic ever past its resting height, so
# the pluck stays inside it.
MARK_CROP = (16.0, 28.0, 76.0, 44.0)
WIDGET_MARK_DP = 48                          # how wide the mark is on the phone's home-screen widget


def height(k, u):
    """Harmonic k's height above the string at u (0..1), negative below it."""
    n, amp, sign, _, _ = HARMONICS[k]
    return sign * amp * math.sin(n * math.pi * u)


def x_at(u):
    return X0 + (X1 - X0) * u


def crossings():
    """Every u where two harmonics cross or one crosses the string, so the edges' corners fall on samples."""
    curves = [lambda u, k=k: height(k, u) for k in range(3)] + [lambda u: 0.0]
    found = set()
    for i in range(len(curves)):
        for j in range(i + 1, len(curves)):
            f = lambda u: curves[i](u) - curves[j](u)
            for s in range(SAMPLES):
                a, b = s / SAMPLES, (s + 1) / SAMPLES
                fa, fb = f(a), f(b)
                if fa == 0:
                    found.add(a)
                elif fa * fb < 0:
                    for _ in range(60):
                        m = (a + b) / 2
                        if f(a) * f(m) <= 0:
                            b = m
                        else:
                            a = m
                    found.add((a + b) / 2)
    return found


GRID = sorted({s / SAMPLES for s in range(SAMPLES + 1)} | crossings())


def screen(dst, src):
    return tuple(1 - (1 - d) * (1 - s) for d, s in zip(dst, src))


def rgb(hex_colour):
    return tuple(int(hex_colour[i:i + 2], 16) / 255 for i in (1, 3, 5))


def hex_of(c):
    return "#" + "".join(f"{round(v * 255):02X}" for v in c)


def colour_of(members):
    """The colour the mock-up shows where the harmonics in `members` overlap: each one screened over the
    background in turn at its strength (CSS mix-blend-mode: screen with opacity, in sRGB), an overlap then
    made more colourful and deeper (OVERLAP_SATURATION, OVERLAP_DARKER), or the colour OVERLAP_COLOURS gives it."""
    if tuple(sorted(members)) in OVERLAP_COLOURS:
        return OVERLAP_COLOURS[tuple(sorted(members))]
    dst = rgb(BACKGROUND)
    for k in sorted(members):
        blended = screen(dst, rgb(HARMONICS[k][3]))
        a = HARMONICS[k][4]
        dst = tuple(d + (b - d) * a for d, b in zip(dst, blended))
    if len(members) > 1:
        h, l, sat = colorsys.rgb_to_hls(*dst)
        sat = min(OVERLAP_SATURATION_CAP, sat + OVERLAP_SATURATION)
        dst = colorsys.hls_to_rgb(h, l - OVERLAP_DARKER[len(members)], sat)
    return hex_of(tuple(min(1.0, max(0.0, v)) for v in dst))


def simplify(points, tolerance):
    """Ramer-Douglas-Peucker: drop the points a straight line between their neighbours passes within tolerance of."""
    if len(points) < 3:
        return points
    (ax, ay), (bx, by) = points[0], points[-1]
    dx, dy = bx - ax, by - ay
    length = math.hypot(dx, dy) or 1e-12
    worst, index = 0.0, 0
    for i in range(1, len(points) - 1):
        px, py = points[i]
        d = abs(dy * (px - ax) - dx * (py - ay)) / length
        if d > worst:
            worst, index = d, i
    if worst <= tolerance:
        return [points[0], points[-1]]
    return simplify(points[:index + 1], tolerance)[:-1] + simplify(points[index:], tolerance)


def path_data(points):
    return "M" + " L".join(f"{x:.2f},{y:.2f}" for x, y in points) + " Z"


def regions():
    """(colour, pathData) to paint in order. For each side of the string and each set of overlapping harmonics,
    the part of that set's band reaching from the string out to the band's outer edge, smaller sets first."""
    out = []
    for side in (1, -1):                                   # above the string, then below
        for size in (1, 2, 3):
            for members in ([0], [1], [2]) if size == 1 else ([0, 1], [0, 2], [1, 2]) if size == 2 else ([0, 1, 2],):
                def band(u):
                    hs = [side * height(k, u) for k in range(3)]
                    if any(hs[k] <= 0 for k in members):
                        return None
                    upper = min(hs[k] for k in members)
                    lower = max([0.0] + [hs[k] for k in range(3) if k not in members and hs[k] > 0])
                    return upper if upper > lower else None
                run = []
                for u in GRID + [None]:
                    top = band(u) if u is not None else None
                    if top is not None:
                        run.append((x_at(u), STRING_Y - side * top))
                        continue
                    if len(run) >= 2:
                        edge = simplify(run, TOLERANCE)
                        outline = edge + [(edge[-1][0], STRING_Y), (edge[0][0], STRING_Y)]
                        out.append((colour_of(members), path_data(outline)))
                    run = []
    return out


def harmonic_outline(k):
    """Harmonic k's whole shape, between the string and its curve (its lobes above and below)."""
    edge = simplify([(x_at(u), STRING_Y - height(k, u)) for u in GRID], TOLERANCE)
    return path_data(edge + [(X1, STRING_Y), (X0, STRING_Y)])


HEADER = """<?xml version="1.0" encoding="utf-8"?>
<!-- Drawn by scripts/launcher-icon.py: change that script and run it again rather than editing this file.
     {what} -->
"""


def vector(size_dp, viewport, body, what, translate=None, scale=None, height=None, height_dp=None):
    """A vector drawable size_dp across on a square viewport, or with height a viewport `viewport` wide and
    `height` tall, height_dp tall (without it `height` in dp the same)."""
    group_open, group_close = "", ""
    if translate or scale:
        attrs = (f'android:translateX="{translate[0]}"\n        android:translateY="{translate[1]}"' if translate else
                 f'android:scaleX="{scale}"\n        android:scaleY="{scale}"\n'
                 f'        android:pivotX="{viewport / 2:g}"\n        android:pivotY="{viewport / 2:g}"')
        group_open = f'\n    <group\n        {attrs}>\n'
        group_close = "    </group>\n"
        body = "".join("    " + line + "\n" if line else "\n" for line in body.splitlines())
    return (HEADER.format(what=what)
            + '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
            + f'    android:width="{size_dp}dp"\n    android:height="{size_dp if height is None else height if height_dp is None else height_dp:g}dp"\n'
            + f'    android:viewportWidth="{viewport}"\n    android:viewportHeight="{viewport if height is None else height}">\n'
            + group_open + body + group_close + "</vector>\n")


def path_xml(colour, data, alpha=None):
    a = f'\n        android:fillAlpha="{alpha}"' if alpha is not None else ""
    return f'\n    <path\n        android:fillColor="{colour}"{a}\n        android:pathData="{data}" />\n'


OPENING_MS = 1000                            # the opening animation, all of it: the string swings throughout
# Where each harmonic's sine starts and ends in the swing (radians), the whole, the halves, the thirds. Each ends a
# quarter turn past a whole turn, on its peak, so all three arrive in their pose together at the very end (owner,
# 2026-11-11: with their sines at 0.5, 1 and 1.5 turns the whole and the thirds settled early, their last peak landing
# mid-swing, and the halves late; and the thirds' one swing under the string only grazed it, hovering there halfway).
# The whole a quarter turn, so it only rises in and never dips under the string; the halves 1¼ turns; the thirds 1¾,
# from half a turn, so they first swing under the string, about 8 units deep.
PHASES = [(0.0, 0.5 * math.pi), (0.0, 2.5 * math.pi), (math.pi, 4.5 * math.pi)]
SWING_FRAMES = 40
# The phone's opening screen zooms and fades in with the app's window (about 0.2 s on the Xiaomi 12X, 2026-11-11):
# the phone holds the string at rest a little longer than that, so the pluck isn't half over when it shows.
PHONE_HOLD_MS = 300
# The opening screen shows only a circle of the icon's canvas, 72 of its 108 units across, and the string's ends
# (X0, X1) reach a unit past it, which cut both ends off square (owner, 2026-11-11: "cut off at the left"; the left
# looked worse, its shapes leaving the string both up and down). Drawn this much smaller about the canvas's centre,
# the ends sit about a unit inside the circle.
OPENING_SCALE = 0.94


def swing(n, q):
    """How far harmonic n stands from the string, as a share of its resting height, q (0..1) into the swing:
    plucked from rest, its sine running through PHASES (the higher harmonics faster), easing into the resting pose
    (smoothstep, so it arrives with no jolt) and never past it. Exactly 0 at the start, so the string rests flat."""
    if q <= 0:
        return 0.0
    s = q * q * (3 - 2 * q)
    start, end = PHASES[n - 1]
    return s + (1 - s) * math.sin(start + (end - start) * q)


def swing_start_speed(n):
    """How fast harmonic n leaves the string at the start (d swing / dq at 0: the sine's speed times its slope)."""
    start, end = PHASES[n - 1]
    return (end - start) * math.cos(start)


def relative_swing(k, outer, q):
    """Harmonic k's swing inside a group already scaled by harmonic `outer`'s, so the two multiply to k's own.
    At the start both are 0; their ratio then is the limit, the ratio of how fast they leave the string. The outer
    ones (the whole, the halves) stay above 0 after the start, so the ratio stays finite."""
    a = swing(HARMONICS[outer][0], q)
    if a < 1e-6:
        return swing_start_speed(HARMONICS[k][0]) / swing_start_speed(HARMONICS[outer][0])
    return swing(HARMONICS[k][0], q) / a


def keyframes(prop, values, duration):
    frames = "".join(f'\n                        <keyframe android:fraction="{f:.4f}" android:value="{v:.4f}" />'
                     for f, v in values)
    return (f'\n            <objectAnimator\n                android:duration="{duration}"\n'
            f'                android:interpolator="@android:anim/linear_interpolator">\n'
            f'                <propertyValuesHolder\n                    android:propertyName="{prop}"\n'
            f'                    android:valueType="floatType">{frames}\n                </propertyValuesHolder>\n'
            f'            </objectAnimator>\n')


def target(name, animator):
    return (f'\n    <target android:name="{name}">\n        <aapt:attr name="android:animation">'
            + animator + '        </aapt:attr>\n    </target>\n')


def opening(hold_ms=0):
    """The opening screen's animated icon, every overlap in the icon's own colour while the harmonics swing (owner,
    2026-11-05). Each set of overlapping harmonics is painted as nested groups, each hinged on the string, the
    outer ones clipped to their harmonic's shape and the innermost holding the last one's shape in the set's
    colour (colour_of): its region is where they all cover. Each group's height is animated so the nested
    scales multiply to each harmonic's own swing (relative_swing). Painted singles, then pairs, then all three,
    as the icon's regions are, so each point ends in the colour of everything that covers it. With hold_ms the
    string first rests that long (the harmonics flat on it), then swings for OPENING_MS. The mark is drawn at
    OPENING_SCALE, so its ends stay inside the circle the opening screen shows."""
    body, animated = plucked_groups()
    drawable = vector(108, 108, body, "", scale=OPENING_SCALE).split("-->\n", 1)[1]   # the <vector> without the file header
    return animated_vector(drawable, animated, hold_ms,
                           "The opening screen's icon: the string plucked, each harmonic swinging at its own speed into\n"
                           "     the icon's pose, its overlaps in the icon's colours throughout (ic_launcher_foreground.xml).\n"
                           "     Still, it is that icon.")


# The icon beside the name (the owner, 2026-11-05: the mark and the name apart, not the name on its string): the
# launcher icon as the home screen shows it, its dark tile with round corners (the adaptive icon's visible 72
# units, corners as Play rounds the store icon) and the mark at MARK_SCALE, plucked as the opening screen's.
TILE = (18, 18, 72, 72)
TILE_CORNER = 16


def plucked_groups():
    """The plucked mark's groups on the 108-unit canvas (as opening() says) and the (name, harmonic, outer
    harmonic) of each group to animate."""
    sets = [[0], [1], [2], [0, 1], [0, 2], [1, 2], [0, 1, 2]]
    body, animated = "", []
    for i, members in enumerate(sets):
        indent, close = "    ", ""
        for depth, k in enumerate(members):
            name = f"s{i}g{depth}"
            animated.append((name, k, members[depth - 1] if depth else None))
            body += f'\n{indent}<group\n{indent}    android:name="{name}"\n{indent}    android:pivotY="{STRING_Y}">\n'
            if depth < len(members) - 1:
                body += f'{indent}    <clip-path android:pathData="{harmonic_outline(k)}" />\n'
            else:
                body += (f'{indent}    <path\n{indent}        android:fillColor="{colour_of(members)}"\n'
                         f'{indent}        android:pathData="{harmonic_outline(k)}" />\n')
            close = f"{indent}</group>\n" + close
            indent += "    "
        body += close
    return body, animated


def pluck_values(k, outer, hold_ms=0, frames=SWING_FRAMES):
    """(fraction of the whole animation, scaleY) for a group of harmonic k inside harmonic `outer`'s."""
    total = hold_ms + OPENING_MS
    values = [((hold_ms + q * OPENING_MS) / total,
               swing(HARMONICS[k][0], q) if outer is None else relative_swing(k, outer, q))
              for q in (i / frames for i in range(frames + 1))]
    if hold_ms:
        values.insert(0, (0.0, values[0][1]))
    return values


def animated_vector(drawable, animated, hold_ms, what):
    drawable = "".join("        " + line + "\n" if line else "\n" for line in drawable.rstrip("\n").split("\n"))
    targets = "".join(target(name, keyframes("scaleY", pluck_values(k, outer, hold_ms), hold_ms + OPENING_MS))
                      for name, k, outer in animated)
    return (HEADER.format(what=what)
            + '<animated-vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
            + '    xmlns:aapt="http://schemas.android.com/aapt">\n\n'
            + '    <aapt:attr name="android:drawable">\n' + drawable + '    </aapt:attr>\n'
            + targets + '</animated-vector>\n')


def tile_path():
    x, y, w, h = TILE
    r = TILE_CORNER
    return (f"M{x + r},{y} L{x + w - r},{y} A{r},{r} 0 0 1 {x + w},{y + r} L{x + w},{y + h - r} "
            f"A{r},{r} 0 0 1 {x + w - r},{y + h} L{x + r},{y + h} A{r},{r} 0 0 1 {x},{y + h - r} "
            f"L{x},{y + r} A{r},{r} 0 0 1 {x + r},{y} Z")


def icon_beside_name():
    """TwangleName.kt's icon: the tile and the mark plucked, cropped to the tile. Still, it is the launcher icon."""
    body, animated = plucked_groups()
    body = "".join("    " + line + "\n" if line else "\n" for line in body.splitlines())
    x, y, w, h = TILE
    drawable = (f'<vector\n'
                f'    android:width="{w}dp"\n    android:height="{h}dp"\n'
                f'    android:viewportWidth="{w}"\n    android:viewportHeight="{h}">\n'
                f'\n    <group\n        android:translateX="{-x}"\n        android:translateY="{-y}">\n'
                f'        <path\n            android:fillColor="{BACKGROUND}"\n            android:pathData="{tile_path()}" />\n'
                f'\n        <group\n            android:scaleX="{MARK_SCALE}"\n            android:scaleY="{MARK_SCALE}"\n'
                f'            android:pivotX="54"\n            android:pivotY="54">\n'
                + "".join("        " + line + "\n" if line else "\n" for line in body.splitlines())
                + '        </group>\n    </group>\n</vector>\n')
    return animated_vector(drawable, animated, 0,
                           "Twangle's icon beside its name (TwangleName.kt): the launcher icon on its tile with round\n"
                           "     corners, its harmonics plucked as the opening screen's (ic_opening_animated.xml).")


WEBSITE_FRAMES = 25


def website_icon():
    """The website's icon beside the name in its top bar: icon_beside_name() as an inline SVG, plucked by CSS as the
    page opens and again on hover (website/build.py; the site runs no script). Each group is drawn twice, as in
    scripts/wordmark.py's ringing name before it: the first plucks as the page opens, the second is hidden until
    the name is hovered, which shows it and so plucks it, the first hidden meanwhile; leaving keeps the second for
    the pluck's length, so a quick leave never cuts it short."""
    # Each harmonic's shape once (pathData is SVG's path syntax too), used by the clips and the fills.
    shapes = "".join(f'<path id="tw-p{k}" d="{harmonic_outline(k)}"/>' for k in range(3))
    clips = "".join(f'<clipPath id="tw-h{k}"><use href="#tw-p{k}"/></clipPath>' for k in range(3))
    sets = [[0], [1], [2], [0, 1], [0, 2], [1, 2], [0, 1, 2]]

    def copy(kind):
        out = ""
        for i, members in enumerate(sets):
            close = ""
            for depth, k in enumerate(members):
                clip = f' clip-path="url(#tw-h{k})"' if depth < len(members) - 1 else ""
                out += f'<g class="s{i}g{depth}"{clip}>'
                if depth == len(members) - 1:
                    out += f'<use href="#tw-p{k}" fill="{colour_of(members)}"/>'
                close += "</g>"
            out += close
        return f'<g class="{kind}">{out}</g>'

    css = []
    for i, members in enumerate(sets):
        for depth, k in enumerate(members):
            outer = members[depth - 1] if depth else None
            frames = " ".join(f"{100 * f:.0f}%{{transform:scaleY({v:.3f})}}"
                              for f, v in pluck_values(k, outer, frames=WEBSITE_FRAMES))
            css.append(f"@keyframes tw-s{i}g{depth}{{{frames}}}")
            css.append(f".twangle-icon .s{i}g{depth}{{animation:tw-s{i}g{depth} {OPENING_MS}ms linear both}}")
    # Each plucked group hinged on the string; not the group holding them, whose own transform sizes the mark.
    css.append(f".twangle-icon .first g,.twangle-icon .again g{{transform-box:view-box;transform-origin:0 {STRING_Y}px}}")
    css.append(".twangle-icon .again{display:none}")
    css.append(f"@supports (transition-behavior:allow-discrete){{"
               f".twangle-icon .again{{transition:display 0s {OPENING_MS}ms allow-discrete}}"
               f".twangle-icon .first{{transition:visibility 0s {OPENING_MS}ms}}"
               f".brand:hover .twangle-icon .again{{display:inline;transition-delay:0s}}"
               f".brand:hover .twangle-icon .first{{visibility:hidden;transition-delay:0s}}}}")
    css.append("@media (prefers-reduced-motion:reduce){.twangle-icon g g{animation:none!important}}")
    x, y, w, h = TILE
    # The mark at MARK_SCALE about the canvas's centre, in a group of its own so the plucked groups' own
    # transforms (their animations) don't replace it.
    scale = f"translate(54 54) scale({MARK_SCALE}) translate(-54 -54)"
    return ("<!-- Drawn by scripts/launcher-icon.py: change that script and run it again rather than editing this file. -->\n"
            f'<svg class="twangle-icon" viewBox="{x} {y} {w} {h}" aria-hidden="true" focusable="false">'
            f"<style>{''.join(css)}</style><defs>{shapes}{clips}</defs>"
            f'<path fill="{BACKGROUND}" d="{tile_path()}"/>'
            f'<g transform="{scale}">{copy("first")}{copy("again")}</g></svg>\n')


# The home page's large mark (Phase 83): the harmonics alone, cropped to themselves (MARK_CROP), plucked by the same
# swing as the opening screen's but slower, as befits its size, and after a short rest so the page is seen first.
HERO_MS = 1800
HERO_DELAY_MS = 150
HERO_FRAMES = 36


def website_hero():
    """The home page's plucked mark (website/build.py puts it in the hero), drawn once, as website_icon()'s groups.
    Each group has its pluck twice under two names, and the page's hidden checkbox, toggled by a tap on the mark's
    label (`.pluck:checked + .mark`, website/static/site.css), switches between them: a new animation name starts
    the pluck over, so every tap plucks it again; no script. (Showing a second hidden copy, as the top bar's icon
    does, doesn't restart it here: the browser keeps a hidden SVG group's animation running.) Its ids and keyframes
    are its own, apart from the top bar's icon."""
    shapes = "".join(f'<path id="th-p{k}" d="{harmonic_outline(k)}"/>' for k in range(3))
    clips = "".join(f'<clipPath id="th-h{k}"><use href="#th-p{k}"/></clipPath>' for k in range(3))
    sets = [[0], [1], [2], [0, 1], [0, 2], [1, 2], [0, 1, 2]]
    body = ""
    for i, members in enumerate(sets):
        close = ""
        for depth, k in enumerate(members):
            clip = f' clip-path="url(#th-h{k})"' if depth < len(members) - 1 else ""
            body += f'<g class="s{i}g{depth}"{clip}>'
            if depth == len(members) - 1:
                body += f'<use href="#th-p{k}" fill="{colour_of(members)}"/>'
            close += "</g>"
        body += close

    css = []
    for i, members in enumerate(sets):
        for depth, k in enumerate(members):
            outer = members[depth - 1] if depth else None
            name = f"th-s{i}g{depth}"
            frames = " ".join(f"{100 * f:.1f}%{{transform:scaleY({v:.3f})}}"
                              for f, v in pluck_values(k, outer, frames=HERO_FRAMES))
            css.append(f"@keyframes {name}{{{frames}}}@keyframes {name}b{{{frames}}}")
            css.append(f".twangle-hero .s{i}g{depth}{{animation:{name} {HERO_MS}ms linear {HERO_DELAY_MS}ms both}}")
            css.append(f".pluck:checked+.mark .twangle-hero .s{i}g{depth}{{animation-name:{name}b;animation-delay:0s}}")
    css.append(f".twangle-hero g{{transform-box:view-box;transform-origin:0 {STRING_Y}px}}")
    css.append("@media (prefers-reduced-motion:reduce){.twangle-hero g{animation:none!important}}")
    x, y, w, h = MARK_CROP
    return ("<!-- Drawn by scripts/launcher-icon.py: change that script and run it again rather than editing this file. -->\n"
            f'<svg class="twangle-hero" viewBox="{x:g} {y:g} {w:g} {h:g}" aria-hidden="true" focusable="false">'
            f"<style>{''.join(css)}</style><defs>{shapes}{clips}</defs>{body}</svg>\n")


def main():
    painted = regions()
    foreground = vector(108, 108, "".join(path_xml(c, d) for c, d in painted),
                        "Twangle's mark: one moment of a plucked string's first three harmonics, the whole in amber,\n"
                        "     the halves in blue, the thirds in green, where they overlap the colours they add up to on\n"
                        "     @color/ic_launcher_background, made richer. 108-unit adaptive icon canvas, the mark at MARK_SCALE\n"
                        "     about its centre.",
                        scale=MARK_SCALE)
    mono_body = "".join(path_xml("#FFFFFFFF", harmonic_outline(k), MONO_ALPHA[k]) for k in range(3))
    monochrome = vector(108, 108, mono_body,
                        "The themed icon: the same three harmonics in one colour at three strengths.", scale=MARK_SCALE)
    # The watch's mark: the harmonics cropped to themselves (x 17..91, y 29..71), white so the tile can tint it.
    mark = vector(24, 78, mono_body,
                  "Twangle's mark on its own for the watch tile and the watch face shortcut: the launcher icon's\n"
                  "     harmonics (ic_launcher_monochrome.xml) cropped to themselves, white so they can be tinted.",
                  translate=(-15, -11))
    # The tile's mark: the launcher icon's harmonics in their own colours, cropped the same way (owner, 2026-11-05:
    # tinted in the watch's accent, the mark showed all blue).
    coloured_mark = vector(24, 78, "".join(path_xml(c, d) for c, d in painted),
                           "Twangle's mark on its own for the watch tile: the launcher icon's harmonics in their own colours\n"
                           "     (ic_launcher_foreground.xml) cropped to themselves, for the tile's black.",
                           translate=(-15, -11))
    (ROOT / "wear/src/main/res/drawable/ic_twangle_mark_colour.xml").write_text(coloured_mark, encoding="utf-8", newline="\n")
    # The home-screen widget's (Phase 101): the same, cropped tight (MARK_CROP), 48 dp wide.
    x, y, w, h = MARK_CROP
    widget_mark = vector(WIDGET_MARK_DP, w, "".join(path_xml(c, d) for c, d in painted),
                         "Twangle's mark at the start of the home-screen widget: the launcher icon's harmonics in their own\n"
                         "     colours (ic_launcher_foreground.xml) cropped to themselves.",
                         translate=(-x, -y), height=h, height_dp=round(WIDGET_MARK_DP * h / w, 1))
    (ROOT / "app/src/main/res/drawable/widget_mark.xml").write_text(widget_mark, encoding="utf-8", newline="\n")
    for module in ("app", "wear"):
        res = ROOT / module / "src/main/res/drawable"
        (res / "ic_launcher_foreground.xml").write_text(foreground, encoding="utf-8", newline="\n")
        (res / "ic_launcher_monochrome.xml").write_text(monochrome, encoding="utf-8", newline="\n")
    (ROOT / "wear/src/main/res/drawable/ic_twangle_mark.xml").write_text(mark, encoding="utf-8", newline="\n")
    (ROOT / "core/designsystem/src/main/res/drawable/twangle_icon_plucked.xml").write_text(
        icon_beside_name(), encoding="utf-8", newline="\n")
    (ROOT / "website/twangle-icon.svg").write_text(website_icon(), encoding="utf-8", newline="\n")
    (ROOT / "website/twangle-hero.svg").write_text(website_hero(), encoding="utf-8", newline="\n")
    # The phone's only: the watch's opening screen shows the launcher icon still (Google's WO-V15).
    (ROOT / "app/src/main/res/drawable/ic_opening_animated.xml").write_text(opening(PHONE_HOLD_MS), encoding="utf-8", newline="\n")
    (ROOT / "app/src/main/res/values/opening_animation.xml").write_text(
        '<?xml version="1.0" encoding="utf-8"?>\n<!-- Written by scripts/launcher-icon.py with ic_opening_animated.xml. -->\n'
        '<resources>\n    <!-- How long the opening screen\'s icon animation lasts (Theme.Twangle.Starting). -->\n'
        f'    <integer name="opening_animation_ms">{PHONE_HOLD_MS + OPENING_MS}</integer>\n</resources>\n', encoding="utf-8", newline="\n")
    print(f"{len(painted)} shapes, {sum(d.count('L') + 1 for _, d in painted)} points")

    if "--preview" in sys.argv:
        out = pathlib.Path(sys.argv[sys.argv.index("--preview") + 1])
        to_svg = lambda body: body.replace("android:fillColor", "fill").replace("android:fillAlpha", "fill-opacity") \
            .replace("android:pathData", "d").replace("<path", "<path")
        clip = '<clipPath id="m"><circle cx="54" cy="54" r="36"/></clipPath>'
        out.write_text(
            '<svg xmlns="http://www.w3.org/2000/svg" width="1040" height="360" viewBox="0 0 312 108">'
            f'<defs>{clip}</defs>'
            f'<g clip-path="url(#m)"><rect width="108" height="108" fill="{BACKGROUND}"/>'
            + to_svg("".join(path_xml(c, d) for c, d in painted)) + '</g>'
            f'<g transform="translate(104 0)" clip-path="url(#m)"><rect width="108" height="108" fill="#2A3A55"/>'
            + to_svg(mono_body).replace("#FFFFFFFF", "#C9DAFF") + '</g>'
            f'<g transform="translate(208 0)"><rect x="18" y="18" width="72" height="72" fill="#000"/>'
            + to_svg(mono_body).replace("#FFFFFFFF", "#FFFFFF") + '</g></svg>', encoding="utf-8")


if __name__ == "__main__":
    main()
