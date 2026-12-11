package app.fuel.feature.session

import app.fuel.domain.SessionCalculation
import app.fuel.domain.blocksAveragePowerWatts
import app.fuel.engine.CalcStep
import app.fuel.engine.StepId
import app.fuel.engine.WarningCode
import app.fuel.engine.composition.Nutrient
import app.fuel.engine.schedule.IntakeScheduler
import app.fuel.engine.session.AfterAdvice
import app.fuel.engine.session.BeforeAdvice
import app.fuel.engine.session.CarbMethod
import app.fuel.engine.session.IntakesDuringEffort
import app.fuel.engine.session.NoIntakeReason
import app.fuel.ui.components.InfoBlockVariant
import kotlin.math.roundToInt

/** Étapes du calcul d'un nutriment, pour une section du détail (ticket 065, §3.6). */
data class NutrientSteps(val nutrient: Nutrient, val steps: List<CalcStep>)

/** Ligne du détail du calcul : étape du moteur, ou donnée d'entrée propre à l'appli (ticket 096). */
sealed interface DetailRow {
    /** Étape du moteur, avec une précision facultative sous le libellé (ticket 084-f). */
    data class Engine(val step: CalcStep, val note: DetailNote? = null) : DetailRow

    /** Puissance moyenne déduite des blocs de la séance Intervals.icu (ticket 096), en watts. */
    data class BlocksAveragePower(val watts: Double) : DetailRow

    /**
     * Plafond d'eau propre au sport (`SportRules.maxWaterMlPerHour`, ticket 084-f, CA4), en mL/h ; [applied] : c'est lui
     * qui fixe l'eau conseillée.
     */
    data class SportWaterCap(val mlPerHour: Double, val applied: Boolean) : DetailRow
}

/** Précision sous le libellé d'une étape du détail (ticket 084-f). */
sealed interface DetailNote {
    /**
     * Perte de sueur estimée d'après l'eau (sudation dans l'eau, CA5) : température retenue (`null` = valeur par
     * défaut) et combinaison, lues dans les conditions du moteur ; jamais l'air.
     */
    data class WaterSweat(val temperatureCelsius: Double?, val wetsuit: Boolean) : DetailNote

    /**
     * Origine du plafond des glucides retenu (CA4, risque « double plafond » de l'ADR 013) ; [trainedGutAfterMinutes] :
     * durée au-delà de laquelle « intestin entraîné » relève le plafond du sport (`null` = sans condition de durée).
     */
    data class CarbCapOrigin(val origin: CapOrigin, val trainedGutAfterMinutes: Double?) : DetailNote
}

/** D'où vient le plafond des glucides retenu quand le sport a son propre plafond (ticket 084-f, CA4). */
enum class CapOrigin {
    /** Plafond du sport, « intestin entraîné » non coché au profil. */
    SPORT,

    /** Plafond du sport relevé par « intestin entraîné » (coché, séance assez longue). */
    SPORT_TRAINED_GUT,

    /** Plafond du sport ; « intestin entraîné » coché mais sans effet pour cette durée. */
    SPORT_TRAINED_GUT_WITHOUT_EFFECT,

    /** Plafond de la méthode de calcul, plus bas que celui du sport. */
    METHOD,

    /** Triathlon (ticket 085-d1) : plafond du format court (`MultisportParameters.shortFormatMaxCarbsGramsPerHour`). */
    TRI_SHORT_FORMAT,

    /** Triathlon : plafond de la course du triathlon, « intestin entraîné » non coché. */
    TRI_RUN,

    /** Triathlon : plafond de la course du triathlon relevé par « intestin entraîné ». */
    TRI_RUN_TRAINED
}

/**
 * Raison affichée d'une séance sans prise pendant (maquette 084-a § 2), lue dans la décision du moteur
 * (`IntakesDuringEffort.None`) et dans le lieu de nage du catalogue (`WaterVenue.feedSupportPossible`).
 */
enum class NothingDuringReason {
    /** Lieu où aucun ravitaillement n'est possible (piscine). */
    NO_FEED_POSSIBLE,

    /** Ravitaillement possible mais non déclaré (eau libre sans ravitaillement). */
    NO_FEED_SUPPORT,

