package io.github.klaboukes.twangle.wear

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/*
 * The Classic face (Phase 95, face A of docs/design/watch-classic-preview.html, `faces.classic`): the phone's Classic
 * meter wrapped round the bezel. The scale and its numbers, the in-tune bar with the note's mark, the needle and the
 * in-tune wash are layers of their own, so the needle gliding redraws only the needle, the green easing in redraws
 * only the bar and the wash's opacity, and the scale is drawn once for the screen's size. Nothing is made while
 * drawing: the ticks' places, the numbers' and signs' text layouts and the glows' brushes are made once per size.
 */

/**
 * The face under the note: the green wash ([glow]), the scale, the in-tune bar and mark ([glow]), and the needle at
 * [cents] in the colour [tone], as far as a note is there ([presence]). [locale] gives the numbers' digits. Each value
 * is read while drawing, so a change redraws its layer and recomposes nothing.
 */
@Composable
internal fun BoxScope.ClassicFace(
    cents: () -> Float,
    presence: () -> Float,
    glow: () -> Float,
    share: () -> Float,
    tone: ColorProducer,
    locale: Locale,
) {
    val measurer = rememberTextMeasurer()
    // The wash: drawn once in full, its layer's opacity following the glow, so easing it in redraws nothing.
    Spacer(
        Modifier.matchParentSize().graphicsLayer {
            alpha = glow().coerceIn(0f, 1f)
            compositingStrategy = CompositingStrategy.ModulateAlpha
        }.drawWithCache {
            val d = size.minDimension
            val wash = WatchColors.inTune.copy(alpha = WatchDial.WASH_ALPHA)
            val top = GlowArt(d * WatchDial.TOP_GLOW, WatchColors.inTune)
            val at = Offset(size.center.x, size.center.y - d * (0.5f - WatchDial.TOP_GLOW_Y))
            onDrawBehind {
                drawRect(wash)
                top.draw(this, at, WatchDial.TOP_GLOW_ALPHA)
            }
        },
    )
    Spacer(
        Modifier.matchParentSize().drawWithCache {
            val scale = ClassicScaleArt(size, measurer, this, locale)
            onDrawBehind { scale.draw(this) }
        },
    )
    // The in-tune bar and the note's mark, muted easing to green as the phone's Classic zone and mark do.
    Spacer(
        Modifier.matchParentSize().graphicsLayer {}.drawWithCache {
            val d = size.minDimension
            val rim = d * WatchDial.RIM
            val band = WatchDial.needleDegrees(WatchTone.WINDOW)
            val bar = Stroke(d * WatchDial.BAR_WIDTH, cap = StrokeCap.Round)
            val barRadius = rim + d * WatchDial.BAR_OUT
            val markOuter = pointAt(size.center, rim + d * WatchDial.MARK_OUT, 0f)
            val markInner = pointAt(size.center, rim - d * WatchDial.MARK_IN, 0f)
            val markWidth = d * WatchDial.MARK_WIDTH
            onDrawBehind {
                val tuned = glow().coerceIn(0f, 1f)
                val colour = mix(WatchColors.muted, WatchColors.inTune, tuned)
                drawArc(
                    colour,
                    startAngle = -90f - band,
                    sweepAngle = 2f * band,
                    useCenter = false,
                    topLeft = Offset(center.x - barRadius, center.y - barRadius),
                    size = Size(barRadius * 2f, barRadius * 2f),
                    alpha = WatchDial.BAR_ALPHA + (1f - WatchDial.BAR_ALPHA) * tuned,
                    style = bar,
                )
                drawLine(colour, markInner, markOuter, markWidth, StrokeCap.Round)
            }
        },
    )
    Spacer(
        Modifier.matchParentSize().graphicsLayer {}.drawWithCache {
            val d = size.minDimension
            val r = d / 2f
            val farGlow = GlowArt(d * WatchDial.NEEDLE_GLOW, WatchColors.farOff)
            val nearGlow = GlowArt(d * WatchDial.NEEDLE_GLOW, WatchColors.inTune)
            val hub = Stroke(d * (WatchDial.HUB - WatchDial.HUB_HOLE))
            val hubMiddle = d * (WatchDial.HUB + WatchDial.HUB_HOLE) / 2f
            onDrawBehind {
                val shown = presence().coerceIn(0f, 1f)
                if (shown <= 0f) return@onDrawBehind
                val degrees = WatchDial.needleDegrees(cents())
                val colour = tone()
                // A soft light where the needle meets the rim, in the tone: amber and green crossfaded as it eases.
                val tip = pointAt(center, d * WatchDial.RIM, degrees)
                val green = share().coerceIn(0f, 1f)
                farGlow.draw(this, tip, WatchDial.NEEDLE_GLOW_ALPHA * shown * (1f - green))
                nearGlow.draw(this, tip, WatchDial.NEEDLE_GLOW_ALPHA * shown * green)
                // A faint line from the middle, behind the note, so the needle reads as turning about it.
                drawLine(
                    colour,
                    center,
                    pointAt(center, r * WatchDial.NEEDLE_FAINT_TO, degrees),
                    d * WatchDial.NEEDLE_FAINT_WIDTH,
                    StrokeCap.Round,
                    alpha = WatchDial.NEEDLE_FAINT_ALPHA * shown,
                )
                val from = pointAt(center, r * WatchDial.NEEDLE_FROM, degrees)
                drawLine(colour, from, pointAt(center, r * WatchDial.NEEDLE_TO, degrees), d * WatchDial.NEEDLE_WIDTH, StrokeCap.Round, alpha = shown)
                // The hub: a ring, so the wash shows through its hole.
                drawCircle(colour, hubMiddle, from, alpha = shown, style = hub)
            }
        },
    )
}

