package app.fuel.data.secrets

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import java.io.File
import java.nio.file.Files
import java.security.GeneralSecurityException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Coffre à secrets (ticket 018) : chiffrement réel Tink AES-256-GCM. L'Android Keystore n'existe pas sous
 * Robolectric : le keyset de test est en mémoire ([AeadProvider] remplaçable).
 */
@RunWith(RobolectricTestRunner::class)
class SecretStoreTest {
    private val dir: File = Files.createTempDirectory("secrets").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dataStore = PreferenceDataStoreFactory.create(scope = scope) {
        File(dir, "secret_store.preferences_pb")
    }

    private class MemoryAeadProvider : AeadProvider {
        var broken = false
        var resets = 0
        private var handle = newHandle()

        override fun aead(): Aead {
            if (broken) throw GeneralSecurityException("keyset illisible")
            return handle.getPrimitive(RegistryConfiguration.get(), Aead::class.java)
        }

        override fun reset() {
            resets++
            broken = false
            handle = newHandle()
        }

        /** Simule un keyset remplacé (ex. restauré sans sa clé) : les anciens chiffrés deviennent illisibles. */
        fun rotate() {
            handle = newHandle()
        }

        companion object {
            init {
                AeadConfig.register()
            }

            fun newHandle(): KeysetHandle = KeysetHandle.generateNew(KeyTemplates.get("AES256_GCM"))
        }
    }

    private val provider = MemoryAeadProvider()
    private val store = TinkSecretStore(dataStore, provider)
    private val account = IntervalsAccountRepository(store)

    @After
    fun tearDown() {
        scope.cancel()
        dir.deleteRecursively()
    }

    @Test
    fun `secret round trip is encrypted on disk`() = runBlocking {
        store.put("intervals_api_key", "abcdef123456secret")

        assertEquals("abcdef123456secret", store.get("intervals_api_key"))
        val stored = dataStore.data.first()[stringPreferencesKey("intervals_api_key")].orEmpty()
        assertFalse(stored.contains("abcdef123456secret"))
        val file = File(dir, "secret_store.preferences_pb").readBytes().toString(Charsets.ISO_8859_1)
        assertFalse(file.contains("abcdef123456secret"))
        assertFalse(store.wasReset)
    }

    @Test
    fun `value moved to another entry name is refused (associated data) and the store is reset`() = runBlocking {
        store.put("a", "secret-value-1")
        val cipher = dataStore.data.first()[stringPreferencesKey("a")]!!
        dataStore.edit { it[stringPreferencesKey("b")] = cipher }

        assertNull(store.get("b"))
        assertTrue(store.wasReset)
        assertTrue(store.names.first().isEmpty())
    }

    @Test
    fun `unreadable keyset after restore resets the store and asks for the key again`() = runBlocking {
        account.save(IntervalsCredentials("0", "abcdef123456"))
        assertTrue(account.connected.first())

        provider.rotate()

        assertNull(account.credentials())
        assertTrue(account.wasReset)
        assertFalse(account.connected.first())
        assertEquals(1, provider.resets)
        // Le coffre réinitialisé est de nouveau utilisable.
        account.save(IntervalsCredentials("i42", "newkey123456"))
        assertEquals(IntervalsCredentials("i42", "newkey123456"), account.credentials())
    }

    @Test
    fun `broken keystore on write resets once then stores`() = runBlocking {
        provider.broken = true

        store.put("k", "value-123")

        assertEquals("value-123", store.get("k"))
        assertTrue(store.wasReset)
    }

    @Test
    fun `disconnect removes the key`() = runBlocking {
        account.save(IntervalsCredentials("0", "abcdef123456"))

        account.disconnect()

        assertFalse(account.connected.first())
        assertNull(account.credentials())
    }

    @Test
    fun `credentials never print the key`() {
        val text = IntervalsCredentials("0", "abcdef123456").toString()

        assertFalse(text.contains("abcdef123456"))
        assertTrue(IntervalsCredentials.isValidAthleteId("i123456"))
        assertTrue(IntervalsCredentials.isValidAthleteId("0"))
        assertFalse(IntervalsCredentials.isValidAthleteId("../admin"))
        assertFalse(IntervalsCredentials.isValidApiKey("short"))
        assertFalse(IntervalsCredentials.isValidApiKey("with space inside"))
    }
}
