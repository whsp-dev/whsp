package dev.whsp.data

import androidx.compose.runtime.Immutable
import dev.whsp.ui.resources.Res
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Something the app is built with or carries, as About lists it: a library by its Maven [id] (a font or icon set by a name of its
 * own), [name] and [version] (empty where there is none), the [licences] it comes under, and the file of its own [notice] in
 * composeResources/files/licences where it has one: its copyright with the licence's text (MIT, BSD), or a NOTICE that goes with
 * the licence (Apache-2.0's §4(d)). whsp's own licence takes the same shape, by [OWN_LICENCE] ([Licences.own]).
 */
@Immutable
data class ThirdPartyLibrary(val id: String, val name: String, val version: String, val licences: List<Licence>, val notice: String? = null)

/**
 * A licence by its [name], with the [url] its metadata gives, if any, and the file of its [text] in composeResources/files/licences
 * where one text serves every library under it (Apache-2.0). Without a text, the library's notice holds it, or the licence is only
 * linked (Google's own SDK licence).
 */
@Immutable
data class Licence(val name: String, val url: String? = null, val text: String? = null)

/**
 * Where About's third-party list comes from: the JSON the build writes from the app's dependencies (AboutLibraries' format,
 * mobile/androidApp/build.gradle.kts and mobile/shared/build.gradle.kts), read when About opens.
 */
fun interface LicenceSource {
    suspend fun read(): String
}

/** Reads a file of composeResources/files/licences by its [name]: the index and the licence texts, the same on every platform. */
fun interface LicenceFiles {
    suspend fun read(name: String): String
}

private const val FOLDER = "files/licences/"

/** The id whsp's own licence opens by, as a library's opens by its Maven id (which always has a colon, so never this). */
const val OWN_LICENCE = "whsp"

/** The licence files as the app ships them, in its Compose resources. */
val resourceLicenceFiles = LicenceFiles { name -> Res.readBytes(FOLDER + name).decodeToString() }

/**
 * About's licences: the [source] the build wrote, with the texts in [files] (docs/MOBILE.md, About). Every licence and every
 * library the build lists has its text there, or the build fails (mobile/licences.gradle.kts).
 */
class Licences(private val source: LicenceSource, private val files: LicenceFiles = resourceLicenceFiles) {
    /** Everything About lists as third-party, sorted by name. */
    suspend fun libraries(): List<ThirdPartyLibrary> = parseLicences(source.read(), files.read(INDEX))

    /** whsp's own licence: the repository's LICENSE, its copy in files/licences named by the index's `own`. */
    suspend fun own(): ThirdPartyLibrary = parseOwnLicence(files.read(INDEX))

    /** The licence About opens by [id]: whsp's own ([OWN_LICENCE]) or a listed library's; throws when nothing has that id. */
    suspend fun library(id: String): ThirdPartyLibrary = if (id == OWN_LICENCE) own() else libraries().first { it.id == id }

    /** The text in the file [name], laid out for a phone ([reflowLicence]). */
    suspend fun text(name: String): String = reflowLicence(files.read(name))

    private companion object {
        const val INDEX = "index.json"
    }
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

/**
 * files/licences/index.json: whsp's [own] licence; the file of each licence's [texts] by its id, where one text serves every
 * library under it; the licences only [linked]; each library's own [notices] by its Maven id; and what the app carries that isn't
 * a Maven library ([bundled]: the fonts and the icons).
 */
@Serializable
private class LicenceIndex(
    val own: OwnEntry? = null,
    val texts: Map<String, String> = emptyMap(),
    val linked: Set<String> = emptySet(),
    val notices: Map<String, String> = emptyMap(),
    val bundled: List<BundledEntry> = emptyList(),
)

@Serializable
private class BundledEntry(val id: String, val name: String, val licences: List<String>, val notice: String)

@Serializable
private class OwnEntry(val name: String, val licences: List<String>, val notice: String)

private val licenceJson = Json { ignoreUnknownKeys = true }

/**
 * The libraries in [json] (the build's list) with their texts from [index] (files/licences/index.json), and what the index lists as
 * bundled, sorted by name. A library whose licence isn't in the list shows the licence's id as its name.
 */
fun parseLicences(json: String, index: String): List<ThirdPartyLibrary> {
    val file = licenceJson.decodeFromString(LicenceFile.serializer(), json)
    val texts = licenceJson.decodeFromString(LicenceIndex.serializer(), index)
    val libraries = file.libraries.map { entry ->
        ThirdPartyLibrary(
            id = entry.uniqueId,
            name = entry.name?.takeIf { it.isNotBlank() } ?: entry.uniqueId,
            version = entry.artifactVersion.orEmpty(),
            licences = entry.licenceIds.map { id ->
                val listed = file.licenses[id]
                Licence(listed?.name ?: id, listed?.url, texts.texts[id])
            },
            notice = texts.notices[entry.uniqueId],
        )
    }
    val bundled = texts.bundled.map { entry ->
        ThirdPartyLibrary(entry.id, entry.name, version = "", licences = entry.licences.map { Licence(it) }, notice = entry.notice)
    }
    return (libraries + bundled).sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
}

/** whsp's own licence from [index] (files/licences/index.json), which the build checks is there (mobile/licences.gradle.kts). */
fun parseOwnLicence(index: String): ThirdPartyLibrary {
    val own = checkNotNull(licenceJson.decodeFromString(LicenceIndex.serializer(), index).own)
    return ThirdPartyLibrary(OWN_LICENCE, own.name, version = "", licences = own.licences.map { Licence(it) }, notice = own.notice)
}

private const val SPACES = "\\s+"

// "1. Definitions.", "(a) You must", "1) Neither", "* Redistributions": a list item starts a line of its own.
private const val LIST_ITEM = "^(\\d+[.)]|\\([a-z0-9]+\\)|[*•-]) "
private const val COPYRIGHT = "Copyright"
private val spaces = Regex(SPACES)
private val listItem = Regex(LIST_ITEM)

/**
 * [text] laid out for a phone. The licence files are wrapped at about 70 columns, narrower than a phone's text is wide, so a
 * paragraph's lines are joined and the screen wraps them; only whitespace changes. Blank lines still part paragraphs, and a line
 * stays on its own where it's part of the layout: a heading or rule (no lower-case letters, before and after it), a `==` banner
 * (the same), a list item, or a copyright line.
 */
fun reflowLicence(text: String): String {
    val out = StringBuilder()
    var previous: String? = null
    for (raw in text.lines()) {
        val line = raw.trim().replace(spaces, " ")
        if (line.isEmpty()) {
            previous = null
            continue
        }
        when {
            out.isEmpty() -> Unit
            previous == null -> out.append("\n\n")
            standsAlone(previous) || standsAlone(line) || startsItsOwnLine(line) -> out.append('\n')
            else -> out.append(' ')
        }
        out.append(line)
        previous = line
    }
    return out.toString()
}

private fun standsAlone(line: String) = line.none { it.isLowerCase() } || line.startsWith("==")

private fun startsItsOwnLine(line: String) = listItem.containsMatchIn(line) || line.startsWith(COPYRIGHT)
