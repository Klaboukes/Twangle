# Twangle

**A tuner that does what you need it to do. And nothing else.**

Twangle is a free tuner for Android. Open it, play a string, and you see the note and how many cents it is off. No ads, no account, nothing to unlock. It tunes guitar, bass, ukulele, violin and anything else that plays one clear note, and once you're in tune it keeps going: a metronome, chord charts, scales, a capo helper and ear training. Tools that listen (12th-fret check, pitch trail, chord name, strum check), a home-screen widget and a Wear OS watch app come with it.

The website, **https://klaboukes.github.io/** ([Nederlands](https://klaboukes.github.io/nl/)), shows how each tool works and answers common questions ([help](https://klaboukes.github.io/help.html)).

## Get Twangle

- **Google Play:** [Twangle on Google Play](https://play.google.com/store/apps/details?id=io.github.klaboukes.twangle), for phones and tablets (Android 8.0 or newer).
- **The watch app** (Wear OS 3 or newer): on Google Play since 27 November 2026. Open the Play Store on the watch and search for Twangle, or install it to the watch from the phone's Play page.

The [Exodus Privacy report](https://reports.exodus-privacy.eu.org/en/reports/io.github.klaboukes.twangle/latest/) checks the Google Play version for trackers.

## Free forever

Twangle is and will always be **free**:

- **No ads.** Not now, not later.
- **No account.** No sign-up, no login, no email address.
- **No in-app purchases.** Everything is in the app from the start.
- **No tracking.** No analytics, no crash reporting. The app has no internet permission, so it can't send anything anywhere.
- **Only you hear it.** Sound from the microphone is analysed live and never recorded, saved or uploaded. The microphone is only on while a screen that listens is open.
- **Open source.** Anyone can check all of the above in the code.

Your settings stay on your device too (and in Android's own backup, if you have turned that on). The full [privacy policy](PRIVACY.md) ([Nederlands](PRIVACY.nl.md)) explains it in plain language.

## Features

### Tune anything that plays a note
- **Strings mode:** picks the nearest string of the selected tuning automatically, or tap a string to lock onto it.
- **Hear the note:** hold a string to hear it as a plucked string, so you can also tune by ear. The tone follows your A4 setting and fades out by itself.
- **Instruments:** guitar (6, 7 or 8 strings, or a 12-string tuned as six pairs), bass (4 or 5 strings), ukulele (standard, low G or baritone), violin, viola, cello, mandolin and 5-string banjo (open G, double C, double D or open D).
- **Guitar tunings:** Standard, Drop D, half-step down, full-step down, DADGAD, Open G, Open D, Open E and Open C.
- **Lower any tuning:** by ½ to 2½ steps, your own tunings too, so Drop C, Drop B, C standard or Open G a half step down are there without a long list.
- **Your own tunings:** make, edit and delete tunings of your own for any instrument, unison strings included.
- **Chromatic mode:** anything else that plays one clear note: your voice, a sax, a trumpet, a harmonica, a kalimba.
- **A4 calibration:** set the reference pitch anywhere from 415 to 466 Hz, e.g. 442 Hz to match an orchestra.
- **Helpful hints:** *Tighten* or *Loosen* under the meter, and a tip when it's too quiet, too noisy or too loud to hear you well.
- **Clear when in tune:** the screen eases from amber to green as the string comes within 2 cents (5 with *Relaxed tuning* in Settings), with a short vibration if you like.
- **Accurate:** within ±1 cent on test signals, from the low B of a 5-string bass up to the highest frets. On recordings of a real guitar through one phone (24 plucks in a quiet room), the reading stays within 2 cents of a strobe tuner simulated on the same recordings, from half a second after the pluck. Other guitars and phones are still to be measured ([how it is measured](docs/architecture/signal-pipeline.md#key-numbers)).
- **Keeps the screen on** while you tune (can be turned off).

### Tools that listen
From the tools button above the strings, one at a time:
- **12th-fret check:** checks the intonation of a guitar, bass or other fretted instrument. Play a string open, then pressed at the 12th fret, and see whether the saddle should move, which way, and on a guitar about how far.
- **Pitch trail:** a line of your pitch over the last few seconds, to see bends, vibrato and how steady a long note is. Works for singers too.
- **Chord name:** strum a chord on guitar, ukulele or mandolin and see its name ("Am", "C/E") and its notes, with the last few chords below.
- **Strum check:** strum all strings at once and see, for every string, whether it is flat, in tune, sharp or not heard.

### It keeps time, too
- **Metronome:** 30 to 250 beats per minute, the tempo big on the screen with − and + beside it and a ruler to drag, and Tap the beat. 2/4, 3/4, 4/4, 5/4, 6/8 and 7/8, with an accent on beat 1 and beat lights to follow along.
- **Listen:** play for a few seconds and the metronome suggests your tempo.
- **Clicks between the beats** in eighths, triplets or sixteenths.
- **Speed trainer:** the tempo climbs step by step until you reach your goal.
- Keeps clicking while your own music or backing track plays, and can vibrate on the beat. It stops by itself for a phone call or when headphones are unplugged.

### Practise
- **Chord charts:** 20 chord types on any root, the power chord and 9ths included, drawn as in a songbook with fingers and barres, several shapes for each chord, for the tuning you picked, your own tunings included.
- **Scales:** the seven modes (major, Dorian, Phrygian, Lydian, Mixolydian, natural minor, Locrian), harmonic and melodic minor, Phrygian dominant, major and minor pentatonic, and blues and major blues, with every note on the neck up to the 12th fret and each mode's own colour note ringed. Left-handed players can have the chord charts and the neck drawn mirrored (a switch in Settings).
- **Capo helper:** pick the chord shapes you know and move the capo, and see which chords they sound as and in which key. A tap opens the shape in the chord charts.
- **Ear training:** play back a note Twangle plays while the tuner listens, or name intervals and chord types by ear with buttons. You choose what is asked; no scores are kept, and the microphone is used only by *Play it back*, only while it is on the screen.

### Tune without looking
- **Vibration guide:** one tap means tighten, two mean loosen, a long buzz means you're in tune.
- **Sound guide:** soft beats, low when you're too low, high when too high, slower as you get close, then a chord when you're in tune.
- **Spoken guide:** a voice says which way to turn, how far, and when you're in tune.
- **TalkBack** says what to do first ("Tighten, E 2, 12 cents flat") and never talks over your string. Twangle is listed in the [Accessible Android](https://accessibleandroid.com/app/twangle-guitar-tuner/) directory of apps for blind and low-vision users.

### Make it yours
- **One calm look:** light or dark (or as the phone is), with your wallpaper's colours on Android 12 and later, and a high-contrast look.
- **Large text** up to twice the normal size.
- **Three meters:** Classic (a needle on a dial, the default), Light arc and Strobe.
- **Note names:** C, C♯, D (or with flats), German style with H for B, or Do Re Mi. By default they follow what is usual in your language.
- **36 languages:** English, Dutch, German, French, Spanish, Italian, Portuguese (Brazil), Chinese (Simplified), Chinese (Traditional), Japanese, Korean, Hindi, Bengali, Indonesian, Vietnamese, Thai, Russian, Ukrainian, Turkish, Polish, Swedish, Norwegian, Danish, Finnish, Tamil, Telugu, Marathi, Swahili, Amharic, Romanian, Czech, Greek, Hungarian, Burmese, Khmer and Arabic (right to left). Pick one in the app or follow the phone.
- **Focus mode** (off by default, the button above the tools button, or in Settings): turns the whole app on its side with one big meter, easy to read from a distance, also with auto-rotate off. The tuner goes full screen, with only the note small in a corner; a tap brings back the controls and the tabs.

### On your wrist, and on the home screen
- **Wear OS watch app:** a tuner that runs on the watch by itself, with its own microphone, no phone needed. Swipe left for a metronome that taps the beat on your wrist. A tile and a watch-face complication keep it one tap away.
- **Home-screen widget:** shows your instrument and tuning, and opens the tuner or the metronome with one tap.

Free and offline. For good.

## Status

Twangle has been live on Google Play since November 2026. Plans and progress are in the [roadmap](ROADMAP.md), and finished work in the [roadmap archive](ROADMAP-ARCHIVE.md).

## How it works

Twangle listens to the microphone, finds the pitch of the note with the [YIN algorithm](http://audition.ens.fr/adc/pdf/2002_JASA_YIN.pdf) (de Cheveigné & Kawahara, 2002), and compares it with the target note. It's written in Kotlin with Jetpack Compose (Compose for Wear OS on the watch).

| Module | What it does |
|---|---|
| `:app` | App entry point, navigation, wiring, the home-screen widget |
| `:wear` | The Wear OS watch app |
| `:feature:tuner` | The tuner screen |
| `:feature:settings` | The settings screen |
| `:feature:metronome` | The metronome screen |
| `:feature:practice` | The Practice tab: chord charts, scales and the capo helper |
| `:feature:eartraining` | Ear training |
| `:core:audio` | Microphone capture, reference tones and metronome clicks |
| `:core:settings` | Saved settings |
| `:core:designsystem` | The look (Ink, light and dark): colours, shapes, buttons, meter and wave looks |
| `:core:dsp` | Pitch detection, strum check, note math, tunings, plucked-string tones, metronome timing (pure Kotlin, no Android) |

The full design is in [ARCHITECTURE.md](ARCHITECTURE.md) and the topic files it lists.

## How it's made

Twangle's code is written with Claude, Anthropic's AI, to the developer's design and decisions. The developer reviews every change and tests it on real phones with a real guitar. The rules that work follows are in [CLAUDE.md](CLAUDE.md).

## Building

You need the Android SDK (API 37) and JDK 17 or newer, for example the one bundled with Android Studio.

```bash
./gradlew assembleDebug        # build the debug APK
./gradlew :app:installDebug    # install it on a connected phone
./gradlew test                 # run the unit tests
```

`./gradlew assembleRelease` builds the shrunk release APKs (phone and watch), `bundleRelease` the bundles for the Play Store. They are signed only on a machine that has the upload key (see [docs/architecture/performance.md](docs/architecture/performance.md), *Release build*); elsewhere it comes out unsigned.

GitHub Actions builds, tests and lints `main` every night. It doesn't keep the APKs; build them locally with `./gradlew assembleDebug`.

## Contributing

Contributor guidelines and project rules are in [CLAUDE.md](CLAUDE.md).

## Licence

Twangle is free software under the [GNU General Public License, version 3](LICENSE): you may copy, change and share it, as long as what you build from it stays open under the same licence.

One additional permission, in [ADDITIONAL-PERMISSION.txt](ADDITIONAL-PERMISSION.txt) (with the copyright notice; `LICENSE` is the GPL's text unchanged), lets anyone build and share the Google Play version, which includes Google Play's rating window library (not open source); the free build (`-Ptwangle.foss=true`) leaves that library out.

The name "Twangle" and its logo (the app icon) are not covered by the licence. A copy you share must use its own name and icon.

## Fonts

Text is set in Nunito (The Nunito Project Authors), its Greek letters added from Roboto Flex (The Roboto Flex Project Authors), both bundled under the [SIL Open Font License 1.1](core/designsystem/src/main/assets/licenses). The ♯ and ♭ signs come from a small cut of Noto Sans Symbols (Google), bundled under the [SIL Open Font License 1.1](core/designsystem/src/main/assets/licenses) and renamed Twangle Music Signs as the licence asks of a changed font. The app icons are Google's Material Symbols (Apache License 2.0).
