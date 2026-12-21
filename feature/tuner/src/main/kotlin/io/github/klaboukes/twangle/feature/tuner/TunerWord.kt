package io.github.klaboukes.twangle.feature.tuner

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import io.github.klaboukes.twangle.core.designsystem.screenReaderFocus
import io.github.klaboukes.twangle.core.dsp.strum.StrumVerdict
import io.github.klaboukes.twangle.core.settings.TunerMode
import io.github.klaboukes.twangle.core.settings.UnderMeter
import io.github.klaboukes.twangle.feature.tuner.components.IntonationStatus
import io.github.klaboukes.twangle.feature.tuner.components.NoteReadout
import io.github.klaboukes.twangle.feature.tuner.components.SpokenStrings
import io.github.klaboukes.twangle.feature.tuner.components.TuneWordLine
import io.github.klaboukes.twangle.feature.tuner.components.rememberSpokenStrings
import io.github.klaboukes.twangle.feature.tuner.components.strumCountText
import io.github.klaboukes.twangle.feature.tuner.components.strumHasLessSure
import kotlinx.coroutines.delay

/**
 * The tuner's status slot (Phase 91, from [TunerContent]): under the lens the word ([TunerWord]); under the
 * 12th-fret check's panel its own lines and buttons ([IntonationStatus], calling [onCheckAgain] and
 * [onNextString]). [word] is the word as [TunerContent] builds it; one call for a note, the wait for one and
 * the start, so the word keeps what it showed as a note comes.
 */
@Composable
internal fun TunerStatus(
    state: TunerUiState,
    compact: Boolean,
    onCheckAgain: () -> Unit,
    onNextString: () -> Unit,
    word: @Composable () -> Unit,
) {
    when (state) {
        is TunerUiState.IntonationCheck -> IntonationStatus(state, onCheckAgain = onCheckAgain, onNextString = onNextString, compact = compact)
        else -> word()
    }
}

/**
 * The word under the lens (2.0, Phase 71; [TuneWordLine]), the tuner's one speaking item: what to do, the cents
 * under it, or what to play. [ticks] are the strings ticked off (the string tick-off on, else null): with every
 * one, "All strings in tune. Play." while nothing is heard. While no string is heard (and no reference tone, [soundingString],
 * says which plays), the count of the strum [strumShown] stands in the word's place (Phase 74), or with the strum
 * check's button on ([strumCheck]) and no strum read yet, what to do. [compact] sets it smaller, [start] at the
 * line's start (the wide layout); [contentState] keeps TalkBack's pacing across layouts. With the tick-off on
 * ([tickOff]) TalkBack's "In tune" says how many strings are done ([stringsDoneSpeech], Phase 98). Going string by string
 * ([stringByString], Phase 98) the string the lock went on to is "Next: A2" while nothing is heard. [voice] is the spoken
 * guide's (Phase 98): it says what TalkBack hears, as TalkBack would hear it.
 *
 * [howItWorks] (Phase 99, [TunerViewModel.howItWorks]): the first time the tuner opens with a screen reader on, TalkBack
 * hears how the helpers work, in the same live region and at its pace, so nothing talks over anything: "While you tune,
 * the phone taps: … Play the E 2 string". They come once the waiting hint has settled with the window in front, as a
 * change TalkBack announces, and go with that hint only ([HowItWorksLatch]); [onHowItWorksSaid] remembers them as said
 * once TalkBack has had them for [HowItWorksLatch.HEARD_MILLIS]. The words count as having said the hint too, so the
 * hint after the first pluck dies away is not announced, as ever. [question]: where Android's microphone question stands
 * ([rememberOpeningFocus]).
 */
