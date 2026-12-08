package app.fuel

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Garde-fou de l'échéancier par sport (ticket 112, CA5, ADR 013 § 2 et § 3) : hors de `engine/src/main`, le code livré
 * (`src/main` de `:app`, `:data`, `:network`) ne lit jamais le bloc `schedule` d'un `EngineParameters`
 * (`parameters.schedule`, `p.schedule`, `EngineParameters.DEFAULT.schedule`, `session.storedParameters().schedule`,
 * `EngineParameters::schedule`…) : l'échéancier, la piste hydratation, les rappels et les bornes de l'intervalle passent
 * par `parameters.scheduleFor(sport)`, les réglages **effectifs** du sport de la séance. Une lecture directe donnerait
 * les règles communes à un sport qui en a d'autres (natation, ticket 084), sans qu'aucun test ne le voie tant que les
 * trois sports actuels ont les règles communes. `rulesFor(sport)` (piste « boire en continu ») reste permis.
 *
 * **Une seule exception**, nommée dans [EXCEPTIONS] : `feature/settings/MethodFacts.kt`, la page « méthode » des
 * réglages. Elle est générale, sans sport, et décrit les règles communes ; sa déclinaison par sport relève du
 * ticket 084. Le test vérifie que l'exception est réelle (le fichier lit bien `parameters.schedule`) et unique.
 *
 * Détection textuelle (commentaires et contenu des chaînes ignorés, [BackgroundScopeRules.codeOnly]) : une lecture de
 * `.schedule` (ou `?.schedule`) dont le receveur s'appelle `p`, `DEFAULT`, ou contient « param » (`parameters`,
 * `params`, `engineParameters`, `storedParameters()`…). Limite connue : un `EngineParameters` rangé sous un autre nom
 * (`it.schedule`, `with(p) { schedule }`) échappe au garde-fou ; la revue reste la seconde barrière.
 */
class ScheduleParametersGuardTest {
    @Test
    fun `shipped code outside the engine reads the schedule only through scheduleFor`() {
        val violations = sources().filterNot { (_, file) -> isException(file) }.flatMap { (module, file) ->
            ScheduleParametersRules.violations("$module/${file.name}", file.readText())
        }

        assertEquals(
            "Lecture de `parameters.schedule` hors de `:engine` (ticket 112, ADR 013) : passer par " +
                "`parameters.scheduleFor(sport)`",
            emptyList<String>(),
            violations
        )
    }

    @Test
    fun `the only exception is real and unique`() {
        assertEquals("une seule exception (ticket 112, CA5)", 1, EXCEPTIONS.size)
        val excepted = sources().filter { (_, file) -> isException(file) }
        assertEquals("fichier de l'exception introuvable : $EXCEPTIONS", 1, excepted.size)
        val (module, file) = excepted.single()
        assertTrue(
            "exception sans objet : ${file.name} ne lit plus `parameters.schedule`, la retirer de la liste",
            ScheduleParametersRules.violations("$module/${file.name}", file.readText()).isNotEmpty()
        )
    }

    @Test
    fun `faulty samples are caught`() {
        val sample = """
            fun bad(parameters: EngineParameters, p: EngineParameters, session: SessionEntity, state: UiState) {
                val a = IntakeScheduler(parameters.schedule)
                val b = p.schedule.minIntervalMinutes
                val c = EngineParameters.DEFAULT.schedule
                val d = session.storedParameters().schedule
                val e = state.parameters?.schedule
                val f = with(engineParams.schedule) { maxIntakes }
                val g = EngineParameters::schedule
                val h = params
                    .schedule
            }
        """.trimIndent()

        assertEquals(
            listOf(
                "Sample.kt:2 : parameters.schedule",
                "Sample.kt:3 : p.schedule",
                "Sample.kt:4 : DEFAULT.schedule",
                "Sample.kt:5 : storedParameters.schedule",
                "Sample.kt:6 : parameters.schedule",
                "Sample.kt:7 : engineParams.schedule",
                "Sample.kt:8 : EngineParameters::schedule",
                "Sample.kt:10 : params.schedule"
            ),
            ScheduleParametersRules.violations("Sample.kt", sample)
        )
    }

