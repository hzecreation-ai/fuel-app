package app.fuel.engine.multisport

import app.fuel.engine.CalcStep
import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.EngineParameters
import app.fuel.engine.ScheduleParameters
import app.fuel.engine.Sport
import app.fuel.engine.StepId
import app.fuel.engine.StepUnit
import app.fuel.engine.WarningCode
import app.fuel.engine.composition.CompositionTargets
import app.fuel.engine.recovery.RecoveryAdvice
import app.fuel.engine.session.SessionAdvice
import app.fuel.engine.session.SessionInput
import app.fuel.engine.session.SessionResult
import app.fuel.engine.session.compositionTargets

/**
 * Segment d'un triathlon, dans l'ordre fixe de la course (ADR 014, décision du porteur du 07/12/2026) ; [position] = la
 * colonne `session_segment.position` (085-b). [sport] : sport du segment, `null` pour une transition.
 */
enum class MultisportLeg(val position: Int, val sport: Sport?) {
    SWIM(0, Sport.SWIMMING),
    T1(1, null),
    BIKE(2, Sport.CYCLING),
    T2(3, null),
    RUN(4, Sport.RUNNING)
}

/**
 * Entrée de [MultisportEngine] (ADR 014 § 2) : un triathlon, natation → T1 → vélo → T2 → course. Chaque segment sportif
 * est une [SessionInput] **inchangée** (ADR 013 § 2), avec la durée du segment ; l'adaptateur de l'appli
 * (`MultisportRequest` → `MultisportInput`) y recopie les conditions communes (air, poids, sudation, intestin entraîné).
 *
 * Contrat (vérifié par [MultisportEngine.calculate], `InputError.MULTISPORT_INCONSISTENT` sinon) : sports dans l'ordre
 * (natation, vélo, course) ; natation en eau libre sans ravitaillement (décision du porteur du 09/12/2026 :
 * l'adaptateur impose
 * `WaterConditions(OPEN_WATER)` et `feedSupport = false`). Les durées des transitions sont des saisies : une durée
 * négative ou non finie est refusée par le moteur (`DURATION_NOT_POSITIVE`), 0 est accepté.
 *
 * @property t1Minutes / [t2Minutes] durées des transitions, en minutes (aucune prise).
 */
data class MultisportInput(
    val swim: SessionInput,
    val t1Minutes: Double,
    val bike: SessionInput,
    val t2Minutes: Double,
    val run: SessionInput
)

/** Règle du triathlon qui a changé la cible de glucides d'un segment, dans l'ordre d'application. */
enum class CarbAdjustment {
    /** Format court, durée totale ≤ `shortFormatNoCarbsMaxTotalMinutes` : aucun glucide pendant. */
    SHORT_FORMAT_NO_CARBS,

    /** Format court, segment ≤ `shortFormatNoCarbsMaxSegmentMinutes` : aucun glucide sur ce segment. */
    SHORT_SEGMENT_NO_CARBS,

    /** Format court : cible relevée au plancher (`shortFormatMinCarbsGramsPerHour`). */
    SHORT_FORMAT_FLOOR,

    /** Format court : cible ramenée au plafond (`shortFormatMaxCarbsGramsPerHour`). */
    SHORT_FORMAT_CAP,

    /**
     * Course hors format court : cible ramenée au plafond de la course du triathlon (`runCarbCapGramsPerHour`, ou
     * `trainedGutRunCarbCapGramsPerHour` si l'intestin est entraîné ; décision du porteur du 09/12/2026).
     */
    RUN_CAP,

    /** Vélo : rattrapage du déficit de la natation ajouté. */
    CATCH_UP,

    /** Glucides totaux ramenés au plafond total ([TotalCarbsCap]). */
    TOTAL_CAP
}

