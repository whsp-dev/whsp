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
    private fun site(): String {
        val root = Path(SystemTemporaryDirectory, "whsp-web-" + ServerCrypto.randomId(8))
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
        return root.toString()
    }

    @Test
    fun servesPagesAssetsAndSpaFallback() = withServer(ServerConfig(webDir = site())) { _, client ->
        assertEquals("home", client.get("/").bodyAsText())
        assertEquals("docs", client.get("/docs").bodyAsText())
        assertEquals("spa", client.get("/app").bodyAsText())
        assertEquals("spa", client.get("/app/pair?code=ABCD-EFGH").bodyAsText())

        val js = client.get("/_app/immutable/app.js")
        assertEquals("js", js.bodyAsText())
        assertTrue(js.headers[HttpHeaders.CacheControl].orEmpty().contains("immutable"))

        assertEquals(HttpStatusCode.NotFound, client.get("/missing.png").status)
        assertEquals(HttpStatusCode.NotFound, client.get("/.env").status)
        assertEquals(HttpStatusCode.NotFound, client.get("/v1/unknown").status)
        assertEquals(HttpStatusCode.OK, client.get("/health").status)
    }
}
