package app.fuel.feature.home

import app.fuel.engine.session.BeforeAdvice
import app.fuel.engine.session.SessionAdvice
import java.time.Instant
import java.time.ZoneId

/**
 * Conseil « avant » placé à l'heure d'horloge (ticket 084-g, maquette 084-a § 5, écran 4) : de [fromMs] à [toMs]
 * (« 04:00 – 05:00 »), ou « Avant [toMs] » quand [fromMs] est `null`.
 */
data class TimedAdvice(
    val advice: BeforeAdvice,
    val fromMs: Long?,
    val toMs: Long,
    /** Collation : glucides de [snackMinG] à [snackMaxG] (moteur, `CarbSnackAdvice`) ; `null` pour un autre conseil. */
    val snackMinG: Double? = null,
    val snackMaxG: Double? = null
)

/**
 * Heures d'horloge des conseils « avant » d'une séance sans prise, sur la carte de l'accueil (ticket 084-g). Les codes
 * viennent du moteur (`SessionAdvice.before`, règles du sport) ; seule leur **mise en heures** est ici, d'après les
 * moments déjà écrits sur le résultat (« 2 à 3 h avant », « Au moins 2 h avant ») ; la collation lit sa fenêtre dans
 * le moteur (`CarbSnackAdvice.withinMinutesBefore`). Pur, testé en JVM.
 */
object HomeAdviceModel {
    /** « 2 à 3 h avant » (chaîne `result_advice_carb_meal_moment`). */
    private const val MEAL_FROM_HOURS = 3L
    private const val MEAL_TO_HOURS = 2L

    /** « Au moins 2 h avant » (chaîne `result_advice_water_glass_moment`). */
    private const val WATER_HOURS = 2L

    private const val MS_PER_MINUTE = 60_000L
    private const val MS_PER_HOUR = 60 * MS_PER_MINUTE

    /** Conseils « avant » de [advice] pour un départ à [startMs], dans l'ordre du moteur. */
    fun timed(advice: SessionAdvice, startMs: Long): List<TimedAdvice> = advice.before.mapNotNull { code ->
        when (code) {
            BeforeAdvice.CARB_MEAL ->
                TimedAdvice(code, startMs - MEAL_FROM_HOURS * MS_PER_HOUR, startMs - MEAL_TO_HOURS * MS_PER_HOUR)

            BeforeAdvice.WATER_GLASS -> TimedAdvice(code, null, startMs - WATER_HOURS * MS_PER_HOUR)

            // Sans quantités (invariant du moteur non tenu), pas de ligne : même règle que le résultat.
            BeforeAdvice.CARB_SNACK -> advice.snack?.let { snack ->
                TimedAdvice(
                    code,
                    startMs - Math.round(snack.withinMinutesBefore * MS_PER_MINUTE),
                    startMs,
                    snack.minCarbGrams,
                    snack.maxCarbGrams
                )
            }
        }
    }
}

/** Heure d'horloge « 04:00 » d'un instant (epoch ms) dans [zone]. */
internal fun clockOf(epochMs: Long, zone: ZoneId): String =
    HomeHeadlineModel.time(Instant.ofEpochMilli(epochMs).atZone(zone).toLocalTime())