    @Test
    fun `scheduleFor, rulesFor, other schedules, comments and strings are accepted`() {
        val sample = """
            // Avant le ticket 112 : IntakeScheduler(parameters.schedule)
            /** Jamais `p.schedule` ici. */
            fun ok(parameters: EngineParameters, state: ScheduleUiState, schedule: IntakeSchedule) {
                val effective = parameters.scheduleFor(session.sport)
                val continuous = parameters.rulesFor(session.sport).continuousHydration
                val text = "parameters.schedule"
                val current = state.schedule ?: _state.value.schedule
                val window = schedule.parameters.noCarbFirstMinutes
                val result = scheduler.schedule(lines, 90.0, names, 20.0)
                val step = PlannedSessionSteps.schedule(item)
                val copy = parameters.copy(schedule = effective)
                val facts = with(facts.schedule) { intervalMinutes }
                val bounds = IntervalSteps.bounds(state.scheduleParameters)
            }
        """.trimIndent()

        assertEquals(emptyList<String>(), ScheduleParametersRules.violations("Ok.kt", sample))
    }

    private fun sources(): List<Pair<String, File>> {
        val root = listOf(File("."), File("..")).first { File(it, "engine/src/main").isDirectory }
        val sources = MODULES.flatMap { module ->
            val dir = File(root, "$module/src/main")
            assertTrue("dossier introuvable : $dir", dir.isDirectory)
            dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.map { module to it }.toList()
        }
        assertTrue("trop peu de sources trouvées sous $root", sources.size > 50)
        return sources
    }

    private fun isException(file: File): Boolean = EXCEPTIONS.any { file.invariantSeparatorsPath.endsWith(it) }

    private companion object {
        /** Modules dont le code livré est contrôlé : tous sauf `:engine`. */
        val MODULES = listOf("app", "data", "network")

        /**
         * Exceptions (chemin relatif au module) : **une seule**. `MethodFacts.kt` construit la page « méthode » des
         * réglages, générale et sans sport : elle décrit les règles communes de l'échéancier (intervalle, fenêtres
         * sans prise, rythmes de la piste). Sa déclinaison par sport relève du ticket 084.
         */
        val EXCEPTIONS = listOf("app/src/main/kotlin/app/fuel/feature/settings/MethodFacts.kt")
    }
}

/** Règles du garde-fou [ScheduleParametersGuardTest], testables sur un texte. */
internal object ScheduleParametersRules {
    /** `receveur.schedule` ou `appel(…).schedule`, sans appel de fonction ni `scheduleFor` (frontière de mot). */
    private val read = Regex("""(?:\b(\w+)|\b(\w+)\s*\([^()]*\))\s*\??\.\s*schedule\b(?!\s*\()""")

    /** Référence de propriété. */
    private val reference = Regex("""\bEngineParameters\s*::\s*schedule\b""")

    /** Receveur qui désigne un `EngineParameters` : `p`, `DEFAULT`, ou un nom qui contient « param ». */
    private val engineReceiver = Regex("""p|DEFAULT|\w*[pP]aram\w*""")

    fun violations(fileName: String, source: String): List<String> {
        val code = BackgroundScopeRules.codeOnly(source)
        fun line(index: Int) = code.substring(0, index).count { it == '\n' } + 1
        val reads = read.findAll(code).mapNotNull { match ->
            val receiver = match.groupValues[1].ifEmpty { match.groupValues[2] }
            if (engineReceiver.matches(receiver)) match.range.last to "$receiver.schedule" else null
        }
        val references = reference.findAll(code).map { it.range.last to "EngineParameters::schedule" }
        return (reads + references).sortedBy { it.first }.map { (index, text) -> "$fileName:${line(index)} : $text" }
            .toList()
    }
}
