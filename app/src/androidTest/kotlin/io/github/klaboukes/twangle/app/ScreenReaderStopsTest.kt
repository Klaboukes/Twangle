package io.github.klaboukes.twangle.app

import android.Manifest
import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import io.github.klaboukes.twangle.app.navigation.Destination
import io.github.klaboukes.twangle.app.navigation.NavigationTestTags
import io.github.klaboukes.twangle.core.audio.FakeAudioRecorder
import io.github.klaboukes.twangle.core.audio.FakeDronePlayer
import io.github.klaboukes.twangle.core.audio.FakeMetronomePlayer
import io.github.klaboukes.twangle.core.audio.FakeTonePlayer
import io.github.klaboukes.twangle.core.dsp.eartraining.Exercise
import io.github.klaboukes.twangle.core.settings.PracticeTool
import io.github.klaboukes.twangle.feature.eartraining.EarTrainingTestTags
import io.github.klaboukes.twangle.feature.metronome.MetronomeTestTags
import io.github.klaboukes.twangle.feature.practice.PracticeTestTags
import io.github.klaboukes.twangle.feature.settings.SETTINGS_BACK_TAG
import io.github.klaboukes.twangle.feature.tuner.TunerTestTags
import io.github.klaboukes.twangle.feature.tuner.R as TunerR
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.Timeout

/**
 * Every stop TalkBack can land on has a name (Phase 94). A blind guitarist's review found an "Unlabeled" stop a
 * swipe back from the Settings gear: the tuner's word line sat in a tagged box of its own size with nothing to say,
 * and TalkBack landed on that box, not on the words inside it. This walks the accessibility tree that TalkBack reads
 * (the real app, through the same service connection) on every tab, in the instrument and tuning sheet, in every
 * Practice tool and in Settings, and
 * fails on either kind of nameless stop:
 * - a stop with nothing to say: a node TalkBack may focus (screen-reader focusable, clickable, long-clickable or
 *   focusable) with no text or description of its own or in the parts inside it that aren't stops themselves;
 * - a nameless twin: a node with nothing to say round exactly one stop of its own size, which a screen reader may
 *   take for a stop of its own (the word line's box, a tooltip's anchor round its button).
 *
 * And on a stop that says its name twice (Phase 99, *Said twice*): TalkBack says a stop's description, then the words
 * of every part inside it that is no stop of its own, so a spoken name with the words shown beside it was said twice
 * ("Tap the beat. Tap the beat", "C minor. Cm"). It walks the panels too: the metronome's options and speed trainer,
 * each Practice tool's panels, and each Ear training exercise with its menu and *What is asked*.
 *
 * And on a stop TalkBack makes by its own rule (the listen on the Galaxy S26, 2026-12-14, TalkBack 17.2): a part
 * straight inside something TalkBack can scroll (a scrolling panel or page, a slider) that has words to say and is no
 * list of its own is a stop too, though nothing marks it one. It said "Intervals" and "Played" (a group of tick boxes
 * named by its description), "Step. List. Bars. List" (a tagged column round the speed trainer's settings, its only
 * words the hidden labels inside it) and "Reference pitch (A4)" after the slider (the slider's description, which
 * Compose hands over as a part inside it). A plain text in a scrolling page is a stop on purpose and isn't counted.
 */
class ScreenReaderStopsTest {

    @get:Rule
    val rules: RuleChain = RuleChain
        .outerRule(Timeout.builder().withTimeout(TEST_TIMEOUT_SECONDS, TimeUnit.SECONDS).withLookingForStuckThread(true).build())
        .around(GrantPermissionRule.grant(Manifest.permission.RECORD_AUDIO))
        // Focus mode's full-screen tuner hides the bar the walk goes through.
        .around(FocusModeOffRule())
        .around(HighContrastPassRule())
        .around(QuietMicrophoneRule())

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val container = ApplicationProvider.getApplicationContext<TwangleApplication>().container

    /** Silent stand-ins: Ear training asks its first question aloud at once, and the drone and clicks stay quiet too. */
    @Before
    fun setUp() {
        container.testTonePlayer = FakeTonePlayer()
        container.testDronePlayer = FakeDronePlayer()
        container.testMetronomePlayer = FakeMetronomePlayer()
        container.testEarTrainingRecorder = FakeAudioRecorder.silence()
    }

