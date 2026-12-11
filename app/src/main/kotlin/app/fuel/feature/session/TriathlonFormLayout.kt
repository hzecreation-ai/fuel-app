package app.fuel.feature.session

import app.fuel.data.model.IntensityMode
import app.fuel.domain.FieldIssue
import app.fuel.domain.SessionField
import app.fuel.domain.SessionForm
import app.fuel.domain.TriathlonErrorLocation
import app.fuel.domain.TriathlonFieldIssue
import app.fuel.domain.TriathlonForm
import app.fuel.domain.TriathlonLegs
import app.fuel.engine.InputError
import app.fuel.engine.multisport.MultisportLeg

/** Erreur d'un champ de segment à écrire sous le champ (format, contrôle de l'appli, ou moteur). */
sealed interface TriathlonFieldError {
    data class Format(val issue: FieldIssue) : TriathlonFieldError

    data class DistanceOutOfRange(val maxKm: Double) : TriathlonFieldError

    data class SwimTooLong(val maxHours: Int) : TriathlonFieldError

    data class Engine(val error: InputError) : TriathlonFieldError
}

/**
 * Règles de mise en page de la saisie d'un triathlon (ticket 085-d1, maquette § 1.4 et § 1.7, architecte § 1). Pures,
 * testées en JVM : où écrire chaque erreur, quel segment porte « À corriger », quoi mettre dans le bloc « À corriger ».
 */
object TriathlonFormLayout {
    private const val MINUTES_PER_HOUR = 60

    /** Champs affichés dans un segment ouvert : durée, distance, et ceux du mode d'intensité. */
    fun legFields(form: TriathlonForm, leg: MultisportLeg): Set<SessionField> = buildSet {
        add(SessionField.DURATION)
        add(SessionField.DISTANCE)
        when (form.legs.leg(leg).intensityMode) {
            IntensityMode.IF -> addAll(listOf(SessionField.INTENSITY_FACTOR, SessionField.VARIABILITY_INDEX))
            IntensityMode.POWER_VI -> addAll(listOf(SessionField.AVERAGE_POWER, SessionField.VARIABILITY_INDEX))
            IntensityMode.RPE, IntensityMode.LEVEL -> Unit
        }
    }

    /**
     * Erreur sous un champ de segment : format (« Champ obligatoire. », « Valeur illisible. ») et contrôles de l'appli
     * après un « Calculer » refusé ([showErrors]) ; sinon erreur du moteur rendue par ce segment pour ce champ.
     */
    fun fieldError(
        form: TriathlonForm,
        errors: TriathlonErrorLocation,
        showErrors: Boolean,
        leg: MultisportLeg,
        field: SessionField
    ): TriathlonFieldError? {
        if (showErrors) {
            form.fieldIssues(leg)[field]?.let { return TriathlonFieldError.Format(it) }
            if (field == SessionField.DISTANCE && form.distanceUnreadable(leg)) {
                return TriathlonFieldError.Format(FieldIssue.INVALID)
            }
            when (form.triathlonIssues(leg)[field]) {
                TriathlonFieldIssue.DISTANCE_OUT_OF_RANGE ->
                    return TriathlonFieldError.DistanceOutOfRange(TriathlonForm.maxDistanceKm(leg))

                TriathlonFieldIssue.SWIM_DURATION_TOO_LONG ->
                    return TriathlonFieldError.SwimTooLong(TriathlonForm.MAX_SWIM_MINUTES / MINUTES_PER_HOUR)

                null -> Unit
            }
        }
        return errors.byLeg[leg].orEmpty().firstOrNull {
            SessionForm.fieldOf(it) == field
        }?.let(TriathlonFieldError::Engine)
    }

    /** Segment à marquer « À corriger » (contour corail, résumé remplacé). */
    fun legInError(
        form: TriathlonForm,
        errors: TriathlonErrorLocation,
        showErrors: Boolean,
        leg: MultisportLeg
    ): Boolean = (showErrors && leg in form.legsWithIssues()) || errors.byLeg[leg].orEmpty().isNotEmpty()

    /**
     * Bloc « À corriger » au-dessus de « Calculer » : erreurs du moteur qu'aucun champ affiché ne porte, chacune une
     * fois. Erreur d'un seul segment : préfixée du segment (« Vélo : … ») ; erreur commune ou non située
     * (`MULTISPORT_INCONSISTENT`) : texte seul. Erreurs du départ et de la météo : sous leurs champs.
     */
    fun bannerErrors(form: TriathlonForm, errors: TriathlonErrorLocation): List<Pair<MultisportLeg?, InputError>> {
        val hostFields = setOf(SessionField.START_TIME, SessionField.TEMPERATURE, SessionField.HUMIDITY)
        val byLeg = TriathlonLegs.SPORT_LEGS.flatMap { leg ->
            val shown = legFields(form, leg)
            errors.byLeg[leg].orEmpty()
                .filter { error -> SessionForm.fieldOf(error)?.let { it !in shown } ?: true }
                .map { leg to it }
        }
        val shared = errors.shared.filter { error -> SessionForm.fieldOf(error)?.let { it !in hostFields } ?: true }
        return (byLeg + shared.map { null to it } + errors.unlocated.map { null to it }).distinctBy {
            it.second to
                it.first
        }
    }
}
