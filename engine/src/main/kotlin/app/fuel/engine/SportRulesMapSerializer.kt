package app.fuel.engine

import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.CompositeDecoder
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.encoding.decodeStructure

/**
 * Sérialiseur du bloc `EngineParameters.sportRules` (relecture tolérante, note technique (a) de la fiche 084, décision
 * de l'architecte du 08/12/2026, réalisée au 084-b).
 *
 * - **Écriture** : sérialiseur standard d'une map, clés = noms des sports, donc un JSON **identique octet
 *   pour octet** à celui des tickets 111 et 112 (clés = noms des sports, dans l'ordre de la map, c'est-à-dire du
 *   catalogue pour `EngineParameters.DEFAULT`).
 * - **Lecture** : une entrée dont la **clé** n'est pas un sport connu (sport ajouté par une version ultérieure) est
 *   ignorée ; les autres sont relues dans l'ordre du texte. Sûr : la séance relue a un sport connu, et les règles des
 *   autres sports ne servent jamais à son calcul ni à son échéancier. Une **valeur** inconnue à l'intérieur de l'entrée
 *   d'un sport connu (ex. une future `DuringEffortPolicy`) reste une erreur de lecture : l'ignorer ferait calculer ce
 *   sport avec de mauvaises règles (les cibles enregistrées restent alors utilisées, `SessionTargets.of`).
 *
 * Seulement `kotlinx-serialization-core` (le moteur ne dépend pas du module JSON) : l'entrée ignorée est lue par
 * [SkippedEntry], qui ne connaît aucun champ ; avec la configuration de persistance (`ignoreUnknownKeys = true`,
 * obligatoire comme pour tout champ inconnu, voir `PersistenceJson`), tous ses champs sont sautés.
 */
internal object SportRulesMapSerializer : KSerializer<Map<Sport, SportRules>> {
    // Clés écrites par leur nom : mêmes octets que le sérialiseur d'énumération généré pour `Map<Sport, SportRules>`.
    private val standard = MapSerializer(String.serializer(), SportRules.serializer())

    override val descriptor: SerialDescriptor = standard.descriptor

    override fun serialize(encoder: Encoder, value: Map<Sport, SportRules>) =
        standard.serialize(encoder, value.mapKeys { it.key.name })

    override fun deserialize(decoder: Decoder): Map<Sport, SportRules> {
        val known = Sport.entries.associateBy { it.name }
        val rules = LinkedHashMap<Sport, SportRules>()
        decoder.decodeStructure(descriptor) {
            while (true) {
                val keyIndex = decodeElementIndex(descriptor)
                if (keyIndex == CompositeDecoder.DECODE_DONE) break
                val sport = known[decodeStringElement(descriptor, keyIndex)]
                val valueIndex = decodeElementIndex(descriptor)
                if (sport == null) {
                    decodeSerializableElement(descriptor, valueIndex, SkippedEntry)
                } else {
                    rules[sport] = decodeSerializableElement(descriptor, valueIndex, SportRules.serializer())
                }
            }
        }
        return rules
    }

    /** Entrée d'un sport inconnu : un objet dont aucun champ n'est connu, donc entièrement sauté. */
    private object SkippedEntry : DeserializationStrategy<Unit> {
        @OptIn(ExperimentalSerializationApi::class)
        override val descriptor: SerialDescriptor = buildClassSerialDescriptor("app.fuel.engine.UnknownSportRules")

        // Aucun champ connu : le décodeur saute chaque champ (`ignoreUnknownKeys`) et répond `DECODE_DONE`.
        override fun deserialize(decoder: Decoder) = decoder.decodeStructure(descriptor) {
            decodeElementIndex(descriptor)
            Unit
        }
    }
}