    @After
    fun tearDown() {
        container.testTonePlayer = null
        container.testDronePlayer = null
        container.testMetronomePlayer = null
        container.testEarTrainingRecorder = null
    }

    private fun waitFor(tag: String) = checkNotNull(device.wait(Until.findObject(By.res(tag)), WAIT_MS)) { "$tag not shown" }

    /**
     * Taps [tag] through the shell: UI Automator's own tap waits for the app to go idle first, and the tuner's and the
     * pitch trail's lens draw on every frame while they hear the stand-in microphone's hiss (10 s a tap).
     */
    private fun tap(tag: String) {
        val at = waitFor(tag).visibleCenter
        device.executeShellCommand("input tap ${at.x} ${at.y}")
    }

    @Test
    fun everyStopHasANameSaidOnce() {
        val found = mutableListOf<String>()
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor(TunerTestTags.PICKER_CHIP)
            found += nameless("the tuner")

            // The instrument and tuning sheet (Phase 98: Material's drag handle in it was two stops in a row).
            // The sheet is a window of its own, without the app's test tags as ids: found by its title.
            val sheetTitle = By.text(ApplicationProvider.getApplicationContext<TwangleApplication>().getString(TunerR.string.tuner_picker_title))
            tap(TunerTestTags.PICKER_CHIP)
            checkNotNull(device.wait(Until.findObject(sheetTitle), WAIT_MS)) { "the instrument and tuning sheet not shown" }
            found += nameless("the instrument and tuning sheet")
            device.pressBack()
            device.wait(Until.gone(sheetTitle), WAIT_MS)

            tap(NavigationTestTags.tab(Destination.METRONOME))
            waitFor(MetronomeTestTags.RULER)
            found += nameless("the metronome")
            found += inPanel("the metronome's options", MetronomeTestTags.OPTIONS, MetronomeTestTags.OPTIONS_PANEL)
            // The speed trainer's settings, from its row in the options.
            tap(MetronomeTestTags.OPTIONS)
            waitFor(MetronomeTestTags.OPTIONS_PANEL)
            found += inPanel("the speed trainer", MetronomeTestTags.TRAINER_OPTION, MetronomeTestTags.TRAINER_PANEL)
            device.wait(Until.gone(By.res(MetronomeTestTags.OPTIONS_PANEL)), WAIT_MS)

            tap(NavigationTestTags.tab(Destination.PRACTICE))
            waitFor(PracticeTestTags.CARDS)
            found += nameless("Practice's cards")
            for (tool in PracticeTool.entries) {
                // A tool whose switch is off in this build has no card.
                if (!device.wait(Until.hasObject(By.res(PracticeTestTags.card(tool))), SHORT_WAIT_MS)) continue
                tap(PracticeTestTags.card(tool))
                waitFor(PracticeTestTags.BACK)
                val name = tool.name.lowercase()
                found += nameless(name)
                when (tool) {
                    PracticeTool.CHORDS -> found += inPanel("$name' name", PracticeTestTags.NAME_PICKER, PracticeTestTags.NAME_PANEL)
                    PracticeTool.SCALES -> {
                        found += inPanel("$name' name", PracticeTestTags.NAME_PICKER, PracticeTestTags.NAME_PANEL)
                        found += inPanel("$name' drone", PracticeTestTags.DRONE_SOUND, PracticeTestTags.DRONE_PANEL)
                    }
                    PracticeTool.CAPO -> found += inPanel("$name' shapes", PracticeTestTags.CAPO_SHAPES, PracticeTestTags.CAPO_SHAPES_PANEL)
                    PracticeTool.EAR_TRAINING -> for (exercise in Exercise.entries) {
                        // Each exercise from its menu (the last one stays picked), then its own screen and "What is asked".
                        tap(EarTrainingTestTags.EXERCISE)
                        tap(EarTrainingTestTags.exercise(exercise))
                        device.wait(Until.gone(By.res(EarTrainingTestTags.EXERCISE_PANEL)), WAIT_MS)
                        val exerciseName = "$name, ${exercise.name.lowercase()}"
                        found += nameless(exerciseName)
                        found += inPanel("$exerciseName, its menu", EarTrainingTestTags.EXERCISE, EarTrainingTestTags.EXERCISE_PANEL)
                        found += inPanel("$exerciseName, what is asked", EarTrainingTestTags.CHOICES, EarTrainingTestTags.CHOICES_PANEL)
                    }
                    PracticeTool.PITCH_TRAIL -> Unit
                }
                tap(PracticeTestTags.BACK)
                waitFor(PracticeTestTags.CARDS)
            }

            tap(NavigationTestTags.SETTINGS)
            waitFor(SETTINGS_BACK_TAG)
            // The bar fades out under Settings: its tabs, their names faded already, are no stops by then.
            device.wait(Until.gone(By.res(NavigationTestTags.BAR)), WAIT_MS)
            found += nameless("Settings")
        }
        if (found.isNotEmpty()) fail("TalkBack stops with no name, said twice or of TalkBack's own making:\n" + found.joinToString("\n"))
    }

    /** The findings in the panel [opener] opens ([panel] its tag; [screen] names it in the message), closed again with Back after. */
    private fun inPanel(screen: String, opener: String, panel: String): List<String> {
        tap(opener)
        waitFor(panel)
        val found = nameless(screen)
        device.pressBack()
        device.wait(Until.gone(By.res(panel)), WAIT_MS)
        return found
    }

    /** The nameless stops on the screen shown now ([screen] names it in the message), once it has settled. */
    private fun nameless(screen: String): List<String> {
        // Not waitForIdle: the tuner's and the pitch trail's lens draw on every frame while they hear the hiss.
        SystemClock.sleep(SETTLE_MS)
        val first = findings(screen)
        if (first.isEmpty()) return first
        // Read once more a moment later: on the Galaxy S26 a panel's first rows sometimes had no names yet 0.7 s after
        // it opened (2026-12-14, on main too), while TalkBack, there with the panel open, heard every row named.
        SystemClock.sleep(SETTLE_MS)
        // Android keeps the parts read before and hands them out again, still without the names that came later (seen on
        // the Xiaomi, 2026-12-22: 1 nameless read again as 1, and 0 with these dropped). Setting the service's info drops them.
        instrumentation.uiAutomation.serviceInfo = instrumentation.uiAutomation.serviceInfo
        return findings(screen)
    }

    private fun findings(screen: String): List<String> {
        val root = checkNotNull(instrumentation.uiAutomation.rootInActiveWindow) { "no window on $screen" }
        val found = mutableListOf<String>()
        check(root, screen, found)
        return found
    }

    private fun check(node: AccessibilityNodeInfo, screen: String, found: MutableList<String>) {
        if (!node.isVisibleToUser) return
        if (isStop(node)) {
            val parts = mutableListOf<Part>()
            spokenParts(node, parts, root = true)
            if (saidTwice(parts)) found += "$screen: ${describe(node)} says " + parts.joinToString(". ") { "\"${it.words}\"" }
        }
        if (!hasName(node)) {
            val stops = stopsInside(node)
            when {
                isStop(node) && stops.isEmpty() -> found += "$screen: ${describe(node)} has nothing to say"
                stops.size == 1 && sameBounds(node, stops[0]) -> found += "$screen: ${describe(node)} is a nameless twin round ${describe(stops[0])}"
            }
        }
        talkBacksOwnStop(node)?.let { found += "$screen: ${describe(node)} $it" }
        for (i in 0 until node.childCount) node.getChild(i)?.let { check(it, screen, found) }
    }

    /**
     * What is wrong with [node] if TalkBack makes it a stop of its own (see the class): no stop itself and no list, straight
     * inside a part TalkBack can scroll, and either inside a stop (a slider's description) or a group whose words are its
     * own name or hidden ones; null if TalkBack leaves it alone.
     */
    private fun talkBacksOwnStop(node: AccessibilityNodeInfo): String? {
        val parent = node.parent ?: return null
        if (isStop(node) || node.collectionInfo != null || !scrolls(parent)) return null
        val ownWords = !node.text.isNullOrBlank() || !node.contentDescription.isNullOrBlank()
        return when {
            ownWords && isStop(parent) -> "is said as a stop of its own beside ${describe(parent)}"
            node.childCount > 0 && ownWords -> "is a group TalkBack lands on to say only its name"
            node.childCount > 0 && hasHiddenWords(node) -> "is a group TalkBack lands on to say the hidden words inside it"
            else -> null
        }
    }

    /** Whether TalkBack takes [node] for something it can scroll, whose parts it lands on: a scrolling page or panel, a slider. */
    private fun scrolls(node: AccessibilityNodeInfo): Boolean =
        node.isScrollable || node.className?.toString()?.endsWith("ScrollView") == true

    /** Whether a part inside [node] that is no stop has words but is hidden from TalkBack (`shownNotSaid`, a panel's label). */
    private fun hasHiddenWords(node: AccessibilityNodeInfo): Boolean {
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            if (isStop(child)) continue
            if (!child.isVisibleToUser && (!child.text.isNullOrBlank() || !child.contentDescription.isNullOrBlank())) return true
            if (hasHiddenWords(child)) return true
        }
        return false
    }

    /** Whether TalkBack may land on [node]. */
    private fun isStop(node: AccessibilityNodeInfo): Boolean =
        node.isVisibleToUser && (node.isScreenReaderFocusable || node.isClickable || node.isLongClickable || node.isFocusable)

    /** Whether [node] has something to say: a text or description of its own or in a part inside it that isn't a stop. */
    private fun hasName(node: AccessibilityNodeInfo): Boolean {
        if (!node.text.isNullOrBlank() || !node.contentDescription.isNullOrBlank()) return true
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            if (child.isVisibleToUser && !isStop(child) && hasName(child)) return true
        }
        return false
    }

    /** One thing TalkBack says of a stop: [words], from a description given in code ([described]) or a text shown. */
    private data class Part(val words: String, val described: Boolean)

    /**
     * What TalkBack says of a stop, in order: the stop's description (else its text), then the same for each part inside
     * it that isn't a stop of its own (heard on the Xiaomi, 2026-12-13: "Tap the beat. Tap the beat", the button's
     * description and the word on it).
     */
    private fun spokenParts(node: AccessibilityNodeInfo, parts: MutableList<Part>, root: Boolean) {
        if (!node.isVisibleToUser || (!root && isStop(node))) return
        val description = node.contentDescription?.toString()?.takeIf { it.isNotBlank() }
        val text = node.text?.toString()?.takeIf { it.isNotBlank() }
        when {
            description != null -> parts += Part(description, described = true)
            text != null -> parts += Part(text, described = false)
        }
        for (i in 0 until node.childCount) node.getChild(i)?.let { spokenParts(it, parts, root = false) }
    }

    /**
     * Whether a stop saying [parts] says its name twice: a name given in code (a description) with words shown beside it,
     * which say the same in other words where they don't repeat it ("Two-four time. 2/4", "C minor. Cm"), or the same
     * words twice.
     */
    private fun saidTwice(parts: List<Part>): Boolean {
        if (parts.size < 2) return false
        if (parts.any { it.described }) return true
        val words = parts.map { part -> part.words.lowercase().filter { it.isLetterOrDigit() } }
        return words.size != words.toSet().size
    }

    /** The stops inside [node], not counting those inside another stop. */
    private fun stopsInside(node: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val stops = mutableListOf<AccessibilityNodeInfo>()
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            if (!child.isVisibleToUser) continue
            if (isStop(child)) stops += child else stops += stopsInside(child)
        }
        return stops
    }

    private fun bounds(node: AccessibilityNodeInfo) = Rect().also { node.getBoundsInScreen(it) }

    /** Whether [a] and [b] cover the same place, give or take a pixel's rounding. */
    private fun sameBounds(a: AccessibilityNodeInfo, b: AccessibilityNodeInfo): Boolean {
        val one = bounds(a)
        val other = bounds(b)
        return abs(one.left - other.left) <= SAME_PX && abs(one.top - other.top) <= SAME_PX &&
            abs(one.right - other.right) <= SAME_PX && abs(one.bottom - other.bottom) <= SAME_PX
    }

    private fun describe(node: AccessibilityNodeInfo): String {
        val id = node.viewIdResourceName?.substringAfterLast('/')
        val name = node.contentDescription ?: node.text
        return "${node.className?.toString()?.substringAfterLast('.')}" +
            (id?.let { " #$it" } ?: "") + (name?.let { " \"$it\"" } ?: "") + " at ${bounds(node).toShortString()}"
    }

    private companion object {
        const val TEST_TIMEOUT_SECONDS = 180L
        const val WAIT_MS = 5_000L
        const val SHORT_WAIT_MS = 1_000L
        const val SAME_PX = 2

        /** Long enough for a screen just opened to have laid itself out and named its parts. */
        const val SETTLE_MS = 700L
    }
}