    /** Séance trop courte pour des prises (`SportRules.minDurationForIntakesMinutes`). */
    SHORT_SESSION,

    /** Le sport n'en prévoit jamais. */
    SPORT
}

/** Ligne des listes « Avant » / « Après » du résultat (ticket 084-f, CA2), dans l'ordre d'affichage. */
sealed interface AdviceRow {
    data class Before(val advice: BeforeAdvice) : AdviceRow

    data class After(val advice: AfterAdvice) : AdviceRow

    /** Récupération CAL-3 (glucides dans les minutes qui suivent), lue dans `carbs.recovery` (décision PO, Q9). */
    data object Recovery : AdviceRow
}

/** Paragraphes de la méthode en bas du détail du calcul (ticket 084-f). */
enum class MethodText {
    POWER,
    PERCEIVED,

    /**
     * Méthode au ressenti d'un sport d'eau à plafond propre, avec prises (natation en eau libre avec ravitaillement,
     * revue du 084-f) : durée minimale des prises et plafonds lus dans les règles appliquées (`method_perceived_swimming`).
     */
    PERCEIVED_WATER_SPORT_CAP,

    /** Eau et sodium d'après l'air (vélo, course, trail). */
    HYDRATION_AIR,

    /** Eau et sodium d'après l'eau (sudation dans l'eau, CA5). */
    HYDRATION_WATER,

    /**
     * Sudation dans l'eau d'une séance sans prise : l'estimation de la perte, sans la phrase sur l'eau conseillée (aucune
     * cible d'eau n'est calculée).
     */
    SWEAT_IN_WATER,

    /** Séance sans prise : rien n'est calculé pour pendant la séance. */
    NOTHING_DURING,
    DISCLAIMER
}

/**
 * Arrêts d'une séance d'eau avec prises (ticket 084-g) : [count] arrêts toutes les [intervalMinutes] min, de
 * [firstMinutes] à [lastMinutes] de nage, rien dans les [noIntakeLastMinutes] dernières minutes. Ticket 119 : au plus
 * [maxCarbsPerIntakeGrams] g de glucides et [maxWaterPerIntakeMl] mL par arrêt (règles du sport ; `null` sans plafond par
 * prise, par exemple une séance relue avec les paramètres du moteur v8).
 */
data class WaterStops(
    val intervalMinutes: Int,
    val count: Int,
    val firstMinutes: Double,
    val lastMinutes: Double,
    val noIntakeLastMinutes: Int,
    val maxCarbsPerIntakeGrams: Double? = null,
    val maxWaterPerIntakeMl: Double? = null
)

/** Ce que l'écran « Action du bas » du résultat propose (ticket 065, §3.5). */
enum class ResultPrimaryAction {
    /** « Enregistrer la séance », « Mettre à jour la séance » ou « Séance enregistrée » (désactivé). */
    Save,

    /** Séance enregistrée et ravito accessible : « Composer le ravito » (ambre). */
    Compose,

    /** Séance sans prise déjà enregistrée : « Modifier » seul (maquette 084-a § 2, ticket 084-f). */
    EditOnly
}

/**
 * Règles d'affichage du résultat et du détail du calcul (ticket 065). Pures, testées en JVM (ADR 009 R3) : le
 * composable ne décide que de l'apparence.
 */
object ResultScreenModel {
    /**
     * Décision du PO (02/12/2026) : corail (`Safety`) = un risque pour la santé demeure même en suivant le conseil,
     * c'est-à-dire la perte de poids au-delà du toléré seulement ; jaune (`Warning`) pour tous les autres (valeur bornée
     * ou ajustée par le moteur, conseil de prudence sur une valeur déjà sûre : eau limitée par la sueur, chaleur…).
     */
    private val SAFETY_WARNINGS = setOf(WarningCode.EXPECTED_LOSS_ABOVE_TARGET)

    fun warningVariant(code: WarningCode): InfoBlockVariant =
        if (code in SAFETY_WARNINGS) InfoBlockVariant.Safety else InfoBlockVariant.Warning

