package dev.whsp.server

import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class AppAssociationTest {
    @Test
    fun `the domain vouches for no app until the server names one`() = withServer { _, client ->
        assertEquals(HttpStatusCode.NotFound, client.get(APPLE_PATH).status)
        assertEquals(HttpStatusCode.NotFound, client.get(ANDROID_PATH).status)
    }

    @Test
    fun `ios finds the apps that may fill this domain's passwords`() =
        withServer(ServerConfig(appAssociation = AppAssociation.parse("ABCDE12345.dev.whsp.app", null))) { _, client ->
            val response = client.get(APPLE_PATH)
            assertEquals(HttpStatusCode.OK, response.status)
            assertTrue(response.contentType()?.match(ContentType.Application.Json) == true)
            assertEquals(json("""{"webcredentials":{"apps":["ABCDE12345.dev.whsp.app"]}}"""), json(response.bodyAsText()))
            assertEquals(HttpStatusCode.NotFound, client.get(ANDROID_PATH).status)
        }

    @Test
    fun `android finds each package once with every certificate it is signed with`() {
        val association = AppAssociation.parse(null, "dev.whsp.app=$UPLOAD_KEY, dev.whsp.app=${PLAY_KEY.lowercase()}")
        withServer(ServerConfig(appAssociation = association)) { _, client ->
            val response = client.get(ANDROID_PATH)
            assertEquals(HttpStatusCode.OK, response.status)
            val expected = """
                [{"relation":["delegate_permission/common.get_login_creds"],
                  "target":{"namespace":"android_app","package_name":"dev.whsp.app","sha256_cert_fingerprints":["$UPLOAD_KEY","$PLAY_KEY"]}}]
            """
            assertEquals(json(expected), json(response.bodyAsText()))
            assertEquals(HttpStatusCode.NotFound, client.get(APPLE_PATH).status)
        }
    }

    @Test
    fun `a malformed app stops the server at startup`() {
        assertFailsWith<IllegalArgumentException> { AppAssociation.parse("dev.whsp.app", null) }
        assertFailsWith<IllegalArgumentException> { AppAssociation.parse(null, "dev.whsp.app") }
        assertFailsWith<IllegalArgumentException> { AppAssociation.parse(null, "dev.whsp.app=14:6D") }
        assertFailsWith<IllegalArgumentException> { AppAssociation.parse(null, "whsp=$PLAY_KEY") }
    }

    private fun json(text: String): JsonElement = Json.parseToJsonElement(text)

    private companion object {
        const val APPLE_PATH = "/.well-known/apple-app-site-association"
        const val ANDROID_PATH = "/.well-known/assetlinks.json"
        const val UPLOAD_KEY = "14:6D:E9:83:C5:73:06:50:D8:EE:B9:95:2F:34:FC:64:16:A0:83:42:E6:1D:BE:A8:8A:04:96:B2:3F:CF:44:E5"
        const val PLAY_KEY = "A1:B2:C3:D4:E5:F6:07:18:29:3A:4B:5C:6D:7E:8F:90:A1:B2:C3:D4:E5:F6:07:18:29:3A:4B:5C:6D:7E:8F:90"
    }
}
