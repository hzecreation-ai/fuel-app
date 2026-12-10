package app.fuel.engine

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

/**
 * Paramètres de l'échéancier des prises (RAV-4, RAP-2 CA2, architecture §6.5, ticket 007). **À valider (D1).**
 *
 * @property defaultIntervalMinutes intervalle entre deux prises. Défaut 20 min (RAV-4 CA1, hypothèse des besoins).
 * @property minIntervalMinutes / [maxIntervalMinutes] intervalles acceptés. Défaut 5–120 min (garde-fous).
 * @property noCarbFirstMinutes aucune prise de glucides avant. Défaut 10 min (RAV-4 CA2, hypothèse des besoins).
 * @property noCarbLastMinutes aucune prise de glucides dans les dernières minutes. Défaut 15 min (RAV-4 CA2).
 * @property maxLabelLength longueur maximale d'un libellé de prise. Défaut 40 caractères (RAP-2 CA2, relais montre).
 * @property minDurationMinutes / [maxDurationMinutes] durées acceptées. Défaut 1 min – 48 h.
 * @property maxQuantity quantité maximale d'une ligne (unités). Défaut 1 000, comme la composition (BUG-011).
 * @property maxIntakes nombre maximal de prises d'un échéancier. Défaut 600 : au-dessus des 575 créneaux possibles
 * (48 h toutes les 5 min), donc atteint seulement par des ajouts manuels (BUG-011). Les rappels n'en programment
 * que les prochaines (ticket 015, limite Android des alarmes).
 * @property hydrationRhythmChoicesMinutes rythmes proposés pour boire en continu (ticket 028). Défaut 10, 15 ou 20 min
 * (décision du porteur du 28/11/2026).
 * @property defaultHydrationRhythmMinutes rythme par défaut. Défaut 10 min (ticket 028).
 * @property minHydrationPlanMinutes en dessous, pas de plan de boisson imposé : on boit selon la soif. Défaut 0 min
 * depuis la version 6 (BUG-082 : une boisson au plan est suivie même en sortie courte) ; 60 min jusqu'à la version 5
 * (ticket 028, CA5).
 * @property reminderMergeWindowMinutes un rappel de boisson à moins de cet écart d'un rappel de prise est fusionné
 * avec lui. Défaut 3 min (ticket 028, CA4).
 * @property windowsApplyToAllIntakes les fenêtres sans prise ([noCarbFirstMinutes], [noCarbLastMinutes]) valent aussi
 * pour l'eau plate et le sel, et pas seulement pour les glucides (ticket 084-c, CA3 bis ; décision PO du 08/12/2026 liée
 * à Q2). Faux dans le bloc commun ; vrai seulement dans les réglages **effectifs** d'un sport sans piste « boire en
 * continu » (`EngineParameters.scheduleFor`, natation). Jamais écrit quand il est faux ([EncodeDefault.Mode.NEVER]) :
 * le bloc `schedule` enregistré et les réglages effectifs des sports à terre gardent exactement leur JSON d'avant la
 * version 8 (corpus figé v7) ; relu absent, il vaut faux, comportement d'avant.
 * @property largeIntakeCarbsGrams / [largeIntakeWaterMl] seuils d'alerte « grosse prise d'un coup » de l'échéancier
 * (ticket 119, moteur v9) : une prise au-delà lève `LARGE_INTAKE` ([app.fuel.engine.schedule.IntakeSchedule.largeIntake]).
 * `null` dans le bloc commun ; remplis seulement dans les réglages **effectifs** d'un sport qui a un plafond par prise
 * (`EngineParameters.scheduleFor` : plafond × (1 + `composition.inRangeTolerance`), 66 g / 330 mL en natation). Jamais
 * écrits quand ils sont nuls ([EncodeDefault.Mode.NEVER]) : JSON du bloc commun et des sports à terre inchangé.
 */
@Serializable
data class ScheduleParameters(
    val defaultIntervalMinutes: Double = 20.0,
    val minIntervalMinutes: Double = 5.0,
    val maxIntervalMinutes: Double = 120.0,
    val noCarbFirstMinutes: Double = 10.0,
    val noCarbLastMinutes: Double = 15.0,
    val maxLabelLength: Int = 40,
    val minDurationMinutes: Double = 1.0,
    val maxDurationMinutes: Double = 48.0 * 60.0,
    val maxQuantity: Double = 1_000.0,
    val maxIntakes: Int = 600,
    val hydrationRhythmChoicesMinutes: List<Double> = listOf(10.0, 15.0, 20.0),
    val defaultHydrationRhythmMinutes: Double = 10.0,
    val minHydrationPlanMinutes: Double = 0.0,
    val reminderMergeWindowMinutes: Double = 3.0,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val windowsApplyToAllIntakes: Boolean = false,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val largeIntakeCarbsGrams: Double? = null,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val largeIntakeWaterMl: Double? = null
) {
    init {
        val positives =
            listOf(minIntervalMinutes, maxIntervalMinutes, minDurationMinutes, maxDurationMinutes, maxQuantity)
        require(maxIntakes > 0) { "maxIntakes must be > 0" }
        require(positives.all(::isPositiveFinite)) { "schedule parameters must be finite and > 0" }
        require(maxIntervalMinutes >= minIntervalMinutes) { "invalid interval range" }
        require(defaultIntervalMinutes in minIntervalMinutes..maxIntervalMinutes) { "default interval out of range" }
        require(noCarbFirstMinutes.isFinite() && noCarbFirstMinutes >= 0.0) { "noCarbFirstMinutes must be >= 0" }
        require(noCarbLastMinutes.isFinite() && noCarbLastMinutes >= 0.0) { "noCarbLastMinutes must be >= 0" }
        require(maxLabelLength >= MIN_LABEL_LENGTH) { "maxLabelLength must be >= $MIN_LABEL_LENGTH" }
        require(maxDurationMinutes > minDurationMinutes) { "invalid duration range" }
        require(hydrationRhythmChoicesMinutes.isNotEmpty()) { "hydration rhythm choices must not be empty" }
        require(hydrationRhythmChoicesMinutes.all(::isPositiveFinite)) { "hydration rhythms must be finite and > 0" }
        require(defaultHydrationRhythmMinutes in hydrationRhythmChoicesMinutes) { "default rhythm not in choices" }
        require(minHydrationPlanMinutes.isFinite() && minHydrationPlanMinutes >= 0.0) { "invalid minHydrationPlan" }
        require(reminderMergeWindowMinutes.isFinite() && reminderMergeWindowMinutes >= 0.0) { "invalid merge window" }
        require(listOfNotNull(largeIntakeCarbsGrams, largeIntakeWaterMl).all(::isPositiveFinite)) {
            "large intake thresholds must be finite and > 0"
        }
    }

    companion object {
        /** En dessous, un libellé lisible (« Gel… ») n'est plus possible. */
        const val MIN_LABEL_LENGTH: Int = 8
    }
}
