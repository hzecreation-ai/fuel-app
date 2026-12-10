package app.fuel.data.db

import androidx.room.RenameColumn
import androidx.room.migration.AutoMigrationSpec

/**
 * Migration automatique v6 → v7 (ticket 034) : nouvelles échelles du ressenti.
 *
 * - `energy` (1–5, non nul) devient `form` (forme à la fin, 1–5, nullable) : valeur pour valeur, l'échelle et le
 *   sens sont les mêmes (« Correcte » s'affiche désormais « Normale »).
 * - `digestiveComfort` (1–5, non nul) devient `digestiveComfortLegacy` (nullable), gardé tel quel en lecture seule.
 * - Nouvelles colonnes nullables `effort` et `digestion`, vides pour les anciens ressentis (« Effort non noté »).
 *
 * Room recrée la table `feedback` (changement de nullabilité) et y copie les lignes : aucune perte.
 */
@RenameColumn(tableName = "feedback", fromColumnName = "energy", toColumnName = "form")
@RenameColumn(tableName = "feedback", fromColumnName = "digestiveComfort", toColumnName = "digestiveComfortLegacy")
class FeedbackScalesMigration : AutoMigrationSpec
