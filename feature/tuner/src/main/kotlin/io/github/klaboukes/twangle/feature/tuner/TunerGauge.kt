package io.github.klaboukes.twangle.feature.tuner

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.zIndex
import io.github.klaboukes.twangle.core.designsystem.musicText
import io.github.klaboukes.twangle.core.dsp.music.Notation
import io.github.klaboukes.twangle.core.dsp.music.Note
import io.github.klaboukes.twangle.core.dsp.music.Tuning
import io.github.klaboukes.twangle.core.settings.TunerMode
import io.github.klaboukes.twangle.feature.tuner.components.IntonationPanel
import io.github.klaboukes.twangle.feature.tuner.components.Lens
import io.github.klaboukes.twangle.feature.tuner.components.LensNote
import io.github.klaboukes.twangle.feature.tuner.components.Ruler
import io.github.klaboukes.twangle.feature.tuner.components.StrumPanel
import io.github.klaboukes.twangle.feature.tuner.components.rulerHeardMidi
import io.github.klaboukes.twangle.feature.tuner.components.rulerNames
import io.github.klaboukes.twangle.feature.tuner.components.rulerPosition
import io.github.klaboukes.twangle.feature.tuner.components.rulerRestMidi

/**
 * The tuner's gauge slot (Phase 91, from [TunerContent]): the lens ([Lens], 2.0 Phases 71 and 78) drawing
 * [look]'s look straight on the page, or a tool's panel in its place: the 12th-fret check's for a
 * [TunerUiState.IntonationCheck] (its × calls [onIntonationCheckChange] with false), else the strum check's
 * [strumPanel] while there is one (its × calls [onStrumCheckClose]). In focus mode on its side the lens draws the
 * [note] inside it ([LensNote], 2026-12-03).
 */
@Composable
internal fun TunerGauge(
    state: TunerUiState,
    strumPanel: TunerUiState.StrumCheck?,
    look: ReadingLook,
    onIntonationCheckChange: ((Boolean) -> Unit)?,
    onStrumCheckClose: (() -> Unit)?,
    note: LensNote? = null,
) {
    // The 12th-fret check takes the lens's place, at the old meter's shape.
    if (state is TunerUiState.IntonationCheck) {
        // The pegs below pick the string; the panel's one control is its ×, which ends the check.
        IntonationPanel(state, Modifier.zIndex(-1f), onClose = onIntonationCheckChange?.let { { it(false) } })
    } else if (strumPanel != null) {
        // The strum check takes the lens's place; its × closes it, as the 12th-fret check's does.
        StrumPanel(strumPanel, Modifier.zIndex(-1f), onClose = onStrumCheckClose)
    } else {
        Lens(
            look = look.look,
            cents = look.needleCents,
            precision = look.precision,
            inTune = (state as? TunerUiState.Detected)?.inTune == true,
            glow = look.glow,
            animationsOff = look.animationsOff,
            // A window wider than tall gets the lens's wide shape and its looks drawn wide.
            wide = LocalLensWide.current,
            // Drawn under its neighbours: its in-tune glow reaches past its box and fades out on the page.
            modifier = Modifier.zIndex(-1f).testTag(TunerTestTags.GAUGE),
            reception = look.reception,
            tone = look.tone,
            note = note,
        )
    }
}

/**
 * The ruler over the lens (2.0, Phase 71) as [shown] has it: it names the note. [large]: upright, the needle in
 * the room over the lens (2026-11-03); on its side and in focus mode the plain size. [edgeClear] keeps its ends
 * clear of what stands at the window's edges.
 */
@Composable
internal fun TunerRuler(shown: RulerShown, state: TunerUiState, look: ReadingLook, large: Boolean, edgeClear: Dp) {
    Ruler(
        pitch = look.rulerPitch,
        names = shown.names,
        rest = shown.rest,
        heard = shown.heard,
        cents = look.needleCents,
        inTune = (state as? TunerUiState.Detected)?.inTune == true,
        precision = look.precision,
        animationsOff = look.animationsOff,
        edgeClear = edgeClear,
        large = large,
        target = shown.target,
    )
}

/** The [ruler] over the [gauge], [gap] apart, or the gauge alone without one. */
@Composable
internal fun RulerOverGauge(ruler: (@Composable () -> Unit)?, gap: Dp, gauge: @Composable () -> Unit) {
    if (ruler == null) {
        gauge()
    } else {
        // Under its neighbours, as the lens is on its own: the lens's glow reaches past its box, behind them.
        Column(Modifier.zIndex(-1f), horizontalAlignment = Alignment.CenterHorizontally) {
            ruler()
            Spacer(Modifier.height(gap))
            gauge()
        }
    }
}

