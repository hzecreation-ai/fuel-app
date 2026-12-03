package app.fuel.feature.fueling

import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SessionItemEntity
import app.fuel.data.model.IntakeKind
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.Stock
import app.fuel.data.repository.PlannedIntake
import app.fuel.domain.PlanItem
import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.ScheduleParameters
import app.fuel.engine.WarningCode
import app.fuel.engine.composition.FuelItem
import app.fuel.engine.composition.PlanLine
import app.fuel.engine.schedule.IntakeSchedule
import app.fuel.engine.schedule.ScheduledIntake
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.serialization.Serializable

// Échéancier des prises (ticket 014) : conversions pures entre l'échéancier du moteur, son état sauvegardé
// (SavedStateHandle) et les prises enregistrées dans la séance (`ScheduledIntakeEntity`, une ligne par prise).

/** Copie sérialisable d'un `FuelItem`. */
@Serializable
data class StoredItem(
    val id: String,
    val carbsGrams: Double,
    val sodiumMg: Double,
    val waterMl: Double,
    val fructoseRatio: Double? = null
)

@Serializable
data class StoredLine(val item: StoredItem, val quantity: Double)

@Serializable
data class StoredIntake(
    val index: Int,
    val atMinutes: Double,
    val portions: List<StoredLine>,
    val label: String,
    val carbsGrams: Double,
    val waterMl: Double,
    val sodiumMg: Double
)

/** Copie sérialisable d'un [IntakeSchedule] (survie à la mort du processus). Avertissements stockés par leur nom. */
@Serializable
data class StoredSchedule(
    val durationMinutes: Double,
    val intervalMinutes: Double,
    val intakes: List<StoredIntake>,
    val unplaced: List<StoredLine>,
    val carbsGrams: Double,
    val waterMl: Double,
    val sodiumMg: Double,
    val warnings: List<String>,
    val names: Map<String, String>,
    val engineVersion: Int,
    val parameters: ScheduleParameters
)

/**
 * Prise relue depuis la séance enregistrée : le moteur la voit comme un seul élément `r<n>` (valeurs = totaux de la
 * prise, quantité 1). [key] : clé du produit principal dans le plan (via `sessionItemId`), [kind] et [label] : ceux
 * enregistrés ; [portions] : part de chaque produit (ticket 049, pour le décompte du stock), reprise à l'enregistrement.
 */
@Serializable
data class RestoredIntake(
    val key: String?,
    val kind: IntakeKind,
    val label: String,
    val portions: List<StoredPortion> = emptyList()
)

/** Part d'un produit dans une prise relue (ticket 049) : [quantity] unités du produit [productId]. */
@Serializable
data class StoredPortion(val productId: Long, val quantity: Double)

object ScheduleMapping {
    /** Préfixe des éléments relus (`r1`, `r2`…) : jamais une clé du plan (`p`, `h`, `s`). */
    const val RESTORED_PREFIX = "r"

    private const val SECONDS_PER_MINUTE = 60.0
    private const val EPSILON = 1e-9

    fun FuelItem.toStored() = StoredItem(id, carbsGrams, sodiumMg, waterMl, fructoseRatio)

    fun StoredItem.toItem() = FuelItem(id, carbsGrams, sodiumMg, waterMl, fructoseRatio)

    private fun PlanLine.toStored() = StoredLine(item.toStored(), quantity)

    private fun StoredLine.toLine() = PlanLine(item.toItem(), quantity)

    fun toStored(schedule: IntakeSchedule): StoredSchedule = StoredSchedule(
        durationMinutes = schedule.durationMinutes,
        intervalMinutes = schedule.intervalMinutes,
        intakes = schedule.intakes.map {
            StoredIntake(
                it.index,
                it.atMinutes,
                it.portions.map { p -> p.toStored() },
                it.label,
                it.carbsGrams,
                it.waterMl,
                it.sodiumMg
            )
        },
        unplaced = schedule.unplaced.map { it.toStored() },
        carbsGrams = schedule.carbsGrams,
        waterMl = schedule.waterMl,
        sodiumMg = schedule.sodiumMg,
        warnings = schedule.warnings.map { it.name },
        names = schedule.names,
        engineVersion = schedule.engineVersion,
        parameters = schedule.parameters
    )

    fun fromStored(stored: StoredSchedule): IntakeSchedule = IntakeSchedule(
        durationMinutes = stored.durationMinutes,
        intervalMinutes = stored.intervalMinutes,
        intakes = stored.intakes.map {
            ScheduledIntake(
                it.index,
                it.atMinutes,
                it.portions.map { p -> p.toLine() },
                it.label,
                it.carbsGrams,
                it.waterMl,
                it.sodiumMg
            )
        },
        unplaced = stored.unplaced.map { it.toLine() },
        carbsGrams = stored.carbsGrams,
        waterMl = stored.waterMl,
        sodiumMg = stored.sodiumMg,
        warnings = stored.warnings.mapNotNull { name -> WarningCode.entries.firstOrNull { it.name == name } },
        names = stored.names,
        engineVersion = stored.engineVersion,
        parameters = stored.parameters
    )

