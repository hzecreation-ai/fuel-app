package app.fuel

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Garde-fou des traitements de fond (ticket 044, ADR 007, CA9) : parcourt `app/src/main` et échoue s'il y trouve
 * `GlobalScope`, un `CoroutineScope(` hors de `AppContainer.kt`, un `goAsync()` hors de `runAsync`, un
 * `appScope.async` ou un `appScope.launch` sans `CoroutineName`. Les commentaires sont ignorés.
 */
class BackgroundScopeGuardTest {
    @Test
    fun `shipped code follows the background rules`() {
        val root = listOf(File("src/main"), File("app/src/main")).first { it.isDirectory }
        val sources = root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue("aucune source trouvée sous $root", sources.size > 10)

        val violations = sources.flatMap { BackgroundScopeRules.violations(it.name, it.readText()) }

        assertEquals("Règles de l'ADR 007 non respectées", emptyList<String>(), violations)
    }

    @Test
    fun `faulty samples are caught`() {
        val sample = """
            package app.fuel.sample

            fun bad(container: AppContainer, receiver: BroadcastReceiver) {
                GlobalScope.launch { work() }
                val scope = CoroutineScope(Dispatchers.IO)
                container.appScope.launch { work() }
                container.appScope.launch(Dispatchers.Main) { work() }
                container.appScope.async(CoroutineName("x")) { work() }
                val pending = receiver.goAsync()
            }
        """.trimIndent()

        val violations = BackgroundScopeRules.violations("Sample.kt", sample)

        assertEquals(violations.joinToString("\n"), 6, violations.size)
        listOf("GlobalScope", "CoroutineScope(", "sans CoroutineName", "async", "goAsync").forEach { rule ->
            assertTrue("règle « $rule » non détectée : $violations", violations.any { it.contains(rule) })
        }
    }

    @Test
    fun `allowed forms are accepted, comments are ignored`() {
        val receivers = """
            // GlobalScope.launch { } : interdit (commentaire ignoré)
            /** chaque `appScope.launch` porte un nom ; goAsync() seulement ici */
            private fun BroadcastReceiver.runAsync(context: Context, name: String, block: suspend () -> Unit) {
                val pending = goAsync()
                container.appScope.launchUntilFinished(name, finish = pending::finish) { block() }
            }

            fun ok(container: AppContainer) {
                container.appScope.launch(CoroutineName("open-reschedule")) { work() }
                container.appScope.launch(
                    CoroutineName(TICK_NAME)
                ) { work() }
                val scope = rememberCoroutineScope()
            }
        """.trimIndent()
        val container = "val appScope: CoroutineScope = CoroutineScope(SupervisorJob())"

        assertEquals(emptyList<String>(), BackgroundScopeRules.violations("ReminderReceivers.kt", receivers))
        assertEquals(emptyList<String>(), BackgroundScopeRules.violations("AppContainer.kt", container))
        assertEquals(1, BackgroundScopeRules.violations("Other.kt", receivers).count { it.contains("goAsync") })
    }
}

/** Règles de l'ADR 007 appliquées à un fichier source Kotlin ; retourne une ligne par violation. */
internal object BackgroundScopeRules {
    private val comments = Regex("""/\*.*?\*/|//[^\n]*""", RegexOption.DOT_MATCHES_ALL)
    private val globalScope = Regex("""\bGlobalScope\b""")
    private val newScope = Regex("""\bCoroutineScope\s*\(""")
    private val goAsync = Regex("""\bgoAsync\s*\(""")
    private val runAsync = Regex("""fun\s+BroadcastReceiver\.runAsync\s*\(""")
    private val appScopeLaunch = Regex("""\bappScope\s*\.\s*(launch|async)\b""")

    fun violations(fileName: String, source: String): List<String> {
        // Commentaires remplacés par des blancs de même longueur : les positions (et les lignes) restent justes.
        val code = comments.replace(source) { match -> match.value.replace(Regex("[^\n]"), " ") }
        val found = mutableListOf<String>()
        fun add(index: Int, rule: String) {
            found += "$fileName:${code.substring(0, index).count { it == '\n' } + 1} : $rule"
        }

        globalScope.findAll(code).forEach { add(it.range.first, "GlobalScope interdit") }
        if (fileName != "AppContainer.kt") {
            newScope.findAll(code).forEach { add(it.range.first, "CoroutineScope( hors d'AppContainer interdit") }
        }
        val allowed = runAsyncBody(code).takeIf { fileName == "ReminderReceivers.kt" }
        goAsync.findAll(code).filter { allowed == null || it.range.first !in allowed }
            .forEach { add(it.range.first, "goAsync() hors de runAsync interdit") }
        appScopeLaunch.findAll(code).forEach { match ->
            when {
                match.groupValues[1] == "async" -> add(match.range.first, "appScope.async interdit")

                !launchArguments(code, match.range.last + 1).contains("CoroutineName") ->
                    add(match.range.first, "appScope.launch sans CoroutineName")
            }
        }
        return found
    }

    /** Corps de `runAsync` (de sa déclaration à la première accolade fermante en début de ligne). */
    private fun runAsyncBody(code: String): IntRange? {
        val start = runAsync.find(code)?.range?.first ?: return null
        val end = code.indexOf("\n}", start).takeIf { it >= 0 } ?: code.length
        return start..end
    }

    /** Arguments entre parenthèses qui suivent `launch` ; vide si le bloc `{` suit directement. */
    private fun launchArguments(code: String, from: Int): String {
        var index = from
        while (index < code.length && code[index].isWhitespace()) index++
        if (index >= code.length || code[index] != '(') return ""
        var depth = 0
        for (end in index until code.length) {
            when (code[end]) {
                '(' -> depth++
                ')' -> if (--depth == 0) return code.substring(index, end + 1)
            }
        }
        return code.substring(index)
    }
}
