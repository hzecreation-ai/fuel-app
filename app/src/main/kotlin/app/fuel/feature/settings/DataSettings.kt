package app.fuel.feature.settings

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.fuel.data.backup.BACKUP_MAX_BYTES
import app.fuel.data.backup.BackupCheck
import app.fuel.data.backup.BackupError
import app.fuel.data.backup.BackupSummary
import app.fuel.data.backup.DataBackup
import app.fuel.data.backup.ImportResult
import app.fuel.data.backup.ParsedBackup
import app.fuel.reminders.LiveSessionController
import app.fuel.runSuspendCatching
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Opérations de l'écran « Mes données » (ticket 017), remplaçables dans les tests. */
interface DataManagement {
    /** Contenu du fichier d'export. */
    suspend fun export(): String

    /** Lit et vérifie un fichier sans rien modifier. */
    fun check(text: String): BackupCheck

    /** Remplace toutes les données par [backup] ; refusé si une séance est en cours. */
    suspend fun import(backup: ParsedBackup): ImportResult

    /** Efface tout (base, profil, coffre) après avoir arrêté rappels et service de la séance en cours. */
    suspend fun wipeAll()
}

/**
 * Implémentation réelle : `:data` + rappels. Import et suppression vont jusqu'au bout même si l'écran disparaît
 * (`NonCancellable`) : la suppression ramène justement l'appli à l'accueil pendant l'opération.
 *
 * @param revokeIntervals révocation du jeton Intervals.icu avant l'effacement (ticket 054, CA12) : bornée à 5 s par
 * l'autoriseur, son échec ne bloque jamais la suppression.
 * @param clearCaches caches mémoire à vider après une suppression (séances Intervals.icu à venir, pré-calculs).
 */
class AppDataManagement(
    private val backup: DataBackup,
    private val live: LiveSessionController,
    private val revokeIntervals: suspend () -> Unit = {},
    private val clearCaches: suspend () -> Unit
) : DataManagement {
    override suspend fun export(): String = withContext(Dispatchers.IO) { backup.export() }

    override fun check(text: String): BackupCheck = backup.check(text)

    override suspend fun import(backup: ParsedBackup): ImportResult = withContext(NonCancellable + Dispatchers.IO) {
        live.runIfIdle { this@AppDataManagement.backup.restore(backup) }
            ?: ImportResult.Failed(BackupError.SESSION_IN_PROGRESS)
    }

    override suspend fun wipeAll() = withContext(NonCancellable + Dispatchers.IO) {
        runSuspendCatching { revokeIntervals() }
        live.stopAllAndRun { backup.wipeAll() }
        clearCaches()
    }
}

/** Lecture / écriture d'un document choisi dans le sélecteur système (Storage Access Framework). */
interface DocumentFiles {
    /** Écrit [text] (UTF-8) en remplaçant le contenu du document. */
    suspend fun write(uri: Uri, text: String)

    /** Contenu du document en UTF-8 ; `null` s'il dépasse [maxBytes]. */
    suspend fun read(uri: Uri, maxBytes: Int): String?
}

/** [DocumentFiles] via le `ContentResolver` : aucune permission de stockage (ADR 002). */
class ContentResolverFiles(private val resolver: ContentResolver) : DocumentFiles {
    override suspend fun write(uri: Uri, text: String) = withContext(Dispatchers.IO) {
        // « wt » : tronque un document existant (sinon un fichier plus court garderait la fin de l'ancien).
        val stream = resolver.openOutputStream(uri, "wt") ?: throw IOException("document indisponible")
        stream.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }

    override suspend fun read(uri: Uri, maxBytes: Int): String? = withContext(Dispatchers.IO) {
        val stream = resolver.openInputStream(uri) ?: throw IOException("document indisponible")
        stream.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                out.write(buffer, 0, read)
                if (out.size() > maxBytes) return@withContext null
            }
            out.toString(Charsets.UTF_8.name()).removePrefix(BOM)
        }
    }

    private companion object {
        const val BUFFER_SIZE = 64 * 1024

        // Échappement explicite (BUG-041) : le caractère invisible U+FEFF avait disparu du source.
        const val BOM = "\uFEFF"
    }
}

/** Opération en cours (boutons désactivés, indicateur affiché). */
enum class DataBusy { EXPORTING, READING, IMPORTING, WIPING }

/** Étape de « Supprimer toutes mes données » (double confirmation, ENF-4). */
enum class WipeStep { NONE, FIRST, FINAL }

/** Résultat affiché sur l'écran, écrit en clair (jamais par la couleur seule). */
sealed interface DataMessage {
    data object Exported : DataMessage

    data object ExportFailed : DataMessage

    data class Imported(val summary: BackupSummary) : DataMessage

    /** Import refusé ou impossible : aucune donnée n'a été modifiée. */
    data class ImportRefused(val error: BackupError) : DataMessage

    /** Import interrompu par une erreur inattendue (après lecture et vérification du fichier). */
    data object ImportFailed : DataMessage

