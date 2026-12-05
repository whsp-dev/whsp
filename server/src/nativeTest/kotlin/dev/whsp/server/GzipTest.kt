package dev.whsp.server

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.HttpHeaders
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.usePinned
import platform.zlib.ZLIB_VERSION
import platform.zlib.Z_NO_FLUSH
import platform.zlib.Z_OK
import platform.zlib.Z_STREAM_END
import platform.zlib.inflate
import platform.zlib.inflateEnd
import platform.zlib.inflateInit2_
import platform.zlib.z_stream
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val GUNZIP_WINDOW_BITS = 15 + 16

/** [input], a gzip stream, as what was gzipped: zlib reads it back, so a test checks the stream a client gets. */
fun gunzip(input: ByteArray, size: Int): ByteArray = memScoped {
    val stream = alloc<z_stream>()
    check(inflateInit2_(stream.ptr, GUNZIP_WINDOW_BITS, ZLIB_VERSION, sizeOf<z_stream>().convert()) == Z_OK)
    try {
        val output = ByteArray(size + 1)
        input.usePinned { from ->
            output.usePinned { to ->
                stream.next_in = from.addressOf(0).reinterpret()
                stream.avail_in = input.size.convert()
                stream.next_out = to.addressOf(0).reinterpret()
                stream.avail_out = output.size.convert()
                assertEquals(Z_STREAM_END, inflate(stream.ptr, Z_NO_FLUSH), "the stream ends where the gzip trailer says")
            }
        }
        output.copyOf(stream.total_out.toInt())
    } finally {
        inflateEnd(stream.ptr)
    }
}

class GzipTest {
    @Test
    fun `gzip makes a stream zlib reads back byte for byte`() {
        val text = "{\"type\":\"message\",\"ciphertext\":\"AQBBBE…\"}".repeat(200).encodeToByteArray()
        val noise = Random(7).nextBytes(5_000)
        for (input in listOf(text, noise, ByteArray(0), byteArrayOf(42))) {
            val gzipped = gzip(input)
            assertEquals(listOf(0x1f.toByte(), 0x8b.toByte()), gzipped.take(2), "a gzip header")
            assertContentEquals(input, gunzip(gzipped, input.size))
        }
        assertTrue(gzip(text).size < text.size / 10, "repeated json shrinks")
    }

    @Test
    fun `accept-encoding takes gzip when it is named or starred without q zero`() {
        val takes = listOf("gzip", "GZIP", "br, gzip", "gzip;q=0.5", "deflate, gzip; q=1", "*", "br, *;q=0.1")
        val refuses = listOf(null, "", "identity", "br, deflate", "gzip;q=0", "gzip; q=0.0", "*;q=0", "x-gzip")
        takes.forEach { assertTrue(acceptsGzip(it), it) }
        refuses.forEach { assertFalse(acceptsGzip(it), it) }
    }

    @Test
    fun `a sync answer is gzipped for a client that takes it and only then`() = withServer { _, client ->
        val owned = client.ownedTopic()
        repeat(5) { client.publish(owned, "a message long enough to add up to a kilobyte between them $it") }
        val plain = client.get("/v1/account/sync?since=0") { bearer(owned.token) }
        val gzipped = client.get("/v1/account/sync?since=0") {
            bearer(owned.token)
            header(HttpHeaders.AcceptEncoding, "gzip, deflate, br")
        }
        val body = plain.bodyAsBytes()
        assertTrue(body.size >= GZIP_MIN_BYTES, "the answer is big enough to gzip: ${body.size} B")
        assertNull(plain.headers[HttpHeaders.ContentEncoding])
        assertEquals("gzip", gzipped.headers[HttpHeaders.ContentEncoding])
        listOf(plain, gzipped).forEach { assertEquals(HttpHeaders.AcceptEncoding, it.headers[HttpHeaders.Vary]) }
        val compressed = gzipped.bodyAsBytes()
        assertTrue(compressed.size < body.size)
        assertContentEquals(body, gunzip(compressed, body.size))

        // A small answer, and another route's, go as they are.
        val small = client.get("/v1/account/sync?since=5") {
            bearer(owned.token)
            header(HttpHeaders.AcceptEncoding, "gzip")
        }
        assertNull(small.headers[HttpHeaders.ContentEncoding])
        val vault = client.get("/v1/account/vault") {
            bearer(owned.token)
            header(HttpHeaders.AcceptEncoding, "gzip")
        }
        assertNull(vault.headers[HttpHeaders.ContentEncoding])
        assertNull(vault.headers[HttpHeaders.Vary])
    }
}
