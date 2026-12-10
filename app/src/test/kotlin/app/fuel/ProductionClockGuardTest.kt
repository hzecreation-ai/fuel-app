package app.fuel

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Garde-fou de l'horloge commune (ticket 100, CA2) : parcourt le code de production des quatre modules et échoue s'il
 * y trouve une lecture de l'heure système hors de `AppContainer.clock` :
 * - `System.currentTimeMillis` (appel ou référence), `Clock.systemDefaultZone()` / `systemUTC()` ;
 * - `X.now()` ou `X.now(zone)` (seul `X.now(horloge)` est permis) ;
 * - `SystemClock.elapsedRealtime` / `uptimeMillis`, `Date()`, `Calendar.getInstance(`.
 *
 * Exceptions justifiées ([ProductionClockRules.ALLOWED]) : l'horloge commune elle-même, l'horloge temps réel des
 * alarmes et de l'âge d'une position (`elapsedRealtime`, qui n'est pas une heure et ne recule jamais), et quelques
 * valeurs par défaut de constructeurs gardées pour les tests de leur module. Pour ces dernières, la production doit
 * passer une horloge à chaque construction (vérifié ici aussi). Commentaires et chaînes ignorés.
 */
class ProductionClockGuardTest {
    @Test
    fun `production code reads the time from the common clock only`() {
        val root = listOf(File("."), File("..")).map {
            it.canonicalFile
        }.first { File(it, "settings.gradle.kts").isFile }
        val sources = MAIN_DIRS.map { File(root, it) }.filter { it.isDirectory }
            .flatMap { dir -> dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }
            .associate { it.relativeTo(root).invariantSeparatorsPath to it.readText() }
        assertTrue("aucune source de production trouvée sous $root", sources.size > 100)

        val violations = ProductionClockRules.violations(sources)

        assertEquals("Horloge commune (ticket 100) non respectée", emptyList<String>(), violations)
    }

    @Test
    fun `faulty samples are caught`() {
        val sample = """
            class Sample(private val clock: () -> Long = System::currentTimeMillis) {
                private val zone = Clock.systemDefaultZone()
                private val utc = Clock.systemUTC()
                fun f() {
                    val now = System.currentTimeMillis()
                    val today = LocalDate.now()
                    val here = LocalDateTime.now(ZoneId.of("Europe/Paris"))
                    val instant = Instant.now()
                    val elapsed = SystemClock.elapsedRealtime()
                    val up = SystemClock.uptimeMillis()
                    val date = Date()
                    val calendar = Calendar.getInstance()
                    // QA 100 : autres formes de l'horloge système.
                    val paris = Clock.system(ZoneId.of("Europe/Paris"))
                    val minute = Clock.tickMinutes(ZoneId.systemDefault())
                    val time = OffsetTime.now()
                    val birthday = MonthDay.now()
                }
            }
        """.trimIndent()

        val violations = ProductionClockRules.violations(mapOf("app/src/main/kotlin/Sample.kt" to sample))

        assertEquals(violations.joinToString("\n"), 15, violations.size)
    }

    @Test
    fun `common clock, comments, strings and listed exceptions are accepted`() {
        val sample = """
            // System.currentTimeMillis() : interdit (commentaire ignoré)
            /** Instant.now() remplacé par clock.instant(). */
            class Sample(private val clock: Clock) {
                fun f() {
                    val today = LocalDate.now(clock)
                    val at = LocalDateTime.now(container.clock)
                    val label = "Instant.now()"
                    val ms = clock.millis()
                }
            }
        """.trimIndent()
        val container = "val clock: Clock by lazy { Clock.systemDefaultZone() }"

        assertEquals(emptyList<String>(), ProductionClockRules.violations(mapOf("app/src/main/kotlin/S.kt" to sample)))
        assertEquals(
            emptyList<String>(),
            ProductionClockRules.violations(mapOf(ProductionClockRules.CONTAINER_FILE to container))
        )
        assertEquals(1, ProductionClockRules.violations(mapOf("app/src/main/kotlin/Other.kt" to container)).size)
    }

    @Test
    fun `a default kept for tests must not be used by production`() {
        val repository = "class SessionRepository(dao: SessionDao, clock: () -> Long = System::currentTimeMillis)"
        val path = "data/src/main/kotlin/app/fuel/data/repository/SessionRepository.kt"
        val wired = "val sessions by lazy { SessionRepository(database.sessionDao(), clock) }"
        val unwired = "val sessions by lazy { SessionRepository(database.sessionDao()) }"

        assertEquals(
            emptyList<String>(),
            ProductionClockRules.violations(mapOf(path to repository, "data/src/main/kotlin/M.kt" to wired))
        )
        val violations = ProductionClockRules.violations(
            mapOf(
                path to repository,
                "data/src/main/kotlin/M.kt" to unwired
            )
        )
        assertEquals(violations.joinToString("\n"), 1, violations.size)
        assertTrue(violations.single().contains("SessionRepository"))
        // Ailleurs que dans une valeur par défaut, la lecture reste interdite, même dans un fichier listé.
        val call = "fun now() = System.currentTimeMillis()"
        assertEquals(1, ProductionClockRules.violations(mapOf(path to call)).size)
        // QA 100 : une propriété du fichier listé n'est pas une valeur par défaut du constructeur.
        val property = repository + "\nprivate val later: () -> Long = System::currentTimeMillis"
        assertEquals(1, ProductionClockRules.violations(mapOf(path to property)).size)
        // QA 100 : construction sous le nom complet, sans horloge.
        val qualified = "val sessions by lazy { app.fuel.data.repository.SessionRepository(database.sessionDao()) }"
        assertEquals(
            1,
            ProductionClockRules.violations(mapOf(path to repository, "data/src/main/kotlin/M.kt" to qualified)).size
        )
    }

    private companion object {
        val MAIN_DIRS = listOf("app/src/main", "data/src/main", "network/src/main", "engine/src/main")
    }
}

/** Règles de [ProductionClockGuardTest], testées sur des exemples. */
internal object ProductionClockRules {
    /** Seule source de l'heure système : `AppContainer.clock`. */
    const val CONTAINER_FILE = "app/src/main/kotlin/app/fuel/AppContainer.kt"

    private const val MAIN = "app/src/main/kotlin/app/fuel"

    /**
     * Exception justifiée : [token] permis dans [path]. [defaultFor] : valeur par défaut d'un paramètre du constructeur
     * de cette classe, gardée pour les tests ; la lecture n'est alors permise qu'après `=` et chaque construction en
     * production doit passer une horloge (argument contenant `clock`).
     */
    data class Allowed(val path: String, val token: String, val reason: String, val defaultFor: String? = null)

    val ALLOWED = listOf(
        Allowed(CONTAINER_FILE, "Clock.systemDefaultZone", "horloge commune de l'appli"),
        Allowed(
            "$MAIN/reminders/ReminderScheduler.kt",
            "SystemClock::elapsedRealtime",
            "alarmes ELAPSED_REALTIME_WAKEUP (ADR 003) : durée depuis le démarrage, insensible au changement d'heure"
        ),
        Allowed(
            "$MAIN/reminders/LiveSessionController.kt",
            "SystemClock::elapsedRealtime",
            "même horloge temps réel que les alarmes (dérive des rappels, RAP-1 CA2)"
        ),
        Allowed(
            "$MAIN/location/CoarseLocationProvider.kt",
            "SystemClock.elapsedRealtimeNanos",
            "âge d'une position, comparé à Location.elapsedRealtimeNanos (même base de temps imposée par Android)"
        ),
        Allowed(
            "$MAIN/reminders/LiveSessionController.kt",
            "System::currentTimeMillis",
            "défaut pour les tests des rappels",
            defaultFor = "LiveSessionController"
        ),
        Allowed(
            "$MAIN/repository/UpcomingWorkoutsRepository.kt",
            "System::currentTimeMillis",
            "défaut pour les tests des séances à venir",
            defaultFor = "UpcomingWorkoutsRepository"
        ),
        Allowed(
            "data/src/main/kotlin/app/fuel/data/repository/SessionRepository.kt",
            "System::currentTimeMillis",
            "défaut pour les tests du module :data",
            defaultFor = "SessionRepository"
        ),
        Allowed(
            "data/src/main/kotlin/app/fuel/data/repository/ProductRepository.kt",
            "System::currentTimeMillis",
            "défaut pour les tests du module :data",
            defaultFor = "ProductRepository"
        ),
        Allowed(
            "data/src/main/kotlin/app/fuel/data/repository/PlanTemplateRepository.kt",
            "System::currentTimeMillis",
            "défaut pour les tests du module :data",
            defaultFor = "PlanTemplateRepository"
        ),
        Allowed(
            "data/src/main/kotlin/app/fuel/data/backup/DataBackup.kt",
            "System::currentTimeMillis",
            "défaut pour les tests du module :data",
            defaultFor = "DataBackup"
        ),
        Allowed(
            "network/src/main/kotlin/app/fuel/network/weather/OpenMeteoClient.kt",
            "Clock.systemUTC",
            "défaut pour les tests du module :network",
            defaultFor = "OpenMeteoClient"
        )
    )

    private val systemTime = Regex(
        """System(\.|::)currentTimeMillis\b|Clock\.(system(DefaultZone|UTC)?|tick(Seconds|Minutes|Millis))\b|""" +
            """SystemClock(\.|::)(elapsedRealtime(Nanos)?|uptimeMillis)\b|\bDate\(\)|\bCalendar\.getInstance\("""
    )

    /** Valeur par défaut d'un paramètre typé, en fin de ligne : `clock: () -> Long = `. */
    private val defaultValue = Regex("""\b\w+\s*:\s*[^=]+=\s*$""")

    private val now =
        Regex(
            """\b(LocalDate|LocalDateTime|LocalTime|Instant|ZonedDateTime|OffsetDateTime|OffsetTime|YearMonth|Year|MonthDay)\.now\(([^)]*)\)"""
        )

    /** [sources] : chemin relatif à la racine du dépôt (séparateurs `/`) → contenu. */
    fun violations(sources: Map<String, String>): List<String> {
        val code = sources.mapValues { (_, source) -> BackgroundScopeRules.codeOnly(source) }
        val found = mutableListOf<String>()
        fun add(path: String, text: String, index: Int, rule: String) {
            val line = text.substring(0, index).count { it == '\n' } + 1
            found += "$path:$line : $rule"
        }
        code.forEach { (path, text) ->
            systemTime.findAll(text).forEach { match ->
                val token = match.value.removeSuffix("(").removeSuffix("()")
                val allowed = ALLOWED.firstOrNull { it.path == path && it.token == token }
                val lineStart = text.lastIndexOf('\n', match.range.first) + 1
                // QA 100 : valeur par défaut d'un paramètre du constructeur de la classe listée, pas d'une propriété.
                val isDefault = defaultValue.containsMatchIn(text.substring(lineStart, match.range.first)) &&
                    allowed?.defaultFor?.let { inConstructor(text, it, match.range.first) } != false
                if (allowed == null || (allowed.defaultFor != null && !isDefault)) {
                    add(path, text, match.range.first, "heure système (${match.value}) : utiliser AppContainer.clock")
                }
            }
            now.findAll(text).filterNot { it.groupValues[2].contains("clock", ignoreCase = true) }.forEach {
                add(path, text, it.range.first, "${it.value} sans horloge : passer AppContainer.clock")
            }
        }
        // Une valeur par défaut gardée pour les tests ne doit jamais servir en production.
        ALLOWED.mapNotNull { it.defaultFor }.distinct().forEach { name ->
            // QA 100 : aussi sous son nom complet (`app.fuel.data.repository.SessionRepository(`).
            val call = Regex("""(?<!\w)$name\(""")
            code.forEach { (path, text) ->
                call.findAll(text).filterNot { isDeclaration(text, it.range.first) }.forEach { match ->
                    val args = arguments(text, match.range.last + 1)
                    if (!args.contains("clock", ignoreCase = true)) {
                        add(path, text, match.range.first, "$name construit sans horloge : passer AppContainer.clock")
                    }
                }
            }
        }
        return found
    }

    /** [index] est-il entre les parenthèses du constructeur principal de la classe [name] ? */
    private fun inConstructor(text: String, name: String, index: Int): Boolean {
        val declaration = Regex("""\bclass\s+$name\s*\(""").find(text) ?: return false
        val from = declaration.range.last + 1
        return index in from until from + arguments(text, from).length
    }

    private fun isDeclaration(text: String, index: Int): Boolean =
        Regex("""\b(class|fun|constructor)\s+$""").containsMatchIn(text.substring(maxOf(0, index - 40), index))

    /** Texte entre la parenthèse ouvrante (déjà lue, [from] juste après) et sa fermante. */
    private fun arguments(text: String, from: Int): String {
        var depth = 1
        var i = from
        while (i < text.length && depth > 0) {
            when (text[i]) {
                '(' -> depth++
                ')' -> depth--
            }
            i++
        }
        return text.substring(from, maxOf(from, i - 1))
    }
}
