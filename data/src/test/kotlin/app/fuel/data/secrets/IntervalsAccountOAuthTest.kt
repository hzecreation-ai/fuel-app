package app.fuel.data.secrets

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import java.io.File
import java.nio.file.Files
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
 * Compte Intervals.icu en OAuth (ticket 054, CA8, CA13, CA14 ; ADR 008 § 3) sur le vrai coffre Tink (keyset en
 * mémoire, l'Android Keystore n'existant pas sous Robolectric). Jeton, clé et `state` sont inventés.
 */
@RunWith(RobolectricTestRunner::class)
class IntervalsAccountOAuthTest {
    private val dir: File = Files.createTempDirectory("secrets054").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val storeFile = File(dir, "secret_store.preferences_pb")
    private val store = TinkSecretStore(PreferenceDataStoreFactory.create(scope = scope) { storeFile }, MemoryAead())
    private val account = IntervalsAccountRepository(store)

    private class MemoryAead : AeadProvider {
        private val handle: KeysetHandle = run {
            AeadConfig.register()
            KeysetHandle.generateNew(KeyTemplates.get("AES256_GCM"))
        }

        override fun aead(): Aead = handle.getPrimitive(RegistryConfiguration.get(), Aead::class.java)

        override fun reset() = Unit
    }

    @After
    fun tearDown() {
        scope.cancel()
        dir.deleteRecursively()
    }

    private suspend fun connectOAuth(token: String = TOKEN, name: String? = "Alex Martin") =
        account.saveOAuth(token, "i424242", name, "CALENDAR:READ")

    @Test
    fun `oauth connection is stored with mode, token, athlete, name and scope`() = runBlocking {
        connectOAuth()

        assertEquals(IntervalsAuthMode.OAUTH, account.mode.first())
        assertTrue(account.connected.first())
        assertEquals(IntervalsCredentials("0", TOKEN, IntervalsAuthMode.OAUTH), account.credentials())
        assertEquals(IntervalsAccountInfo(IntervalsAuthMode.OAUTH, "i424242", "Alex Martin"), account.info())
        assertEquals(TOKEN, account.accessToken())
        assertEquals("CALENDAR:READ", store.get(IntervalsAccountRepository.KEY_SCOPE))
        assertEquals("OAUTH", store.get(IntervalsAccountRepository.KEY_AUTH_MODE))
    }

    @Test
    fun `oauth replaces the api key and the api key replaces oauth (one mode only)`() = runBlocking {
        account.save(IntervalsCredentials("i1", KEY))
        connectOAuth()

        assertNull(store.get(IntervalsAccountRepository.KEY_API_KEY))
        assertEquals(IntervalsAuthMode.OAUTH, account.credentials()?.mode)

        account.save(IntervalsCredentials("i7", KEY))

        assertEquals(IntervalsCredentials("i7", KEY, IntervalsAuthMode.API_KEY), account.credentials())
        assertNull(store.get(IntervalsAccountRepository.KEY_ACCESS_TOKEN))
        assertNull(store.get(IntervalsAccountRepository.KEY_ATHLETE_NAME))
        assertNull(store.get(IntervalsAccountRepository.KEY_SCOPE))
        assertNull(account.accessToken())
        assertEquals(IntervalsAuthMode.API_KEY, account.mode.first())
    }

    @Test
    fun `a key saved before ticket 054 (no mode entry) is still an api key connection`() = runBlocking {
        store.put(IntervalsAccountRepository.KEY_API_KEY, KEY)
        store.put(IntervalsAccountRepository.KEY_ATHLETE_ID, "i9")

        assertEquals(IntervalsCredentials("i9", KEY, IntervalsAuthMode.API_KEY), account.credentials())
        assertEquals(IntervalsAuthMode.API_KEY, account.mode.first())
    }

    @Test
    fun `reconnection without a name removes the previous name`() = runBlocking {
        connectOAuth()
        connectOAuth(token = "token-second-0123456789", name = null)

        assertNull(account.info()?.athleteName)
        assertEquals("token-second-0123456789", account.accessToken())
    }

