package app.fuel.testing

import app.fuel.BackgroundScopeRules
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Garde-fou des tests (ticket 090) : parcourt les sources de test des quatre modules et échoue s'il y trouve
 * - une lecture de l'heure réelle : `System.currentTimeMillis()`, `Clock.systemDefaultZone()` / `systemUTC()`,
 *   `X.now()` ou `X.now(zone)` (seul `X.now(horloge)` est permis) ; risque d'échec vers minuit (BUG-079) ;
 * - un `Thread.sleep`, `TimeUnit.X.sleep` ou `runBlocking { delay(…) }` (attente d'un état : aide commune `Waits.kt`) ;
 * - une copie locale d'aide d'attente (`fun waitFor(`, `fun await(`, `fun X.waitForText(`…), hors de `Waits.kt`.
 * `System.nanoTime()` reste permis : il mesure une durée, pas une date. Commentaires et chaînes ignorés.
 */
class TestClockGuardTest {
    @Test
    fun `tests use a fixed clock and the common wait helper`() {
        val root = listOf(File("."), File("..")).map {
            it.canonicalFile
        }.first { File(it, "settings.gradle.kts").isFile }
        val sources = TEST_DIRS.map { File(root, it) }.filter { it.isDirectory }
            .flatMap { dir -> dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }
        assertTrue("aucune source de test trouvée sous $root", sources.size > 100)

        val violations = sources.flatMap { file ->
            val path = file.relativeTo(root).invariantSeparatorsPath
            TestSourceRules.violations(path, file.readText())
        }

        assertEquals("Règles des tests (ticket 090) non respectées", emptyList<String>(), violations)
    }

    @Test
    fun `faulty samples are caught`() {
        val sample = """
            class SampleTest {
                private val clock = Clock.systemDefaultZone()
                private val utc = Clock.systemUTC()
                fun f() {
                    val now = System.currentTimeMillis()
                    val today = LocalDate.now()
                    val here = LocalDateTime.now(ZoneId.of("Europe/Paris"))
                    val instant = Instant.now()
                    Thread.sleep(10)
                }
                private fun waitFor(condition: () -> Boolean) = Unit
                private fun <T : Any> await(block: () -> T?): T = TODO()
                // QA 090 : attentes en temps réel et copies en fonction d'extension.
                fun g() {
                    runBlocking { delay(200) }
                    TimeUnit.MILLISECONDS.sleep(1)
                }
                private fun ComposeTestRule.waitForText(value: String) = Unit
                private fun <T> Flow<T>.awaitValue(): T = TODO()
            }
        """.trimIndent()

        val violations = TestSourceRules.violations("app/src/test/kotlin/SampleTest.kt", sample)

        assertEquals(violations.joinToString("\n"), 13, violations.size)
        // L'aide commune elle-même définit les attentes.
        val waits = "fun ComposeTestRule.waitForText(value: String) = Unit"
        assertEquals(emptyList<String>(), TestSourceRules.violations(TestSourceRules.WAITS_FILE, waits))
    }

    @Test
    fun `fixed clocks, comments, strings and listed exceptions are accepted`() {
        val sample = """
            // System.currentTimeMillis() : interdit (commentaire ignoré)
            /** Thread.sleep(10) remplacé par awaitCondition. */
            class SampleTest {
                private val clock = Clock.fixed(Instant.parse("2026-11-25T11:00:00Z"), ZoneOffset.UTC)
                fun f() {
                    val today = LocalDate.now(clock)
                    val at = LocalDateTime.now(fixedClock)
                    val label = "Instant.now()"
                    val start = System.nanoTime()
                    awaitCondition { true }
                    deferred.await()
                }
            }
        """.trimIndent()

        assertEquals(emptyList<String>(), TestSourceRules.violations("app/src/test/kotlin/SampleTest.kt", sample))
        val clocks = "fun noonToday(zone: ZoneId) = Clock.fixed(LocalDate.now(zone).atTime(12, 0).atZone(zone), zone)"
        assertEquals(emptyList<String>(), TestSourceRules.violations(TestSourceRules.CLOCKS_FILE, clocks))
        assertEquals(1, TestSourceRules.violations("app/src/test/kotlin/Other.kt", clocks).size)
    }

    private companion object {
        val TEST_DIRS = listOf(
            "app/src/test",
            "data/src/test",
            "data/src/testFixtures",
            "network/src/test",
            "engine/src/test",
            "app/src/androidTest"
        )
    }
}

/** Règles de [TestClockGuardTest], testées sur des exemples. */
internal object TestSourceRules {
    /** Seule lecture permise de la date réelle : `TestClocks.noonToday()` (midi du jour réel, voir sa doc). */
    const val CLOCKS_FILE = "app/src/test/kotlin/app/fuel/testing/TestClocks.kt"

    private val realClock = Regex("""System\.currentTimeMillis\(|Clock\.system(DefaultZone|UTC)\(""")
    private val now =
        Regex(
            """\b(LocalDate|LocalDateTime|LocalTime|Instant|ZonedDateTime|OffsetDateTime|YearMonth|Year)\.now\(([^)]*)\)"""
        )

    /** Seule définition permise des aides d'attente. */
    const val WAITS_FILE = "app/src/test/kotlin/app/fuel/testing/Waits.kt"

    private val sleep = Regex("""\bThread\.sleep\(""")

    // QA 090 : attentes en temps réel qui échappaient au garde-fou (`runBlocking { delay(200) }` puis assertion).
    private val realDelay = Regex("""\brunBlocking\s*\{\s*delay\(|\bTimeUnit\.\w+\.sleep\(""")

    // QA 090 : aussi les copies en fonction d'extension (`fun ComposeTestRule.waitForText(`).
    private val localWait = Regex(
        """\bfun\s+(<[^>]*>\s*)?([\w.<>?*]+\.)?""" +
            """(waitFor|await|awaitUntil|waitUntil|waitForText|waitForNoText|awaitOnMainLooper|awaitValue|""" +
            """awaitCondition)\s*\("""
    )

    fun violations(path: String, source: String): List<String> {
        val code = BackgroundScopeRules.codeOnly(source)
        val found = mutableListOf<String>()
        fun add(index: Int, rule: String) {
            val line = code.substring(0, index).count { it == '\n' } + 1
            found += "$path:$line : $rule"
        }
        realClock.findAll(code).forEach { add(it.range.first, "heure réelle (${it.value}…) : horloge fixe attendue") }
        now.findAll(code).filterNot { it.groupValues[2].contains("clock", ignoreCase = true) }.forEach {
            if (path != CLOCKS_FILE) add(it.range.first, "${it.value} sans horloge : passer une horloge fixe")
        }
        sleep.findAll(code).forEach { add(it.range.first, "Thread.sleep : utiliser awaitCondition / assertHoldsFor") }
        realDelay.findAll(code).forEach { add(it.range.first, "attente en temps réel : utiliser assertHoldsFor") }
        if (path != WAITS_FILE) {
            localWait.findAll(code).forEach { add(it.range.first, "aide d'attente locale : utiliser testing/Waits.kt") }
        }
        return found
    }
}
