package app.fuel.domain

import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Stock
import app.fuel.reminders.ReminderPlan
import java.math.BigDecimal
import java.math.RoundingMode

/** Autre produit d'un arrêt (ni boisson ni gel : barre, compote…), écrit par son nom (maquette 084-a § 4). */
data class CompanionItem(val name: String, val quantity: Double)

/**
 * Un arrêt du plan d'une séance sans rappel (ticket 084-g, maquette 084-a § 4 et § 5) : ce que l'accompagnateur tend.
 *
 * @property offsetSec temps de séance de l'arrêt (hors pauses).
 * @property drinkMl boisson tendue par l'accompagnateur (mL) : l'eau d'une prise ne vient que des boissons
 * (`ProductFuelMapping`) ; 0 sans boisson.
 * @property gels gels « dans la combinaison » (unités).
 * @property others autres produits, par leur nom.
 * @property label libellé de la prise (repli quand ses produits ne sont plus connus).
 */
data class CompanionStop(
    val intakeId: Long,
    val offsetSec: Int,
    val drinkMl: Double,
    val gels: Double,
    val others: List<CompanionItem>,
    val carbsG: Double,
    val sodiumMg: Double,
    val label: String
) {
    /** Produits connus : sinon l'arrêt s'écrit par son libellé (prise relue sans ses produits). */
    val described: Boolean get() = drinkMl > 0.0 || gels > 0.0 || others.isNotEmpty()
}

/** État d'un arrêt pendant la séance (maquette 084-a § 5, point 5 validé par le porteur). */
enum class StopState {
    /** Heure passée (plus de 5 min) : gris, « heure passée », jamais « pris ». */
    PASSED,

    /** De l'heure de l'arrêt à 5 min après : « Maintenant ». */
    NOW,

    /** Prochain arrêt à venir. */
    NEXT,

    /** Arrêt plus lointain. */
    LATER
}

/**
 * Plan d'une séance **sans rappel pendant l'effort** (`Sport.remindersDuringEffort` faux, natation ; ticket 084-g) :
 * arrêts lus dans les prises enregistrées (échéancier du moteur), heures d'horloge, état de chaque arrêt. L'appli
 * prescrit, elle ne contrôle pas : aucun état « pris », l'arrêt courant avance **seul** 5 min après son heure.
 * Pur, testé en JVM.
 */
object CompanionPlanModel {
    /**
     * Durée de l'état « Maintenant » (maquette 084-a, point 5 validé par le porteur le 08/12/2026) : de l'heure de
     * l'arrêt à 5 min après, puis l'arrêt suivant devient le prochain, sans action.
     */
    const val NOW_WINDOW_MS: Long = 5 * 60_000L

    private const val MS_PER_SECOND = 1_000L

    /** Arrêts de la séance, dans l'ordre du temps. */
    fun stops(details: SessionDetails): List<CompanionStop> {
        val products = details.items.mapNotNull { item ->
            val id = item.productId ?: return@mapNotNull null
            runCatching { id to ProductSnapshot.fromJson(item.productSnapshotJson) }.getOrNull()
        }.toMap()
        return details.orderedIntakes().map { stopOf(it, products) }
    }

    /** Arrêt d'une prise [intake] ; [products] : instantanés par identifiant de produit de la bibliothèque. */
    fun stopOf(intake: ScheduledIntakeEntity, products: Map<Long, ProductSnapshot>): CompanionStop {
        var gels = 0.0
        val others = mutableListOf<CompanionItem>()
        for (portion in Stock.decode(intake.portionsJson)) {
            val product = products[portion.productId] ?: continue
            when (product.type) {
                // L'eau de la prise vient des boissons : leur volume est déjà dans `waterMl`.
                ProductType.DRINK -> Unit

                ProductType.GEL, ProductType.HOMEMADE_GEL -> gels += portion.quantity

                ProductType.BAR, ProductType.FOOD, ProductType.OTHER, ProductType.SALT_TABLET ->
                    others += CompanionItem(product.name, portion.quantity)
            }
        }
        return CompanionStop(
            intakeId = intake.id,
            offsetSec = intake.plannedOffsetSec,
            drinkMl = intake.waterMl,
            gels = gels,
            others = others,
            carbsG = intake.carbsG,
            sodiumMg = intake.sodiumMg,
            label = intake.label
        )
    }

    /** Heures « réelles » : la séance a démarré (départ réel, pauses terminées comprises). */
    fun realTimes(session: SessionEntity): Boolean = session.startedAt != null