/**
 * Un segment sportif du triathlon.
 *
 * @property result résultat du segment : celui de `SessionEngine` (durée du segment, règles du sport), cibles de glucides
 * **après** les règles du triathlon (format court, rattrapage, plafond de la course, plafond total) ; étapes `SOFT_CAP`
 * (plafond effectif du segment), `TARGET_PER_HOUR` et `TOTAL` mises à jour ; les autres étapes (dont la cible brute de la
 * méthode) restent celles du segment seul. Natation : aucune prise, ni conseil, ni avertissement « accompagnateur », ni
 * détail de la sueur de la nage (étapes, avertissements et hypothèses de l'eau retirés).
 *
 * **Contrat des glucides du segment (BUG-211)**, cohérent avec la cible finale comme pour une séance simple :
 * - `rawTargetGramsPerHour` = besoin du segment **avant tout plafond** : cible brute du segment seul (méthode du sport,
 *   avant le plafond du sport) et, pour le vélo, la part horaire de **tout** le déficit de la natation (ce que le
 *   triathlon demande au vélo avant que les plafonds ne le limitent ; le détail est dans [MultisportResult.catchUp]) ;
 * - `capped` = un plafond (du sport, de la course du triathlon, du format court, ou le plafond total) a réduit la cible :
 *   cible > 0 et cible < `rawTargetGramsPerHour` ; faux quand une règle met la cible à 0 (`SHORT_FORMAT_NO_CARBS`,
 *   `SHORT_SEGMENT_NO_CARBS` : ce n'est pas un plafond) ou quand seul le plancher du format court a joué ;
 * - avertissements des glucides : `CAPPED_AT_SOFT_CAP` présent si et seulement si `capped` (gardé à sa place s'il y
 *   était, ajouté à la fin sinon) ; `SHORT_SESSION_NO_INTAKE` (« la méthode donne 0 g/h ») retiré si la cible finale
 *   est positive ; les autres avertissements du segment seul sont gardés. Les règles du triathlon appliquées sont dans
 *   [adjustments].
 *
 * **Eau et sodium du segment (ticket 123)** : ceux du segment seul, sauf `EXPECTED_LOSS_ABOVE_TARGET`, retiré du vélo et
 * de la course : la perte de poids attendue est jugée sur le triathlon entier ([MultisportResult.expectedBodyMassLoss],
 * [MultisportResult.hydrationWarnings]). L'étape `EXPECTED_BODY_MASS_LOSS` et la valeur `expectedBodyMassLossPercent`
 * du segment restent celles du segment seul.
 * @property schedule réglages effectifs de l'échéancier du segment : `scheduleFor(sport)` dont seules les fenêtres sans
 * glucides changent (vélo : `multisport.bikeNoCarbFirstMinutes` / `bikeNoCarbLastMinutes`). L'écran Horaires, la séance
 * en cours et les rappels d'un triathlon lisent ces réglages, jamais `scheduleFor(session.sport)`.
 * @property baseCarbsGramsPerHour cible de glucides du segment calculé seul (avant les règles du triathlon ; 0 en
 * natation).
 * @property adjustments règles du triathlon appliquées à ce segment, dans l'ordre.
 */
data class MultisportSegmentResult(
    val leg: MultisportLeg,
    val result: SessionResult,
    val schedule: ScheduleParameters,
    val baseCarbsGramsPerHour: Double,
    val adjustments: List<CarbAdjustment>
) {
    /** Cibles de la composition du segment (`PlanComposer` appelé par segment) ; `stopLimits` nul en triathlon. */
    fun compositionTargets(): CompositionTargets = result.compositionTargets()
}

/**
 * Rattrapage de la natation (ADR 014 § 2, valeurs 5a à 5c du PO) : déficit = besoin théorique de glucides de la nage,
 * réparti uniformément sur tout le vélo, sans dépasser le plafond horaire du vélo ; le reste est abandonné. Glucides
 * seulement : eau et sodium jamais reportés.
 *
 * @property deficitGrams besoin théorique de la nage (`SessionResult.theoreticalCarbs`).
 * @property addedGrams glucides ajoutés au vélo (après le plafond total).
 * @property droppedGrams surplus abandonné (= déficit − ajout) ; signalé au-delà de `catchUpSurplusWarningGrams`.
 */
data class CatchUp(val deficitGrams: Double, val addedGrams: Double, val droppedGrams: Double) {
    /** Ajout horaire réparti sur le vélo de [bikeDurationMinutes] minutes. */
    fun addedGramsPerHour(bikeDurationMinutes: Double): Double = addedGrams / (bikeDurationMinutes / MINUTES_PER_HOUR)
}

/**
 * Plafond des glucides totaux (valeur 6 du PO) : [gramsPerHour] × durée totale, transitions comprises ; [gramsPerHour]
 * = table de plafond selon la durée du vélo (intestin entraîné compris) lue sur la durée totale, ou 60 g/h en format
 * court. [reducedGrams] : glucides retirés pour le respecter (0 s'il ne lie pas).
 */
data class TotalCarbsCap(val gramsPerHour: Double, val grams: Double, val reducedGrams: Double)

/** Totaux de la séance (somme des segments ; transitions à 0). Moyennes horaires sur la durée totale. */
data class MultisportTotals(
    val durationMinutes: Double,
    val carbsGrams: Double,
    val waterMl: Double,
    val sodiumMg: Double
) {
    val carbsGramsPerHour: Double get() = carbsGrams / hours
    val waterMlPerHour: Double get() = waterMl / hours
    val sodiumMgPerHour: Double get() = sodiumMg / hours
    private val hours: Double get() = durationMinutes / MINUTES_PER_HOUR
}

