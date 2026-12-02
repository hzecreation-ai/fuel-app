package app.fuel.feature.fueling

import app.fuel.engine.composition.PlanLine
import app.fuel.engine.schedule.ScheduledIntake
import kotlin.math.abs
import kotlin.math.floor

// Frise du plan de ravito dans le temps (ticket 030) : placement pur, en dp, des prises sur la durée de la séance.
// Aucune dépendance Compose : testé en JVM (ScheduleTimelineTest).

/** Présentation des prises (ticket 030, CA3) : frise dans le temps ou liste détaillée du ticket 014. */
enum class ScheduleView { TIMELINE, LIST }

/**
 * Bascule automatique Frise → Liste (ticket 070, CA4 ; `024-j-specs.md` §2 `IntakeTimeline`) : au-delà de 130 % de
 * police, les heures de la frise (largeur fixe entre deux graduations) et la carte de la prise choisie ne tiennent
 * plus sur 360 dp ; la liste, qui passe à la ligne, les remplace.
 */
object ScheduleViewRules {
    /** Échelle de police maximale de la frise (même seuil que les formes à texte du kit, §2). */
    const val TIMELINE_MAX_FONT_SCALE: Float = 1.3f

    private const val SCALE_EPSILON = 1e-3f

    /** La frise est proposée à cette échelle de police. */
    fun timelineAvailable(fontScale: Float): Boolean = fontScale <= TIMELINE_MAX_FONT_SCALE + SCALE_EPSILON

    /** Vue réellement affichée : celle demandée, sauf la frise au-delà du seuil (liste à la place). */
    fun shownView(requested: ScheduleView, fontScale: Float): ScheduleView =
        if (requested == ScheduleView.TIMELINE && !timelineAvailable(fontScale)) ScheduleView.LIST else requested
}

/** Prise à placer : [index] de la prise du moteur, [atMinutes] depuis le départ. */
data class TimelineIntake(val index: Int, val atMinutes: Double)

/**
 * Point de la frise : une prise, ou plusieurs prises trop proches pour être dessinées séparément (regroupées).
 *
 * @property intakeIndices prises du point, dans l'ordre du temps (au moins une).
 * @property atMinutes heure de la première prise du point.
 * @property xDp centre du point depuis le bord gauche de la frise.
 * @property lane rangée (0 = près de la ligne du temps, 1 = au-dessus) : deux prises proches sont décalées.
 */
data class TimelinePoint(val intakeIndices: List<Int>, val atMinutes: Double, val xDp: Float, val lane: Int) {
    val grouped: Boolean get() = intakeIndices.size > 1
}

/** Graduation : [minutes] depuis le départ ; [end] = fin de la séance (toujours graduée). */
data class TimelineTick(val minutes: Double, val xDp: Float, val end: Boolean = false)

/** Repère discret (hydratation continue, ticket 028 : « bidon fini vers… ») placé à [minutes]. */
data class TimelineMarker(val index: Int, val minutes: Double, val xDp: Float)

/**
 * Frise calculée : largeur totale [widthDp] (défilement horizontal si elle dépasse l'écran), échelle [dpPerMinute],
 * points, graduations tous les [tickStepMinutes] et repères.
 */
data class TimelineLayout(
    val durationMinutes: Double,
    val widthDp: Float,
    val dpPerMinute: Float,
    val points: List<TimelinePoint>,
    val ticks: List<TimelineTick>,
    val tickStepMinutes: Int,
    val markers: List<TimelineMarker>
) {
    /** Abscisse d'une heure de la séance (bornée à la séance). */
    fun xOf(minutes: Double, edgeDp: Float): Float =
        edgeDp + (minutes.coerceIn(0.0, durationMinutes) * dpPerMinute).toFloat()
}

/**
 * Géométrie de la frise (dp). Valeurs par défaut :
 * - [pointDp] 48 dp : cible tactile d'un point (principes : ≥ 48 dp) ; [pointGapDp] entre deux points ;
 * - [minDpPerMinute] 3,2 dp/min : 20 min (intervalle par défaut) = 64 dp, deux prises successives ne se touchent
 *   pas ; une séance de 3 h fait alors ~ 620 dp et défile ;
 * - [maxWidthDp] : une séance très longue est comprimée (les prises trop proches sont alors décalées ou regroupées) ;
 * - [minTickSpacingDp] : écart minimal entre deux graduations (place des libellés « 1:00 » et « 11:45 »).
 * - [chipRoomDp] : place à droite du dernier point pour sa pastille « +N » (qui déborde du point de 10 dp).
 */