@Composable
internal fun TunerWord(
    state: TunerUiState,
    mode: TunerMode,
    look: ReadingLook,
    ticks: TunedStrings?,
    tickOff: Boolean,
    soundingString: Int?,
    strumShown: TunerUiState.StrumCheck?,
    strumCheck: Boolean,
    contentState: TunerContentState,
    compact: Boolean,
    start: Boolean,
    stringByString: Boolean = false,
    voice: ((String) -> Unit)? = null,
    soundGuide: Boolean = false,
    howItWorks: HowItWorks = HowItWorks.NONE,
    onHowItWorksSaid: () -> Unit = {},
    question: MicQuestion = MicQuestion.NONE,
) {
    val openingFocus = rememberOpeningFocus(contentState, question)
    val detected = state as? TunerUiState.Detected
    val readout = detected?.let { NoteReadout(it.noteName, it.octave, it.cents, it.inTune, it.hint, it.stayedInTune) }
    val listening = state as? TunerUiState.Listening
    // Every string ticked off (the string tick-off on): "All strings in tune. Play." while nothing is heard.
    val allTuned = mode != TunerMode.CHROMATIC && listening != null && ticks.coversAll(listening.tuning)
    // Going string by string (Phase 98): the lock went on to a string not yet ticked off, after one that is.
    val next = stringByString && listening != null && ticks.leadsTo(listening)
    // TalkBack's "In tune" says how many strings are done (Phase 98): a player who can't see the pegs' ticks has no
    // other way to know.
    val progress = detected?.takeIf { tickOff && it.inTune && mode != TunerMode.CHROMATIC }?.let { stringsDoneSpeech(it, ticks) }
    // While no string is heard (and no reference tone says which plays) the strum's count stands in the word's
    // place (Phase 74).
    val noteSpeech = rememberSpokenStrings()
    // The strum check's button on and no strum read yet: what to do.
    val strumWaiting = stringResource(R.string.tuner_strum_waiting)
    // A string read less surely is drawn pale; the line under the count says what to do about it (TalkBack hears
    // "less sure" on the string itself).
    val lessSure = stringResource(R.string.tuner_strum_less_sure_tip)
    val heardQuiet = listening?.takeIf { soundingString == null }?.let {
        strumShown?.let { check ->
            strumCountText(check)?.let { count -> HeardWords(count, count, lessSure.takeIf { strumHasLessSure(check) }) }
        }
            ?: HeardWords(strumWaiting, strumWaiting).takeIf { strumCheck && mode == TunerMode.AUTO }
    }
    // Every string of the strum in tune: its line in the in-tune colour, as the tick-off's "All strings in tune. Play." is.
    val strumAllInTune = heardQuiet != null && strumShown != null && strumShown.strings.all { it.verdict == StrumVerdict.IN_TUNE }
    val spokenHint = listening?.let { listeningHint(mode, it, soundingString, noteSpeech, allTuned, next) }
    // How the helpers work (Phase 99): only before the plain waiting hint, with nothing else in its place.
    val plainHint = spokenHint?.takeIf { heardQuiet == null && soundingString == null && listening?.tip == null }
    // Only once the hint has settled with the tuner's window in front (not under Android's microphone question), so the
    // words reach TalkBack as a change of the live region, which it announces; its first words it doesn't.
    val windowInFront = LocalWindowInfo.current.isWindowFocused
    val settled = settled(plainHint, windowInFront && !contentState.opening && howItWorks != HowItWorks.NONE, HowItWorksLatch.SETTLE_MILLIS)
    val introduction = contentState.howItWorks.sayNow(howItWorks, plainHint, settled)
    val introduced = introduction?.let { howItWorksSpeech(it, plainHint!!) }
    // Remembered as said only once TalkBack has had the words a while: the live region announced them (PacedSpeech
    // published them) and they stood there for HEARD_MILLIS.
    val currentOnHowItWorksSaid by rememberUpdatedState(onHowItWorksSaid)
    val speech = contentState.speech
    val givenToTalkBack by remember(introduced, speech) {
        derivedStateOf { introduced != null && speech.spoken == introduced && speech.announced }
    }
    SideEffect {
        contentState.howItWorks.commit(introduction, plainHint)
        if (givenToTalkBack) contentState.howItWorks.given()
    }
    LaunchedEffect(givenToTalkBack) {
        if (givenToTalkBack) {
            delay(HowItWorksLatch.HEARD_MILLIS)
            if (contentState.howItWorks.heard()) currentOnHowItWorksSaid()
        }
    }
    TuneWordLine(
        readout = readout,
        hint = detected?.hint,
        chromatic = mode == TunerMode.CHROMATIC,
        quiet = heardQuiet?.shown ?: listening?.let { listeningHint(mode, it, soundingString, allTuned = allTuned, next = next) }.orEmpty(),
        spokenQuiet = introduced ?: heardQuiet?.spoken ?: spokenHint.orEmpty(),
        spokenQuietStandsFor = plainHint.takeIf { introduced != null },
        // The order has paused already before it went on: "Next" or "All strings in tune" is said as it comes.
        spokenQuietPrompt = (next || (allTuned && stringByString)) && heardQuiet == null && soundingString == null && introduced == null,
        quietSmall = heardQuiet?.small,
        quietInTune = (allTuned && soundingString == null && heardQuiet == null) || strumAllInTune,
        // While a reference tone sounds its line says which, not a tip about the mic.
        // Nor while a strum's count stands there: a strum's many notes read as noise to the tuner.
        tip = detected?.tip ?: listening?.tip?.takeIf { soundingString == null && heardQuiet == null },
        progress = progress,
        tone = look.tone,
        // Settings' Under the meter (Phase 78): the signed cents big in the word's place.
        centsBig = look.underMeter == UnderMeter.CENTS,
        // A reference tone sounding: "Playing D 3" is not announced over its pluck.
        hushed = soundingString != null,
        compact = compact,
        start = start,
        speech = contentState.speech,
        voice = voice,
        // TalkBack's focus comes to the word and says it: not announced too.
        stated = contentState.opening,
        soundGuide = soundGuide,
        spokenModifier = Modifier.onFocusChanged { contentState.speech.focused = it.isFocused }.screenReaderFocus(openingFocus),
    )
}

