package app.fuel.network.intervals

import app.fuel.network.common.HttpClientFactory
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonElement

/**
 * Puissance moyenne prévue d'une séance vélo, déduite des blocs du `workout_doc` (ticket 096, étude du calcul des
 * glucides §2.1, décision P1 du porteur du 02/12/2026), en **fraction de la FTP** :
 * `Pmoy / FTP = Σ(% FTP du bloc × durée du bloc) / Σ durées des blocs à cible de puissance`.
 * Rampe : moyenne du début et de la fin ; plage sans rampe (« 75-85 % ») : son milieu. Répétitions comptées
 * (imbriquées comprises). Une cible en watts est ramenée en % de la FTP d'Intervals.icu (`icu_ftp`).
 *
 * L'IF reste celui d'Intervals.icu : aucune NP n'est recalculée depuis les blocs (avec des blocs de 30 s, la
 * moyenne glissante de 30 s rendrait l'approximation fausse).
 *
 * Conditions de validité (choix du projet, à confirmer par l'architecte) ; si l'une manque, `null` (calcul
 * actuel, sans erreur) :
 * - aucun bloc libre (`freeride`) ni bloc donné en distance (durée inconnue) ;
 * - au moins [MIN_POWER_COVERAGE] de la durée des blocs en cible de **puissance** (`%ftp` ou watts) : une cible en
 *   zone, en fréquence cardiaque ou en allure est trop imprécise ;
 * - durée totale des blocs à ± [DURATION_TOLERANCE] de la durée prévue (`moving_time`) ;
 * - VI implicite (IF / fraction, c'est-à-dire NP / Pmoy) dans [[MIN_IMPLIED_VI] ; [MAX_IMPLIED_VI]].
 */
object WorkoutAveragePower {
    /** Part minimale de la durée des blocs en cible de puissance. */
    const val MIN_POWER_COVERAGE = 0.90

    /** Écart relatif maximal entre la durée des blocs et la durée prévue de la séance. */
    const val DURATION_TOLERANCE = 0.05

    /** Bornes du VI implicite (NP / Pmoy) retenues (Allen & Coggan : ≤ 1,05 régulier, > 1,2 critérium, VTT). */
    const val MIN_IMPLIED_VI = 1.0
    const val MAX_IMPLIED_VI = 1.3

    /** Marge d'arrondi sur les bornes du VI (une séance à puissance constante donne un VI de 1,0 exactement). */
    private const val VI_EPSILON = 1e-6

    private const val MAX_REPS = 50
    private const val MAX_DEPTH = 4
    private const val MAX_VISITS = 5_000
    private const val MAX_PERCENT = 300.0
    private val POWER_UNITS = setOf("%ftp", "w", "watts")

    /**
     * Fraction de la FTP (0,69 pour 145 W à FTP 210 W), ou `null` si la déduction n'est pas fiable.
     * [intensityFactor] : IF d'Intervals.icu en fraction ; [movingTimeSec] : durée prévue de la séance.
     */
    internal fun fraction(
        raw: JsonElement?,
        ftpWatts: Double?,
        movingTimeSec: Double?,
        intensityFactor: Double?
    ): Double? {
        if (raw == null || intensityFactor == null || !intensityFactor.isFinite()) return null
        val moving = movingTimeSec?.takeIf { it.isFinite() && it > 0 } ?: return null
        val doc = try {
            HttpClientFactory.json.decodeFromJsonElement(WorkoutDocDto.serializer(), raw)
        } catch (e: IllegalArgumentException) {
            return null
        }
        val totals = Totals()
        accumulate(doc.steps.orEmpty(), depth = 0, ftpWatts?.takeIf { it.isFinite() && it > 0 }, totals) ?: return null
        val fraction = when {
            totals.totalSec <= 0.0 -> null
            totals.powerSec < MIN_POWER_COVERAGE * totals.totalSec -> null
            abs(totals.totalSec - moving) > DURATION_TOLERANCE * moving -> null
            else -> totals.powerPercentSec / totals.powerSec / 100.0
        } ?: return null
        if (!(fraction > 0.0)) return null
        val impliedVi = intensityFactor / fraction
        return fraction.takeIf {
            impliedVi >= MIN_IMPLIED_VI - VI_EPSILON && impliedVi <= MAX_IMPLIED_VI + VI_EPSILON
        }
    }

    /** Durées cumulées (s) : toutes les étapes, celles à cible de puissance, et Σ(% FTP × durée). */
    private class Totals(
        var totalSec: Double = 0.0,
        var powerSec: Double = 0.0,
        var powerPercentSec: Double = 0.0,
        var visits: Int = MAX_VISITS
    ) {
        fun add(other: Totals, times: Int) {
            totalSec += other.totalSec * times
            powerSec += other.powerSec * times
            powerPercentSec += other.powerPercentSec * times
        }
    }

    /** Ajoute les [steps] à [out] ; `null` si la déduction est impossible (bloc libre, en distance, trop profond). */
    private fun accumulate(steps: List<StepDto>, depth: Int, ftp: Double?, out: Totals): Unit? {
        for (step in steps) {
            if (out.visits-- <= 0) return null
            val children = step.steps
            if (!children.isNullOrEmpty()) {
                if (depth >= MAX_DEPTH) return null
                val reps = step.reps?.takeIf { it.isFinite() }?.roundToInt()?.coerceIn(1, MAX_REPS) ?: 1
                val inner = Totals(visits = out.visits)
                accumulate(children, depth + 1, ftp, inner) ?: return null
                out.visits = inner.visits
                out.add(inner, reps)
            } else {
                leaf(step, ftp, out) ?: return null
            }
        }
        return Unit
    }

    private fun leaf(step: StepDto, ftp: Double?, out: Totals): Unit? {
        val seconds = step.duration?.takeIf { it.isFinite() && it > 0 }
        if (seconds == null) {
            // Étape en distance : durée inconnue, déduction impossible ; étape vide : ignorée (comme le graphique).
            return if (step.distance?.takeIf { it.isFinite() && it > 0 } != null) null else Unit
        }
        if (step.freeride == true) return null
        out.totalSec += seconds
        val percent = step.power?.let { powerPercent(it, ftp) } ?: return Unit
        out.powerSec += seconds
        out.powerPercentSec += percent * seconds
        return Unit
    }

    /** Intensité moyenne d'une cible de puissance en % FTP (rampe ou plage : milieu) ; `null` si zone ou illisible. */
    private fun powerPercent(target: StepValueDto, ftp: Double?): Double? {
        val units = target.units?.lowercase() ?: "%ftp"
        if (units !in POWER_UNITS) return null
        val start = (target.start ?: target.value)?.takeIf { it.isFinite() } ?: return null
        val end = (target.end ?: target.value ?: start).takeIf { it.isFinite() } ?: start
        val mean = (start + end) / 2.0
        val percent = if (units == "%ftp") mean else ftp?.let { mean / it * 100.0 } ?: return null
        return percent.coerceIn(0.0, MAX_PERCENT)
    }
}