data class TimelineGeometry(
    val pointDp: Float = 48f,
    val pointGapDp: Float = 4f,
    val minDpPerMinute: Float = 3.2f,
    val maxWidthDp: Float = 4_800f,
    val minTickSpacingDp: Float = 64f,
    val lanes: Int = 2,
    val chipRoomDp: Float = 10f
) {
    /** Marge à gauche : un point à 0:00 reste entier dans la frise. */
    val edgeDp: Float get() = pointDp / 2f + pointGapDp

    /** Marge à droite : un point à la fin reste entier, pastille « +N » comprise. */
    val endDp: Float get() = edgeDp + chipRoomDp
}

object ScheduleTimeline {
    /** Pas de graduation possibles (min), du plus fin au plus large. */
    val TICK_STEPS_MINUTES = listOf(5, 10, 15, 20, 30, 60, 120, 180, 240, 360, 720)

    private const val EPSILON = 1e-6

    /**
     * Place les prises sur la durée.
     *
     * Échelle : la frise remplit au moins [availableWidthDp] et garde au moins [TimelineGeometry.minDpPerMinute],
     * sans dépasser [TimelineGeometry.maxWidthDp]. Une prise hors séance (modification manuelle) est bornée à 0:00
     * ou à la fin. Deux prises qui se chevaucheraient à l'écran sont décalées sur la rangée suivante ; s'il n'y a
     * plus de rangée libre, la prise rejoint le point le plus proche (point regroupé, détail au toucher).
     */
    fun layout(
        durationMinutes: Double,
        intakes: List<TimelineIntake>,
        availableWidthDp: Float,
        markers: List<Double> = emptyList(),
        geometry: TimelineGeometry = TimelineGeometry()
    ): TimelineLayout {
        val duration = if (durationMinutes.isFinite() && durationMinutes > 0.0) durationMinutes else 1.0
        val edge = geometry.edgeDp
        val margins = edge + geometry.endDp
        val usable = (availableWidthDp - margins).coerceAtLeast(1f)
        val maxUsable = (geometry.maxWidthDp - margins).coerceAtLeast(1f)
        val scale = maxOf(usable / duration.toFloat(), geometry.minDpPerMinute)
            .coerceAtMost(maxUsable / duration.toFloat())
        val width = margins + duration.toFloat() * scale
        val layout = TimelineLayout(duration, width, scale, emptyList(), emptyList(), 0, emptyList())

        val points = place(layout, intakes, geometry)
        val step = TICK_STEPS_MINUTES.firstOrNull { it * scale >= geometry.minTickSpacingDp }
            ?: TICK_STEPS_MINUTES.last()
        return layout.copy(
            points = points,
            ticks = ticks(layout, step, geometry),
            tickStepMinutes = step,
            markers = markers.mapIndexed { i, m -> TimelineMarker(i, m, layout.xOf(m, edge)) }
        )
    }

    private fun place(
        layout: TimelineLayout,
        intakes: List<TimelineIntake>,
        geometry: TimelineGeometry
    ): List<TimelinePoint> {
        val minSpacing = geometry.pointDp + geometry.pointGapDp
        val lanes = geometry.lanes.coerceAtLeast(1)
        val points = mutableListOf<TimelinePoint>()
        // Dernier point de chaque rangée (position dans `points`).
        val lastOfLane = IntArray(lanes) { -1 }
        intakes.filter { it.atMinutes.isFinite() }
            .sortedWith(compareBy({ it.atMinutes }, { it.index }))
            .forEach { intake ->
                val minutes = intake.atMinutes.coerceIn(0.0, layout.durationMinutes)
                val x = layout.xOf(minutes, geometry.edgeDp)
                val lane = (0 until lanes).firstOrNull { lane ->
                    val last = lastOfLane[lane]
                    last < 0 || x - points[last].xDp >= minSpacing - EPSILON
                }
                if (lane != null) {
                    points += TimelinePoint(listOf(intake.index), minutes, x, lane)
                    lastOfLane[lane] = points.lastIndex
                } else {
                    // Aucune rangée libre : regroupée avec le point le plus proche (le premier en cas d'égalité).
                    val nearest = lastOfLane.filter { it >= 0 }.minBy { abs(x - points[it].xDp) }
                    val target = points[nearest]
                    points[nearest] = target.copy(intakeIndices = target.intakeIndices + intake.index)
                }
            }
        return points
    }