    /** Départ : réel si la séance a démarré, sinon prévu (epoch ms). */
    fun departureMs(session: SessionEntity): Long = session.startedAt ?: session.plannedStartAt

    /**
     * Heure d'horloge d'un arrêt (epoch ms) : départ réel + temps de l'arrêt, décalé par les pauses terminées
     * (`ReminderPlan.plannedWallMs`) ; avant le départ, depuis l'heure de départ prévue.
     */
    fun wallMs(session: SessionEntity, offsetSec: Int): Long = if (realTimes(session)) {
        ReminderPlan.plannedWallMs(session, offsetSec)
    } else {
        session.plannedStartAt + offsetSec * MS_PER_SECOND
    }

    /** Fin prévue (epoch ms) : départ + durée, décalée par les pauses terminées. */
    fun endMs(session: SessionEntity): Long = wallMs(session, session.durationMin * SECONDS_PER_MINUTE)

    /**
     * État de chaque arrêt à [nowMs], en temps de séance (figé pendant une pause). Séance pas encore démarrée : le
     * premier arrêt est le prochain, les autres à venir.
     */
    fun states(session: SessionEntity, stops: List<CompanionStop>, nowMs: Long): List<StopState> {
        val started = session.startedAt != null && session.status != SessionStatus.PLANNED
        val elapsed = if (started) ReminderPlan.elapsedMs(session, nowMs) else -1L
        var nextGiven = false
        return stops.map { stop ->
            val at = stop.offsetSec * MS_PER_SECOND
            when {
                started && elapsed >= at + NOW_WINDOW_MS -> StopState.PASSED

                !nextGiven -> {
                    nextGiven = true
                    if (started && elapsed >= at) StopState.NOW else StopState.NEXT
                }

                else -> StopState.LATER
            }
        }
    }

    /** Arrêt mis en avant (« Prochaine prise à » ou « Maintenant ») ; `null` après le dernier. */
    fun current(states: List<StopState>): Int? =
        states.indexOfFirst { it == StopState.NOW || it == StopState.NEXT }.takeIf { it >= 0 }

    /** Temps de séance jusqu'à l'arrêt (ms, négatif s'il est passé). */
    fun untilMs(session: SessionEntity, stop: CompanionStop, nowMs: Long): Long =
        stop.offsetSec * MS_PER_SECOND - ReminderPlan.elapsedMs(session, nowMs)

    /**
     * Glucides affichés sur une ligne d'arrêt (BUG-206) : une décimale quand la valeur n'est pas entière (« 32,5 g »),
     * comme le reste de l'appli, sinon l'entier. Le total somme ces valeurs affichées.
     */
    fun shownCarbs(carbsG: Double): Double = BigDecimal.valueOf(carbsG).setScale(1, RoundingMode.HALF_UP).toDouble()

    /** Au moins une ligne affiche des glucides à une décimale (« 32,5 g ») : la carte empile ses lignes. */
    fun hasDecimalCarbs(stops: List<CompanionStop>): Boolean = stops.any { shownCarbs(it.carbsG) % 1.0 != 0.0 }

    /**
     * BUG-210 : au moins une ligne tend une boisson (« 250 mL ») : la carte empile ses lignes, la colonne du milieu de la
     * disposition en ligne est trop étroite pour « 250 mL » en 22 sp (coupé en « 250 m / L »).
     */
    fun hasDrink(stops: List<CompanionStop>): Boolean = stops.any { it.described && shownDrink(it.drinkMl) > 0.0 }

    /** Boisson affichée sur une ligne d'arrêt (mL entiers, BUG-206). */
    fun shownDrink(drinkMl: Double): Double = BigDecimal.valueOf(drinkMl).setScale(0, RoundingMode.HALF_UP).toDouble()

    /**
     * Totaux du plan (pied de la carte) : glucides (g) et boisson (mL), **somme des valeurs affichées** sur les lignes
     * (BUG-206 : l'accompagnateur qui additionne les lignes retrouve le total).
     */
    fun totals(stops: List<CompanionStop>): Pair<Double, Double> {
        val carbs = stops.fold(BigDecimal.ZERO) { sum, stop -> sum + BigDecimal.valueOf(shownCarbs(stop.carbsG)) }
        val drink = stops.sumOf { shownDrink(it.drinkMl) }
        return carbs.toDouble() to drink
    }

    private const val SECONDS_PER_MINUTE = 60
}