/**
 * The scale for a screen of [size]: the rim (±[WatchDial.SPAN] round 12 o'clock), the ticks [WatchDial.tickAt] puts
 * on it in the phone's Classic inks (the tens in ink, the fives and the fine ones fainter), the numbers 10 to 50
 * without a sign in [locale]'s digits, and ♭ and ♯ beyond its ends. Made once per size.
 */
private class ClassicScaleArt(size: Size, measurer: TextMeasurer, density: Density, locale: Locale) {
    private val d = size.minDimension
    private val centre = Offset(size.width / 2f, size.height / 2f)
    private val rim = d * WatchDial.RIM
    private val rimStroke = Stroke(d * WatchDial.RIM_WIDTH)
    private val rimColour = mix(WatchColors.track, WatchColors.muted, WatchDial.RIM_TOWARDS_MUTED)

    /** Each tick's ends and width: x1, y1, x2, y2, width. */
    private val ticks = FloatArray(TICK_COUNT * 5)
    private val colours = arrayOfNulls<Color>(TICK_COUNT)
    private val numbers = arrayOfNulls<TextLayoutResult>(NUMBER_COUNT)
    private val numberAt = arrayOfNulls<Offset>(NUMBER_COUNT)
    private val numberInk = WatchColors.ink.copy(alpha = WatchDial.NUMBER_INK)
    private val signs: List<Pair<TextLayoutResult, Offset>>

    init {
        val numberStyle = TextStyle(
            fontFamily = WatchFont,
            fontWeight = FontWeight.ExtraBold,
            fontSize = with(density) { (d * WatchDial.NUMBER_SIZE).toSp() },
            fontFeatureSettings = "lnum",
        )
        val measured = (1..5).map { measurer.measure(digits(it * 10, locale), numberStyle) }
        val base = rim - d * WatchDial.TICK_IN
        var t = 0
        var n = 0
        for (whole in -WatchDial.MAX_CENTS.toInt()..WatchDial.MAX_CENTS.toInt()) {
            val tick = WatchDial.tickAt(whole) ?: continue
            val degrees = WatchDial.needleDegrees(whole.toFloat())
            val (length, width, ink) = when (tick) {
                WatchTick.TEN -> Triple(WatchDial.TEN_TICK, WatchDial.TEN_TICK_WIDTH, 1f)
                WatchTick.FIVE -> Triple(WatchDial.FIVE_TICK, WatchDial.FIVE_TICK_WIDTH, WatchDial.FIVE_TICK_INK)
                WatchTick.FINE -> Triple(WatchDial.FINE_TICK, WatchDial.FINE_TICK_WIDTH, WatchDial.FINE_TICK_INK)
            }
            val outer = pointAt(centre, base, degrees)
            val inner = pointAt(centre, base - d * length, degrees)
            ticks[t * 5] = outer.x
            ticks[t * 5 + 1] = outer.y
            ticks[t * 5 + 2] = inner.x
            ticks[t * 5 + 3] = inner.y
            ticks[t * 5 + 4] = d * width
            colours[t] = WatchColors.ink.copy(alpha = ink)
            t++
            if (tick == WatchTick.TEN) {
                val text = measured[abs(whole) / 10 - 1]
                val at = pointAt(centre, d * WatchDial.NUMBER_RADIUS, degrees)
                numbers[n] = text
                numberAt[n] = Offset(at.x - text.size.width / 2f, at.y - text.size.height / 2f)
                n++
            }
        }
        val signStyle = TextStyle(fontFamily = WatchMusicSigns, fontSize = with(density) { (d * WatchDial.SIGN_SIZE).toSp() })
        // ♭ beyond the flat end and ♯ beyond the sharp one, on their sides in right-to-left languages too.
        signs = listOf("♭" to -WatchDial.SIGN_DEGREES, "♯" to WatchDial.SIGN_DEGREES).map { (sign, degrees) ->
            val text = measurer.measure(sign, signStyle)
            val at = pointAt(centre, d * WatchDial.SIGN_RADIUS, degrees)
            text to Offset(at.x - text.size.width / 2f, at.y - text.size.height / 2f)
        }
    }