/**
 * Marge d'eau **partagée** sur tout le triathlon (ticket 124, moteur v12 ; décision du porteur du 10/12/2026, revue du PO
 * du ticket 123, § 2) : une seule perte tolérée de 2 % du poids pour l'effort entier (objectif < 2 % **[F]**, Sawka
 * 2007 ; Thomas, Erdman, Burke 2016), au lieu de 2 % par segment.
 * - Marge du triathlon = `hydration.allowedBodyMassLossFraction` × poids ([allowedMl]) − perte de la natation
 *   ([swimMl], aucune boisson) − perte des transitions ([transitionsMl], aucune boisson, sueur au débit du segment
 *   suivant) = [remainingMl] (négatif si la natation et les transitions dépassent déjà la marge).
 * - Le reste, s'il est positif, est réparti entre vélo et course **au prorata de la sueur estimée** de chaque segment
 *   (débit × durée) **[P]** : [bikeMl], [runMl]. Ils deviennent le déficit toléré du segment (étape
 *   `ALLOWED_FLUID_DEFICIT` du vélo et de la course). Reste ≤ 0 : 0 mL chacun, l'eau de chaque segment vise alors son
 *   plafond.
 * - Eau de la course au plus [runWaterCapMlPerHour] (800 mL/h **[P]**, borne haute de la fourchette de 0,4 à 0,8 L/h,
 *   Sawka 2007 ; décision du porteur du 10/12/2026, recette PO du ticket 124) : l'eau de la course au-delà, en mL
 *   ([movedToBikeMl]), est reportée sur le vélo (sa part baisse d'autant, jamais sous 0) ; la course reçoit le déficit
 *   qui ramène son eau au plafond. Ce que le vélo ne peut pas boire (ses garde-fous) reste en perte.
 * - Garde-fous de l'eau inchangés, segment par segment (≤ 80 % de la sueur, ≤ 1 200 mL/h, plafond du sport ; la limite
 *   liée à la sueur passe avant le plancher de 300 mL/h) : la perte cumulée ne vaut exactement 2 % que s'ils ne lient
 *   pas ; elle peut être plus basse (plancher) ou plus haute (plafonds, alors averti).
 *
 * @property allowedMl perte tolérée sur tout le triathlon (mL ; 1 kg ≈ 1 L).
 * @property swimMl perte attendue de la natation (mL).
 * @property transitionsMl perte attendue de T1 + T2 (mL).
 * @property remainingMl [allowedMl] − [swimMl] − [transitionsMl].
 * @property bikeShareMl / [runShareMl] part du reste au prorata de la sueur (mL, ≥ 0), avant le plafond de la course.
 * @property runWaterCapMlPerHour plafond d'eau de la course du triathlon (`multisport.runMaxWaterMlPerHour`).
 * @property movedToBikeMl eau retirée de la course par ce plafond et reportée sur le vélo (mL, 0 s'il ne lie pas).
 * @property bikeMl / [runMl] déficit toléré finalement donné au vélo / à la course (mL ; étape `ALLOWED_FLUID_DEFICIT`
 * du segment) : sans plafond qui lie, leurs parts ; sinon vélo = max(0, part − [movedToBikeMl]), course = (sueur −
 * plafond) × durée.
 */
data class SharedFluidDeficit(
    val allowedMl: Double,
    val swimMl: Double,
    val transitionsMl: Double,
    val remainingMl: Double,
    val bikeShareMl: Double,
    val runShareMl: Double,
    val runWaterCapMlPerHour: Double,
    val movedToBikeMl: Double,
    val bikeMl: Double,
    val runMl: Double
) {
    /**
     * Étapes lisibles par le détail : `ALLOWED_FLUID_DEFICIT` (mL) du triathlon entier ; la part du vélo et celle de la
     * course sont l'étape `ALLOWED_FLUID_DEFICIT` de leur segment.
     */
    val steps: List<CalcStep>
        get() = listOf(CalcStep(StepId.ALLOWED_FLUID_DEFICIT, allowedMl, StepUnit.MILLILITERS))
}

