package io.github.klaboukes.twangle.wear

import java.util.Locale

/*
 * Until 2026-12-02 the cents stood small under the word ("12 cents flat", `WatchCents`, laid out so nothing moved as
 * the number changed); the needle on the numbered scale says it, so the line went to give the tuning bar room
 * (docs/architecture/history.md, *Metronome, widget and watch*). TalkBack still hears the cents ([spokenWatchReading]).
 */

/** [amount] in the digits of [locale] as the texts around it write them (Arabic-Indic in Arabic: "١٢"). */
internal fun digits(amount: Int, locale: Locale): String = String.format(locale, "%d", amount)