/**
 * Whether [value] has stayed the same for [millis] while [ready] (Phase 99: the waiting hint, with the tuner's window in
 * front); false while [value] is null or not [ready].
 */
@Composable
private fun settled(value: String?, ready: Boolean, millis: Long): Boolean {
    var settledValue by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(value, ready) {
        settledValue = null
        if (value != null && ready) {
            delay(millis)
            settledValue = value
        }
    }
    return ready && value != null && settledValue == value
}

/**
 * What TalkBack hears the first time the tuner opens with a screen reader on (Phase 99): how the helpers work, then
 * [hint], what to play.
 */
@Composable
private fun howItWorksSpeech(howItWorks: HowItWorks, hint: String): String = when (howItWorks) {
    HowItWorks.TAPS -> stringResource(R.string.tuner_how_it_works_taps, hint)
    else -> stringResource(R.string.tuner_how_it_works_switches, hint)
}

/**
 * A chord's words in the word's place: as [shown], and as TalkBack says them ([spoken], "B flat major"), with [small]
 * on the line under them (shown only: TalkBack hears it where it applies).
 */
private class HeardWords(val shown: String, val spoken: String, val small: String? = null)

/**
 * The hint while listening; with [speech], as TalkBack says it, the string with its number too (Phase 99: "Play the
 * sixth string, E 2", "Next: fifth string, A 2"; a guitar has two E's). [next]: the locked string is the one string by
 * string went on to ("Next: A2").
 */
@Composable
private fun listeningHint(
    mode: TunerMode,
    state: TunerUiState.Listening,
    sounding: Int? = null,
    speech: SpokenStrings? = null,
    allTuned: Boolean = false,
    next: Boolean = false,
): String {
    val locked = state.lockedString
    // The string whose reference tone sounds now: "Playing D3", in the player's note names (not announced: hushed).
    val playing = sounding?.takeIf { it in state.tuning.strings.indices }
    return when {
        playing != null -> stringResource(R.string.tuner_hint_playing, stringName(state, playing, speech))
        mode == TunerMode.CHROMATIC -> stringResource(R.string.tuner_hint_play_note)
        // Every string ticked off (the string tick-off): the guitar is tuned, a locked string too.
        allTuned -> stringResource(R.string.tuner_hint_all_in_tune)
        locked != null && speech != null -> stringResource(
            if (next) R.string.tuner_spoken_hint_next_string else R.string.tuner_spoken_hint_play_locked_string,
            speech.ordinal(state.tuning, locked),
            speech.note(state.tuning, state.notation, locked),
        )
        locked != null && next -> stringResource(R.string.tuner_hint_next_string, stringName(state, locked, null))
        locked != null -> stringResource(R.string.tuner_hint_play_locked_string, stringName(state, locked, null))
        else -> stringResource(R.string.tuner_hint_play_string)
    }
}

/** String [index] of [state]'s tuning named in the player's notation: "D3", or with [speech] as TalkBack says it ("D 3"). */
private fun stringName(state: TunerUiState.Listening, index: Int, speech: SpokenStrings?): String =
    speech?.note(state.tuning, state.notation, index) ?: state.notation.nameIn(state.tuning, state.tuning.strings[index])

/**
 * Whether [listening]'s locked string is one string by string went on to (Phase 98): these ticks are of its tuning, at
 * least one string is ticked off and the locked one isn't. Before the first string is in tune the hint stays "Play the
 * E2 string".
 */
private fun TunedStrings?.leadsTo(listening: TunerUiState.Listening): Boolean {
    val locked = listening.lockedString ?: return false
    return this != null && tuning == listening.tuning && mask != 0L && locked !in this
}

/**
 * How many strings of [detected]'s tuning are done, for TalkBack's "In tune" (Phase 98): "4 of 6 tuned". After the last,
 * "6 of 6 tuned", the line for every string in tune follows ("All strings in tune. Play."). The strings ticked off ([ticks], null while none is) and the one in tune now: its tick may
 * come a frame after the reading, and the count must be right the first time "In tune" is said.
 */
@Composable
private fun stringsDoneSpeech(detected: TunerUiState.Detected, ticks: TunedStrings?): String {
    val count = detected.tuning.stringCount
    val target = detected.targetString
    val done = (0 until count).count { string -> string == target || (ticks != null && ticks.tuning == detected.tuning && string in ticks) }
    return stringResource(R.string.tuner_spoken_strings_tuned, done, count)
}
