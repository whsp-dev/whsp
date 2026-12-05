package dev.whsp.data

import androidx.compose.runtime.Immutable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A library the app is built with, as About lists it: its [name], Maven [id] and [version], and the [licences] it comes under. */
@Immutable
data class ThirdPartyLibrary(val id: String, val name: String, val version: String, val licences: List<Licence>)

/** A licence by its [name], with the [url] of its text where the library's metadata gives one. */
@Immutable
data class Licence(val name: String, val url: String?)

/**
 * Where About's third-party list comes from: the JSON the build writes from the app's dependencies (AboutLibraries' format,
 * mobile/androidApp/build.gradle.kts), read when About opens.
 */
fun interface LicenceSource {
    suspend fun read(): String
}

@Serializable
private class LicenceFile(val libraries: List<LibraryEntry> = emptyList(), val licenses: Map<String, LicenceEntry> = emptyMap())

@Serializable
private class LibraryEntry(
    val uniqueId: String,
    val name: String? = null,
    val artifactVersion: String? = null,
    @SerialName("licenses") val licenceIds: List<String> = emptyList(),
)

@Serializable
private class LicenceEntry(val name: String, val url: String? = null)

private val licenceJson = Json { ignoreUnknownKeys = true }

/** The libraries in [json], sorted by name; a library whose licence isn't in the file shows the licence's id as its name. */
fun parseLicences(json: String): List<ThirdPartyLibrary> {
    val file = licenceJson.decodeFromString(LicenceFile.serializer(), json)
    return file.libraries
        .map { entry ->
            ThirdPartyLibrary(
                id = entry.uniqueId,
                name = entry.name?.takeIf { it.isNotBlank() } ?: entry.uniqueId,
                version = entry.artifactVersion.orEmpty(),
                licences = entry.licenceIds.map { id -> file.licenses[id]?.let { Licence(it.name, it.url) } ?: Licence(id, null) },
            )
        }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
}
