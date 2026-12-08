package dev.whsp.server

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.toKString
import platform.posix.R_OK
import platform.posix.access
import platform.posix.getenv

/**
 * Where Linux distributions keep their bundle of trusted certificates, in the order tried. The curl that Ktor's engine bundles
 * reads only Debian's, so on RHEL, Rocky and Alma, which don't have it, every HTTPS request failed with
 * `CURLE_SSL_CACERT_BADFILE`.
 */
internal val CA_BUNDLES = listOf(
    "/etc/ssl/certs/ca-certificates.crt", // Debian, Ubuntu, Arch, Alpine
    "/etc/pki/tls/certs/ca-bundle.crt", // Fedora, RHEL, Rocky, Alma
    "/etc/pki/ca-trust/extracted/pem/tls-ca-bundle.pem", // the RHEL family's, which the one above links to
    "/etc/ssl/ca-bundle.pem", // openSUSE
    "/etc/ssl/cert.pem", // Alpine, the BSDs
)

/** The bundle curl reads: `SSL_CERT_FILE` when it's set, as OpenSSL takes it, else the first of [CA_BUNDLES] there is. */
internal fun caBundle(sslCertFile: String?, exists: (String) -> Boolean): String? = sslCertFile?.takeIf { it.isNotEmpty() } ?: CA_BUNDLES.firstOrNull(exists)

/** [caBundle] on this machine; null leaves curl to its own default. */
@OptIn(ExperimentalForeignApi::class)
internal fun systemCaBundle(): String? = caBundle(getenv("SSL_CERT_FILE")?.toKString()) { access(it, R_OK) == 0 }
