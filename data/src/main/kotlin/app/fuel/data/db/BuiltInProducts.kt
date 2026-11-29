package app.fuel.data.db

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import app.fuel.data.R
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.ProductType

/**
 * Produits génériques fournis au premier lancement (RAV-1 CA2), **sans marque**. Les noms viennent des
 * ressources du module (ENF-6) et sont figés dans la base à sa création.
 *
 * Ticket 029 : ce sont des **modèles** de création seulement (jamais dans un plan, jamais favoris), un par type
 * de produit proposé (le type « Autre » n'en a pas).
 */
object BuiltInProducts {
    const val KEY_GEL_25G: String = "generic_gel_25g"
    const val KEY_BAR_40G: String = "generic_bar_40g"
    const val KEY_DRINK_500ML_60GPL: String = "generic_drink_500ml_60gpl"
    const val KEY_SALT_TABLET_200MG: String = "generic_salt_tablet_200mg"

    /** Les produits génériques, valeurs par unité. Sodium non renseigné : il dépend du produit réel. */
    fun all(context: Context): List<ProductEntity> = listOf(
        ProductEntity(
            name = context.getString(R.string.builtin_product_gel_25g),
            type = ProductType.GEL,
            carbsG = 25.0,
            isBuiltIn = true,
            builtInKey = KEY_GEL_25G
        ),
        ProductEntity(
            name = context.getString(R.string.builtin_product_bar_40g),
            type = ProductType.BAR,
            carbsG = 40.0,
            isBuiltIn = true,
            builtInKey = KEY_BAR_40G
        ),
        // Bidon de 500 mL d'une boisson à 60 g/L : 30 g de glucides par bidon.
        ProductEntity(
            name = context.getString(R.string.builtin_product_drink_500ml_60gpl),
            type = ProductType.DRINK,
            carbsG = 30.0,
            volumeMl = 500.0,
            isBuiltIn = true,
            builtInKey = KEY_DRINK_500ML_60GPL
        ),
        // Pastille de sel (ticket 029) : 200 mg de sodium, sans glucides — ordre de grandeur des capsules usuelles
        // (≈ 200–250 mg), hypothèse à valider par le PO.
        ProductEntity(
            name = context.getString(R.string.builtin_product_salt_tablet_200mg),
            type = ProductType.SALT_TABLET,
            carbsG = 0.0,
            sodiumMg = 200.0,
            isBuiltIn = true,
            builtInKey = KEY_SALT_TABLET_200MG
        )
    )

    /** Insère les produits absents (clé `builtInKey` unique : un produit déjà présent est laissé tel quel). */
    fun insertInto(db: SupportSQLiteDatabase, products: List<ProductEntity>) {
        products.forEach { product ->
            val values = ContentValues().apply {
                put("name", product.name)
                put("type", product.type.name)
                put("carbsG", product.carbsG)
                put("sodiumMg", product.sodiumMg)
                put("volumeMl", product.volumeMl)
                put("caffeineMg", product.caffeineMg)
                put("fructoseRatio", product.fructoseRatio)
                put("icon", product.icon?.name)
                put("accent", product.accent?.name)
                put("isFavorite", product.isFavorite)
                put("isBuiltIn", product.isBuiltIn)
                put("builtInKey", product.builtInKey)
                putNull("deletedAt")
            }
            db.insert("product", SQLiteDatabase.CONFLICT_IGNORE, values)
        }
    }
}
