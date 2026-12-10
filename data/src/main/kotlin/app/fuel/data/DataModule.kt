package app.fuel.data

import android.content.Context
import app.fuel.data.backup.DataBackup
import app.fuel.data.db.BuiltInProducts
import app.fuel.data.db.FuelDatabase
import app.fuel.data.prefs.profileDataStore
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.ProfileRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.data.secrets.AndroidKeystoreAeadProvider
import app.fuel.data.secrets.IntervalsAccountRepository
import app.fuel.data.secrets.SecretStore
import app.fuel.data.secrets.TinkSecretStore
import app.fuel.data.secrets.secretDataStore

/**
 * Conteneur des dépendances du module `:data` (DI manuelle, ADR 001). À créer **une seule fois** par processus,
 * dans `AppContainer` : `val data = DataModule(applicationContext) { clock.millis() }`.
 *
 * La base n'est ouverte qu'au premier accès à un dépôt qui l'utilise (ENF-9, démarrage rapide). [clock] : heure en
 * epoch ms, celle de l'horloge commune de l'appli (ticket 100), passée aux dépôts et à la sauvegarde.
 */
class DataModule(
    context: Context,
    /** `false` dans les builds release : saisie de la clé API Intervals.icu retirée (ticket 054, ADR 008 § 5). */
    private val intervalsApiKeyAllowed: Boolean = true,
    private val clock: () -> Long
) {
    private val appContext = context.applicationContext

    val database: FuelDatabase by lazy { FuelDatabase.create(appContext) }

    val profileRepository: ProfileRepository by lazy { ProfileRepository(appContext.profileDataStore) }
    val productRepository: ProductRepository by lazy { ProductRepository(database.productDao(), clock) }
    val planTemplateRepository: PlanTemplateRepository by lazy {
        PlanTemplateRepository(database.planTemplateDao(), clock)
    }
    val sessionRepository: SessionRepository by lazy { SessionRepository(database.sessionDao(), clock) }

    /** Coffre à secrets (ADR 002, ticket 018) : Tink AEAD + Android Keystore, exclu des sauvegardes. */
    val secretStore: SecretStore by lazy {
        TinkSecretStore(appContext.secretDataStore, AndroidKeystoreAeadProvider(appContext))
    }

    /** Compte Intervals.icu (jeton OAuth ou, en debug, clé API dans le coffre ; tickets 018 et 054). */
    val intervalsAccount: IntervalsAccountRepository by lazy {
        IntervalsAccountRepository(secretStore, intervalsApiKeyAllowed)
    }

    /** Export / import JSON et « Supprimer toutes mes données » (ticket 017). */
    val backup: DataBackup by lazy {
        DataBackup(
            dao = database.backupDao(),
            profiles = profileRepository,
            secrets = secretStore,
            builtIns = { BuiltInProducts.all(appContext) },
            clock = clock
        )
    }
}
