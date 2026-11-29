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
 * dans `AppContainer` : `val data = DataModule(applicationContext)`.
 *
 * La base n'est ouverte qu'au premier accès à un dépôt qui l'utilise (ENF-9, démarrage rapide).
 */
class DataModule(context: Context) {
    private val appContext = context.applicationContext

    val database: FuelDatabase by lazy { FuelDatabase.create(appContext) }

    val profileRepository: ProfileRepository by lazy { ProfileRepository(appContext.profileDataStore) }
    val productRepository: ProductRepository by lazy { ProductRepository(database.productDao()) }
    val planTemplateRepository: PlanTemplateRepository by lazy { PlanTemplateRepository(database.planTemplateDao()) }
    val sessionRepository: SessionRepository by lazy { SessionRepository(database.sessionDao()) }

    /** Coffre à secrets (ADR 002, ticket 018) : Tink AEAD + Android Keystore, exclu des sauvegardes. */
    val secretStore: SecretStore by lazy {
        TinkSecretStore(appContext.secretDataStore, AndroidKeystoreAeadProvider(appContext))
    }

    /** Compte Intervals.icu (clé API dans le coffre). */
    val intervalsAccount: IntervalsAccountRepository by lazy { IntervalsAccountRepository(secretStore) }

    /** Export / import JSON et « Supprimer toutes mes données » (ticket 017). */
    val backup: DataBackup by lazy {
        DataBackup(
            dao = database.backupDao(),
            profiles = profileRepository,
            secrets = secretStore,
            builtIns = { BuiltInProducts.all(appContext) }
        )
    }
}
