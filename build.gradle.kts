plugins {
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.kotlinSerialization) apply false
    alias(libs.plugins.sqldelight) apply false
    alias(libs.plugins.kotlinter) apply false
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.androidMultiplatformLibrary) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.composeCompiler) apply false
    alias(libs.plugins.roborazzi) apply false
    alias(libs.plugins.aboutLibraries) apply false
    alias(libs.plugins.aboutLibrariesMultiplatform) apply false
}

// Every Kotlin module gets the same checks: ktlint (formatting, the official conventions as .editorconfig sets them) and detekt
// (naming, complexity, exceptions, likely bugs; config/detekt.yml, where each change to the defaults says why). scripts/lint.sh runs both.
val composeDetektRules = libs.compose.rules.detekt

subprojects {
    apply(plugin = "org.jmailen.kotlinter")
    apply(plugin = "dev.detekt")
    tasks.withType<org.jmailen.gradle.kotlinter.tasks.LintTask>().configureEach { exclude { it.file.path.contains("/build/") } }
    tasks.withType<org.jmailen.gradle.kotlinter.tasks.FormatTask>().configureEach { exclude { it.file.path.contains("/build/") } }
    extensions.configure<dev.detekt.gradle.extensions.DetektExtension> {
        buildUponDefaultConfig = true
        config.setFrom(rootProject.file("config/detekt.yml"))
        // detekt runs on source without type information (Kotlin/Native has none), so it takes every source set's folder.
        source.setFrom(file("src").listFiles().orEmpty().map { File(it, "kotlin") }.filter { it.isDirectory })
    }
    // The app's Compose code also gets Compose's own rules (state hoisting, modifiers, naming), set up in config/detekt-compose.yml.
    if (path.startsWith(":mobile:")) {
        dependencies { "detektPlugins"(composeDetektRules) }
        extensions.configure<dev.detekt.gradle.extensions.DetektExtension> {
            config.from(rootProject.file("config/detekt-compose.yml"))
        }
    }
}
