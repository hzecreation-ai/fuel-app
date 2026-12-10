package app.fuel.data.backup

import android.database.SQLException
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.dao.BackupDao
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.repository.ProfileRepository
import app.fuel.data.secrets.SecretStore
import kotlinx.serialization.SerializationException

/** Issue d'un import confirmé. */
sealed interface ImportResult {
    data class Imported(val summary: BackupSummary) : ImportResult

    data class Failed(val error: BackupError) : ImportResult
}

/**
 * Export / import JSON et suppression de toutes les données (ticket 017, HIS-5, ENF-4, ADR 002).
 *
 * **Import = remplacement complet** (architecture §5.4), choisi plutôt qu'une fusion : une fusion devinerait quelles
 * séances ou quels produits sont « les mêmes » (pas d'identifiant global), créerait des doublons à chaque nouvel
 * import et pourrait mélanger deux profils. Le remplacement donne exactement le contenu du fichier (aller-retour =
 * identité), et l'écran demande une confirmation explicite avant d'écraser. Le fichier est entièrement lu et vérifié
 * ([check]) avant toute écriture ; la base est remplacée en **une transaction** (tout ou rien), puis le profil.
 *
 * La clé Intervals.icu (coffre) n'est jamais exportée ni touchée par un import ; [wipeAll] l'efface.
 *
 * @param builtIns produits génériques fournis (`BuiltInProducts.all`), remis après une suppression totale et
 * complétés après un import.
 */
class DataBackup(
    private val dao: BackupDao,
    private val profiles: ProfileRepository,
    private val secrets: SecretStore,
    private val builtIns: () -> List<ProductEntity>,
    private val schemaVersion: Int = FuelDatabase.SCHEMA_VERSION,
    private val clock: () -> Long = System::currentTimeMillis
) {
    /**
     * Contenu complet à écrire dans le fichier d'export (profil, produits, modèles, séances avec prises et ressentis).
     * Lève [IllegalStateException] si une valeur n'est pas représentable en JSON (nombre non fini).
     */
    suspend fun export(): String {
        val profile = profiles.current()
        val content = dao.readAll()
        return try {
            BackupCodec.encode(profile, content, schemaVersion, clock())
        } catch (e: SerializationException) {
            throw IllegalStateException("export impossible", e)
        }
    }

    /** Lit et vérifie un fichier, **sans rien modifier**. */
    fun check(text: String): BackupCheck = BackupCodec.decode(text, schemaVersion)

    /**
     * Remplace toutes les données (hors coffre) par celles de [backup]. En cas d'échec, la base est laissée telle
     * qu'elle était. Une séance en cours dans le fichier est importée « Interrompue », jamais active.
     *
     * L'appelant s'assure qu'aucune séance n'est en cours sur ce téléphone (ses rappels tournent).
     */
    suspend fun restore(backup: ParsedBackup): ImportResult {
        try {
            dao.replaceAll(backup.content, builtIns())
        } catch (e: SQLException) {
            // Contrainte violée malgré les vérifications : transaction annulée, rien n'a changé.
            return ImportResult.Failed(BackupError.INVALID)
        }
        profiles.update { current -> backup.profile.applyTo(current) }
        return ImportResult.Imported(backup.summary)
    }

    /**
     * « Supprimer toutes mes données » (ENF-4) : base (ne restent que les génériques, comme au premier lancement),
     * coffre (clé Intervals.icu) puis profil, dont l'effacement ramène l'appli à l'accueil (onboarding).
     *
     * L'appelant annule d'abord alarmes, notifications et service de la séance en cours.
     */
    suspend fun wipeAll() {
        dao.wipe(builtIns())
        secrets.clear()
        profiles.clear()
    }
}