    /**
     * Avertissement de santé (BUG-117) : affiché entre l'en-tête et le totem, lu avant les chiffres. Ce sont les
     * avertissements `Safety` et la forte chaleur (qui reste jaune et ne change que de place).
     */
    fun isHealthWarning(code: WarningCode): Boolean = code in SAFETY_WARNINGS || code == WarningCode.HEAT_STRESS

    /** Avertissements de santé dans l'ordre d'affichage : `Safety` d'abord, puis l'ordre du moteur. */
    fun healthWarnings(warnings: List<WarningCode>): List<WarningCode> =
        warnings.filter(::isHealthWarning).sortedBy { if (warningVariant(it) == InfoBlockVariant.Safety) 0 else 1 }

    /** Autres avertissements, sous le totem et au-dessus du conseil, dans l'ordre du moteur. */
    fun otherWarnings(warnings: List<WarningCode>): List<WarningCode> = warnings.filterNot(::isHealthWarning)

    /** Étapes propres au sodium dans le calcul « eau et sodium » (le reste concerne l'eau). */
    private val SODIUM_STEPS = setOf(
        StepId.SWEAT_SODIUM_CONCENTRATION,
        StepId.SODIUM_NEEDED_PER_HOUR,
        StepId.SODIUM_FLOOR,
        StepId.SODIUM_TARGET_PER_HOUR,
        StepId.SODIUM_TOTAL
    )

    /**
     * Une section par nutriment (§3.6), dans l'ordre glucides, eau, sodium, sans section vide. Les étapes du calcul
     * « eau et sodium » sont réparties : celles du sodium d'un côté, toutes les autres (conditions, sueur, eau) de
     * l'autre ; l'ordre du moteur est conservé dans chaque section.
     */
    fun detailSections(carbSteps: List<CalcStep>, hydrationSteps: List<CalcStep>): List<NutrientSteps> {
        val (sodium, water) = hydrationSteps.partition { it.id in SODIUM_STEPS }
        return listOf(
            NutrientSteps(Nutrient.CARBS, carbSteps),
            NutrientSteps(Nutrient.WATER, water),
            NutrientSteps(Nutrient.SODIUM, sodium)
        ).filter { it.steps.isNotEmpty() }
    }

    /**
     * Lignes d'une section du détail : les étapes du moteur, et pour les glucides la puissance moyenne déduite des
     * blocs de la séance Intervals.icu (ticket 096), placée juste avant le travail par heure qui en découle.
     */
    fun detailRows(section: NutrientSteps, blocksAveragePowerWatts: Double?): List<DetailRow> {
        val rows: List<DetailRow> = section.steps.map(DetailRow::Engine)
        if (section.nutrient != Nutrient.CARBS || blocksAveragePowerWatts == null) return rows
        val index = section.steps.indexOfFirst { it.id == StepId.WORK_PER_HOUR_FROM_PLANNED_WORK }
        if (index < 0) return rows
        return rows.toMutableList().apply { add(index, DetailRow.BlocksAveragePower(blocksAveragePowerWatts)) }
    }

    /** Action principale : « Composer le ravito » dès que la séance enregistrée le permet, sinon l'enregistrement. */
    fun primaryAction(saveStatus: SaveStatus, canCompose: Boolean): ResultPrimaryAction =
        if (canCompose && saveStatus == SaveStatus.SAVED) ResultPrimaryAction.Compose else ResultPrimaryAction.Save

    /** Le bouton d'enregistrement n'est actif que s'il y a quelque chose à enregistrer et rien en cours. */
    fun saveEnabled(saveStatus: SaveStatus, saving: Boolean): Boolean = saveStatus != SaveStatus.SAVED && !saving

    // -----------------------------------------------------------------------------------------------------
    // Séance sans prise pendant, conseils avant / après, détail d'une sudation dans l'eau (ticket 084-f).
    // Tout est lu dans le résultat du moteur (décision, conseils, étapes, règles appliquées) : aucune règle de sport.
    // -----------------------------------------------------------------------------------------------------

    private const val EPSILON = 1e-9

    /** Vrai si le moteur ne prévoit aucune prise pendant la séance (`intakesDuring` = `None`). */
    fun nothingDuring(calculation: SessionCalculation): Boolean = calculation.intakesDuring is IntakesDuringEffort.None

