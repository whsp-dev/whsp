package dev.whsp.data

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.test.runTest
import java.io.File
import java.security.KeyStore
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

// The DEX format below API 30 (minSdk is 26) refuses spaces in method names, so these, unlike the host tests, are camelCase.
class KeystoreSecretStoreDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val alias = "whsp.test.${System.nanoTime()}"
    private val store = KeystoreSecretStore(context, alias)
    private val file = File(context.noBackupFilesDir, alias)
    private val secret = """{"token":"whsp_tok_device_test","vault_data_key":"AAAA"}""".encodeToByteArray()

    @AfterTest
    fun forget() = runTest { store.clear() }

    @Test
    fun aSealedSecretReadsBackAsWritten() = runTest {
        store.write(secret)
        assertContentEquals(secret, store.read())
    }

    @Test
    fun theFileOnDiskIsNotTheSecret() = runTest {
        store.write(secret)
        val sealed = file.readBytes().decodeToString(throwOnInvalidSequence = false)
        assertFalse("whsp_tok_device_test" in sealed)
        assertTrue(file.length() > secret.size)
    }

    @Test
    fun aSecondWriteReplacesTheFirst() = runTest {
        store.write("first".encodeToByteArray())
        store.write(secret)
        assertContentEquals(secret, store.read())
        assertFalse(File(context.noBackupFilesDir, "$alias.new").exists())
    }

    @Test
    fun clearDeletesTheFileAndTheKey() = runTest {
        store.write(secret)
        store.clear()
        assertNull(store.read())
        assertFalse(file.exists())
        assertFalse(KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.containsAlias(alias))
    }

    @Test
    fun aFileWhoseKeyIsGoneReadsAsNothingKept() = runTest {
        store.write(secret)
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(alias)
        assertNull(store.read())
    }

    @Test
    fun aDamagedFileReadsAsNothingKept() = runTest {
        store.write(secret)
        val bytes = file.readBytes()
        bytes[bytes.size - 1] = (bytes[bytes.size - 1].toInt() xor 1).toByte()
        file.writeBytes(bytes)
        assertNull(store.read())
    }
}