    /**
     * Prises à enregistrer (statut `PENDING`, décalage `atMinutes` en secondes) : une ligne par prise, rattachée
     * au produit principal de la prise (le plus de glucides, puis d'eau, puis de sodium) pour `replacePlan`, avec la
     * part de chaque produit de la bibliothèque (ticket 049, [portionsOf]).
     */
    fun toPlannedIntakes(
        schedule: IntakeSchedule,
        lines: List<PlanItem>,
        restored: Map<String, RestoredIntake> = emptyMap()
    ): List<PlannedIntake> = schedule.intakes.map { intake ->
        val main = intake.portions.maxWithOrNull(
            compareBy<PlanLine>(
                { it.item.carbsGrams * it.quantity },
                { it.item.waterMl * it.quantity },
                { it.item.sodiumMg * it.quantity }
            ).thenByDescending { it.item.id }
        )
        val key = main?.item?.id?.let { id -> if (id in restored) restored.getValue(id).key else id }
        val itemIndex = lines.indexOfFirst { it.key == key }.takeIf { it >= 0 }
        PlannedIntake(
            itemIndex = itemIndex,
            intake = ScheduledIntakeEntity(
                sessionId = 0,
                plannedOffsetSec = (intake.atMinutes * SECONDS_PER_MINUTE).roundToInt(),
                kind = kindOf(intake, restored),
                label = intake.label,
                carbsG = intake.carbsGrams,
                waterMl = intake.waterMl,
                sodiumMg = intake.sodiumMg,
                status = IntakeStatus.PENDING,
                portionsJson = Stock.encode(Stock.portionsOf(portionsOf(intake, lines, restored)))
            )
        )
    }

    /**
     * Unités de chaque produit de la bibliothèque dans [intake] (ticket 049) : une portion du plan compte pour son
     * produit ([PlanItem.productId]) ; une prise relue (`r<n>`) reprend ses parts enregistrées, multipliées par sa
     * quantité. Une portion sans produit (gel maison calculé, produit purgé) ne compte pas.
     */
    fun portionsOf(
        intake: ScheduledIntake,
        lines: List<PlanItem>,
        restored: Map<String, RestoredIntake> = emptyMap()
    ): List<Pair<Long, Double>> {
        val productOfKey = lines.mapNotNull { line -> line.productId?.let { line.key to it } }.toMap()
        return intake.portions.flatMap { portion ->
            val info = restored[portion.item.id]
            if (info != null) {
                info.portions.map { it.productId to it.quantity * portion.quantity }
            } else {
                listOfNotNull(productOfKey[portion.item.id]?.let { it to portion.quantity })
            }
        }
    }

    /** `DRINK` : seulement des boissons ; `EAT` : seulement des solides ; `BOTH` sinon. */
    fun kindOf(intake: ScheduledIntake, restored: Map<String, RestoredIntake> = emptyMap()): IntakeKind {
        val kinds = intake.portions.map { portion ->
            restored[portion.item.id]?.kind ?: if (portion.item.isDrink) IntakeKind.DRINK else IntakeKind.EAT
        }.toSet()
        return when {
            IntakeKind.BOTH in kinds || kinds.size > 1 -> IntakeKind.BOTH
            kinds.singleOrNull() == IntakeKind.DRINK -> IntakeKind.DRINK
            else -> IntakeKind.EAT
        }
    }

    /**
     * Échéancier relu depuis la séance : une prise par ligne `PENDING`, dans l'ordre du temps ; chaque prise est un
     * seul élément `r<n>` (voir [RestoredIntake]). Les produits non placés ne sont plus connus (liste vide) :
     * l'écran compare les totaux au plan. Les avertissements sont à recalculer par le moteur.
     */
    fun fromSaved(
        rows: List<ScheduledIntakeEntity>,
        items: List<SessionItemEntity>,
        durationMinutes: Double,
        intervalMinutes: Double,
        names: Map<String, String>,
        parameters: ScheduleParameters
    ): Pair<IntakeSchedule, Map<String, RestoredIntake>> {
        val pending = rows.filter { it.status == IntakeStatus.PENDING }
            .sortedWith(compareBy({ it.plannedOffsetSec }, { it.id }))
        val keyOfItem = items.associate { it.id to PlanItem.of(it).key }
        val restored = mutableMapOf<String, RestoredIntake>()
        val intakes = pending.mapIndexed { i, row ->
            val id = "$RESTORED_PREFIX${i + 1}"
            restored[id] = RestoredIntake(
                row.sessionItemId?.let { keyOfItem[it] },
                row.kind,
                row.label,
                Stock.decode(row.portionsJson).map { StoredPortion(it.productId, it.quantity) }
            )
            val item = FuelItem(id, row.carbsG, row.sodiumMg, row.waterMl)
            ScheduledIntake(
                index = i + 1,
                atMinutes = row.plannedOffsetSec / SECONDS_PER_MINUTE,
                portions = listOf(PlanLine(item, 1.0)),
                label = row.label,
                carbsGrams = row.carbsG,
                waterMl = row.waterMl,
                sodiumMg = row.sodiumMg
            )
        }
        val schedule = IntakeSchedule(
            durationMinutes = durationMinutes,
            intervalMinutes = intervalMinutes,
            intakes = intakes,
            unplaced = emptyList(),
            carbsGrams = intakes.sumOf { it.carbsGrams },
            waterMl = intakes.sumOf { it.waterMl },
            sodiumMg = intakes.sumOf { it.sodiumMg },
            warnings = emptyList(),
            names = names + restored.mapValues { it.value.label },
            engineVersion = ENGINE_VERSION,
            parameters = parameters
        )
        return schedule to restored.toMap()
    }