    /** Raison de « rien pendant » ; `null` si des prises sont prévues. */
    fun nothingDuringReason(calculation: SessionCalculation): NothingDuringReason? {
        val none = calculation.intakesDuring as? IntakesDuringEffort.None ?: return null
        return when (none.reason) {
            NoIntakeReason.SPORT -> NothingDuringReason.SPORT

            NoIntakeReason.DURATION -> NothingDuringReason.SHORT_SESSION

            NoIntakeReason.NO_FEED_SUPPORT ->
                if (calculation.request.waterVenue?.feedSupportPossible == true) {
                    NothingDuringReason.NO_FEED_SUPPORT
                } else {
                    NothingDuringReason.NO_FEED_POSSIBLE
                }
        }
    }

    /**
     * Ligne « 0 g glucides · 0 mL eau · 0 mg sodium » sous la raison : seulement là où aucun ravitaillement n'est
     * possible (piscine, maquette 084-a § 2, preuve visible de CA3 du 084).
     */
    fun showsZeroTargets(calculation: SessionCalculation): Boolean =
        nothingDuringReason(calculation) == NothingDuringReason.NO_FEED_POSSIBLE

    /**
     * Action principale selon la décision « prises pendant » (CA1) : jamais « Composer le ravito » pour une séance sans
     * prise ; une fois enregistrée, « Modifier » seul. Séance avec prises : [primaryAction] sans changement.
     */
    fun primaryAction(
        saveStatus: SaveStatus,
        canCompose: Boolean,
        calculation: SessionCalculation
    ): ResultPrimaryAction = when {
        !nothingDuring(calculation) -> primaryAction(saveStatus, canCompose)
        saveStatus == SaveStatus.SAVED -> ResultPrimaryAction.EditOnly
        else -> ResultPrimaryAction.Save
    }

    /**
     * Bloc « À l'arrêt, toutes les N min » d'une séance d'eau avec prises (ticket 084-g, maquette 084-a § 3) : arrêts
     * de la fenêtre des glucides de l'échéancier du moteur (`IntakeScheduler.carbSlots`, intervalle du sport), donc
     * mêmes nombre et bornes que le plan et la carte accompagnateur. Ticket 119 : plafond par arrêt lu dans les règles du sport
     * des paramètres de la séance. `null` hors sport d'eau
     * (`Sport.waterVenues` vide), sans prise pendant, ou sans arrêt.
     */
    fun waterStops(calculation: SessionCalculation): WaterStops? {
        val sport = calculation.request.sport
        if (sport.waterVenues.isEmpty() || nothingDuring(calculation)) return null
        val parameters = calculation.parameters
        val schedule = parameters.scheduleFor(sport)
        val interval = parameters.intervalFor(sport, null)
        val slots = IntakeScheduler(schedule).carbSlots(calculation.durationMinutes, interval)
        if (slots.isEmpty()) return null
        return WaterStops(
            intervalMinutes = interval.roundToInt(),
            count = slots.size,
            firstMinutes = slots.first(),
            lastMinutes = slots.last(),
            noIntakeLastMinutes = schedule.noCarbLastMinutes.roundToInt(),
            maxCarbsPerIntakeGrams = parameters.rulesFor(sport).maxCarbsPerIntakeGrams,
            maxWaterPerIntakeMl = parameters.rulesFor(sport).maxWaterPerIntakeMl
        )
    }

    /** Listes « Avant » / « Après » affichées : seulement si le moteur rend des conseils (règles communes : aucun). */
    fun showsAdvice(calculation: SessionCalculation): Boolean =
        calculation.advice.before.isNotEmpty() || calculation.advice.after.isNotEmpty()

    /**
     * Lignes « Avant », dans l'ordre du moteur ; la collation n'est affichée qu'avec ses quantités (jamais « 0 à 0 g »
     * si le moteur rompait son invariant, revue du 084-f).
     */
    fun beforeRows(calculation: SessionCalculation): List<AdviceRow> = calculation.advice.before
        .filter { it != BeforeAdvice.CARB_SNACK || calculation.advice.snack != null }
        .map(AdviceRow::Before)