    private fun ticks(layout: TimelineLayout, step: Int, geometry: TimelineGeometry): List<TimelineTick> {
        val duration = layout.durationMinutes
        val edge = geometry.edgeDp
        val regular = (0..floor(duration / step + EPSILON).toInt()).map { it * step.toDouble() }
            // La fin est graduée à part : une graduation trop proche d'elle est retirée (libellés superposés).
            .filter { (duration - it) * layout.dpPerMinute >= geometry.minTickSpacingDp - EPSILON }
        val end = TimelineTick(duration, layout.xOf(duration, edge), end = true)
        val ticks = regular.map { TimelineTick(it, layout.xOf(it, edge)) }
        // Séance plus courte qu'un écart de graduation : 0:00 est gardé, la fin aussi.
        return if (ticks.isEmpty()) listOf(TimelineTick(0.0, edge), end) else ticks + end
    }

    /**
     * Les bidons de la ligne de boisson ne contiennent que de l'eau plate (BUG-131) : toutes les boissons du plan sans
     * glucides et peu salées (critère [app.fuel.engine.composition.FuelItem.isPlainWater] du ticket 055). Sinon la
     * phrase dit « Boisson : » et non « Eau : », pour qu'un bidon sucré ne soit pas rempli d'eau plate.
     */
    fun drinkIsPlainWater(drinks: List<PlanLine>): Boolean = drinks.isNotEmpty() && drinks.all { it.item.isPlainWater }

    /** Repères à ± [windowMinutes] de l'une des prises du point (affichés dans son détail : « + bidon 1 fini »). */
    fun markersNear(
        point: TimelinePoint,
        intakes: List<TimelineIntake>,
        markers: List<TimelineMarker>,
        windowMinutes: Double
    ): List<TimelineMarker> {
        val times = intakes.filter { it.index in point.intakeIndices }.map { it.atMinutes }
        return markers.filter { marker -> times.any { abs(it - marker.minutes) <= windowMinutes + EPSILON } }
    }
}

/** Produit d'une prise : [key] dans le plan, [quantity] ; `null` si inconnue (prise relue depuis la séance). */
data class IntakeProduct(val key: String, val quantity: Double?)

/**
 * Produits d'une prise, le principal d'abord (le plus de glucides, puis d'eau, puis de sodium, comme
 * `ScheduleMapping.toPlannedIntakes`). Une prise relue (`r<n>`) est rattachée au produit principal enregistré
 * ([restoredKeys]) : sa quantité n'est plus connue.
 */
fun intakeProducts(intake: ScheduledIntake, restoredKeys: Map<String, String?>): List<IntakeProduct> {
    val ordered = intake.portions.sortedWith(
        compareByDescending<PlanLine> { it.item.carbsGrams * it.quantity }
            .thenByDescending { it.item.waterMl * it.quantity }
            .thenByDescending { it.item.sodiumMg * it.quantity }
            // Ex-æquo : même choix que `toPlannedIntakes` (le plus petit identifiant).
            .thenBy { it.item.id }
    )
    val result = LinkedHashMap<String, Double?>()
    ordered.forEach { portion ->
        val id = portion.item.id
        if (id in restoredKeys) {
            val key = restoredKeys[id] ?: return@forEach
            if (key !in result) result[key] = null
        } else {
            val previous = result[id]
            result[id] = if (id in result && previous == null) null else (previous ?: 0.0) + portion.quantity
        }
    }
    return result.map { (key, quantity) -> IntakeProduct(key, quantity) }
}
