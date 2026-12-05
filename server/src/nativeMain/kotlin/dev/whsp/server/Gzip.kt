package dev.whsp.server

import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.content.OutgoingContent
import io.ktor.server.application.createRouteScopedPlugin
import io.ktor.server.application.hooks.ResponseBodyReadyForSend
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.usePinned
import platform.zlib.ZLIB_VERSION
import platform.zlib.Z_DEFAULT_COMPRESSION
import platform.zlib.Z_DEFAULT_STRATEGY
import platform.zlib.Z_DEFLATED
import platform.zlib.Z_FINISH
import platform.zlib.Z_OK
import platform.zlib.Z_STREAM_END
import platform.zlib.deflate
import platform.zlib.deflateBound
import platform.zlib.deflateEnd
import platform.zlib.deflateInit2_
import platform.zlib.z_stream

/** Answers smaller than this go as they are: gzip's header and the work would cost more than they save. */
const val GZIP_MIN_BYTES = 1024

// zlib's windowBits: 15 is the largest window, and adding 16 asks for a gzip header and trailer instead of zlib's.
private const val GZIP_WINDOW_BITS = 15 + 16
private const val MEM_LEVEL = 8

/**
 * [input] as a gzip stream, made by the system's zlib (`platform.zlib`, on macOS and Linux alike): Ktor's own compression is
 * JVM-only.
 */
fun gzip(input: ByteArray): ByteArray = memScoped {
    val stream = alloc<z_stream>()
    val init = deflateInit2_(
        stream.ptr,
        Z_DEFAULT_COMPRESSION,
        Z_DEFLATED,
        GZIP_WINDOW_BITS,
        MEM_LEVEL,
        Z_DEFAULT_STRATEGY,
        ZLIB_VERSION,
        sizeOf<z_stream>().convert(),
    )
    check(init == Z_OK) { "zlib deflateInit2 failed: $init" }
    try {
        // deflateBound is the most deflate can write, gzip's header and trailer included, so one call finishes the stream.
        val output = ByteArray(deflateBound(stream.ptr, input.size.convert()).convert())
        // Pinning an empty array has no address to give: one byte stands in, and avail_in says none is read.
        val source = input.takeIf { it.isNotEmpty() } ?: ByteArray(1)
        source.usePinned { from ->
            output.usePinned { to ->
                stream.next_in = from.addressOf(0).reinterpret()
                stream.avail_in = input.size.convert()
                stream.next_out = to.addressOf(0).reinterpret()
                stream.avail_out = output.size.convert()
                val result = deflate(stream.ptr, Z_FINISH)
                check(result == Z_STREAM_END) { "zlib deflate did not finish: $result" }
            }
        }
        output.copyOf(stream.total_out.toInt())
    } finally {
        deflateEnd(stream.ptr)
    }
}

/** Whether an `Accept-Encoding` header takes gzip: named (or `*`) without `q=0`. */
fun acceptsGzip(acceptEncoding: String?): Boolean = acceptEncoding.orEmpty().split(',').any { entry ->
    val parts = entry.split(';').map { it.trim() }
    val coding = parts.first().lowercase()
    val quality = parts.drop(1).firstOrNull { it.startsWith("q=") }?.removePrefix("q=")?.toDoubleOrNull() ?: 1.0
    (coding == "gzip" || coding == "*") && quality > 0.0
}

/** [original] gzipped: the same status and type, with `Content-Encoding: gzip`. */
private class GzippedContent(private val original: OutgoingContent.ByteArrayContent, private val gzipped: ByteArray) : OutgoingContent.ByteArrayContent() {
    override val contentType get() = original.contentType
    override val status get() = original.status
    override val contentLength get() = gzipped.size.toLong()
    override val headers: Headers = Headers.build {
        original.headers.forEach { name, values ->
            if (!name.equals(HttpHeaders.ContentLength, ignoreCase = true)) appendAll(name, values)
        }
        append(HttpHeaders.ContentEncoding, "gzip")
    }

    override fun bytes(): ByteArray = gzipped
}

/**
 * Gzips the answers of the routes it is installed on when the client takes gzip and the answer is at least [GZIP_MIN_BYTES]. Every
 * answer of those routes says `Vary: Accept-Encoding`, so a cache keeps the two apart. Their bodies are ciphertext and numbers, no
 * secret beside text a caller chose, so compression tells an onlooker nothing (the BREACH attack needs both).
 */
val Gzip = createRouteScopedPlugin("WhspGzip") {
    on(ResponseBodyReadyForSend) { call, content ->
        call.response.headers.append(HttpHeaders.Vary, HttpHeaders.AcceptEncoding)
        if (content !is OutgoingContent.ByteArrayContent || content.headers.contains(HttpHeaders.ContentEncoding)) return@on
        if (!acceptsGzip(call.request.headers[HttpHeaders.AcceptEncoding])) return@on
        val bytes = content.bytes()
        if (bytes.size >= GZIP_MIN_BYTES) transformBodyTo(GzippedContent(content, gzip(bytes)))
    }
}
