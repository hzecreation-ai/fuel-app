package app.fuel.data.secrets

import android.content.Context
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import java.security.GeneralSecurityException
import java.security.KeyStore

/**
 * Keyset Tink AES-256-GCM chiffré par une clé maîtresse de l'Android Keystore (jamais extractible ni sauvegardée).
 * Keyset stocké dans les SharedPreferences [KEYSET_PREFS] (exclues des sauvegardes, ADR 002).
 */
class AndroidKeystoreAeadProvider(context: Context) : AeadProvider {
    private val appContext = context.applicationContext

    @Volatile
    private var cached: Aead? = null

    @Synchronized
    override fun aead(): Aead = cached ?: build().also { cached = it }

    private fun build(): Aead {
        AeadConfig.register()
        val manager = AndroidKeysetManager.Builder()
            .withSharedPref(appContext, KEYSET_NAME, KEYSET_PREFS)
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()
        // Tink retombe sur un keyset **en clair** si le Keystore est indisponible : refusé (jamais de clé en clair).
        if (!manager.isUsingKeystore) {
            reset()
            throw GeneralSecurityException("Android Keystore indisponible : coffre refusé")
        }
        return manager.keysetHandle.getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    @Synchronized
    override fun reset() {
        cached = null
        appContext.deleteSharedPreferences(KEYSET_PREFS)
        runCatching {
            KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }.deleteEntry(MASTER_KEY_ALIAS)
        }
    }

    companion object {
        /** Fichier `shared_prefs/secret_keyset_prefs.xml` (exclu des sauvegardes). */
        const val KEYSET_PREFS = "secret_keyset_prefs"
        private const val KEYSET_NAME = "secret_keyset"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val MASTER_KEY_ALIAS = "fuel_secret_master_key"
        private const val MASTER_KEY_URI = "android-keystore://$MASTER_KEY_ALIAS"
    }
}