    /** Suppression interrompue par une erreur inattendue : à refaire. */
    data object WipeFailed : DataMessage
}

data class DataSettingsUi(
    val busy: DataBusy? = null,
    /** Fichier lu et valide, en attente de confirmation du remplacement. */
    val pendingImport: BackupSummary? = null,
    val wipeStep: WipeStep = WipeStep.NONE,
    val message: DataMessage? = null
)

/**
 * Réglages › Mes données (ticket 017, HIS-5, ENF-4) : export, import (remplacement après confirmation), suppression
 * totale (double confirmation). Les fichiers sont choisis dans le sélecteur système (écran), lus et écrits par [files].
 */
class DataSettingsViewModel(
    private val management: DataManagement,
    private val files: DocumentFiles,
    private val clock: () -> Long,
    private val zone: () -> ZoneId = ZoneId::systemDefault
) : ViewModel() {
    private val _ui = MutableStateFlow(DataSettingsUi())
    val ui: StateFlow<DataSettingsUi> = _ui.asStateFlow()

    /** Fichier lu, en attente de confirmation (non conservé après la mort du processus : à rechoisir). */
    private var pending: ParsedBackup? = null

    /** Nom proposé au sélecteur : `kerozen-export-AAAAMMJJ.json` (architecture §5.4, nom de l'appli D4). */
    fun exportFileName(): String =
        "kerozen-export-" + FILE_DATE.format(Instant.ofEpochMilli(clock()).atZone(zone())) + ".json"

    /** Document choisi pour l'export ; `null` = sélecteur annulé. */
    fun onExportTarget(uri: Uri?) {
        if (uri == null || _ui.value.busy != null) return
        launchBusy(DataBusy.EXPORTING) {
            val message = try {
                files.write(uri, management.export())
                DataMessage.Exported
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // E/S, document retiré, accès refusé, valeur non représentable : rien n'est perdu, on le dit.
                DataMessage.ExportFailed
            }
            _ui.update { it.copy(message = message) }
        }
    }

    /** Document choisi pour l'import ; `null` = sélecteur annulé. Rien n'est modifié avant la confirmation. */
    fun onImportSource(uri: Uri?) {
        if (uri == null || _ui.value.busy != null) return
        launchBusy(DataBusy.READING) {
            val text = try {
                files.read(uri, BACKUP_MAX_BYTES)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                refuse(BackupError.IO)
                return@launchBusy
            }
            if (text == null) {
                refuse(BackupError.TOO_LARGE)
                return@launchBusy
            }
            // Revue 017 (mineur 4) : une erreur inattendue pendant la vérification = fichier abîmé, rien de modifié.
            val check = try {
                withContext(Dispatchers.Default) { management.check(text) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                refuse(BackupError.INVALID)
                return@launchBusy
            }
            when (check) {
                is BackupCheck.Invalid -> refuse(check.error)

                is BackupCheck.Valid -> {
                    pending = check.backup
                    _ui.update { it.copy(pendingImport = check.backup.summary, message = null) }
                }
            }
        }
    }

    /** « Remplacer mes données ». */
    fun confirmImport() {
        val backup = pending ?: return
        pending = null
        _ui.update { it.copy(pendingImport = null) }
        launchBusy(DataBusy.IMPORTING) {
            val message = try {
                when (val result = management.import(backup)) {
                    is ImportResult.Imported -> DataMessage.Imported(result.summary)
                    is ImportResult.Failed -> DataMessage.ImportRefused(result.error)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                DataMessage.ImportFailed
            }
            _ui.update { it.copy(message = message) }
        }
    }

    fun cancelImport() {
        pending = null
        _ui.update { it.copy(pendingImport = null) }
    }

    fun requestWipe() = _ui.update { it.copy(wipeStep = WipeStep.FIRST, message = null) }

    fun continueWipe() = _ui.update { if (it.wipeStep == WipeStep.FIRST) it.copy(wipeStep = WipeStep.FINAL) else it }

    fun cancelWipe() = _ui.update { it.copy(wipeStep = WipeStep.NONE) }

    /** Seconde confirmation : tout est effacé, l'appli revient à l'accueil (profil vide). */
    fun confirmWipe() {
        if (_ui.value.wipeStep != WipeStep.FINAL) return
        _ui.update { it.copy(wipeStep = WipeStep.NONE) }
        launchBusy(DataBusy.WIPING) {
            try {
                management.wipeAll()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(message = DataMessage.WipeFailed) }
            }
        }
    }

    private fun refuse(error: BackupError) = _ui.update { it.copy(message = DataMessage.ImportRefused(error)) }

    private fun launchBusy(busy: DataBusy, block: suspend () -> Unit) {
        _ui.update { it.copy(busy = busy, message = null) }
        viewModelScope.launch {
            try {
                block()
            } finally {
                _ui.update { it.copy(busy = null) }
            }
        }
    }

    private companion object {
        val FILE_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd")
    }
}