    /**
     * Lignes « Après » (CA2, décision PO du 08/12/2026, Q9) : conseils du moteur, avec la récupération CAL-3 placée
     * avant le repas habituel (« bois selon ta soif », « 24 à 30 g de glucides », « ton repas habituel ») ; vide si le
     * moteur ne rend aucun conseil « après ».
     */
    fun afterRows(calculation: SessionCalculation): List<AdviceRow> {
        val after = calculation.advice.after
        if (after.isEmpty()) return emptyList()
        val rows = after.flatMap {
            if (it == AfterAdvice.USUAL_MEAL) {
                listOf(AdviceRow.Recovery, AdviceRow.After(it))
            } else {
                listOf(AdviceRow.After(it))
            }
        }
        return if (AdviceRow.Recovery in rows) rows else rows + AdviceRow.Recovery
    }

    /**
     * Mention « plafonné à N g/h » sous le total des glucides (maquette 084-a § 3) : le plafond retenu, seulement si la
     * cible a été plafonnée et que le sport a son propre plafond ([carbCapOrigin] connu) ; `null` sinon.
     */
    fun cappedCaption(calculation: SessionCalculation): Double? {
        if (!calculation.carbs.values.capped || carbCapOrigin(calculation) == null) return null
        return calculation.carbs.step(StepId.SOFT_CAP)
    }

    /**
     * Origine du plafond des glucides retenu (étape `SOFT_CAP`), quand le sport a son propre plafond
     * (`SportRules.carbSoftCapFor`, lu dans les règles appliquées par le moteur) ; `null` sinon (règles communes, ou
     * séance sans prise : plus d'étape `SOFT_CAP`). Le plafond du sport est demandé aux règles avec les mêmes entrées
     * que le calcul du moteur (intestin entraîné et durée de la saisie).
     */
    fun carbCapOrigin(calculation: SessionCalculation): DetailNote.CarbCapOrigin? {
        val retained = calculation.carbs.step(StepId.SOFT_CAP) ?: return null
        val rules = calculation.rules
        val duration = calculation.request.durationMinutes
        val trainedGut = calculation.request.trainedGut
        val sportCap = rules.carbSoftCapFor(trainedGut, duration) ?: return null
        val untrainedCap = rules.carbSoftCapFor(false, duration) ?: sportCap
        val origin = when {
            sportCap > retained + EPSILON -> CapOrigin.METHOD
            !trainedGut -> CapOrigin.SPORT
            sportCap > untrainedCap + EPSILON -> CapOrigin.SPORT_TRAINED_GUT
            else -> CapOrigin.SPORT_TRAINED_GUT_WITHOUT_EFFECT
        }
        return DetailNote.CarbCapOrigin(origin, rules.trainedGutCarbSoftCapAfterMinutes)
    }

    /** Étapes de la sudation dans l'eau regroupées dans la ligne « Perte de sueur estimée » (CA5, maquette § 3). */
    private val WATER_SWEAT_DETAIL_STEPS = setOf(
        StepId.WATER_TEMPERATURE,
        StepId.WATER_SWEAT_RATE,
        StepId.WETSUIT_SWEAT_FLOOR,
        StepId.BODY_MASS
    )

    /**
     * Sections du détail d'une séance (ticket 084-f) : celles de [detailSections] ; pour une séance sans prise, la
     * section des glucides (où ne reste que la durée, note technique (b) du 084) n'est pas affichée : la durée figure
     * déjà dans la section de l'eau.
     */
    fun detailSections(calculation: SessionCalculation): List<NutrientSteps> {
        val sections = detailSections(calculation.carbs.steps, calculation.hydration.steps)
        return if (nothingDuring(calculation)) sections.filterNot { it.nutrient == Nutrient.CARBS } else sections
    }

