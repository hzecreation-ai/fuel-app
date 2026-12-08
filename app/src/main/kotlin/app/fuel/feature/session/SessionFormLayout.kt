package app.fuel.feature.session

import app.fuel.data.model.IntensityMode
import app.fuel.domain.SessionField
import app.fuel.domain.SessionForm
import app.fuel.engine.InputError

/**
 * Règles d'affichage du formulaire « Nouvelle séance » / « Modifier la séance » en direction J (ticket 075) et du
 * retour protégé (BUG-112). Pures, testées sur la JVM.
 */
internal object SessionFormLayout {
    /** Au-delà de 130 % de police, deux champs côte à côte s'empilent (spécifications J §2 `FuelTextField`, CA4). */
    const val STACK_FONT_SCALE: Float = 1.3f
    private const val SCALE_EPSILON = 0.001f

    fun stacksFields(fontScale: Float): Boolean = fontScale > STACK_FONT_SCALE + SCALE_EPSILON

    /** Champs affichés pour cette saisie (même règle que l'écran). */
    fun visibleFields(form: SessionForm): Set<SessionField> = buildSet {
        add(SessionField.START_TIME)
        add(SessionField.DURATION)
        if (form.sport.supportsCourseEstimate) {
            add(SessionField.DISTANCE)
            add(SessionField.ELEVATION)
        }
        when (form.intensityMode) {
            IntensityMode.IF -> addAll(listOf(SessionField.INTENSITY_FACTOR, SessionField.VARIABILITY_INDEX))
            IntensityMode.POWER_VI -> addAll(listOf(SessionField.AVERAGE_POWER, SessionField.VARIABILITY_INDEX))
            IntensityMode.RPE, IntensityMode.LEVEL -> Unit
        }
        // Sport d'eau (ticket 084-e) : « Conditions de l'eau » à la place de la météo de l'air.
        if (form.usesAirWeather) {
            add(SessionField.TEMPERATURE)
            add(SessionField.HUMIDITY)
        } else {
            add(SessionField.WATER_TEMPERATURE)
        }
    }

    /**
     * Bloc « Conditions de l'eau » déplié : demandé par le sportif, ou forcé tant que la température de l'eau est en
     * erreur (maquette 084-a, écran 4 : l'erreur reste visible, la saisie n'est pas effacée).
     */
    fun waterSettingsExpanded(requested: Boolean, waterError: Boolean): Boolean = requested || waterError

    /**
     * Sports proposés dans le choix du formulaire : ceux offerts ([offered], natation masquée, D6), plus le sport de la
     * saisie s'il n'en fait pas partie (formulaire ouvert avec le sport fixé, tests du 084-e), pour que le choix
     * affiché soit toujours sélectionné.
     */
    fun <T> sportChoices(offered: List<T>, current: T): List<T> = if (current in offered) offered else offered + current

    /** Erreur du moteur à écrire sous [field] (CA3 : contour + icône + phrase sur le champ), la première s'il y en a. */
    fun fieldError(errors: List<InputError>, field: SessionField): InputError? =
        errors.firstOrNull { SessionForm.fieldOf(it) == field }

    /**
     * Erreurs du bloc « À corriger » : celles qui ne désignent aucun champ affiché (ex. FTP du profil). Les autres sont
     * écrites sous leur champ, une seule fois.
     */
    fun bannerErrors(errors: List<InputError>, form: SessionForm): List<InputError> {
        val visible = visibleFields(form)
        return errors.filter { error -> SessionForm.fieldOf(error)?.let { it !in visible } ?: true }
    }

    /**
     * BUG-112 : quitter le parcours demande confirmation s'il y a une saisie non enregistrée
     * ([NewSessionUiState.hasUnsavedChanges]) ; jamais pendant la lecture de la séance à modifier ni pendant le calcul
     * direct d'une séance de l'accueil (rien n'est encore à l'écran).
     *
     * BUG-144 : « résultat recalculé non enregistré » ne compte que s'il y a un résultat. En modification, la séance
     * enregistrée est posée dès l'ouverture, sans calcul : `saveStatus` vaut alors `CHANGED` alors que rien n'a bougé.
     */
    fun confirmsLeave(state: NewSessionUiState): Boolean {
        val form = state.form ?: return false
        if (state.edit.unavailable != null || state.edit.deleted || state.autoCalculating || state.edit.loading) {
            return false
        }
        val recalculated = state.calculation != null && state.saveStatus == SaveStatus.CHANGED
        return form != state.pristineForm || recalculated
    }
}
