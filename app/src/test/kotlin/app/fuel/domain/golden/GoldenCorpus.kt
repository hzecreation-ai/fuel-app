package app.fuel.domain.golden

import app.fuel.data.model.PersistenceJson
import app.fuel.domain.SessionRequest
import app.fuel.engine.EngineParameters
import java.security.MessageDigest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/*
 * Corpus figé du calcul de séance, moteur v7 (ticket 109, ADR 013 § 3). Format du fichier `cases.jsonl` : une ligne
 * JSON par cas, voir `app/src/test/resources/golden/engine-v7/README.md`. Le fichier est la **référence** : le test de
 * comparaison ne relit que lui (il ne refait jamais la liste des cas), et il n'est jamais régénéré sans décision
 * écrite.
 */

/** Familles de cas (champ `family`), dans l'ordre du fichier. */
object GoldenFamilies {
    const val GRID_CYCLING_POWER = "grid-cycling-power"
    const val GRID_CYCLING_PERCEIVED = "grid-cycling-perceived"
    const val GRID_RUNNING = "grid-running"
    const val GRID_TRAIL = "grid-trail"
    const val DURATIONS = "durations"
    const val WEATHER = "weather"
    const val PROFILES = "profiles"
    const val REFERENCE = "reference"
    const val INVALID = "invalid"
    const val RANDOM = "random"

    /** Paramètres enregistrés de la version [version] du moteur. */
    fun params(version: Int) = "params-v$version"

    val ALL: List<String> = listOf(
        GRID_CYCLING_POWER,
        GRID_CYCLING_PERCEIVED,
        GRID_RUNNING,
        GRID_TRAIL,
        DURATIONS,
        WEATHER,
        PROFILES,
        REFERENCE,
        INVALID
    ) + GoldenParameters.VERSIONS.map(::params) + RANDOM
}

/**
 * Façon dont la séance est relue par `SessionTargets.of` (champ `storage`, absent = [AS_SAVED]) : les variantes
 * rendent atteignables les trois `TargetsSource`.
 */
enum class GoldenStorage {
    /** Séance telle qu'enregistrée (`toSessionEntity`) : cibles recalculées. */
    AS_SAVED,

    /** `paramsJson` illisible : cibles enregistrées, sans plafond de séance. */
    PARAMS_UNREADABLE,

    /** `inputsJson` illisible : cible glucides enregistrée seule. */
    INPUT_UNREADABLE,

    /** Cible glucides enregistrée différente du recalcul (+ 1 g/h, évolution du moteur) : cibles enregistrées. */
    TARGETS_DIFFER,

    /** Séance des paramètres actuels mais enregistrée en version 6 : pas de plafond de séance (BUG-172). */
    ENGINE_VERSION_6
}

/** Un cas du corpus : entrée, paramètres, variante d'enregistrement et partie composition / échéancier. */
data class GoldenCase(
    val id: String,
    val family: String,
    val note: String,
    /** `DEFAULT` ou `v1`…`v7`. */
    val parameters: String,
    val request: SessionRequest,
    val storage: GoldenStorage = GoldenStorage.AS_SAVED,
    /** Vrai pour le sous-ensemble dont la composition et l'échéancier sont figés (CA4). */
    val composition: Boolean = false
)

/** Une ligne lue : le cas, et la partie `expected` telle qu'écrite. */
data class GoldenLine(val case: GoldenCase, val expected: JsonObject)

/** Jeux de paramètres : `DEFAULT` (moteur actuel) et paramètres enregistrés v1 à v7 (copiés de l'historique Git). */
object GoldenParameters {
    const val DEFAULT = "DEFAULT"
    val VERSIONS: List<Int> = (1..7).toList()

    /** Texte exact du fichier `parameters-vN.json` (c'est ce qu'une séance de la version N porte dans `paramsJson`). */
    fun rawJson(key: String): String? = if (key == DEFAULT) null else GoldenResources.text("parameters-$key.json")

    private val cache = mutableMapOf<String, EngineParameters>()

    /** Paramètres décodés comme l'appli les relit (`PersistenceJson`). */
    fun of(key: String): EngineParameters = synchronized(cache) {
        cache.getOrPut(key) {
            rawJson(key)?.let { PersistenceJson.decodeFromString(EngineParameters.serializer(), it) }
                ?: EngineParameters.DEFAULT
        }
    }

    /** Version du moteur qu'une séance de ces paramètres porte (`engineVersion`). */
    fun engineVersion(key: String): Int? = if (key == DEFAULT) null else key.removePrefix("v").toInt()
}

/** Lecture des ressources du corpus et (dé)codage des lignes. */
object GoldenResources {
    const val DIR = "golden/engine-v7"
    const val CASES = "cases.jsonl"

    /** JSON des lignes : compact, nombres écrits par `Double.toString` (aller-retour exact). */
    val json: Json = Json { encodeDefaults = true }

    fun text(name: String): String {
        val stream = GoldenResources::class.java.classLoader!!.getResourceAsStream("$DIR/$name")
            ?: error("ressource introuvable : $DIR/$name")
        return stream.use { it.readBytes().toString(Charsets.UTF_8) }
    }

    /** Empreinte SHA-256 (hexadécimal) du texte, fins de ligne ramenées à `\n`. */
    fun sha256(text: String): String = MessageDigest.getInstance("SHA-256")
        .digest(text.replace("\r\n", "\n").toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

    fun encode(case: GoldenCase, expected: JsonObject): String = buildJsonObject {
        put("id", case.id)
        put("family", case.family)
        put("note", case.note)
        put("parameters", case.parameters)
        if (case.storage != GoldenStorage.AS_SAVED) put("storage", case.storage.name)
        if (case.composition) put("composition", true)
        put(
            "request",
            json.parseToJsonElement(PersistenceJson.encodeToString(SessionRequest.serializer(), case.request))
        )
        put("expected", expected)
    }.toString()

    fun decode(line: String): GoldenLine {
        val o = json.parseToJsonElement(line).jsonObject
        fun text(key: String) = o.getValue(key).jsonPrimitive.content
        val case = GoldenCase(
            id = text("id"),
            family = text("family"),
            note = text("note"),
            parameters = text("parameters"),
            request = PersistenceJson.decodeFromString(SessionRequest.serializer(), o.getValue("request").toString()),
            storage = o["storage"]?.let { GoldenStorage.valueOf(it.jsonPrimitive.content) } ?: GoldenStorage.AS_SAVED,
            composition = o["composition"]?.jsonPrimitive?.boolean ?: false
        )
        return GoldenLine(case, o.getValue("expected").jsonObject)
    }

    /** Lignes de `cases.jsonl` (sans les lignes vides de fin). */
    fun lines(text: String = text(CASES)): List<String> =
        text.replace("\r\n", "\n").split('\n').filter { it.isNotBlank() }

    /** La partie `request` d'une ligne telle qu'écrite (pour vérifier que le format d'enregistrement ne bouge pas). */
    fun rawRequest(line: String): JsonElement = json.parseToJsonElement(line).jsonObject["request"] ?: JsonNull

    fun requestJson(request: SessionRequest): JsonElement =
        json.parseToJsonElement(PersistenceJson.encodeToString(SessionRequest.serializer(), request))

    /** Vrai si [element] est un nombre JSON (et non une chaîne, un booléen ou `null`). */
    fun isNumber(element: JsonElement): Boolean =
        element is JsonPrimitive && !element.isString && element !is JsonNull &&
            element.content.toDoubleOrNull() != null
}
