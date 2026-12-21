package io.github.klaboukes.twangle.core.designsystem

/**
 * One bundled typeface, credited on the About page: its [name], its [designer], the
 * font file in res/font ([fontFile]) and its licence text in assets ([licenceAsset], read with
 * `AssetManager.open`). The names are proper names, the same in every language.
 */
data class FontCredit(
    val name: String,
    val designer: String,
    val fontFile: String,
    val licenceAsset: String,
)

/** Every typeface the app bundles, all under the SIL Open Font License 1.1 ([TwangleFont] for the text, [MusicSignsFont]). */
val bundledFontCredits: List<FontCredit> = listOf(
    FontCredit("Nunito", "The Nunito Project Authors", "nunito.ttf", "licenses/OFL-nunito.txt"),
    // Nunito's Greek letters (scripts/greek-letters.py), in the same file.
    FontCredit("Roboto Flex", "The Roboto Flex Project Authors", "nunito.ttf", "licenses/OFL-robotoflex.txt"),
    FontCredit("Noto Sans Symbols", "Google", "music_signs.ttf", "licenses/OFL-notosanssymbols.txt"),
)
