package app.fuel.data.db

import androidx.room.TypeConverter
import app.fuel.data.model.ProductAccent
import app.fuel.data.model.ProductIcon
import app.fuel.data.model.Symptom
import app.fuel.engine.WaterVenue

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

    /** Icône d'un produit (ticket 032) → son nom ; `null` = icône du type. */
    @TypeConverter
    fun iconToString(value: ProductIcon?): String? = value?.name

    /**
     * Inverse de [iconToString], **tolérant** : un nom inconnu (version plus récente, import) donne `null`, donc
     * l'icône du type, au lieu de l'exception du convertisseur d'énumération natif de Room.
     */
    @TypeConverter
    fun stringToIcon(value: String?): ProductIcon? = ProductIcon.fromName(value)

    /** Accent de l'icône d'un produit (ticket 032) → son nom ; `null` = vert. */
    @TypeConverter
    fun accentToString(value: ProductAccent?): String? = value?.name

    /** Inverse de [accentToString] ; un nom inconnu donne `null` (vert). */
    @TypeConverter
    fun stringToAccent(value: String?): ProductAccent? = ProductAccent.fromName(value)

    /** Lieu de nage d'une séance (ticket 084-d) → son nom ; `null` = séance à terre. */
    @TypeConverter
    fun waterVenueToString(value: WaterVenue?): String? = value?.name

    /**
     * Inverse de [waterVenueToString], **tolérant** comme [stringToIcon] : un nom inconnu (version plus récente) donne
     * `null` au lieu de l'exception du convertisseur d'énumération natif de Room ; l'entrée moteur (`inputsJson`) reste
     * la référence du calcul.
     */
    @TypeConverter
    fun stringToWaterVenue(value: String?): WaterVenue? = waterVenueOf(value)

    private companion object {
        const val SEPARATOR = ","
    }
}

/** Lieu de nage par son nom ; `null` si absent ou inconnu (base et export, ticket 084-d). */
internal fun waterVenueOf(name: String?): WaterVenue? = WaterVenue.entries.firstOrNull { it.name == name }
