package app.fuel.data.db

import androidx.room.TypeConverter
import app.fuel.data.model.Symptom

/** Conversions Room. Les énumérations simples sont gérées nativement par Room (stockées par leur nom). */
class Converters {
    /** Ensemble de symptômes → noms triés séparés par des virgules (`""` si vide). */
    @TypeConverter
    fun symptomsToString(value: Set<Symptom>): String = value.map { it.name }.sorted().joinToString(SEPARATOR)

    /** Inverse de [symptomsToString] ; un nom inconnu (version plus récente, import) est ignoré. */
    @TypeConverter
    fun stringToSymptoms(value: String): Set<Symptom> = value.split(SEPARATOR)
        .mapNotNull { name -> Symptom.entries.firstOrNull { it.name == name } }
        .toSet()

    private companion object {
        const val SEPARATOR = ","
    }
}
