package app.fuel.feature.session

import app.fuel.data.model.UserProfile
import app.fuel.domain.EditUnavailable
import app.fuel.domain.MultisportCalculation
import app.fuel.domain.SavedSessionRecord
import app.fuel.domain.SavedTriathlonRecord
import app.fuel.domain.SessionCalculation
import app.fuel.domain.SessionField
import app.fuel.domain.SessionForm
import app.fuel.domain.TriathlonErrorLocation
import app.fuel.domain.TriathlonForm
import app.fuel.domain.TriathlonPreset
import app.fuel.engine.InputError
import app.fuel.engine.multisport.MultisportLeg

/** Écran affiché dans le parcours « Nouvelle séance ». */
enum class SessionStep { FORM, RESULT, DETAIL }

/** État du bouton d'enregistrement du résultat affiché. */
enum class SaveStatus {
    /** Rien d'enregistré depuis ce parcours : « Enregistrer la séance ». */
    NEW,

    /** Le résultat affiché est exactement la séance enregistrée : « Séance enregistrée » (désactivé). */
    SAVED,

    /** Une séance a été enregistrée, puis la saisie a changé : « Mettre à jour la séance » (même identifiant). */
    CHANGED
}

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
    val pristineForm: SessionForm? = null,
    /** Triathlon (ticket 085-d1) : saisie, résultat et enregistrement ; `null` pour une séance simple. */
    val triathlon: TriathlonUi? = null,
    /** Saisie d'un triathlon quittée pour un sport simple (085-d4) : restituée si l'on revient sur « Triathlon ». */
    val parkedTriathlon: TriathlonForm? = null
) {
    val hasFtp: Boolean get() = profile.ftpW != null

    /**
     * Modifications non enregistrées (BUG-029) : saisie différente de celle d'ouverture ou du dernier
     * enregistrement, ou résultat recalculé non enregistré.
     */
    val hasUnsavedChanges: Boolean
        get() = form != null && edit.unavailable == null && !edit.deleted &&
            (form != pristineForm || triathlon?.changed == true || saveStatus == SaveStatus.CHANGED)

    /** Séance enregistrée depuis ce parcours (simple ou triathlon) ; `null` sinon. */
    val savedSessionId: Long? get() = triathlon?.savedRecord?.id ?: savedRecord?.id

    /** Un résultat est affiché (séance simple ou triathlon). */
    val hasResult: Boolean get() = if (triathlon != null) triathlon.calculation != null else calculation != null

    val saveStatus: SaveStatus
        get() {
            if (triathlon != null) return triathlon.saveStatus(calculationStartAtMillis)
            val record = savedRecord ?: return SaveStatus.NEW
            val same = calculation?.request == record.request && calculationStartAtMillis == record.startAtMillis
            return if (same) SaveStatus.SAVED else SaveStatus.CHANGED
        }
}

/** Champ d'un segment à qui donner le focus après un « Calculer » refusé (maquette 085 § 1.7). */
data class TriathlonFocus(val leg: MultisportLeg, val field: SessionField)

/**
 * Parcours d'un triathlon (ticket 085-d1). Départ et météo restent dans [NewSessionUiState.form] (saisis une fois).
 *
 * @property pristine saisie d'ouverture ou du dernier enregistrement ([changed], BUG-029, BUG-112).
 * @property errors erreurs du moteur situées sur leur segment (revue de l'architecte du 085-d § 1).
 * @property formatMissing « Calculer » sans format choisi : erreur sous le groupe Format.
 * @property replaceTarget format demandé alors que la saisie a été modifiée : confirmation affichée.
 * @property focus premier champ de segment en erreur après un « Calculer » refusé.
 */
data class TriathlonUi(
    val form: TriathlonForm = TriathlonForm(),
    val pristine: TriathlonForm = form,
    val calculation: MultisportCalculation? = null,
    val errors: TriathlonErrorLocation = TriathlonErrorLocation.NONE,
    val formatMissing: Boolean = false,
    val replaceTarget: TriathlonPreset? = null,
    val focus: TriathlonFocus? = null,
    val savedRecord: SavedTriathlonRecord? = null
) {
    /** Saisie modifiée depuis l'ouverture ou le dernier enregistrement (le segment ouvert ne compte pas). */
    val changed: Boolean get() = form.copy(expanded = null) != pristine.copy(expanded = null)

    /** Même règle qu'une séance simple : saisie du moteur, distances et départ identiques à l'enregistrement. */
    fun saveStatus(startAtMillis: Long?): SaveStatus {
        val record = savedRecord ?: return SaveStatus.NEW
        val same = calculation?.request == record.request && startAtMillis == record.startAtMillis &&
            SavedTriathlonRecord.distancesOf(form.distances()) == record.distances
        return if (same) SaveStatus.SAVED else SaveStatus.CHANGED
    }
}
