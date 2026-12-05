package dev.whsp.server

import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.writeString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StaticFilesTest {
    /** A small web build in a fresh temp folder, removed after [block] even when it fails. */
    private fun withSite(block: (root: String) -> Unit) {
        val root = Path(SystemTemporaryDirectory, "whsp-web-" + ServerCrypto.randomId(8))
        try {
            writeSite(root)
            block(root.toString())
        } finally {
            deleteRecursively(root)
        }
    }

    private fun deleteRecursively(path: Path) {
        if (SystemFileSystem.metadataOrNull(path)?.isDirectory == true) SystemFileSystem.list(path).forEach(::deleteRecursively)
        SystemFileSystem.delete(path, mustExist = false)
    }

    private fun writeSite(root: Path) {
        fun write(rel: String, text: String) {
            val path = Path(root, *rel.split('/').toTypedArray())
            path.parent?.let { SystemFileSystem.createDirectories(it) }
            SystemFileSystem.sink(path).buffered().use { it.writeString(text) }
        }
        write("index.html", "home")
        write("200.html", "spa")
        write("docs.html", "docs")
        write("_app/immutable/app.js", "js")
        write(".env", "secret")
    }

    @Test
    fun `the web build is served with pages assets and the spa fallback`() = withSite { root -> servesSite(root) }

    private fun servesSite(root: String) = withServer(ServerConfig(webDir = root)) { _, client ->
        assertEquals("home", client.get("/").bodyAsText())
        assertEquals("docs", client.get("/docs").bodyAsText())
        assertEquals("spa", client.get("/app").bodyAsText())
        assertEquals("spa", client.get("/app/pair?code=ABCD-EFGH").bodyAsText())

        val js = client.get("/_app/immutable/app.js")
        assertEquals("js", js.bodyAsText())
        assertTrue(js.headers[HttpHeaders.CacheControl].orEmpty().contains("immutable"))

        client.get("/missing.png").assertError(HttpStatusCode.NotFound, "not_found")
        client.get("/.env").assertError(HttpStatusCode.NotFound, "not_found")
        client.get("/v1/unknown").assertError(HttpStatusCode.NotFound, "not_found")
        assertEquals(HttpStatusCode.OK, client.get("/health").status)
    }
}
