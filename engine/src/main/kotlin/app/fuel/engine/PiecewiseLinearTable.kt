package app.fuel.engine

import kotlinx.serialization.Serializable

/** Un palier d'une [PiecewiseLinearTable] : à l'abscisse [x] correspond la valeur [y]. */
@Serializable
data class Breakpoint(val x: Double, val y: Double)

/** Position d'une abscisse par rapport au domaine couvert par une table. */
enum class TableRange { BELOW, WITHIN, ABOVE }

/** Résultat d'une lecture de table : la valeur et la position de l'abscisse dans le domaine. */
data class TableLookup(val value: Double, val range: TableRange)

/**
 * Table par paliers avec interpolation linéaire entre deux paliers (ADR 006).
 *
 * En dehors du domaine, la valeur est bornée à celle du premier (ou du dernier) palier et la lecture le signale
 * ([TableRange.BELOW] / [TableRange.ABOVE]) pour que l'appelant puisse émettre un avertissement.
 *
 * @property points paliers triés par abscisse strictement croissante ; au moins un palier.
 */
@Serializable
data class PiecewiseLinearTable(val points: List<Breakpoint>) {
    init {
        require(points.isNotEmpty()) { "table must have at least one breakpoint" }
        require(points.all { it.x.isFinite() && it.y.isFinite() }) { "breakpoints must be finite" }
        require(points.zipWithNext().all { (a, b) -> b.x > a.x }) { "breakpoints must have strictly increasing x" }
    }

    /** Valeur interpolée en [x], bornée aux extrémités. */
    fun lookup(x: Double): TableLookup {
        val first = points.first()
        val last = points.last()
        if (x < first.x) return TableLookup(first.y, TableRange.BELOW)
        if (x > last.x) return TableLookup(last.y, TableRange.ABOVE)
        val upperIndex = points.indexOfFirst { it.x >= x }
        val upper = points[upperIndex]
        if (upper.x == x || upperIndex == 0) return TableLookup(upper.y, TableRange.WITHIN)
        val lower = points[upperIndex - 1]
        val t = (x - lower.x) / (upper.x - lower.x)
        return TableLookup(lower.y + t * (upper.y - lower.y), TableRange.WITHIN)
    }

    /** Raccourci de [lookup] quand seule la valeur compte. */
    fun valueAt(x: Double): Double = lookup(x).value

    companion object {
        /** Construit une table à partir de couples (x, y). */
        fun of(vararg points: Pair<Double, Double>): PiecewiseLinearTable =
            PiecewiseLinearTable(points.map { (x, y) -> Breakpoint(x, y) })
    }
}