/**
 * Perte de poids attendue **cumulée** du triathlon (ticket 123, moteur v11 ; objectif < 2 % du poids, Sawka 2007 ;
 * Thomas, Erdman, Burke 2016). Perte d'un segment sportif (mL) = (sueur estimée − eau prévue) × durée, natation
 * comprise (aucune boisson pendant la nage) ; transition : aucune boisson, sueur au débit du segment **suivant** (T1 à
 * celui du vélo, T2 à celui de la course ; règle validée par le PO le 10/12/2026 [P], fiche 123). Perte cumulée
 * (%) = somme des pertes / poids retenu.
 *
 * @property swimMl / [t1Ml] / [bikeMl] / [t2Ml] / [runMl] perte attendue de chaque segment, en mL.
 * @property totalMl somme des cinq.
 * @property bodyMassKg poids retenu, celui du vélo (l'adaptateur de l'appli recopie le même poids sur chaque segment).
 * @property percent perte cumulée, en % du poids.
 * @property targetPercent seuil = `hydration.allowedBodyMassLossFraction` × 100 (2 %), le même que pour une séance
 * simple.
 * @property aboveTarget [percent] au-dessus de [targetPercent] (strictement, même comparaison que la séance simple) ;
 * alors `EXPECTED_LOSS_ABOVE_TARGET` est dans [MultisportResult.hydrationWarnings].
 */
data class ExpectedBodyMassLoss(
    val swimMl: Double,
    val t1Ml: Double,
    val bikeMl: Double,
    val t2Ml: Double,
    val runMl: Double,
    val totalMl: Double,
    val bodyMassKg: Double,
    val percent: Double,
    val targetPercent: Double,
    val aboveTarget: Boolean
) {
    /** Étapes lisibles par le détail : `BODY_MASS` (kg) puis `EXPECTED_BODY_MASS_LOSS` (%, perte cumulée). */
    val steps: List<CalcStep>
        get() = listOf(
            CalcStep(StepId.BODY_MASS, bodyMassKg, StepUnit.KILOGRAMS),
            CalcStep(StepId.EXPECTED_BODY_MASS_LOSS, percent, StepUnit.PERCENT)
        )
}

/** Avertissements propres à la séance multisport. */
enum class MultisportWarning {
    /** Rattrapage de la natation : surplus abandonné au-delà de `catchUpSurplusWarningGrams` (valeur 5b du PO). */
    CATCH_UP_SURPLUS_DROPPED
}

/**
 * Résultat de [MultisportEngine].
 *
 * @property totalDurationMinutes natation + T1 + vélo + T2 + course.
 * @property shortFormat format court (durée totale ≤ `shortFormatMaxTotalMinutes`, seuil inclus).
 * @property advice conseils avant / après **une seule fois** pour la séance, ceux de la natation lus sur la durée totale
 * (collation au plus tard `snackLatestMinutesBefore` avant le départ) ; jamais l'avertissement « accompagnateur ».
 * @property recovery récupération CAL-3 de la séance (une fois, après la course).
 * @property expectedBodyMassLoss perte de poids attendue cumulée du triathlon (ticket 123).
 * @property hydrationWarnings avertissements eau et sodium du **triathlon entier**, émis une fois (ticket 123) :
 * `EXPECTED_LOSS_ABOVE_TARGET` si [ExpectedBodyMassLoss.aboveTarget]. Ce code n'est jamais dans les avertissements d'un
 * segment (retiré du vélo et de la course, comme tous ceux de la natation).
 * @property sharedFluidDeficit marge d'eau de 2 % partagée sur tout le triathlon et sa répartition entre vélo et course
 * (ticket 124, moteur v12).
 */
data class MultisportResult(
    val swim: MultisportSegmentResult,
    val t1Minutes: Double,
    val bike: MultisportSegmentResult,
    val t2Minutes: Double,
    val run: MultisportSegmentResult,
    val totalDurationMinutes: Double,
    val shortFormat: Boolean,
    val catchUp: CatchUp,
    val totalCarbsCap: TotalCarbsCap,
    val totals: MultisportTotals,
    val advice: SessionAdvice,
    val recovery: RecoveryAdvice,
    val warnings: List<MultisportWarning>,
    val expectedBodyMassLoss: ExpectedBodyMassLoss,
    val hydrationWarnings: List<WarningCode>,
    val sharedFluidDeficit: SharedFluidDeficit,
    val engineVersion: Int = ENGINE_VERSION,
    val parameters: EngineParameters = EngineParameters.DEFAULT
) {
    /** Segments sportifs dans l'ordre de la course. */
    val segments: List<MultisportSegmentResult> get() = listOf(swim, bike, run)
}

internal const val MINUTES_PER_HOUR = 60.0

/** Millilitres par kilogramme de poids (1 mL d'eau ≈ 1 g). */
internal const val ML_PER_KG = 1_000.0

/** Pour cent. */
internal const val PERCENT = 100.0
