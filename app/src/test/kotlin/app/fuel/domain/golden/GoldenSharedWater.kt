package app.fuel.domain.golden

import app.fuel.engine.ENGINE_VERSION
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Exception nommée du ticket 124 (moteur v12, marge d'eau de 2 % partagée sur tout le triathlon) pour rejouer les corpus
 * du triathlon v10 et v11, figés avec une marge de 2 % **par segment**. Le changement est une formule (aucun paramètre ne
 * change : pas de `parameters-v11.json`), il ne peut donc pas être neutralisé par un fichier de paramètres figé.
 *
 * Seules les valeurs que le partage change sont retirées, des deux côtés : l'eau et le sodium du vélo et de la course
 * (bloc `hydration`, `targets.hydration`, `plan` composé avec cette eau), les totaux `waterMl` et `sodiumMg`, la perte
 * cumulée (`expectedBodyMassLoss`, `hydrationWarnings`) et les clés ajoutées par le v12 (`sharedFluidDeficit`,
 * `waterBeforeSharingMlPerHour`). Tout le reste (natation entière, glucides, étapes des glucides, échéanciers, rattrapage,
 * plafond total, conseils, récupération, avertissements du triathlon) est comparé tel quel. L'eau d'avant le partage est
 * bornée à part : `GoldenMultisportCorpusV12Test` vérifie que `waterBeforeSharingMlPerHour` est exactement l'eau du vélo et
 * de la course du corpus v11.
 */
internal object GoldenSharedWater {
    /** Clés ajoutées au résultat du triathlon par le corpus v12. */
    val V12_KEYS: Set<String> = setOf("sharedFluidDeficit", "waterBeforeSharingMlPerHour")

    /** Résultat sans les valeurs changées par le partage de la marge (voir la classe) ; échec ou saisie refusée : tel quel. */
    fun withoutSharedWater(result: JsonObject): JsonObject {
        if (result["engineVersion"] == null) return result
        val totals = result.getValue("totals").jsonObject
        val segments = result.getValue("segments").jsonArray.map { element ->
            val segment = element.jsonObject
            if (segment.getValue("leg").jsonPrimitive.content == "SWIM") {
                segment
            } else {
                val targets = segment.getValue("targets").jsonObject
                JsonObject(segment - "hydration" - "plan" + ("targets" to JsonObject(targets - "hydration")))
            }
        }
        return JsonObject(
            result - V12_KEYS - "expectedBodyMassLoss" - "hydrationWarnings" + mapOf(
                "totals" to JsonObject(totals - "waterMl" - "sodiumMg"),
                "segments" to JsonArray(segments)
            )
        )
    }

    /** Résultat figé avec `engineVersion` ramenée à [ENGINE_VERSION] après avoir vérifié sa valeur figée [frozen]. */
    fun withCurrentVersion(result: JsonObject, frozen: Int): JsonObject {
        if (result["engineVersion"] == null) return result
        check(result.getValue("engineVersion").jsonPrimitive.content.toInt() == frozen) {
            "engineVersion figée $frozen"
        }
        return JsonObject(result + ("engineVersion" to JsonPrimitive(ENGINE_VERSION)))
    }
}