    @Test
    fun `release build ignores and purges an api key, keeps oauth`() = runBlocking {
        store.put(IntervalsAccountRepository.KEY_API_KEY, KEY)
        store.put(IntervalsAccountRepository.KEY_ATHLETE_ID, "i9")
        val release = IntervalsAccountRepository(store, apiKeyAllowed = false)

        assertFalse(release.connected.first())
        assertTrue(release.purgeDisallowedApiKey())
        assertFalse(release.purgeDisallowedApiKey())
        assertNull(store.get(IntervalsAccountRepository.KEY_API_KEY))
        assertNull(store.get(IntervalsAccountRepository.KEY_ATHLETE_ID))

        release.saveOAuth(TOKEN, "i42", null, "CALENDAR:READ")
        assertEquals(IntervalsAuthMode.OAUTH, release.credentials()?.mode)
        try {
            release.save(IntervalsCredentials("0", KEY))
            fail("clé refusée en release")
        } catch (e: IllegalStateException) {
            // attendu
        }
        assertNull(store.get(IntervalsAccountRepository.KEY_API_KEY))
    }

    @Test
    fun `release credentials purge a leftover key on read`() = runBlocking {
        store.put(IntervalsAccountRepository.KEY_API_KEY, KEY)
        val release = IntervalsAccountRepository(store, apiKeyAllowed = false)

        assertNull(release.credentials())
        assertNull(store.get(IntervalsAccountRepository.KEY_API_KEY))
    }

    @Test
    fun `pending authorization survives a new repository and is consumed once`() = runBlocking {
        account.savePending(IntervalsPendingAuthorization("state-1", VERIFIER, 1_000L))
        account.savePending(IntervalsPendingAuthorization("state-2", VERIFIER, 2_000L))
        assertTrue(account.hasPending())

        // Processus tué : un nouveau dépôt sur le même coffre reprend la tentative.
        val afterDeath = IntervalsAccountRepository(store)
        val pending = afterDeath.takePending()!!

        assertEquals("state-2", pending.state)
        assertEquals(VERIFIER, pending.verifier)
        assertEquals(2_000L, pending.createdAtMillis)
        assertNull(afterDeath.takePending())
        assertFalse(afterDeath.hasPending())
    }

    @Test
    fun `unreadable pending entry is dropped`() = runBlocking {
        store.put(IntervalsAccountRepository.KEY_PENDING, "not json")

        assertNull(account.takePending())
        assertFalse(account.hasPending())
    }

    @Test
    fun `disconnect erases every intervals entry and the rejected flag`() = runBlocking {
        connectOAuth()
        account.savePending(IntervalsPendingAuthorization("s", VERIFIER, 1L))
        store.put("other", "kept")
        account.markRejected()

        account.disconnect()

        assertEquals(setOf("other"), store.names.first())
        assertFalse(account.connected.first())
        assertFalse(account.rejected.value)
    }

    @Test
    fun `a new connection clears the rejected flag`() = runBlocking {
        account.markRejected()
        assertTrue(account.rejected.value)

        connectOAuth()

        assertFalse(account.rejected.value)
    }

    @Test
    fun `token, name, verifier and state never appear in clear on disk nor in toString`() = runBlocking {
        connectOAuth(name = "Prénom-Unique-054")
        account.savePending(IntervalsPendingAuthorization("state-unique-054", VERIFIER, 1L))

        val raw = storeFile.readBytes().toString(Charsets.ISO_8859_1)
        listOf(TOKEN, "Prénom-Unique-054", "state-unique-054", VERIFIER).forEach {
            assertFalse(it, raw.contains(it))
        }
        val texts = listOf(
            account.credentials().toString(),
            account.takePending().toString(),
            IntervalsCredentials("0", KEY).toString()
        )
        texts.forEach { text ->
            listOf(TOKEN, KEY, VERIFIER, "state-unique-054").forEach { assertFalse(text, text.contains(it)) }
        }
    }

    @Test
    fun `putAll writes and removes in one step`() = runBlocking {
        store.put("a", "1")
        store.putAll(mapOf("b" to "2", "c" to "3"), remove = setOf("a"))

        assertEquals(setOf("b", "c"), store.names.first())
        assertEquals("2", store.get("b"))
    }

    private companion object {
        const val TOKEN = "token-oauth-0123456789abcdef"
        const val KEY = "apikey-0123456789"
        const val VERIFIER = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
    }
}