    /**
     * Après un recalcul du moteur, une prise relue restée seule garde son libellé enregistré (le moteur y
     * ajouterait « n mL » pour une boisson, la quantité étant déjà dans le libellé).
     */
    fun restoreLabels(schedule: IntakeSchedule, restored: Map<String, RestoredIntake>): IntakeSchedule =
        if (restored.isEmpty()) {
            schedule
        } else {
            schedule.copy(
                intakes = schedule.intakes.map { intake ->
                    val single = intake.portions.singleOrNull()
                    val info = single?.let { restored[it.item.id] }
                    if (info != null && kotlin.math.abs(single.quantity - 1.0) < EPSILON) {
                        intake.copy(label = info.label)
                    } else {
                        intake
                    }
                }
            )
        }

    /**
     * Intervalle d'un échéancier enregistré **avant la v3 de la base** (repli : depuis BUG-027, l'intervalle est
     * stocké dans `SessionEntity.intakeIntervalMin`). Plus grand intervalle, dans les bornes, qui divise la majorité
     * stricte des minutes des prises : les prises du calcul tombent sur ses multiples, alors que les prises déplacées
     * ou ajoutées à la main sont minoritaires. `null` si aucun (l'écran prend alors le réglage global).
     */
    fun inferInterval(rows: List<ScheduledIntakeEntity>, parameters: ScheduleParameters): Int? {
        val minutes = rows.filter { it.status == IntakeStatus.PENDING }
            .map { (it.plannedOffsetSec / SECONDS_PER_MINUTE).roundToInt() }
            .filter { it > 0 }
            .distinct()
        if (minutes.isEmpty()) return null
        val min = kotlin.math.ceil(parameters.minIntervalMinutes).toInt()
        val max = kotlin.math.floor(parameters.maxIntervalMinutes).toInt()
        return (max downTo min).firstOrNull { d -> minutes.count { it % d == 0 } * 2 > minutes.size }
    }

    /** Prise de glucides dans les minutes interdites (RAV-4 CA2) : signalée sur sa ligne. */
    fun inNoCarbWindow(intake: ScheduledIntake, schedule: IntakeSchedule): Boolean {
        val p = schedule.parameters
        return intake.carbsGrams > 0.0 &&
            (
                intake.atMinutes < p.noCarbFirstMinutes - EPSILON ||
                    intake.atMinutes > schedule.durationMinutes - p.noCarbLastMinutes + EPSILON
                )
    }
}

/** Formats et saisie des heures de l'échéancier. */
object ScheduleFormat {
    private val CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    private val H_MM = Regex("""^(\d{1,2})\s*[:h]\s*(\d{1,2})$""")
    private val MINUTES = Regex("""^\d{1,4}$""")
    private const val MINUTES_PER_HOUR = 60

    /** Temps depuis le départ, « 0:20 », « 1:05 » (arrondi à la minute). */
    fun relative(minutes: Double): String {
        val total = minutes.roundToInt()
        return "${total / MINUTES_PER_HOUR}:${"%02d".format(total % MINUTES_PER_HOUR)}"
    }

    /** Heure réelle selon le départ prévu, « 09:20 » (fuseau du téléphone). */
    fun clock(startAtMs: Long, minutes: Double, zone: ZoneId = ZoneId.systemDefault()): String =
        CLOCK.format(Instant.ofEpochMilli(startAtMs + (minutes * 60_000).roundToLong()).atZone(zone))

    /** Saisie d'une heure relative : « 1:20 », « 1h20 » ou un nombre de minutes (« 80 ») ; `null` si illisible. */
    fun parseMinutes(text: String): Int? {
        val trimmed = text.trim()
        H_MM.matchEntire(trimmed)?.let { match ->
            val (h, m) = match.destructured
            val mm = m.toInt()
            return if (mm < MINUTES_PER_HOUR) h.toInt() * MINUTES_PER_HOUR + mm else null
        }
        return if (MINUTES.matches(trimmed)) trimmed.toInt() else null
    }
}
