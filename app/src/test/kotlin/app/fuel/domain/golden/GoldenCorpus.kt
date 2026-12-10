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
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/*
 * Corpus figés du calcul de séance : moteur v7 (ticket 109, ADR 013 § 3) et moteur v8 (ticket 084-c, natation : les
 * cas v7 recalculés en v8, plus les familles `swim-*`). Format du fichier `cases.jsonl` : une ligne JSON par cas, voir
 * `app/src/test/resources/golden/engine-v7/README.md` (et `engine-v8/README.md` pour les ajouts). Le fichier est la **référence** : le test de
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

    // Natation (ticket 084-c), corpus v8 seulement.
    const val SWIM_DURATIONS = "swim-durations"
    const val SWIM_WATER = "swim-water"
    const val SWIM_INTENSITY = "swim-intensity"
    const val SWIM_PROFILES = "swim-profiles"
    const val SWIM_REFERENCE = "swim-reference"
    const val SWIM_INVALID = "swim-invalid"
    const val SWIM_RANDOM = "swim-random"

    // Plafond par prise de la natation (ticket 119), corpus v9 seulement.
    const val SWIM_INTAKE_CAP = "swim-intake-cap"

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

    /** Familles du corpus v8 : celles du v7, puis la natation (ticket 084-c). */
    val ALL_V8: List<String> = ALL + listOf(
        SWIM_DURATIONS,
        SWIM_WATER,
        SWIM_INTENSITY,
        SWIM_PROFILES,
        SWIM_REFERENCE,
        SWIM_INVALID,
        SWIM_RANDOM
    )

    /** Familles du corpus v9 : celles du v8, puis le plafond par prise (ticket 119). */
    val ALL_V9: List<String> = ALL_V8 + SWIM_INTAKE_CAP

    /**
     * Familles des séances simples du corpus v10 (ticket 085-c) : celles du v9, à l'identique. Le triathlon est dans
     * `multisport.jsonl` ([MULTISPORT]).
     */
    val ALL_V10: List<String> = ALL_V9

    // Triathlon (ticket 085-c), fichier `multisport.jsonl` du corpus v10 seulement.
    const val TRI_PRESETS = "tri-presets"
    const val TRI_FREE = "tri-free"
    const val TRI_CATCH_UP = "tri-catch-up"
    const val TRI_SURPLUS = "tri-surplus"
    const val TRI_SHORT = "tri-short"
    const val TRI_SHORT_SEGMENTS = "tri-short-segments"
    const val TRI_RUN_CAP = "tri-run-cap"
    const val TRI_INVALID = "tri-invalid"

    /** Familles de `multisport.jsonl`, dans l'ordre du fichier. */
    val MULTISPORT: List<String> =
        listOf(
            TRI_PRESETS,
            TRI_FREE,
            TRI_CATCH_UP,
            TRI_SURPLUS,
            TRI_SHORT,
            TRI_SHORT_SEGMENTS,
            TRI_RUN_CAP,
            TRI_INVALID
        )

    /**
     * Familles des séances simples du corpus v11 (ticket 123) : celles du v10, à l'identique (séances simples
     * inchangées).
     */
    val ALL_V11: List<String> = ALL_V10

    /** Triathlon (ticket 123) : perte de poids attendue cumulée, `multisport.jsonl` du corpus v11. */
    const val TRI_CUMULATIVE_LOSS = "tri-cumulative-loss"

    /** Familles de `multisport.jsonl` du corpus v11 : celles du v10 (mêmes cas, même ordre), puis la perte cumulée. */
    val MULTISPORT_V11: List<String> = MULTISPORT + TRI_CUMULATIVE_LOSS

    /** Familles des séances simples du corpus v12 (ticket 124) : celles du v11, à l'identique. */
    val ALL_V12: List<String> = ALL_V11

    /** Familles de `multisport.jsonl` du corpus v12 (ticket 124) : celles du v11 (mêmes cas, même ordre). */
    val MULTISPORT_V12: List<String> = MULTISPORT_V11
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
    val composition: Boolean = false,
    /**
     * Intervalle choisi sur l'écran Horaires (ticket 119, famille `swim-intake-cap` du corpus v9) : échéancier
     * supplémentaire à cet intervalle (`plan.chosenInterval`). Absent = seulement l'intervalle du sport.
     */
    val scheduleIntervalMinutes: Double? = null
)

/** Une ligne lue : le cas, et la partie `expected` telle qu'écrite. */
data class GoldenLine(val case: GoldenCase, val expected: JsonObject)

/**
 * Jeux de paramètres : `DEFAULT` (moteur actuel), paramètres enregistrés v1 à v7 (copiés de l'historique Git, dossier
 * `engine-v7`), v8 (`engine-v8/parameters-v8.json`, produit au ticket 119 sur la base, avant le moteur v9) et v9
 * (`engine-v9/parameters-v9.json`, produit au ticket 085-c sur la base, avant le moteur v10) et v11
 * (`engine-v11/parameters-v11.json`, produit au ticket 124 avant le paramètre `multisport.runMaxWaterMlPerHour`).
 */
