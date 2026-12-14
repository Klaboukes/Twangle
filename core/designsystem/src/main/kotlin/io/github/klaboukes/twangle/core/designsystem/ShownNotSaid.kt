package io.github.klaboukes.twangle.core.designsystem

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics

/**
 * Words shown on a control that TalkBack hears by a spoken name of its own (Phase 99, *Said twice*; docs/architecture/
 * ui.md *Accessibility*, *Said once*): hidden from TalkBack, which otherwise says the control's name and then the words
 * on it ("Tap the beat. Tap the beat", "C minor. Cm", "Locked. E 2. E2"), a second or more of speech a stop. The name
 * says them already, in the clearer form. The text stays in the semantics tree, so the tests still find it by its words.
 *
 * Goes on each text itself, not on a box round them: Compose hides only the node it is set on (`isHidden` reads the
 * node's own semantics), and TalkBack reads every text inside a stop that is no stop of its own.
 */
fun Modifier.shownNotSaid(): Modifier = semantics { hideFromAccessibility() }
