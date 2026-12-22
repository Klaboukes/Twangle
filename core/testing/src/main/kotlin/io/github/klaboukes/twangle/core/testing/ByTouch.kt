package io.github.klaboukes.twangle.core.testing

import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager

/**
 * A phone used by touch, for `LocalInputModeManager`: a test run starts in keyboard mode, and Android's own switch
 * (`Instrumentation.setInTouchMode`) reaches the window some time later, so a test that asks for it may start too soon.
 */
object ByTouch : InputModeManager {
    override val inputMode: InputMode = InputMode.Touch

    override fun requestInputMode(inputMode: InputMode): Boolean = inputMode == InputMode.Touch
}