object GoldenParameters {
    const val DEFAULT = "DEFAULT"

    /**
     * Versions 1 à 7 : paramètres enregistrés **avant** les règles par sport (ticket 111), une famille `params-vN` chacune
     * dans le corpus v7 (figé). Ne pas étendre : la liste des familles et des cas v7 en dépend.
     */
    val VERSIONS: List<Int> = (1..7).toList()

    /**
     * Paramètres du moteur v8 (ticket 119, D3) : rejeu des cas `DEFAULT` du corpus v8 depuis la v9. Aucune famille
     * `params-v8` (les corpus v8 et v9 gardent les cas du v8 à l'identique).
     */
    const val V8 = "v8"

    /**
     * Paramètres du moteur v9 (ticket 085-c, même méthode que [V8]) : rejeu des cas `DEFAULT` du corpus v9 depuis la
     * v10. Aucune famille `params-v9`.
     */
    const val V9 = "v9"

    /**
     * Paramètres du moteur v11 (ticket 124, même méthode que [V8] et [V9]) : produits sur la base avant le nouveau
     * paramètre `multisport.runMaxWaterMlPerHour` ; rejeu des cas `DEFAULT` du corpus v11 depuis la v12.
     */
    const val V11 = "v11"

    /** Toutes les versions dont les paramètres enregistrés sont figés : [VERSIONS], 8 et 9. */
    val SAVED_VERSIONS: List<Int> = VERSIONS + 8 + 9

    /** Texte exact du fichier `parameters-vN.json` (c'est ce qu'une séance de la version N porte dans `paramsJson`). */
    fun rawJson(key: String): String? = when (key) {
        DEFAULT -> null
        V8 -> GoldenResources.text("parameters-$key.json", GoldenResources.DIR_V8)
        V9 -> GoldenResources.text("parameters-$key.json", GoldenResources.DIR_V9)
        V11 -> GoldenResources.text("parameters-$key.json", GoldenResources.DIR_V11)
        else -> GoldenResources.text("parameters-$key.json", GoldenResources.DIR)
    }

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
    /** Corpus v7 (ticket 109) et paramètres enregistrés v1 à v7 (lus par les deux corpus). */
    const val DIR = "golden/engine-v7"

    /** Corpus v8 (ticket 084-c). */
    const val DIR_V8 = "golden/engine-v8"

    /** Corpus v9 (ticket 119). */
    const val DIR_V9 = "golden/engine-v9"

    /** Corpus v10 (ticket 085-c) : séances simples (`cases.jsonl`) et triathlon ([MULTISPORT_CASES]). */
    const val DIR_V10 = "golden/engine-v10"

    /** Corpus v11 (ticket 123) : séances simples (`cases.jsonl`) et triathlon ([MULTISPORT_CASES]). */
    const val DIR_V11 = "golden/engine-v11"

    /** Corpus v12 (ticket 124) : séances simples (`cases.jsonl`) et triathlon ([MULTISPORT_CASES]). */
    const val DIR_V12 = "golden/engine-v12"

    /** Cas du triathlon des corpus v10 et v11. */
    const val MULTISPORT_CASES = "multisport.jsonl"
    const val CASES = "cases.jsonl"

    /** JSON des lignes : compact, nombres écrits par `Double.toString` (aller-retour exact). */
    val json: Json = Json { encodeDefaults = true }

    fun text(name: String, dir: String = DIR): String {
        val stream = GoldenResources::class.java.classLoader!!.getResourceAsStream("$dir/$name")
            ?: error("ressource introuvable : $dir/$name")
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
        case.scheduleIntervalMinutes?.let { put("scheduleIntervalMinutes", it) }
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
            composition = o["composition"]?.jsonPrimitive?.boolean ?: false,
            scheduleIntervalMinutes = o["scheduleIntervalMinutes"]?.jsonPrimitive?.double
        )
        return GoldenLine(case, o.getValue("expected").jsonObject)
    }

    /** Lignes de `cases.jsonl` (sans les lignes vides de fin). */
    fun lines(text: String): List<String> = text.replace("\r\n", "\n").split('\n').filter { it.isNotBlank() }

    /** La partie `request` d'une ligne telle qu'écrite (pour vérifier que le format d'enregistrement ne bouge pas). */
    fun rawRequest(line: String): JsonElement = json.parseToJsonElement(line).jsonObject["request"] ?: JsonNull

    fun requestJson(request: SessionRequest): JsonElement =
        json.parseToJsonElement(PersistenceJson.encodeToString(SessionRequest.serializer(), request))

    /** Vrai si [element] est un nombre JSON (et non une chaîne, un booléen ou `null`). */
    fun isNumber(element: JsonElement): Boolean =
        element is JsonPrimitive && !element.isString && element !is JsonNull &&
            element.content.toDoubleOrNull() != null
}