    fun draw(scope: DrawScope) = with(scope) {
        drawArc(
            rimColour,
            startAngle = -90f - WatchDial.SPAN,
            sweepAngle = 2f * WatchDial.SPAN,
            useCenter = false,
            topLeft = Offset(centre.x - rim, centre.y - rim),
            size = Size(rim * 2f, rim * 2f),
            style = rimStroke,
        )
        for (t in 0 until TICK_COUNT) {
            drawLine(
                colours[t] ?: continue,
                Offset(ticks[t * 5], ticks[t * 5 + 1]),
                Offset(ticks[t * 5 + 2], ticks[t * 5 + 3]),
                ticks[t * 5 + 4],
                StrokeCap.Round,
            )
        }
        for (k in numbers.indices) {
            drawText(numbers[k] ?: continue, color = numberInk, topLeft = numberAt[k] ?: continue)
        }
        for ((text, at) in signs) drawText(text, color = WatchColors.muted, topLeft = at)
    }

    private companion object {
        /** Every 2 cents from 2 to 8 each way, then every 5 to 50: 28 ticks, none at 0 (the note's mark is there). */
        const val TICK_COUNT = 28

        /** 50, 40, … 10 and 10, 20, … 50. */
        const val NUMBER_COUNT = 10
    }
}

/**
 * A soft radial glow of [color] and [radius], as the phone's `GlowArt`: full at its middle, 40 % by 45 % of the way
 * out, gone at the edge. Made once and moved by translating, so drawing it anywhere allocates nothing.
 */
private class GlowArt(private val radius: Float, color: Color) {
    private val brush = Brush.radialGradient(
        0f to color,
        0.45f to color.copy(alpha = color.alpha * 0.4f),
        1f to color.copy(alpha = 0f),
        center = Offset.Zero,
        radius = radius,
    )

    fun draw(scope: DrawScope, at: Offset, alpha: Float) = with(scope) {
        if (alpha <= 0.004f) return@with
        translate(at.x, at.y) { drawCircle(brush, radius, Offset.Zero, alpha = alpha.coerceAtMost(1f)) }
    }
}

/** The point [radius] from [center] at [degrees] clockwise from 12 o'clock. */
internal fun pointAt(center: Offset, radius: Float, degrees: Float): Offset {
    val radians = Math.toRadians(degrees.toDouble())
    return Offset(center.x + radius * sin(radians).toFloat(), center.y - radius * cos(radians).toFloat())
}

/** [a] blended [t] (0..1) of the way to [b], channel by channel, without allocating (the phone meter's `mix`). */
internal fun mix(a: Color, b: Color, t: Float): Color = Color(
    red = a.red + (b.red - a.red) * t,
    green = a.green + (b.green - a.green) * t,
    blue = a.blue + (b.blue - a.blue) * t,
    alpha = a.alpha + (b.alpha - a.alpha) * t,
)

/** A mark on the watch's scale: the tens (numbered), the fives, and the fine ones every 2 cents near the note. */
enum class WatchTick { TEN, FIVE, FINE }

/**
 * The strings of the tuning picked (Phase 95, `faces.strings` of the mock-up), as beads along the bottom of the ring in
 * the scale's opening, the thickest string on the left as the player holds the instrument: each its letter ([labels],
 * in the tuning's spelling) on a dark bead, the one [playing] lit (a lighter bead ringed in ink), each in [tuned] green.
 * Drawn only: TalkBack hears the strings from the screen's own node. The letters are measured once per size and labels;
 * a change of the string played or the tuned ones redraws only this layer.
 */
@Composable
internal fun BoxScope.StringBeads(labels: List<AnnotatedString>, playing: Int?, tuned: Set<Int>) {
    val measurer = rememberTextMeasurer()
    Spacer(
        Modifier.matchParentSize().drawWithCache {
            val d = size.minDimension
            val n = labels.size
            val step = WatchDial.beadStep(n)
            val radius = WatchDial.beadSize(n) * d
            val ring = Stroke(d * WatchDial.BEAD_RING)
            val places = Array(n) { pointAt(size.center, d * WatchDial.BEAD_RADIUS, WatchDial.beadDegrees(it, n, step)) }
            val style = TextStyle(fontFamily = WatchFont, fontWeight = FontWeight.ExtraBold, fontSize = (d * WatchDial.BEAD_TEXT).toSp())
            // A long name (Sol♯ in solfège) is set smaller to fit its bead.
            val texts = Array(n) { i ->
                val full = measurer.measure(labels[i], style)
                val room = radius * 2f * WatchDial.BEAD_TEXT_ROOM
                if (full.size.width <= room) full else measurer.measure(labels[i], style.copy(fontSize = style.fontSize * (room / full.size.width)))
            }
            onDrawBehind {
                for (i in 0 until n) {
                    val done = i in tuned
                    val now = i == playing
                    val fill = when {
                        done -> WatchColors.inTune
                        now -> WatchColors.surface
                        else -> WatchColors.beadWaiting
                    }
                    drawCircle(fill, radius, places[i])
                    if (now) drawCircle(WatchColors.ink, radius, places[i], style = ring)
                    val text = texts[i]
                    val ink = when {
                        done -> WatchColors.onInTune
                        now -> WatchColors.ink
                        else -> WatchColors.muted
                    }
                    drawText(text, color = ink, topLeft = Offset(places[i].x - text.size.width / 2f, places[i].y - text.size.height / 2f))
                }
            }
        },
    )
}
