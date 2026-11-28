package app.fuel.engine.composition

import app.fuel.engine.AssumptionCode
import app.fuel.engine.CalcStep
import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.HomemadeGelParameters
import app.fuel.engine.InputError
import app.fuel.engine.StepId
import app.fuel.engine.StepUnit

/**
 * Demande de gels maison (RAV-3) : [gelCount] gels de [carbsPerGelGrams] g de glucides.
 *
 * @property fructoseRatio ratio maltodextrine:fructose 1:x (réglage du profil, PRO-2) ; `null` ⇒ défaut 1:0,8.
 * @property sodiumPerGelMg sodium voulu par gel (facultatif, sel de table).
 */
data class HomemadeGelInput(
    val gelCount: Int,
    val carbsPerGelGrams: Double,
    val fructoseRatio: Double? = null,
    val sodiumPerGelMg: Double = 0.0
)

/**
 * Recette du lot (valeurs non arrondies ; l'arrondi d'affichage, au gramme, relève de `:app`).
 *
 * @property gel description du gel obtenu, prête à être utilisée comme produit dans [PlanComposer].
 */
data class HomemadeGelRecipe(
    val totalCarbsGrams: Double,
    val maltodextrinPowderGrams: Double,
    val fructosePowderGrams: Double,
    val waterMl: Double,
    val saltGrams: Double,
    val gelUnitMassGrams: Double,
    val gel: FuelItem
)

/** Résultat du calcul de gels maison (même forme que les autres calculateurs, ADR 006). */
data class HomemadeGelResult(
    val recipe: HomemadeGelRecipe,
    val steps: List<CalcStep>,
    val assumptions: List<AssumptionCode>,
    val engineVersion: Int,
    val parameters: HomemadeGelParameters
) {
    fun step(id: StepId): Double? = steps.firstOrNull { it.id == id }?.value
}

/**
 * Gels maison (RAV-3 CA1, PRO-2) : pour N gels de X g de glucides et un ratio maltodextrine:fructose 1:x,
 * glucides de maltodextrine = N·X / (1 + x), de fructose = N·X · x / (1 + x) ; poudres à peser = glucides / teneur ;
 * eau suggérée = N·X × 0,6 mL/g ; sel = sodium / 0,393 (fraction massique du sodium dans NaCl = 22,99 / 58,44).
 *
 * Fonction pure.
 */
class HomemadeGelCalculator(private val parameters: HomemadeGelParameters = EngineParameters.DEFAULT.homemadeGel) {

    fun calculate(input: HomemadeGelInput): EngineResult<HomemadeGelResult> {
        val errors = mutableListOf<InputError>()
        if (input.gelCount !in 1..parameters.maxGelCount) errors += InputError.GEL_COUNT_OUT_OF_RANGE
        if (!(input.carbsPerGelGrams > 0.0 && input.carbsPerGelGrams <= parameters.maxCarbsPerGelGrams)) {
            errors += InputError.CARBS_PER_GEL_OUT_OF_RANGE
        }
        val ratioInput = input.fructoseRatio
        if (ratioInput != null && !(ratioInput >= 0.0 && ratioInput <= parameters.maxFructoseRatio)) {
            errors += InputError.FRUCTOSE_RATIO_OUT_OF_RANGE
        }
        if (!(input.sodiumPerGelMg >= 0.0 && input.sodiumPerGelMg <= parameters.maxSodiumPerGelMg)) {
            errors += InputError.SODIUM_PER_GEL_OUT_OF_RANGE
        }
        if (errors.isNotEmpty()) return EngineResult.Invalid(errors)

        val steps = mutableListOf<CalcStep>()
        val assumptions = mutableListOf(AssumptionCode.POWDER_CARB_CONTENT_ASSUMED)
        fun step(id: StepId, value: Double, unit: StepUnit) = value.also { steps += CalcStep(id, it, unit) }

        val ratio = ratioInput ?: parameters.defaultFructoseRatio.also {
            assumptions += AssumptionCode.DEFAULT_FRUCTOSE_RATIO
        }
        val total = step(StepId.GEL_TOTAL_CARBS, input.gelCount * input.carbsPerGelGrams, StepUnit.GRAMS)
        step(StepId.GEL_FRUCTOSE_RATIO, ratio, StepUnit.RATIO)
        val maltoCarbs = step(StepId.MALTODEXTRIN_CARBS, total / (1.0 + ratio), StepUnit.GRAMS)
        val fructoseCarbs = step(StepId.FRUCTOSE_CARBS, total * ratio / (1.0 + ratio), StepUnit.GRAMS)
        val malto = step(StepId.MALTODEXTRIN_POWDER, maltoCarbs / parameters.maltodextrinCarbFraction, StepUnit.GRAMS)
        val fructose = step(StepId.FRUCTOSE_POWDER, fructoseCarbs / parameters.fructoseCarbFraction, StepUnit.GRAMS)
        val water = step(StepId.GEL_WATER, total * parameters.waterMlPerGramCarb, StepUnit.MILLILITERS)
        val salt = step(
            StepId.GEL_SALT,
            input.gelCount * input.sodiumPerGelMg / SODIUM_MG_PER_GRAM_OF_SALT,
            StepUnit.GRAMS
        )
        val unitMass = step(StepId.GEL_UNIT_MASS, (malto + fructose + water + salt) / input.gelCount, StepUnit.GRAMS)

        val gel = FuelItem(
            id = HOMEMADE_GEL_ID,
            carbsGrams = input.carbsPerGelGrams,
            sodiumMg = input.sodiumPerGelMg,
            waterMl = 0.0,
            fructoseRatio = ratio
        )
        return EngineResult.Success(
            HomemadeGelResult(
                recipe = HomemadeGelRecipe(total, malto, fructose, water, salt, unitMass, gel),
                steps = steps.toList(),
                assumptions = assumptions.toList(),
                engineVersion = ENGINE_VERSION,
                parameters = parameters
            )
        )
    }

    companion object {
        /**
         * Identifiant du gel maison décrit par [HomemadeGelRecipe.gel]. Fixe : deux recettes dans un même plan
         * donneraient `ITEM_ID_DUPLICATE` — le ticket 013 doit le remplacer par l'identifiant du produit enregistré.
         */
        const val HOMEMADE_GEL_ID: String = "homemade-gel"

        /** mg de sodium par gramme de sel de table : 1 000 × 22,99 / 58,44 ≈ 393,4 (masses molaires Na et NaCl). */
        const val SODIUM_MG_PER_GRAM_OF_SALT: Double = 1_000.0 * 22.99 / 58.44
    }
}
