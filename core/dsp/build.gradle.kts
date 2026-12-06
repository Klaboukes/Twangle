// Pure Kotlin/JVM module: NO Android dependencies allowed (see CLAUDE.md, hard rule #1).
plugins {
    alias(libs.plugins.kotlin.jvm)
    // Synthetic test signals live in src/testFixtures so other modules' tests can reuse them.
    `java-test-fixtures`
}

dependencies {
    testImplementation(libs.junit)
}

// Timing benchmarks (classes named *Benchmark) and accuracy reports (*Report, print-only) are slow
// or machine-dependent, so they stay out of `test` and CI. Run them on demand with
// `./gradlew :core:dsp:benchmark`.
tasks.test {
    exclude("**/*Benchmark*", "**/*Report*")
    // StableTypesTest checks that the types the Compose stability file names are immutable; an input,
    // so a change to the file runs it again. Its path relative to this module (the tests run here):
    // a system property is an input too, and a full path would differ in every worktree, so each
    // would run the tests again instead of taking the build cache's result (Phase 91).
    val stabilityConfig = rootProject.layout.projectDirectory.file("compose-stability.conf")
    inputs.file(stabilityConfig).withPropertyName("stabilityConfig").withPathSensitivity(PathSensitivity.NONE)
    systemProperty("twangle.stabilityConfig", stabilityConfig.asFile.relativeTo(projectDir).invariantSeparatorsPath)
}

tasks.register<Test>("benchmark") {
    description = "Runs the DSP timing benchmarks and accuracy reports."
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    include("**/*Benchmark*", "**/*Report*")
    outputs.upToDateWhen { false }
    // The recording sessions on other guitars and phones are kept out of git, in the main folder's
    // recordings/sets (scripts/record-plucks.sh --set; testing.md, *More guitars and phones*), so a
    // report sees them from every worktree: a worktree's .git is a file that names the main folder's
    // .git/worktrees/<name>. TWANGLE_RECORDINGS names another folder. Only here, never for `test`,
    // whose result must not depend on the PC (nor its cache key on a full path).
    val checkout = rootDir
    val named = providers.environmentVariable("TWANGLE_RECORDINGS")
    doFirst {
        val git = File(checkout, ".git")
        val mainFolder = if (git.isFile) File(git.readText().substringAfter("gitdir:").trim()).parentFile.parentFile.parentFile else checkout
        systemProperty("twangle.recordingSets", named.orNull ?: File(mainFolder, "recordings/sets").path)
    }
    testLogging {
        showStandardStreams = true
    }
}
