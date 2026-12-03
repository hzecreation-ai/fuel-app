package app.fuel.feature.session

import app.fuel.data.model.UserProfile
import app.fuel.engine.InputError
import kotlinx.serialization.Serializable

/** Écran affiché dans le parcours « Nouvelle séance ». */
enum class SessionStep { FORM, RESULT, DETAIL }

/** Séance déjà enregistrée depuis ce parcours (BUG-014) : ce qui a été enregistré, et sous quel identifiant. */
@Serializable
data class SavedSessionRecord(val id: Long, val request: SessionRequest, val startAtMillis: Long)

/** État du bouton d'enregistrement du résultat affiché. */
enum class SaveStatus {
    /** Rien d'enregistré depuis ce parcours : « Enregistrer la séance ». */
    NEW,

    /** Le résultat affiché est exactement la séance enregistrée : « Séance enregistrée » (désactivé). */
    SAVED,

    /** Une séance a été enregistrée, puis la saisie a changé : « Mettre à jour la séance » (même identifiant). */
    CHANGED
}

/** Séance à modifier introuvable ou en lecture seule (ticket 023, CA4). */
enum class EditUnavailable { NOT_FOUND, READ_ONLY }

/**
 * Modification d'une séance enregistrée (ticket 023).
 *
 * @property sessionId séance ouverte par « Modifier la séance » de l'accueil (`null` : parcours « Nouvelle séance »).
 * @property loading lecture de la séance en cours (formulaire pas encore pré-rempli).
 * @property confirmScheduleReset les besoins changent alors que des horaires de prises sont enregistrés : confirmation
 * demandée avant de les effacer (CA3).
 * @property scheduleReset horaires effacés par la dernière mise à jour : à recalculer (message sur le résultat).
 * @property confirmDelete confirmation de « Supprimer la séance » affichée (CA6).
 * @property deleted séance supprimée : l'écran quitte le parcours.
 */
data class SessionEditUi(
    val sessionId: Long? = null,
    val loading: Boolean = false,
    val unavailable: EditUnavailable? = null,
    val confirmScheduleReset: Boolean = false,
    val scheduleReset: Boolean = false,
    val confirmDelete: Boolean = false,
    val deleting: Boolean = false,
    val deleted: Boolean = false
) {
    val editing: Boolean get() = sessionId != null
}

/**
 * @property form `null` tant que le profil n'est pas lu.
 * @property showErrors erreurs de format affichées (après un premier « Calculer »).
 * @property engineErrors erreurs renvoyées par le moteur au dernier calcul.
 * @property errorFocusRequest incrémenté à chaque « Calculer » refusé : l'écran défile alors jusqu'à
 * [firstErrorField] et lui donne le focus (BUG-016).
 * @property calculation dernier résultat (écrans Résultat et Détail).
 * @property calculationStartAtMillis départ (epoch ms) du résultat affiché.
 * @property savedRecord séance enregistrée depuis ce parcours, s'il y en a une.
 * @property weather état de « Récupérer la météo » (ticket 011) ; non sauvegardé (rien à restaurer).
 * @property weatherAvailable bouton météo proposé : toujours vrai dans le parcours (fournisseur et localisation sont
 * toujours branchés, ticket 091) ; faux par défaut pour les écrans construits sans ViewModel.
 * @property autoCalculating calcul direct d'une séance Intervals.icu en cours (météo puis calcul, ticket 022).
 * @property calculating « Calculer » en cours (attente de la météo puis calcul, BUG-054) : écran bloqué, bouton
 * remplacé par l'indicateur de chargement. Non sauvegardé : après la mort du processus, l'écran n'est jamais bloqué.
 * @property pristineForm saisie de référence (ouverture ou dernier enregistrement) pour [hasUnsavedChanges].
 * @property openedOnResult parcours ouvert directement sur le résultat (ticket 022, CA3) : le retour depuis le
 * résultat quitte le parcours, tant que « Modifier les paramètres » n'a pas été utilisé.
 */
data class NewSessionUiState(
    val profile: UserProfile = UserProfile(),
    val form: SessionForm? = null,
    val step: SessionStep = SessionStep.FORM,
    val showErrors: Boolean = false,
    val engineErrors: List<InputError> = emptyList(),
    val errorFocusRequest: Int = 0,
    val firstErrorField: SessionField? = null,
    val calculation: SessionCalculation? = null,
    val calculationStartAtMillis: Long? = null,
    val saving: Boolean = false,
    val savedRecord: SavedSessionRecord? = null,
    val weather: WeatherFetch = WeatherFetch.Idle,
    val weatherAvailable: Boolean = false,
    val intervals: IntervalsUi = IntervalsUi(),
    val autoCalculating: Boolean = false,
    val calculating: Boolean = false,
    val openedOnResult: Boolean = false,
    val edit: SessionEditUi = SessionEditUi(),
    val pristineForm: SessionForm? = null
) {
    val hasFtp: Boolean get() = profile.ftpW != null

    /**
     * Modifications non enregistrées (BUG-029) : saisie différente de celle d'ouverture ou du dernier
     * enregistrement, ou résultat recalculé non enregistré.
     */
    val hasUnsavedChanges: Boolean
        get() = form != null && edit.unavailable == null && !edit.deleted &&
            (form != pristineForm || saveStatus == SaveStatus.CHANGED)

    val saveStatus: SaveStatus
        get() {
            val record = savedRecord ?: return SaveStatus.NEW
            val same = calculation?.request == record.request && calculationStartAtMillis == record.startAtMillis
            return if (same) SaveStatus.SAVED else SaveStatus.CHANGED
        }
}
