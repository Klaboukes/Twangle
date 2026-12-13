# Twangle — Architecture

Twangle is a chromatic and guitar-string tuner for Android. It listens to the microphone, finds the fundamental frequency of the note being played, and shows how far that note is from the target pitch, in cents.

The design is split into this overview and topic files in [docs/architecture/](docs/architecture/), each small enough to read whole. They hold the design decisions, the numbers that define behaviour and the reasons behind them. The code is the source of truth for everything else (exact geometry, colours, test lists). **Before a change, read the Contents below and the topic files the change touches.** When a decision changes, update the matching section in the same change. Superseded designs go to [history.md](docs/architecture/history.md) (with the reason they changed), finished work to [ROADMAP-ARCHIVE.md](ROADMAP-ARCHIVE.md), the rest to git.

## Contents
The section numbers (§1–§9) are kept, so older references such as "ARCHITECTURE.md §6, *Languages*" still lead to the right file.

In this file:
1. [Tech stack](#1-tech-stack): [name, app ID and icon](#name-app-id-and-icon) · [rejected alternatives](#rejected-alternatives)
2. [Module structure](#2-module-structure)
7. [Package layout](#7-package-layout-per-module)
9. [Privacy](#9-privacy)

Topic files:
- §3 Signal pipeline:
  - **[Signal pipeline](docs/architecture/signal-pipeline.md)**: Pipeline · One frame chain · Key numbers (the accuracy measured, *in tune*) · Other sample rates · Frame assembly · Low notes · Signal gate · Sustain check (ticks and clicks) · Noise floor, SNR and clarity · Reception · Tips · Pitch detection (YIN) · The fundamental leads · Smoothing · Edge cases (measured, EdgeCaseTest; against a strobe tuner) · Accuracy audit (2026-12-06: the theoretical limit, the yardstick checked, the fundamental against the string's own series, the phone's clock)
  - **[Notes, tunings and audio](docs/architecture/notes-and-audio.md)**: Note math · Tunings · Instruments · Chord shapes and scales · Capo · Ear training questions · Intonation check · Strobe model · Pitch history · Audio source selection · Audio capture · Reference tone · Drone
  - **[Strum check and metronome](docs/architecture/strum-and-metronome.md)**: Strum check (polyphonic) · Chord naming · The strum check's button · Metronome · Tempo from music
- §4 **[Threading and performance](docs/architecture/performance.md)**: Threads and the main thread · Measured on the Galaxy S26 · Low-note window on the Xiaomi 12X · Watch CPU and the native detector · Meter looks · Baseline Profile · Release build: shrinking and signing
- §5 **[Lifecycle, permissions and settings](docs/architecture/lifecycle.md)**: Microphone, permission and lifetime · Settings · Saved settings · Custom tunings
- §6 UI:
  - **[UI basics](docs/architecture/ui.md)**: UI state model · Navigation bar · Landscape and wide screens · Accessibility
  - **[Tuner screen](docs/architecture/ui-tuner.md)**: Tuner screen · Vibration guide · Sound guide · The strum check · 12th-fret check view · Lens · Under the lens
  - **[Meter, wave and styles](docs/architecture/ui-meter-and-styles.md)**: Meter · Meter art language · Strobe · Visual styles
  - **[Metronome, widget and watch](docs/architecture/ui-other-screens.md)**: Metronome screen · Practice tab · Home-screen widget · Watch app (Wear OS)
  - **[Languages](docs/architecture/languages.md)**: Languages and registers · One language list · Day and night · In-app language (Settings → Language) · Per-app language (Android 13+) · Formatting · Right to left (Arabic) · Guard · Adding a language
  - **[Translation glossary](docs/architecture/glossary.md)**: the app's words for its recurring terms, per language
- §8 **[Testing strategy](docs/architecture/testing.md)**: Test layers · Fast UI tests · Any phone · Every screen light and dark · Every language · Quick and thorough UI runs · Real recordings (the real guitar's takes, the strobe yardstick, the in-tune window)
- **[Website](docs/architecture/website.md)** (klaboukes.github.io, Phase 54): Where it lives · Pages and the frame · Nothing from another site · Languages · Pictures · Publishing
- **[The 2.0 plan](docs/architecture/v2-plan.md)** (on the `v2` branch only, Phases 66–76): Modules: kept, changed, gone · The lens · Settings from 1.1 · The two tools · Order and size · Tests
- **[History](docs/architecture/history.md)**: Overview · Threading and performance · Lifecycle, permissions and settings · UI basics · Tuner screen · Meter, wave and styles · Metronome, widget and watch · Strum check and metronome · Languages · Testing

## 1. Tech stack

| Concern | Choice | Why |
|---|---|---|
| Language | **Kotlin 2.x** | First-class Android language, null safety, coroutines. |
| UI | **Jetpack Compose + Material 3** | A screen that redraws ~30–60×/s from one state object; custom drawing with `Canvas`. |
| Audio capture | **`android.media.AudioRecord`** (PCM float, mono) | Raw samples, no dependencies. A tuner tolerates ~50–100 ms latency, so Oboe/AAudio isn't needed. |
| Pitch detection | **YIN in pure Kotlin** (`:core:dsp`) | Sub-cent accuracy on synthetic monophonic signals, resistant to octave errors, unit-testable on the JVM. On a real string its reading is led by the fundamental's own frequency once the note rings (`FundamentalLead`, Phase 97), measured against a simulated strobe tuner ([Signal pipeline](docs/architecture/signal-pipeline.md), *Key numbers*). |
| Async | **Coroutines + Flow / StateFlow** | Audio frames → pitch → UI state is a stream. |
| State holder | **AndroidX ViewModel** | Survives configuration changes and owns the pipeline's lifetime. |
| DI | **Manual (`AppContainer`)** | The graph is tiny; Hilt would cost build time. Revisit if it grows. |
| Persistence | **DataStore (Preferences)** (`:core:settings`) | Saved settings (see [Lifecycle](docs/architecture/lifecycle.md)). |
| Ratings | **Google Play In-App Review** (`com.google.android.play:review`, `:app` only) | Google's own rating window, asked for once at a good moment (Phase 50); adds no permission. Not open source, so the free build for F-Droid (`-Ptwangle.foss=true`) leaves it out (see [Lifecycle](docs/architecture/lifecycle.md), *Google's rating window*). |
| Build | **Gradle 9 + AGP 9 (built-in Kotlin), Kotlin DSL + version catalog** | Versions live only in `gradle/libs.versions.toml`. compileSdk, minSdk, targetSdk and the JVM toolchain are set once for every module in the root `build.gradle.kts` (Phase 91); a module sets only a minSdk of its own (`:wear` 30, `:baselineprofile` 28). |
| Testing | JUnit 4, kotlinx-coroutines-test, Compose UI test | DSP checked with synthesized signals and, against a simulated strobe tuner, with 30 recordings of a real guitar (see [Testing strategy](docs/architecture/testing.md)). |
| CI | **GitHub Actions** (`.github/workflows/android.yml`) | test + lint + assembleDebug + unsigned assembleRelease/bundleRelease in one Gradle call, then the free F-Droid build's release, once a night on `main` (03:00 UTC, skipped when only documentation, scripts or the website changed) and by hand, and on pull requests from other people's forks (since 2026-11-12, when the code went public); Dependabot proposes the pinned actions' updates monthly; every change is checked locally first, so per-PR and per-merge runs only duplicated it, and per-merge runs used up the free plan's minutes in a week (2026-10-16). No APK upload: nobody downloaded it, and it filled the free plan's artifact storage (2026-10-16). |
| Min / target SDK | **26** (Android 8.0) / 37 | `ENCODING_PCM_FLOAT` and `UNPROCESSED` work from API 24+ (16-bit recording where a phone refuses float); 26 covers ~97 % of devices and needs no PNG icon fallbacks. |

### Name, app ID and icon
- **Name:** Twangle (InTune until October 2026, which clashed with Microsoft Intune). Names with "free" in them are out: Google Play bans price words in titles.
- **App ID:** `io.github.klaboukes.twangle`; packages and module namespaces live under it.
- **Launcher icon (2.0, Phase 79):** *Harmonics*: one moment of a plucked string's first three harmonics, the whole string's swing in amber, its halves in blue, its thirds in green (Ink's far-off, accent and in-tune colours), with no string line, on Ink dark (`#0E1116`). The halves are half as tall as the whole and the thirds a third, so neither ever rises above the whole's arch (|sin nx| ≤ n sin x). The owner's pick on 2026-11-04 after eight rounds, its colours refined in two more on 2026-11-05 (`docs/design/logo-v2-preview/`: colours only, objects, abstract marks, then refinements of *Harmonics*, *One moment* and *Colour only*). In the mock-up the colours are see-through and add up like light, each overlap then made more colourful and a little deeper (round 10's *Richer overlaps*, 2026-11-05: added up alone, the overlaps above the string came out nearly white and the halves and the thirds were hard to tell apart in a small icon; solid colours or gaps lost what the owner liked, an overlap with a colour of its own); three overlaps then got colours of their own, since their added-up ones hardly showed in a small icon (owner, 2026-11-05, `OVERLAP_COLOURS`: the whole and the halves in the light mint all three added up to, all three in a stronger pink `#F48FB1`, the halves and the thirds under the string a paler cyan `#A6FAFF`); a vector drawable can't blend, so `scripts/launcher-icon.py` works out each overlap's colour on the tile and writes flat shapes, the ones that overlap more painted later so no seam shows where two colours meet: `res/drawable/ic_launcher_foreground.xml` (on `@color/ic_launcher_background`), `ic_launcher_monochrome.xml` (the themed icon: the three harmonics in one colour at three strengths) and the watch's white `ic_twangle_mark.xml` (tile, watch-face shortcut), in `:app` and `:wear` alike (the watch's circle is a lighter slate, `#262D38`, so it shows on the app list's black). Change the script, not the files. The string runs nearly the canvas's width (17 to 91 of 108 units); the launcher icon and the themed icon draw it at three quarters of that about the centre (`MARK_SCALE`, owner, 2026-11-05), so the whole mark sits inside the 66-unit safe zone with room around it, as other apps' symbols have: at full width its ends ran to the edge of the watch's round icon and a round launcher cut them off. The opening screen keeps it at full width, its ends meeting the circle as the string swings.
- **The icon beside the name (Phase 79):** Twangle's name is shown as the launcher icon (its dark tile with round corners, the harmonics on it) and the word "Twangle" beside it, never mirrored or reversed in right-to-left languages (`TwangleName`, `:core:designsystem`). The owner's pick of 2026-11-05 after a branding review (the mark and the name apart): the name ringing before it squashed the harmonics flat and faint behind the letters, so the banner's logo no longer looked like the home screen's ([history](docs/architecture/history.md)). Sized by the word's capitals: the icon two and a half of them tall, its middle level with theirs, half a capital between them; on Ink dark the tile is the page's own colour and the mark stands alone, on light it reads as the app icon. The word is Comfortaa Bold with its letters 0.06 em apart (the owner's pick of two rounds, `docs/design/logo-v2-preview/wordmark.html`), traced into a vector drawable cropped to the letters by `scripts/wordmark.py` (fontTools, from the font kept with its licence in `scripts/fonts/comfortaa/`), so the app carries no font file: a drawing made with an OFL font is the app's own and needs no credit. The icon is `twangle_icon_plucked.xml`, written by `scripts/launcher-icon.py` with the opening screen's animation (the same groups and timing, the tile added and the whole cropped to it), played through Compose's animated vectors (`animation-graphics`). It heads the About page over the version, the icon plucked as the page opens and again at a tap (`plucked = true`; the word stays still; at rest with Android's *Remove animations* on), the store banner over its line (at rest), and every website page's top bar (`website/twangle-icon.svg` from `scripts/launcher-icon.py` and `website/twangle-name.svg` from `scripts/wordmark.py`: the icon plucked by CSS keyframes when the page opens and again when the pointer comes onto the name or it is tapped, never cut short by leaving, as the site runs no script; at rest for a visitor who asks for reduced motion; on the site from 2.0, as the website follows `main`). The opening screen shows no name: the launcher has just shown it under the icon, and Android 12's branding picture is advised against.
- **Opening screen:** `androidx.core:core-splashscreen` (`installSplashScreen()`, theme `Theme.Twangle.Starting`), so Android 8–11 look like 12+: the icon on its dark tile on Ink light's `#F6F7F9` (light), or on Ink dark with no tile (dark, `values-night`: the tile was the screen's own colour and never showed, and without one Android draws the icon a fifth larger, 192 dp across instead of 160 dp; owner, 2026-11-05). It follows the phone's dark mode, because the app's theme setting isn't read yet, and stays up until the settings are read and the first frame is composed (`setKeepOnScreenCondition`). On Android 12 and up the icon plays its opening animation (Phase 79, `ic_opening_animated.xml`, written by `scripts/launcher-icon.py` with `@integer/opening_animation_ms`, 1300 ms): the string rests flat for 300 ms (`PHONE_HOLD_MS`: the Xiaomi 12X zooms and fades the app's window in for about 0.2 s, and before the rest a fifth of the swing was gone under it, 2026-11-11), then is plucked, each harmonic swinging at its own speed the whole second and all three arriving in the icon's pose together at its very end, with no jolt and never past it (`PHASES`: the whole rises in over a quarter turn of its sine, the halves swing 1¼ turns, the thirds 1¾ from half a turn, so they first swing about 8 units under the string; owner, 2026-11-11, after the whole and the thirds settled early, their last peak landing mid-swing, the halves late, and the thirds' one swing under the string only grazed it, hovering there halfway; the study page that compared them was temporary), every overlap in the icon's own colour throughout. Each set of overlapping harmonics is nested groups hinged on the string, the outer ones clipped to their harmonic's shape and the innermost holding the last one's shape in the set's colour, each group's height animated so the nested scales multiply to each harmonic's own swing; painted singles, then pairs, then all three, as the icon's regions are. (On 2026-11-05 the owner asked, in turn, for more time to settle and less stillness at the end, which took it from a 600 ms swing and a 200 ms fade of the colours on a still icon to 1000 ms; for calmer, which halved the swings, picked from `docs/design/logo-v2-preview/opening.html`; and for the overlaps' colours throughout, where the harmonics had swung see-through the plain way under the icon's colours fading in at the end.) While they swing the harmonics are see-through the plain way, not added up like light, which can't be told apart in motion. The screen then fades into the app in 200 ms (`fadeOutOnceStill`), waiting for the animation if the app is ready sooner, so a fast start never cuts the string off mid-swing; at most 1300 ms after the screen appeared, and only on a start that would have been quicker. The opening's mark is drawn at 94 % (`OPENING_SCALE`): Android shows only a circle of the icon, 72 of its 108 units across, and at full size the string's ends reached a unit past it and were cut off square, worst on the left, where the shapes leave the string both up and down (owner, 2026-11-11). What stillness remains is the app getting ready: on the Xiaomi 12X about 0.3 s in a release build, about 1.5 s in a debug build, which draws its first screen far more slowly. Android 8–11 show the animated icon's resting state, which is the icon. The watch app's opening screen (`Theme.Twangle.Watch.Starting`, core-splashscreen) shows the launcher icon itself, still and 48 dp across, on black (`splash_icon.xml`, a layer-list round `@mipmap/ic_launcher` sized by `@dimen/splash_screen_icon_size`, as Google's Wear OS splash screen guide does it), then fades into the tuner in 200 ms (`fadeOut`) as soon as the app is ready. Google's Wear OS quality rule WO-V15 asks for exactly that: "a 48x48dp app icon on a black background" that "must match the app launcher icon"; Google turned the watch app down for it on 2026-11-20 ("Missing app icon in splash screen"), when it still played the phone's plucked opening, which begins as a flat string (*history.md*). A debug build then stays still for seconds (the debug watch app's first screen took about 5 s to start on the watch, 152 frames skipped); a release build should start much sooner, as on the phone, but that is not yet measured on the watch.

### Rejected alternatives
- **Flutter / React Native:** microphone DSP through platform channels adds latency and complexity for a single-platform app.
- **C++/Oboe via NDK:** lower latency a tuner doesn't need. `PitchDetector` is an interface, so a native version could replace the Kotlin one. Phase 21 measured whether anything asks for it and decided no (2026-10-15): the Kotlin chain takes at most 13 % of a little core on a watch-like CPU, 3.5 % of a phone's big core with the low-note window, and strum check about 3 % ([Threading and performance](docs/architecture/performance.md), *Watch CPU and the native detector*).
- **FFT peak picking:** fooled by strong harmonics (low E often has a weaker fundamental than its 2nd harmonic) and coarse at low frequencies. Time-domain YIN handles both.

## 2. Module structure

```
:app               Android application: Activity, Application, AppContainer (DI), navigation bar and screen switching,
                   home-screen widget
:wear              Wear OS application (same app ID): the watch tuner, with its own mic and its own small UI
:feature:tuner     Tuner screen: Compose UI, TunerViewModel, UI state, meter frame
:feature:settings  Settings and About screens, SettingsViewModel
:feature:metronome Metronome screen: Compose UI, MetronomeViewModel
:feature:practice  Practice tab (Phase 32, behind its switch): the cards (Phase 69), Chords and Scales (charts, the neck, the
                   drone button), the Capo helper
:feature:eartraining Ear training (Phase 55, a Practice tool behind its switch): Play it back, Intervals, Chord type;
                   EarTrainingViewModel, the screen, the choices panel; the one Practice tool that listens
:core:audio        Microphone capture (AudioRecord → Flow<FloatArray>), reference tones, metronome clicks and the drone
                   (AudioTrack)
:core:settings     Saved user settings: SettingsRepository backed by DataStore
:core:designsystem The one look (Ink): TwangleTheme, palettes, fonts, background, the meter
:core:dsp          Pure Kotlin/JVM (NO Android deps): pitch detection, levels, note math, tunings, smoothing,
                   strum check, chord naming, chord/scale/capo charts, string synthesis (the reference tone in
                   each instrument's voice), the drone's synthesis, metronome click track and tempo
:core:testing      UI test helpers only (androidTestImplementation): shared-activity Compose rule and runner, @Thorough,
                   @EveryLanguage, assertWhollyShown, PhoneScreen
:baselineprofile   Android test module: Baseline Profile generator, startup and meter-frame benchmarks
```

Dependencies ("→" = depends on):

```
:app               → every module below (it wires them together)
:wear              → :core:audio, :core:dsp (nothing else: no settings, no design system, no :feature module;
                     only its JVM tests see :core:designsystem, to check the copied colours)
:feature:tuner     → :core:audio, :core:settings, :core:designsystem, :core:dsp
:feature:settings  → :core:settings, :core:designsystem (and through them :core:dsp)
:feature:metronome → :core:audio, :core:settings, :core:designsystem, :core:dsp
:feature:practice  → :core:audio (only DronePlayer, playback: no microphone), :core:settings, :core:designsystem, :core:dsp
:feature:eartraining → :core:audio (TonePlayer, MicPermissionRules; the microphone through PitchListener, which :app
                     backs with the tuner's PitchPipeline), :core:settings, :core:designsystem, :core:dsp
:core:designsystem → :core:settings (ThemeMode), :core:dsp (StrobeMotion, for the lens's strobe; PitchHistory, for its trail)
:core:settings     → :core:dsp
:core:audio        → :core:dsp (api: StringSynth makes the reference tone's samples, ClickTrack the metronome's,
                     DroneSynth the drone's;
                     TonePlayer's StringVoice, MetronomePlayer's beats and meters and DronePlayer's sounds
                     are :core:dsp types)
:core:dsp          → no other module
:core:testing      → no other module; used by the UI tests of the :feature modules
:baselineprofile   → drives :app on a device (targetProjectPath); nothing depends on it
```

Rules:
- `:core:dsp` is a plain `kotlin("jvm")` module and never imports `android.*`, so the most important code stays fast to test and portable.
- `:core:audio` knows Android audio, nothing about notes or UI (a tone is asked for in Hz). `:core:settings` knows how settings are saved, nothing about audio or UI.
- `:core:designsystem` holds everything both screens draw with (including the meter art, so the lens's Meter cards in Settings (Phase 72) can draw exactly what the tuner draws), and nothing about audio.
- `:feature:*` modules never depend on each other, and `:wear` uses none of them. Only `:app` wires implementations together (`AppContainer`) and switches screens (`MainActivity`).
- `:baselineprofile` runs only on demand with a phone connected ([Threading and performance](docs/architecture/performance.md)). CI never runs it.

## 7. Package layout (per module)

```
core/dsp/src/main/kotlin/io/github/klaboukes/twangle/core/dsp/
    pitch/      PitchDetector (interface), PitchResult, YinPitchDetector, UpsamplingPitchDetector,
                AnalysisSettings, PitchRange, PitchChain (the frame chain every listener shares),
                FundamentalLead (the fundamental leads the reading once a note rings),
                LowPassFilter, SignalGate, SustainCheck, FftDifference,
                Fft, Clarity
    level/      NoiseFloorTracker, ReceptionTracker
    music/      Note, NoteMapper, Tuning (+ Tunings presets), Instrument (+ Instruments), Notation, KeySpelling,
                LoweredTunings (any tuning lowered by up to 2½ steps)
    smoothing/  PitchSmoother, MedianFilter, ExponentialSmoother, InTuneDetector, InTuneTickRule (the in-tune tap, phone and watch)
    guide/      VibrationGuide (+ GuideCue, GuidePulse, GuideTiming: the phone's and the watch's): the vibration guide's taps from the tuner's cue and cents (Phase 85), the sound guide's too;
                GuideSounds: the sound guide's steps and in-tune bell (Phase 94)
    strobe/     StrobeMotion
    trail/      PitchHistory (the pitch trail's last seconds of readings)
    synth/      StringSynth, StringVoice (+ BodyMode, StringVoices): the reference tone in each instrument's voice
                (PluckSynth, the tests' ideal plucked string, is in testFixtures)
    drone/      DroneSynth, DroneSound, DroneEngines, PartialBank (the drone under Scales)
    metronome/  ClickTrack (+ BeatListener), ClickSounds (+ ClickSound, ClickRecipes, PercussionSynth, Resampler), Meter (+ BeatAccent), TapTempo (+ TempoMarking),
                TempoDetector (+ TempoStatus), OnsetTempoDetector (tempo from music)
    strum/      StrumDetector (+ PartialFit), StrumResult, StrumListener, StrumVerdict, StrumInstruments (strum check)
    chord/      ChordDetector, ChordResult, ChordNamer, ChordSettler, Chord, ChordQuality, ChordSpelling,
                ChordInstruments (chord naming from a strum);
                ChordShapeFinder, ChordShape, Barre (finger shapes for the chord charts)
    scale/      Scale, ScaleType, ScaleFinder, FretNote (scales on the neck)
    capo/       Capo, CapoPlan, SongKey (the capo helper's maths: fret for a key and shapes, what shapes sound)
    eartraining/ EarTrainingVisit (+ Tally), QuestionSource, NoteQuestions, IntervalQuestions, ChordTypeQuestions,
                NoteChoice, Interval, IntervalDirection, NoteMatch (Ear training's seeded questions and answer checks)
    intonation/ Intonation (+ IntonationResult, IntonationVerdict), SettledPitch, SaddleMove: 12th fret against the
                open string
    buffer/     FrameAssembler
    awake/      ScreenAwakeRule (+ ScreenAwakePhase): Keep screen on's quiet timer, for the phone's tuner and the watch's
    speech/     SpokenReadingThrottle (TalkBack's pacing of a live reading), SpokenSide and SpokenReadingKey (a reading's key: note, flat/sharp/in tune, said once),
                NoteNameSpeech (+ LetterNames, noteNameSpeech): note names as said, phone and watch
core/dsp/src/testFixtures/…/core/dsp/testsignals/
                TestSignals (sine, saw, square, weak fundamental, pluck, noise, hum, mix, band-limit)
core/dsp/src/testFixtures/…/core/dsp/recordings/
                WavFile (the recorded plucks' reader), SimulatedStrobe (a strobe tuner's view of a recording: the accuracy yardstick, Phase 97)

core/audio/src/main/kotlin/io/github/klaboukes/twangle/core/audio/
    AudioRecorder (interface), AndroidAudioRecorder, AudioConfig, AudioRecorderException,
    AudioSourceSelector (+ AudioInput), SampleRateSelector, InputDeviceSelector,
    ChunkReader (+ MicInput: busy, silenced and stuck mics), MicOpener (openFirst: format, rate and input fallback),
    FallbackReader (+ SkippedInputs: a silent input gives way), SpeechEffects (+ SpeechEffectsOff), AndroidSpeechEffects,
    SampleFormat (+ Pcm16Reads: 16-bit recording as floats),
    BlockingTransfer (transferFully: read/write loops that fail instead of spinning), MicPermissionRules,
    TonePlayer (interface), AndroidTonePlayer, MetronomePlayer (interface, + MetronomeBeat),
    AndroidMetronomePlayer, DronePlayer (interface), AndroidDronePlayer, GuideSoundPlayer (interface), AndroidGuideSoundPlayer,
    AudioOutput (shared AudioTrack helpers), PlayerSessions (the tone's, the drone's and the sound guide's requests, session, padding and focus)
core/audio/src/testFixtures/…/core/audio/   FakeAudioRecorder, FakeTonePlayer, FakeMetronomePlayer, FakeDronePlayer, FakeGuideSoundPlayer

core/settings/src/main/kotlin/io/github/klaboukes/twangle/core/settings/
    AppSettings (+ TunerMode, InTunePrecision, ThemeMode, LensLook, …),
    SettingsRepository (interface), DataStoreSettingsRepository, CustomTuning, ToolSwitches (music tools shown)
core/settings/src/testFixtures/…/core/settings/   FakeSettingsRepository

core/designsystem/src/main/kotlin/io/github/klaboukes/twangle/core/designsystem/
    TwangleTheme (+ StyleTokens), StylePalettes, StyleTypography, StyleBackdrop,
    MusicSigns, NoteNameSpeech (rememberNoteNameSpeech), PacedSpeech, FontCredits,
    PressFeedback (Modifier.pressFeedback, pressSink, PressIndication, PressTone), PressButtons (TwangleTextButton, TwangleButton, TwangleIconButton ...),
    SegmentedSwitch, PickerChip, StringChipShape, NavMark, FitColumn, OneLineAutoSize, ScaledUp, ScreenDensity,
    AnimationsOff, AppLanguage, LocalDigits
    dial/       DialGeometry, Strobe (drawStrobeBand, the lens's strobe's stripes)
    lens/       LensReading, LensLookArt, TrailLook, StrobeLook (the lens's looks, Phases 71 and 72)
    meter/      MeterReading, MeterArt, MeterFeel, MeterStretch, LightArc, LightArcHeat
                (LightArcLook: the lens's Light arc, FanGeometry fitted to the lens, Phase 72)
    metronome/  BeatLightsArt (round beat lights, + beatSpacing)

core/testing/src/main/kotlin/io/github/klaboukes/twangle/core/testing/
    SharedActivityComposeRule, SharedActivityTestRunner, Thorough, EveryLanguage, WhollyShown,
    PhoneScreen, MenuPosition

feature/tuner/src/main/kotlin/io/github/klaboukes/twangle/feature/tuner/
    TunerViewModel, TunerUiState, TunerOptions, TunerInterpreter, TunerLayout, TunerScreen,
    TunerContent (the stateless body) with its slots TunerHeader, TunerGauge (+ TunerRuler), TunerWord (+ TunerStatus)
    and TunerContentState (+ ReadingLook), TunerLayouts, TunerPegs, TunerPicker,
    PitchPipeline (+ PitchReading), TunerError, MicPermission, InTunePrecisionDetector (forPrecision),
    InTuneGlowRule, TunerHint (+ TuningCue), SteadyHint, ReceptionTip (+ TipCue),
    StrumCheck (StrumPhase, StrumString, StrumReading, StrumCheckInterpreter),
    HeardStrum (HeardReading, HeardStrumInterpreter, HeardShown: what was heard besides one string, and how long it shows),
    IntonationCheck (+ TunerTool), PitchTrailFeed, PitchTrailDescription, ScreenAwake
    components/ Lens, Ruler (+ RulerGeometry), TuneWord, ReadingTone, StringSelector (the pegs, + StringRowFit),
                InstrumentTuningPanel (the picker sheet + TuningRow, LowerByRow, AnyNoteRow), MyTunings, PickerNames, InTuneColor, InTuneGlow, InTuneHaptic, GuideVibrator, ReceptionLook,
                PermissionPrompt, StrumCheckView (StrumCheckButton, StrumMark, strumCountText), StrumPanel,
                IntonationView, FocusModeButton, LiveFloat (a per-frame reading, unboxed)
    editor/     TuningEditorScreen (+ TuningEditor), TuningDraft (+ EDITOR_NOTE_RANGE, saveDraft), TuningEditorSaver

feature/metronome/src/main/kotlin/io/github/klaboukes/twangle/feature/metronome/
    MetronomeScreen (+ MetronomeContent, BeatClock, TempoMotion), MetronomeViewModel
    ListenPermission (rememberListenPermission), BetweenLights
    components/ TempoParts (TempoHeading: − tempo + and its words, markingName), TempoRuler (the ruler to drag),
    MetronomeControls (MeterChoice, BigButtons: Tap the beat and Start),
    OptionsParts (SoundChoice, SubdivisionChoice; the panel is :core:designsystem's FloatingPanel),
    UnderBarsRow (Vibrate, the line: Listen's words or the trainer's, and Listen under the beat bars),
    TrainerParts (TrainerRow, TrainerLine, TrainerSettings, trainerStatus), ListenParts (ListenLine, ListenBalloon)

feature/practice/src/main/kotlin/io/github/klaboukes/twangle/feature/practice/
    PracticeTools (practiceToolsFor, lastTimeTool, PracticeTestTags), PracticeCards (the cards, the last time row),
    PracticeToolIcons (practiceToolIcon, practiceToolPicture),
    ChordsScreen (root and type pickers, chart, ‹ › pager), ChordPicker (RootPicker, ChordTypePicker),
    ChordChart (+ ChartGeometry), ChordSpeech (chordWords, spokenChart),
    ScaleNeck, ScaleSpeech, DroneButton, TuningLine (TuningLine, BackAndTuningRow, PracticeBackButton),
    PracticeLayout (practiceLayoutFor),
    CapoScreen (shapes list, capo ‹ ›, the shape → sounds table), CapoTable (CAPO_SHAPES, capoChordsOf, capoPlanOf)

feature/eartraining/src/main/kotlin/io/github/klaboukes/twangle/feature/eartraining/
    EarTrainingScreen (+ EarTrainingContent, EarTrainingTestTags), EarTrainingViewModel (+ EarTrainingState), Exercise,
    PitchListener (+ HeardFrame), ChoicesPanel, EarMicPermission (rememberEarMicPermission)

feature/settings/src/main/kotlin/io/github/klaboukes/twangle/feature/settings/
    SettingsScreen (+ SettingsContent), AboutScreen, SettingsViewModel, AppLanguages, PlayPage
    components/ A4Calibration, RadioGroupSetting, ChoiceDialogSetting, SwitchSetting, LinkSetting, AboutSection, Credits,
                LookCardGrid (+ LookDemo), MeterPicker (the lens's Meter cards + MeterDemo, Phase 72), LanguageSetting

app/src/main/kotlin/io/github/klaboukes/twangle/app/
    TwangleApplication, AppContainer, MainActivity (+ PracticeToolScreen), FocusMode,
    BuildToolSwitches (toolSwitchesFor), TunerPitchListener (Ear training's ears: the tuner's PitchPipeline),
    SyntheticAudioRecorder (benchmark build only)
    navigation/ Navigation (Screen, Destination, back, useRail), NavigationBar (AppNavigationFrame, bar, rail), NavIcons,
                SettingsGear (the gear that opens Settings)
    widget/     TuningWidget (RemoteViews, colours, tap), TuningWidgetReceiver, WidgetState

wear/src/main/kotlin/io/github/klaboukes/twangle/wear/
    WatchActivity, WatchTunerViewModel, WatchPitchPipeline, WatchTunerState (+ WatchTunerError),
    WatchTunerScreen (WatchApp, WatchTunerPage, WatchTuner, WatchDial, WatchNoteName), WatchTheme (WatchColors),
    WatchPages (WatchPage, the pager and its dots), WatchToolSwitches (watchToolSwitchesFor),
    WatchMetronomeScreen (WatchMetronomePage, WatchMetronome, WatchMetronomeDial, RotarySteps),
    WatchMetronomeViewModel (+ WatchMetronomeState), WatchMetronomeStore (DataStore), WatchBeatTap (WatchBeatTaps),
    ScreenState (ScreenOnEffect), WatchScreenAwake (rememberWatchScreenAwake), MicPermission (rememberWatchMicPermission),
    WatchInTuneTap (WatchInTuneTapEffect, rememberWristTap), WatchSpokenReading (WatchPacedSpeech, spokenWatchReading),
    WatchGuide (watchGuideCue, WatchGuideVibrator, AndroidWatchGuideVibrator), WatchTunerStore (DataStore: the vibration guide)

baselineprofile/src/main/kotlin/io/github/klaboukes/twangle/baselineprofile/
    BaselineProfileGenerator, StartupBenchmark, MeterFramesBenchmark, TunerJourney
```

## 9. Privacy
Audio is processed in memory and thrown away immediately. Nothing is recorded to disk or sent over the network, and there is no `INTERNET` permission. The merged manifest holds only `RECORD_AUDIO`, `VIBRATE` (in-tune tick, metronome beat) and AndroidX's internal `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`. The home-screen widget ([Metronome, widget and watch](docs/architecture/ui-other-screens.md)) adds none: it shows the saved instrument and tuning on the home screen and holds no mic. The watch app (`:wear`) asks only for `RECORD_AUDIO`, has no `INTERNET` either and stores only whether the microphone was ever refused and, since Phase 80, its metronome's tempo and click choice, and since Phase 85 whether its vibration guide is on.

The privacy policy is [PRIVACY.md](PRIVACY.md), with a Dutch copy in [PRIVACY.nl.md](PRIVACY.nl.md); keep the two in sync. Settings stay in DataStore on the device, and because `android:allowBackup="true"` Android's own backup and device transfer may include them; the backup rules (`res/xml/backup_rules.xml` up to Android 11, `data_extraction_rules.xml` from 12, in `:app` and `:wear`) leave out only whether the microphone was refused, which belongs to the device, and on the watch also the metronome's two choices and the vibration guide's, which the policy says stay on the watch (since Phase 65, Phase 80 and Phase 85; [Lifecycle](docs/architecture/lifecycle.md), *Saved settings*). If a change touches permissions, stored data, backup or anything that leaves the device or the app, update the policy (and its effective date) in the same change: the spoken guide (Phase 98) hands its words, never sound, to the phone's own text-to-speech engine, and the policy says so. The About page shows the gist; the data-safety form will say no data is collected or shared.

**The public copy** (Phase 23) is what Play links to: https://klaboukes.github.io/twangle-privacy/ (Dutch at `nl.html`), GitHub Pages of the small public repo `Klaboukes/twangle-privacy`, because this repo stays private until after release and Pages needs a public repo on the free plan. That repo holds `index.md` and `nl.md` (copies of the two policies with their links rewritten), `_layouts/default.html` (the page frame, from `website/privacy-layout.html`: the GitHub Pages theme's own frame loaded a script from cdnjs.cloudflare.com, and the policy's page keeps the website's promise of nothing from another site, Phase 54), a `_config.yml`, a README and the closed testers' invitation page (`test/`). After a policy change has landed on `main`, run `scripts/publish-privacy.sh`: it copies the policies and the frame as `origin/main` has them (fetched first, whatever folder or branch it runs in, so an unmerged policy can't go out; Phase 90), and commits and pushes only if something changed; `--dry-run` shows what would change and pushes nothing. Commits there use GitHub's no-reply address, since the repo is public. The URL stays the same when this repo goes public later.
