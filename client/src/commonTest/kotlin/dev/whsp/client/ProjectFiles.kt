package dev.whsp.client

import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString

/** The repository's root, where settings.gradle.kts is, found from the working directory up: tests read the docs from it. */
val projectRoot: Path by lazy {
    generateSequence(SystemFileSystem.resolve(Path("."))) { it.parent }
        .firstOrNull { SystemFileSystem.exists(Path(it, "settings.gradle.kts")) }
        ?: error("no settings.gradle.kts above the working directory")
}

/** A text file of the repository, read whole. */
fun projectFile(path: String): String = SystemFileSystem.source(Path(projectRoot, path)).buffered().use { it.readString() }
