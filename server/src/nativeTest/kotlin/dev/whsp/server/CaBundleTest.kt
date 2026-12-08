package dev.whsp.server

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CaBundleTest {
    @Test
    fun `debian's bundle comes first where it exists`() {
        assertEquals("/etc/ssl/certs/ca-certificates.crt", caBundle(null) { true })
    }

    @Test
    fun `the rhel family's bundle is found without debian's`() {
        val rocky = setOf("/etc/pki/tls/certs/ca-bundle.crt", "/etc/pki/ca-trust/extracted/pem/tls-ca-bundle.pem")
        assertEquals("/etc/pki/tls/certs/ca-bundle.crt", caBundle(null) { it in rocky })
    }

    @Test
    fun `ssl_cert_file wins over every bundle`() {
        assertEquals("/opt/certs.pem", caBundle("/opt/certs.pem") { true })
    }

    @Test
    fun `an empty ssl_cert_file is ignored`() {
        assertEquals("/etc/ssl/cert.pem", caBundle("") { it == "/etc/ssl/cert.pem" })
    }

    @Test
    fun `no bundle leaves curl to its default`() {
        assertNull(caBundle(null) { false })
    }
}
