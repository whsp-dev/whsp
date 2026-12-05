package dev.whsp.server

import io.ktor.http.ContentType
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray

/**
 * Serves a static SvelteKit build (`adapter-static`) from [root]. A path resolves to the file itself, then `<path>.html`, then
 * `<path>/index.html`; any other page path (no extension) gets the SPA fallback `200.html`, so `/app`, `/app/topics` and `/app/pair` work.
 * A segment that could leave [root] or name a hidden file makes the request not found.
 */
class StaticFiles(private val root: String) {
    class File(val bytes: ByteArray, val contentType: ContentType, val immutable: Boolean)

    fun resolve(segments: List<String>): File? {
        if (!segments.all(::isSafe)) return null
        if (segments.isEmpty()) return read(listOf("index.html")) ?: read(listOf(FALLBACK))
        read(segments)?.let { return it }
        val last = segments.last()
        if ('.' in last) return null
        return read(segments.dropLast(1) + "$last.html")
            ?: read(segments + "index.html")
            ?: read(listOf(FALLBACK))
    }

    private fun read(segments: List<String>): File? {
        val path = Path(root, *segments.toTypedArray())
        val metadata = SystemFileSystem.metadataOrNull(path) ?: return null
        if (!metadata.isRegularFile) return null
        val bytes = SystemFileSystem.source(path).buffered().use { it.readByteArray() }
        // SvelteKit fingerprints everything under _app/immutable, so those can be cached for good.
        val immutable = segments.size > 2 && segments[0] == "_app" && segments[1] == "immutable"
        return File(bytes, contentTypeFor(segments.last()), immutable)
    }

    private fun isSafe(segment: String) = segment.isNotEmpty() && !segment.startsWith('.') && segment.none { it == '/' || it == '\\' || it == '\u0000' }

    companion object {
        const val FALLBACK = "200.html"

        fun contentTypeFor(name: String): ContentType = when (name.substringAfterLast('.', "").lowercase()) {
            "html" -> ContentType.Text.Html
            "js", "mjs" -> ContentType.Application.JavaScript
            "css" -> ContentType.Text.CSS
            "json", "map", "webmanifest" -> ContentType.Application.Json
            "svg" -> ContentType.Image.SVG
            "png" -> ContentType.Image.PNG
            "jpg", "jpeg" -> ContentType.Image.JPEG
            "webp" -> ContentType("image", "webp")
            "ico" -> ContentType("image", "x-icon")
            "woff2" -> ContentType("font", "woff2")
            "woff" -> ContentType("font", "woff")
            "txt" -> ContentType.Text.Plain
            "xml" -> ContentType.Application.Xml
            else -> ContentType.Application.OctetStream
        }
    }
}
