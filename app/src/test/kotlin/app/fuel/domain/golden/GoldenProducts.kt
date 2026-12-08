package app.fuel.domain.golden

import app.fuel.engine.composition.FuelItem

/**
 * Catalogue de produits fixe du corpus figé (ticket 109) : valeurs écrites ici, jamais lues de la base. Les six
 * favoris sont proposés dans cet ordre à `PlanComposer.proposePlan`, sans limite de stock. Ne pas modifier : les
 * parties `plan` du corpus en dépendent (le test de comparaison relit ce catalogue).
 */
object GoldenProducts {
    /** Gel 25 g, glucose:fructose 1:0,8, peu salé. */
    val GEL = FuelItem(id = "gel", carbsGrams = 25.0, sodiumMg = 50.0, fructoseRatio = 0.8)

    /** Barre 40 g, ratio inconnu (hypothèse `CARB_TYPE_UNKNOWN`). */
    val BAR = FuelItem(id = "bar", carbsGrams = 40.0, sodiumMg = 120.0)

    /** Boisson glucidique, bidon de 500 mL à 30 g (60 g/L), 1:0,8, 300 mg de sodium. */
    val CARB_DRINK =
        FuelItem(id = "carb-drink", carbsGrams = 30.0, sodiumMg = 300.0, waterMl = 500.0, fructoseRatio = 0.8)

    /** Boisson électrolytes 500 mL sans glucides, 500 mg de sodium. */
    val ELECTROLYTE_DRINK = FuelItem(id = "electrolytes", carbsGrams = 0.0, sodiumMg = 500.0, waterMl = 500.0)

    /** Eau plate 500 mL. */
    val WATER = FuelItem(id = "water", carbsGrams = 0.0, sodiumMg = 5.0, waterMl = 500.0)

    /** Pastille de sel 250 mg. */
    val SALT_CAPSULE = FuelItem(id = "salt", carbsGrams = 0.0, sodiumMg = 250.0)

    val FAVORITES: List<FuelItem> = listOf(GEL, BAR, CARB_DRINK, ELECTROLYTE_DRINK, WATER, SALT_CAPSULE)

    /** Noms d'affichage passés à l'échéancier (comme `ScheduleViewModel.namesOf`). */
    val NAMES: Map<String, String> = mapOf(
        GEL.id to "Gel",
        BAR.id to "Barre",
        CARB_DRINK.id to "Boisson",
        ELECTROLYTE_DRINK.id to "Électrolytes",
        WATER.id to "Eau",
        SALT_CAPSULE.id to "Sel"
    )
}
