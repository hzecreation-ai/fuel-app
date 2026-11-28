package app.fuel.engine

import kotlinx.serialization.Serializable

/**
 * Une ligne de [IntensityDurationMatrix] : pour l'indice d'intensité [intensity] (équivalent RPE), la cible en g/h
 * selon la durée de la séance (heures → g/h).
 */
@Serializable
data class MatrixRow(val intensity: Double, val gramsPerHourByDurationHours: PiecewiseLinearTable)

/** Résultat d'une lecture de la matrice : valeur et position des deux coordonnées dans le domaine couvert. */
data class MatrixLookup(val value: Double, val durationRange: TableRange, val intensityRange: TableRange)

/**
 * Matrice durée × intensité → g/h (CAL-2 CA3, architecture §6.2), avec interpolation bilinéaire : linéaire sur la
 * durée dans chaque ligne, puis linéaire sur l'intensité entre deux lignes. Hors domaine, les valeurs sont bornées
 * et la lecture le signale (comme [PiecewiseLinearTable]).
 *
 * Contraintes vérifiées à la construction (garantissent la monotonie du résultat) :
 * - au moins une ligne, intensités strictement croissantes ;
 * - toutes les lignes partagent les mêmes paliers de durée (lecture et relecture plus simples), le premier à 0 h ;
 * - valeurs ≥ 0, non décroissantes avec la durée dans chaque ligne et avec l'intensité dans chaque colonne.
 */
@Serializable
data class IntensityDurationMatrix(val rows: List<MatrixRow>) {
    init {
        require(rows.isNotEmpty()) { "matrix must have at least one row" }
        require(rows.all { it.intensity.isFinite() }) { "row intensities must be finite" }
        require(rows.zipWithNext().all { (a, b) -> b.intensity > a.intensity }) {
            "row intensities must be strictly increasing"
        }
        val durations = rows.first().gramsPerHourByDurationHours.points.map { it.x }
        require(rows.all { row -> row.gramsPerHourByDurationHours.points.map { it.x } == durations }) {
            "all rows must share the same duration breakpoints"
        }
        // La matrice doit couvrir toute durée positive : pas de zone « sous la table » (revue 004, M2).
        require(durations.first() == 0.0) { "duration breakpoints must start at 0 h" }
        val values = rows.map { row -> row.gramsPerHourByDurationHours.points.map { it.y } }
        require(values.flatten().all { it >= 0.0 }) { "matrix values must be >= 0" }
        require(values.all { line -> line.zipWithNext().all { (a, b) -> b >= a } }) {
            "matrix values must be non-decreasing with duration"
        }
        require(values.zipWithNext().all { (low, high) -> low.indices.all { high[it] >= low[it] } }) {
            "matrix values must be non-decreasing with intensity"
        }
    }

    /** Paliers de durée communs à toutes les lignes (heures). */
    val durationsHours: List<Double> get() = rows.first().gramsPerHourByDurationHours.points.map { it.x }

    /** Valeur interpolée pour [durationHours] et [intensity], bornée aux extrémités. */
    fun lookup(durationHours: Double, intensity: Double): MatrixLookup {
        val byRow = rows.map { it.gramsPerHourByDurationHours.lookup(durationHours) }
        val acrossIntensity = PiecewiseLinearTable(
            rows.zip(byRow).map { (row, lookup) -> Breakpoint(row.intensity, lookup.value) }
        ).lookup(intensity)
        return MatrixLookup(acrossIntensity.value, byRow.first().range, acrossIntensity.range)
    }

    /** Raccourci de [lookup] quand seule la valeur compte. */
    fun valueAt(durationHours: Double, intensity: Double): Double = lookup(durationHours, intensity).value
}
