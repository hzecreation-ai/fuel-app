package app.fuel.data.secrets

import android.content.Context
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.crypto.tink.Aead
import java.security.GeneralSecurityException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Coffre à secrets (ADR 002, ENF-5) : connexion Intervals.icu, soit le jeton OAuth et la tentative de connexion en
 * attente (ticket 054, ADR 008), soit la clé API personnelle des builds debug (ticket 018).
 *
 * - Les valeurs sont chiffrées par Tink AEAD (AES-256-GCM, nom de l'entrée en données associées) et stockées en
 *   Base64 dans un DataStore dédié ; la clé de chiffrement est protégée par l'Android Keystore ([AeadProvider]).
 * - DataStore et keyset sont **exclus des sauvegardes** (`data_extraction_rules.xml`, `backup_rules.xml`) et
 *   jamais exportés : sur un nouveau téléphone, l'utilisateur ressaisit sa clé.
 * - Coffre illisible (keyset restauré sans sa clé Keystore, clé Keystore invalidée, valeur altérée) : tout est
 *   effacé proprement, [get] renvoie `null` et [wasReset] passe à `true` pour redemander la clé.
 */
interface SecretStore {
    /** Noms des secrets présents (sans déchiffrer) : permet d'afficher « connecté » sans lire la clé. */
    val names: Flow<Set<String>>

    /** `true` si le coffre a dû être réinitialisé depuis le lancement (clé à ressaisir). */
    val wasReset: Boolean

    suspend fun get(name: String): String?

    suspend fun put(name: String, value: String)

    suspend fun remove(name: String)

    /**
     * Écrit [values] et efface [remove] ensemble (ticket 054 : passage d'un mode de connexion à l'autre). Par défaut
     * l'un après l'autre ; [TinkSecretStore] le fait en une seule écriture du DataStore (tout ou rien).
     */
    suspend fun putAll(values: Map<String, String>, remove: Set<String> = emptySet()) {
        values.forEach { (name, value) -> put(name, value) }
        remove.forEach { remove(it) }
    }

    /** Efface tous les secrets (déconnexion, « Supprimer toutes mes données »). */
    suspend fun clear()
}

/** Fournit la primitive AEAD ; [reset] détruit le keyset (et sa clé Keystore) pour repartir de zéro. */
interface AeadProvider {
    fun aead(): Aead

    fun reset()
}

/** DataStore du coffre : fichier `datastore/secret_store.preferences_pb` (exclu des sauvegardes). */
val Context.secretDataStore: DataStore<Preferences> by preferencesDataStore(
    name = SECRET_STORE_NAME,
    // Fichier illisible : coffre vide (l'utilisateur ressaisit sa clé), plutôt qu'un plantage.
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

const val SECRET_STORE_NAME = "secret_store"

/** Implémentation : DataStore + Tink. */
class TinkSecretStore(private val dataStore: DataStore<Preferences>, private val aeadProvider: AeadProvider) :
    SecretStore {
    @Volatile
    override var wasReset: Boolean = false
        private set

    override val names: Flow<Set<String>> = dataStore.data.map { prefs -> prefs.asMap().keys.map { it.name }.toSet() }

    // Keyset (Keystore) et (dé)chiffrement hors du fil principal.
    override suspend fun get(name: String): String? = withContext(Dispatchers.IO) { read(name) }

    private suspend fun read(name: String): String? {
        val encoded = dataStore.data.first()[stringPreferencesKey(name)] ?: return null
        return try {
            val cipher = Base64.decode(encoded, Base64.NO_WRAP)
            String(aead().decrypt(cipher, name.toByteArray()), Charsets.UTF_8)
        } catch (e: GeneralSecurityException) {
            resetAll()
            null
        } catch (e: IllegalArgumentException) {
            resetAll()
            null
        }
    }

    override suspend fun put(name: String, value: String) = withContext(Dispatchers.IO) { write(name, value) }

    private suspend fun write(name: String, value: String) {
        val cipher = encrypt(name, value)
        dataStore.edit { it[stringPreferencesKey(name)] = Base64.encodeToString(cipher, Base64.NO_WRAP) }
    }

    override suspend fun remove(name: String) {
        dataStore.edit { it.remove(stringPreferencesKey(name)) }
    }

    override suspend fun putAll(values: Map<String, String>, remove: Set<String>) = withContext(Dispatchers.IO) {
        // Tout est chiffré avant d'écrire : un échec de chiffrement ne laisse aucune écriture partielle.
        val ciphers = values.mapValues { (name, value) -> encrypt(name, value) }
        dataStore.edit { prefs ->
            ciphers.forEach { (name, cipher) ->
                prefs[stringPreferencesKey(name)] = Base64.encodeToString(cipher, Base64.NO_WRAP)
            }
            remove.forEach { prefs.remove(stringPreferencesKey(it)) }
        }
        Unit
    }

    override suspend fun clear() {
        dataStore.edit { it.clear() }
    }

    private suspend fun encrypt(name: String, value: String): ByteArray = try {
        aead().encrypt(value.toByteArray(Charsets.UTF_8), name.toByteArray())
    } catch (e: GeneralSecurityException) {
        // Keyset inutilisable : on repart d'un coffre neuf, puis on réessaie une fois.
        resetAll()
        aead().encrypt(value.toByteArray(Charsets.UTF_8), name.toByteArray())
    }

    private fun aead(): Aead = try {
        aeadProvider.aead()
    } catch (e: GeneralSecurityException) {
        throw e
    } catch (e: Exception) {
        // Keyset illisible (ex. restauré sans sa clé Keystore) : signalé comme erreur de sécurité.
        throw GeneralSecurityException("keyset unreadable", e)
    }

    private suspend fun resetAll() {
        wasReset = true
        runCatching { aeadProvider.reset() }
        clear()
    }
}
