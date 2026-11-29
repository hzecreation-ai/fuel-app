package app.fuel.data.model

import app.fuel.data.db.entity.ProductEntity
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Instantané d'un produit, copié dans chaque élément de séance (ADR 002) : la séance reste lisible même si le
 * produit est modifié ou supprimé ensuite (RAV-1 CA3).
 *
 * Format JSON versionné par [formatVersion] ; les champs ajoutés plus tard doivent avoir une valeur par défaut.
 *
 * Icône et accent (ticket 032) sont écrits par **nom** (`"icon": "GEL"`) et relus de façon tolérante : absents
 * (instantané plus ancien) ou inconnus (version plus récente), ils valent `null`, donc l'icône du type et le vert.
 */
@Serializable
data class ProductSnapshot(
    val name: String,
    val type: ProductType,
    val carbsG: Double,
    val sodiumMg: Double? = null,
    val volumeMl: Double? = null,
    val caffeineMg: Double? = null,
    val formatVersion: Int = FORMAT_VERSION,
    /** Ratio glucose:fructose 1:x, `null` si inconnu (ajouté au ticket 012 ; absent des JSON plus anciens). */
    val fructoseRatio: Double? = null,
    /** Nom de l'[icon] choisie (ticket 032), `null` = icône du type. */
    @SerialName("icon") val iconName: String? = null,
    /** Nom de l'[accent] choisi (ticket 032), `null` = vert. */
    @SerialName("accent") val accentName: String? = null
) {
    /** Icône choisie, `null` si aucune (ou inconnue). */
    val icon: ProductIcon? get() = ProductIcon.fromName(iconName)

    /** Accent choisi, `null` si aucun (ou inconnu). */
    val accent: ProductAccent? get() = ProductAccent.fromName(accentName)

    /** Icône à afficher : celle choisie, sinon celle du type (ticket 032, CA2). */
    val displayIcon: ProductIcon get() = icon ?: ProductIcon.defaultFor(type)

    fun toJson(): String = PersistenceJson.encodeToString(serializer(), this)

    companion object {
        const val FORMAT_VERSION: Int = 1

        fun fromJson(value: String): ProductSnapshot = PersistenceJson.decodeFromString(serializer(), value)

        fun of(product: ProductEntity): ProductSnapshot = ProductSnapshot(
            name = product.name,
            type = product.type,
            carbsG = product.carbsG,
            sodiumMg = product.sodiumMg,
            volumeMl = product.volumeMl,
            caffeineMg = product.caffeineMg,
            fructoseRatio = product.fructoseRatio,
            iconName = product.icon?.name,
            accentName = product.accent?.name
        )
    }
}
