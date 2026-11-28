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
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * QA du ticket 018 (ENF-5, ADR 002) : coffre altéré ou Keystore durablement en panne. Chiffrement Tink réel,
 * keyset en mémoire (pas d'Android Keystore sous Robolectric).
 */
@RunWith(RobolectricTestRunner::class)
class SecretStoreQaTest {
    private val dir: File = Files.createTempDirectory("secrets-qa").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dataStore = PreferenceDataStoreFactory.create(scope = scope) {
        File(dir, "secret_store.preferences_pb")
    }

    private class Provider : AeadProvider {
        var alwaysBroken = false
        private var handle = KeysetHandle.generateNew(KeyTemplates.get("AES256_GCM"))

        override fun aead(): Aead {
            if (alwaysBroken) throw GeneralSecurityException("keystore en panne")
            return handle.getPrimitive(RegistryConfiguration.get(), Aead::class.java)
        }

        override fun reset() {
            handle = KeysetHandle.generateNew(KeyTemplates.get("AES256_GCM"))
        }

        companion object {
            init {
                AeadConfig.register()
            }
        }
    }

    private val provider = Provider()
    private val store = TinkSecretStore(dataStore, provider)

    @After
    fun tearDown() {
        scope.cancel()
        dir.deleteRecursively()
    }

    @Test
    fun `value that is not Base64 resets the store without crashing`() = runBlocking {
        dataStore.edit { it[stringPreferencesKey("intervals_api_key")] = "%%% pas du base64 %%%" }

        assertNull(store.get("intervals_api_key"))
        assertTrue(store.wasReset)
        assertTrue(store.names.first().isEmpty())
    }

    @Test
    fun `truncated ciphertext resets the store without crashing`() = runBlocking {
        store.put("intervals_api_key", "qa-fake-key-0123456789")
        val cipher = dataStore.data.first()[stringPreferencesKey("intervals_api_key")]!!
        dataStore.edit { it[stringPreferencesKey("intervals_api_key")] = cipher.take(cipher.length / 2) }

        assertNull(store.get("intervals_api_key"))
        assertTrue(store.wasReset)
    }

    @Test
    fun `two encryptions of the same key differ (random nonce), neither contains the key`() = runBlocking {
        store.put("k", "qa-fake-key-0123456789")
        val first = dataStore.data.first()[stringPreferencesKey("k")]!!
        store.put("k", "qa-fake-key-0123456789")
        val second = dataStore.data.first()[stringPreferencesKey("k")]!!

        assertFalse(first == second)
        assertFalse(first.contains("qa-fake-key") || second.contains("qa-fake-key"))
        assertEquals("qa-fake-key-0123456789", store.get("k"))
    }

    /**
     * Documente un défaut mineur (revue 018) : Keystore durablement en panne ⇒ `put` relance une
     * `GeneralSecurityException`, que `IntervalsSettingsViewModel.runTest` n'attrape pas (plantage).
     */
    @Test
    fun `documents - permanently broken keystore makes put throw`() = runBlocking {
        provider.alwaysBroken = true
        try {
            store.put("k", "qa-fake-key-0123456789")
            fail("put aurait dû lever")
        } catch (e: GeneralSecurityException) {
            assertFalse(e.toString().contains("qa-fake-key"))
        }
        assertTrue(store.wasReset)
    }
}