/**
 * What the ruler shows: its 12 [names], where it rests while quiet ([rest]), the [heard] note (null while quiet) and
 * the string's [target] (guitar mode with a reading; null in Any note and while quiet).
 */
internal class RulerShown(val names: List<String>, val rest: Int, val heard: Int?, val target: Int? = null)

/** The note the ruler last showed as heard, so it rests there once the string dies away (not state: nothing redraws for it). */
internal class LastHeardNote {
    var midi: Int? = null
}

/**
 * What the ruler shows for [state] ([RulerShown]): with a note, the heard note as the screen's text has the
 * reading; waiting for one, where it rests ([rulerRestMidi]: a locked string, the note [lastHeard], the
 * tuning's first string or A4). Null for every other state: the ruler shows only in the plain tuner.
 */
@Composable
internal fun rulerFor(state: TunerUiState, lastHeard: LastHeardNote): RulerShown? {
    val mode: TunerMode
    val tuning: Tuning
    val notation: Notation
    val locked: Int?
    when (state) {
        is TunerUiState.Detected -> {
            mode = state.mode
            tuning = state.tuning
            notation = state.notation
            locked = state.lockedString
        }
        is TunerUiState.Listening -> {
            mode = state.mode
            tuning = state.tuning
            notation = state.notation
            locked = state.lockedString
        }
        else -> return null
    }
    val guitar = mode == TunerMode.AUTO
    val names = remember(notation, tuning.spelling, guitar) { rulerNames(notation, tuning, guitar) }
    val heard = (state as? TunerUiState.Detected)?.let { rulerHeardMidi(rulerPosition(it.targetMidi, it.cents)) }
    if (heard != null) SideEffect { lastHeard.midi = heard }
    // The note the string should reach: guitar mode's target, a dot or an arrow on the ruler.
    val target = (state as? TunerUiState.Detected)?.takeIf { guitar && it.targetString != null }?.targetMidi
    return RulerShown(names, rest = heard ?: rulerRestMidi(mode, tuning, locked, lastHeard.midi), heard = heard, target = target)
}

/**
 * Focus mode's note (2026-12-03, the owner's pick F2 of docs/design/side-layout-preview.html: no ruler in focus mode,
 * the note big inside the meter): the reading's target (the string in guitar mode, the nearest note in Any note), the
 * needle's 0; while quiet, resting, the locked string or the note last shown ([lastTarget]); nothing before the first.
 */
@Composable
internal fun focusNoteFor(state: TunerUiState, lastTarget: LastHeardNote): LensNote? = when (state) {
    is TunerUiState.Detected -> {
        val midi = state.targetMidi
        SideEffect { lastTarget.midi = midi }
        LensNote(state.noteName, state.octave, resting = false)
    }
    is TunerUiState.Listening -> {
        val guitar = state.mode == TunerMode.AUTO
        val locked = state.lockedString?.takeIf { guitar }?.let { state.tuning.strings.getOrNull(it)?.midi }
        (locked ?: lastTarget.midi)?.let { midi ->
            val note = Note(midi)
            val spelling = if (guitar) state.tuning.spelling ?: state.notation.spelling else state.notation.spelling
            LensNote(state.notation.nameOf(note.pitchClass, spelling), note.octave, resting = true)
        }
    }
    else -> null
}

/**
 * Focus mode's [note] over the strobe, whose bands leave no room inside: big, centred in the ruler's place, its room
 * kept before the first note (nothing jumps when it comes). TalkBack skips it, as it skips the meter: the word speaks
 * the reading.
 */
@Composable
internal fun FocusNote(note: LensNote?) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val shown = note ?: LensNote("A", 4, resting = true)
        Text(
            text = buildAnnotatedString {
                append(musicText(shown.name))
                withStyle(SpanStyle(fontSize = FOCUS_OCTAVE_SIZE.em, baselineShift = BaselineShift(FOCUS_OCTAVE_DROP))) { append(shown.octave.toString()) }
            },
            style = MaterialTheme.typography.displayMedium.copy(fontWeight = FontWeight.ExtraBold),
            color = if (shown.resting) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            modifier = Modifier
                .alpha(if (note == null) 0f else 1f)
                .testTag(TunerTestTags.FOCUS_NOTE)
                .semantics { hideFromAccessibility() },
        )
    }
}

private const val FOCUS_OCTAVE_SIZE = 0.6f
private const val FOCUS_OCTAVE_DROP = -0.25f
