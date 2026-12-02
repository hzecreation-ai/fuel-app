package app.fuel

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Garde-fou des traitements de fond (ticket 044, ADR 007, CA9) : parcourt `app/src/main` et échoue s'il y trouve
 * `GlobalScope`, `MainScope()`, un `CoroutineScope(` hors de `AppContainer.kt`, un `goAsync()` hors de `runAsync`,
 * un `appScope.async` ou un `appScope.launch` sans `CoroutineName`. Commentaires et contenu des chaînes ignorés.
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

    @Test
    fun `comment markers inside strings do not hide code, string contents are ignored`() {
        val sample = """
            fun f(container: AppContainer) {
                val url = "https://api.example"; container.appScope.launch { work() }
                val pattern = "/*"
                GlobalScope.launch { work() }
                val end = "*/"
                val text = "GlobalScope.launch { } et appScope.launch { } dans un texte"
                val quote = '"'
                val raw = ""${'"'}// pas un commentaire ""${'"'}; MainScope()
                /* commentaire /* imbriqué */ GlobalScope */
                val template = "nom : ${'$'}{CoroutineScope(job)}"
            }
        """.trimIndent()

        val violations = BackgroundScopeRules.violations("Sample.kt", sample)

        assertEquals(
            setOf(
                "Sample.kt:2 : appScope.launch sans CoroutineName",
                "Sample.kt:4 : GlobalScope interdit",
                "Sample.kt:8 : MainScope() interdit",
                "Sample.kt:10 : CoroutineScope( hors d'AppContainer interdit"
            ),
            violations.toSet()
        )
        assertEquals(violations.joinToString("\n"), 4, violations.size)
    }

    @Test
    fun `MainScope is forbidden`() {
        val violations = BackgroundScopeRules.violations("Sample.kt", "val scope = MainScope()\nval s = MainScope ()")

        assertEquals(listOf("Sample.kt:1 : MainScope() interdit", "Sample.kt:2 : MainScope() interdit"), violations)
    }

    @Test
    fun `code only keeps positions and lines`() {
        val source = "a // b\n\"c\" /* d\ne */ f"

        val code = BackgroundScopeRules.codeOnly(source)

        assertEquals(source.length, code.length)
        assertEquals("a     \n\" \"     \n     f", code)
    }

    @Test
    fun `no bare runCatching around a suspend call`() {
        val root = listOf(File("src/main"), File("app/src/main")).first { it.isDirectory }.absoluteFile
        val project = root.parentFile.parentFile.parentFile
        val sources = root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        // Fonctions suspend de l'appli et des modules qu'elle appelle (dépôts, DAO, réseau).
        val declared = listOf(root, File(project, "data/src/main"), File(project, "network/src/main"))
            .flatMap { dir -> dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }
            .flatMap { SuspendCatchingRules.suspendNames(it.readText()) }
            .toSet()
        assertTrue("fonctions suspend introuvables : $declared", "current" in declared && "getDetails" in declared)

        val violations = sources.flatMap { SuspendCatchingRules.violations(it.name, it.readText(), declared) }

        assertEquals("runCatching autour d'un appel suspend (ADR 007)", emptyList<String>(), violations)
    }

    @Test
    fun `runCatching around a suspend call is caught, other forms are accepted`() {
        val sample = """
            suspend fun load(id: Long): Item? = dao.get(id)
            suspend fun <T> Repo.current(): T = TODO()

            suspend fun f() {
                val a = runCatching { profiles.current() }.getOrNull()
                val b = runCatching {
                    decode(json)
                    flow.first()
                }
                val c = runCatching { decode(json) }
                val d = runSuspendCatching { profiles.current() }
                // runCatching { load(1) } : commentaire ignoré
                val e = runCatching { decode("load(1)") }
                val g = runCatching { mapOf(1 to 2).map { load(it.key) } }
                val h = runCatching { mutex.withLock { decode(json) } }
                val i = runCatching { requester.bringIntoView() }
            }
        """.trimIndent()
        val names = SuspendCatchingRules.suspendNames(sample)

        val violations = SuspendCatchingRules.violations("Sample.kt", sample, names)

        assertEquals(setOf("load", "current", "f"), names)
        assertEquals(
            listOf(
                "Sample.kt:5 : runCatching autour d'un appel suspend (current), runSuspendCatching",
                "Sample.kt:6 : runCatching autour d'un appel suspend (first), runSuspendCatching",
                "Sample.kt:14 : runCatching autour d'un appel suspend (load), runSuspendCatching",
                "Sample.kt:15 : runCatching autour d'un appel suspend (withLock), runSuspendCatching",
                "Sample.kt:16 : runCatching autour d'un appel suspend (bringIntoView), runSuspendCatching"
            ),
            violations
        )
    }
}