    /**
     * Lignes d'une section du détail d'une séance (ticket 084-f) : celles de [detailRows], puis
     * - glucides : l'étape « Plafond » porte son origine quand le sport a son propre plafond (CA4) ;
     * - eau, sudation dans l'eau (`conditions.water` connu) : la température de l'eau, la ligne de la table, le minimum
     *   en combinaison et le poids sont regroupés dans « Perte de sueur estimée », qui cite l'eau retenue (CA5 : ni
     *   profil, ni intensité, ni poids, jamais l'air) ;
     * - eau : le plafond d'eau propre au sport, après le maximum d'eau, « appliqué » quand il fixe l'eau conseillée.
     * Règles communes (vélo, course, trail) : lignes de [detailRows] inchangées.
     */
    fun detailRows(section: NutrientSteps, calculation: SessionCalculation): List<DetailRow> {
        val rows = detailRows(section, calculation.request.blocksAveragePowerWatts)
        return when (section.nutrient) {
            Nutrient.CARBS -> {
                val origin = carbCapOrigin(calculation) ?: return rows
                rows.map { if (it is DetailRow.Engine && it.step.id == StepId.SOFT_CAP) it.copy(note = origin) else it }
            }

            Nutrient.WATER -> waterRows(rows, calculation)

            Nutrient.SODIUM -> rows
        }
    }

    private fun waterRows(rows: List<DetailRow>, calculation: SessionCalculation): List<DetailRow> {
        val water = calculation.hydration.conditions.water
        val folded = if (water == null) {
            rows
        } else {
            rows.mapNotNull { row ->
                val step = (row as? DetailRow.Engine)?.step
                when (step?.id) {
                    in WATER_SWEAT_DETAIL_STEPS -> null

                    StepId.SWEAT_RATE ->
                        DetailRow.Engine(step, DetailNote.WaterSweat(water.temperatureCelsius, water.wetsuit))

                    else -> row
                }
            }
        }
        val sportMax = calculation.rules.maxWaterMlPerHour ?: return folded
        val target = calculation.hydration.step(StepId.WATER_TARGET_PER_HOUR) ?: return folded
        val index = folded.indexOfFirst { it is DetailRow.Engine && it.step.id == StepId.WATER_CEILING }
        if (index < 0) return folded
        val cap = DetailRow.SportWaterCap(sportMax, applied = target >= sportMax - EPSILON)
        return folded.toMutableList().apply { add(index + 1, cap) }
    }

    /**
     * Paragraphes de la méthode (ticket 084-f) : méthode des glucides seulement si des prises sont prévues ; eau et
     * sodium d'après l'eau pour une sudation dans l'eau (jamais l'air, CA5), sinon d'après l'air ; sans prise, seulement
     * l'estimation de la perte de sueur dans l'eau (pas d'eau conseillée) ; puis l'avertissement.
     */
    fun methodTexts(calculation: SessionCalculation): List<MethodText> {
        val nothingDuring = nothingDuring(calculation)
        val carbs = when {
            nothingDuring -> MethodText.NOTHING_DURING
            calculation.carbMethod == CarbMethod.POWER -> MethodText.POWER
            usesWaterSportCapMethod(calculation) -> MethodText.PERCEIVED_WATER_SPORT_CAP
            else -> MethodText.PERCEIVED
        }
        val hydration = when {
            showsAirConditions(calculation) -> MethodText.HYDRATION_AIR
            nothingDuring -> MethodText.SWEAT_IN_WATER
            else -> MethodText.HYDRATION_WATER
        }
        return listOf(carbs, hydration, MethodText.DISCLAIMER)
    }

    /**
     * Texte de méthode propre à un sport d'eau à plafond des glucides (le texte commun cite 90 g/h et le trail) : séance
     * dans l'eau avec un lieu saisi, et règles appliquées qui donnent tous les chiffres du texte (durée minimale des
     * prises, plafond du sport, plafond « intestin entraîné » et sa durée). Aucune comparaison du sport.
     */
    private fun usesWaterSportCapMethod(calculation: SessionCalculation): Boolean {
        val rules = calculation.rules
        return calculation.request.waterVenue != null &&
            rules.carbSoftCapGramsPerHour != null &&
            rules.trainedGutCarbSoftCapGramsPerHour != null &&
            rules.trainedGutCarbSoftCapAfterMinutes != null
    }

    /**
     * Conditions de l'air (température, humidité, profil de sudation) à citer : jamais pour une sudation dans l'eau,
     * où elles ne sont que les défauts des paramètres (notes des revues du 084-b et du 084-e).
     */
    fun showsAirConditions(calculation: SessionCalculation): Boolean = calculation.hydration.conditions.water == null
}
