package io.github.klaboukes.twangle.feature.tuner.components

import io.github.klaboukes.twangle.core.dsp.strum.StrumVerdict
import io.github.klaboukes.twangle.feature.tuner.StrumString
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

/** The cents big in the word's place (Settings' Under the meter: Cents, Phase 78), and under the strum check's scales. */
class SignedCentsTest {

    @Test
    fun `flat is a minus sign, sharp a plus, rounded to whole cents`() {
        assertEquals("\u221212", signedCentsText(-12.3f, Locale.ENGLISH))
        assertEquals("+8", signedCentsText(7.6f, Locale.ENGLISH))
        assertEquals("\u22121", signedCentsText(-0.6f, Locale.ENGLISH))
    }

    @Test
    fun `nothing off has no sign`() {
        assertEquals("0", signedCentsText(0.4f, Locale.ENGLISH))
        assertEquals("0", signedCentsText(-0.4f, Locale.ENGLISH))
    }

    @Test
    fun `the minus is the real minus sign, not a hyphen`() {
        val flat = signedCentsText(-5f, Locale.ENGLISH)
        assertEquals('\u2212', flat.first())
        assertEquals(false, '-' in flat)
    }

    @Test
    fun `the digits are the language's own`() {
        assertEquals("\u2212\u0661\u0662", signedCentsText(-12f, Locale.forLanguageTag("ar-EG")))
        assertEquals("+12", signedCentsText(12f, Locale.forLanguageTag("nl")))
    }

    /** They were 0-9 in every language until 2026-12-22, over a line in the language's own digits. */
    @Test
    fun `the strum check writes its cents in the language's own digits`() {
        val arabic = Locale.forLanguageTag("ar-EG")
        val flat = StrumString(StrumVerdict.FLAT, cents = -15f)
        assertEquals("\u221215", strumLabel(flat, Locale.ENGLISH))
        assertEquals("\u2212\u0661\u0665", strumLabel(flat, arabic))
        assertEquals("+\u0669\u0669", strumLabel(StrumString(StrumVerdict.SHARP, cents = 140f), arabic))
        assertEquals("", strumLabel(StrumString(StrumVerdict.IN_TUNE, cents = 1f), arabic))
        assertEquals("\u2013", strumLabel(StrumString(StrumVerdict.NOT_HEARD), arabic))
        assertEquals("", strumLabel(null, arabic))
    }
}