/** Règles de l'ADR 007 appliquées à un fichier source Kotlin ; retourne une ligne par violation. */
internal object BackgroundScopeRules {
    private val globalScope = Regex("""\bGlobalScope\b""")
    private val mainScope = Regex("""\bMainScope\s*\(""")
    private val newScope = Regex("""\bCoroutineScope\s*\(""")
    private val goAsync = Regex("""\bgoAsync\s*\(""")
    private val runAsync = Regex("""fun\s+BroadcastReceiver\.runAsync\s*\(""")
    private val appScopeLaunch = Regex("""\bappScope\s*\.\s*(launch|async)\b""")

    fun violations(fileName: String, source: String): List<String> {
        val code = codeOnly(source)
        val found = mutableListOf<String>()
        fun add(index: Int, rule: String) {
            found += "$fileName:${code.substring(0, index).count { it == '\n' } + 1} : $rule"
        }

        globalScope.findAll(code).forEach { add(it.range.first, "GlobalScope interdit") }
        mainScope.findAll(code).forEach { add(it.range.first, "MainScope() interdit") }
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

    /** Lecture en cours : code (accolades ouvertes, pour fermer un gabarit `${…}`), chaîne `"` ou chaîne brute. */
    private class Mode(val kind: Kind) {
        var braces = 0
    }

    private enum class Kind { CODE, STRING, RAW }

    /**
     * Source réduite au code : commentaires de ligne et de bloc (imbriqués compris) et contenu des chaînes et des
     * caractères remplacés par des blancs, retours à la ligne gardés (positions et numéros de ligne inchangés). Un
     * `//` ou un début de commentaire de bloc dans une chaîne n'ouvre pas de commentaire ; le code des gabarits
     * `${…}` est gardé.
     */
    fun codeOnly(source: String): String {
        val out = StringBuilder(source)
        val length = source.length
        fun blank(from: Int, to: Int) {
            for (k in from until minOf(to, length)) if (out[k] != '\n') out[k] = ' '
        }
        val stack = ArrayDeque<Mode>().apply { addLast(Mode(Kind.CODE)) }
        var i = 0
        while (i < length) {
            val mode = stack.last()
            i = if (mode.kind == Kind.CODE) {
                readCode(source, i, mode, stack, ::blank)
            } else {
                readString(source, i, mode, stack, ::blank)
            }
        }
        return out.toString()
    }

    /** Lit le code à la position [i] ; retourne la position suivante. */
    private fun readCode(source: String, i: Int, mode: Mode, stack: ArrayDeque<Mode>, blank: (Int, Int) -> Unit): Int {
        val c = source[i]
        val next = source.getOrNull(i + 1)
        return when {
            c == '/' && next == '/' -> {
                val end = source.indexOf('\n', i).let { if (it < 0) source.length else it }
                blank(i, end)
                end
            }

            c == '/' && next == '*' -> {
                val end = blockCommentEnd(source, i)
                blank(i, end)
                end
            }

            source.startsWith("\"\"\"", i) -> {
                stack.addLast(Mode(Kind.RAW))
                i + 3
            }

            c == '"' -> {
                stack.addLast(Mode(Kind.STRING))
                i + 1
            }

            c == '\'' -> {
                val end = source.indexOf('\'', if (next == '\\') i + 3 else i + 2).let {
                    if (it < 0) source.length else it
                }
                blank(i + 1, end)
                end + 1
            }

            c == '{' -> {
                mode.braces++
                i + 1
            }

            c == '}' && mode.braces == 0 && stack.size > 1 -> {
                // Fin d'un gabarit `${…}` : retour dans la chaîne.
                stack.removeLast()
                i + 1
            }

            c == '}' -> {
                mode.braces--
                i + 1
            }

            else -> i + 1
        }
    }

    /** Lit une chaîne (`"` ou brute) à la position [i] ; retourne la position suivante. */
    private fun readString(
        source: String,
        i: Int,
        mode: Mode,
        stack: ArrayDeque<Mode>,
        blank: (Int, Int) -> Unit
    ): Int {
        val c = source[i]
        return when {
            mode.kind == Kind.STRING && c == '\\' -> {
                blank(i, i + 2)
                i + 2
            }

            mode.kind == Kind.STRING && c == '"' -> {
                stack.removeLast()
                i + 1
            }

            mode.kind == Kind.RAW && source.startsWith("\"\"\"", i) -> {
                // Une chaîne brute peut finir par plus de trois guillemets : les trois derniers la ferment.
                var end = i + 3
                while (end < source.length && source[end] == '"') end++
                blank(i, end - 3)
                stack.removeLast()
                end
            }

            c == '$' && source.getOrNull(i + 1) == '{' -> {
                stack.addLast(Mode(Kind.CODE))
                i + 2
            }

            else -> {
                blank(i, i + 1)
                i + 1
            }
        }
    }

    /** Fin (exclue) du commentaire de bloc qui commence en [start], commentaires imbriqués compris. */
    private fun blockCommentEnd(source: String, start: Int): Int {
        var depth = 0
        var j = start
        while (j < source.length) {
            when {
                source.startsWith("/*", j) -> {
                    depth++
                    j += 2
                }

                source.startsWith("*/", j) -> {
                    depth--
                    j += 2
                    if (depth == 0) return j
                }

                else -> j++
            }
        }
        return source.length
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

/**
 * Règle de l'ADR 007 (décision 6, ticket 088) : pas de `runCatching` nu autour d'un appel `suspend`, qui avalerait
 * la `CancellationException` ; `runSuspendCatching` la relance. Détection textuelle : un bloc `runCatching { … }` qui
 * appelle une fonction dont le nom est déclaré `suspend` dans les sources de l'appli, ou une fonction de
 * kotlinx.coroutines, Compose ou Room courante ([coroutineCalls]), avec parenthèses ou lambda finale
 * (`mutex.withLock { … }`). Un homonyme non `suspend` (`List.first()`, `_state.update { … }`…) est signalé aussi :
 * l'écrire autrement ou utiliser `runSuspendCatching`. Non vus : appel d'un paramètre lambda `suspend`, fonction
 * `suspend` d'une bibliothèque absente de [coroutineCalls].
 */
internal object SuspendCatchingRules {
    private val runCatching = Regex("""\brunCatching\s*\{""")
    private val suspendFun = Regex("""\bsuspend\s+fun\s+(?:<[^>]*>\s*)?(?:[\w.<>?, ]+\.)?(\w+)\s*\(""")

    /** Fonctions `suspend` de kotlinx.coroutines les plus courantes (flux, attente, verrou, canal). */
    val coroutineCalls = setOf(
        "first", "firstOrNull", "single", "singleOrNull", "collect", "collectLatest", "delay", "withContext",
        "withTimeout", "withTimeoutOrNull", "await", "awaitAll", "joinAll", "withLock", "emit", "join", "receive",
        "send", "yield", "coroutineScope", "supervisorScope", "awaitCancellation",
        // QA 088 : fonctions suspend de Compose et de Room (relocalisation, défilement, transaction) ; un
        // `runCatching { …bringIntoView() }` échappait à la règle (NewSessionScreens).
        "bringIntoView", "scrollTo", "animateScrollTo", "scrollToItem", "animateScrollToItem", "withTransaction"
    )

    /** Noms des fonctions déclarées `suspend` dans [source] (commentaires et chaînes ignorés). */
    fun suspendNames(source: String): Set<String> =
        suspendFun.findAll(BackgroundScopeRules.codeOnly(source)).map { it.groupValues[1] }.toSet()

    fun violations(fileName: String, source: String, suspendNames: Set<String>): List<String> {
        val code = BackgroundScopeRules.codeOnly(source)
        val calls = Regex("""\b(${(suspendNames + coroutineCalls).joinToString("|") { Regex.escape(it) }})\s*[({]""")
        return runCatching.findAll(code).mapNotNull { match ->
            val body = code.substring(match.range.last + 1, blockEnd(code, match.range.last))
            calls.find(body)?.let {
                val line = code.substring(0, match.range.first).count { c -> c == '\n' } + 1
                "$fileName:$line : runCatching autour d'un appel suspend (${it.groupValues[1]}), runSuspendCatching"
            }
        }.toList()
    }

    /** Position de l'accolade qui ferme le bloc ouvert en [open]. */
    private fun blockEnd(code: String, open: Int): Int {
        var depth = 0
        for (index in open until code.length) {
            when (code[index]) {
                '{' -> depth++
                '}' -> if (--depth == 0) return index
            }
        }
        return code.length
    }
}
