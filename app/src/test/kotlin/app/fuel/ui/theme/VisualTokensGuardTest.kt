package app.fuel.ui.theme

import app.fuel.BackgroundScopeRules
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Garde-fou P4 de l'ADR 009 (ticket 061, règle R1 renforcée par J5) : aucune valeur visuelle en dur dans `feature/`.
 * Les couleurs viennent de la palette du thème, les tailles de texte et les polices des styles du thème
 * (`MaterialTheme.typography`, `FuelTheme.textStyles`).
 *
 * Les fichiers pas encore repris par leur ticket d'écran sont listés dans [exceptions] : la liste **se vide** ticket
 * après ticket (une exception devenue inutile fait échouer le test) et doit être vide à la clôture du 024 (080).
 * Commentaires et contenu des chaînes sont ignorés ([BackgroundScopeRules.codeOnly]).
 */
class VisualTokensGuardTest {
    private val root = listOf(File("src/main"), File("app/src/main")).first { it.isDirectory }
    private val feature = File(root, "kotlin/app/fuel/feature")

    /**
     * Fichiers (chemin relatif à `feature/`) encore autorisés à contenir des valeurs en dur, avec le ticket qui doit
     * les reprendre et retirer la ligne. Relevé du 01/12/2026 (develop après 056 et 057).
     */
    private val exceptions = mapOf(
        "fueling/ScheduleTimelineView.kt" to "070",
        "home/PlanPreview.kt" to "063",
        "home/UpcomingSection.kt" to "064",
        "home/UpcomingTiles.kt" to "064",
        "live/LiveSessionScreen.kt" to "067"
    )

    private fun scan(): Map<String, List<String>> {
        assertTrue("dossier introuvable : $feature", feature.isDirectory)
        val sources = feature.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue("aucune source trouvée sous $feature", sources.size > 10)
        return sources.associate { file ->
            val relative = file.relativeTo(feature).invariantSeparatorsPath
            relative to VisualTokenRules.violations(relative, file.readText())
        }
    }

    @Test
    fun `screens outside the exception list hold no hardcoded visual value`() {
        val found = scan().filterKeys { it !in exceptions }.values.flatten()

        assertEquals(
            "Valeurs visuelles en dur dans feature/ (ADR 009, R1) : " + VisualTokenRules.REMINDER,
            "",
            found.joinToString("\n")
        )
    }

    @Test
    fun `every exception is still needed`() {
        val scanned = scan()
        val stale = exceptions.keys.filter { scanned[it].isNullOrEmpty() }
            .map { "$it (ticket ${exceptions.getValue(it)})" }

        assertEquals(
            "Exceptions devenues inutiles (fichier repris, renommé ou supprimé) : les retirer de " +
                "VisualTokensGuardTest.exceptions",
            "",
            stale.joinToString("\n")
        )
    }

    @Test
    fun `a hardcoded color or text size is reported with its file and line`() {
        val sample = """
            package app.fuel.feature.sample

            @Composable
            fun Sample() {
                Text("Bonjour", fontSize = 16.sp, color = Color(0xFF112233))
                Box(Modifier.background(Color.White))
                val ink = Color.Black
                Text("x", style = TextStyle(fontSize = 1.5.sp, lineHeight = 20f.sp))
                val family = FontFamily(Font(R.font.google_sans_flex))
            }
        """.trimIndent()

        val violations = VisualTokenRules.violations("sample/Sample.kt", sample)

        assertEquals(
            listOf(
                "sample/Sample.kt:5 : 16.sp (taille de texte en dur)",
                "sample/Sample.kt:5 : Color(0x (couleur en dur)",
                "sample/Sample.kt:6 : Color.White (couleur en dur)",
                "sample/Sample.kt:7 : Color.Black (couleur en dur)",
                "sample/Sample.kt:8 : 1.5.sp (taille de texte en dur)",
                "sample/Sample.kt:8 : 20f.sp (taille de texte en dur)",
                "sample/Sample.kt:9 : FontFamily( (police en dur)"
            ),
            violations
        )
    }

    @Test
    fun `sp unit import and PaletteMaterialTheme are reported`() {
        val sample = """
            import androidx.compose.ui.unit.sp
            import app.fuel.ui.theme.PaletteMaterialTheme
            import androidx.compose.ui.unit.dp
            import androidx.compose.ui.unit.sp as textSize
        """.trimIndent()

        assertEquals(
            listOf(
                "S.kt:1 : import androidx.compose.ui.unit.sp (taille de texte en dur)",
                "S.kt:2 : PaletteMaterialTheme (thème supprimé, ADR 009 J1)",
                "S.kt:4 : import androidx.compose.ui.unit.sp (taille de texte en dur)"
            ),
            VisualTokenRules.violations("S.kt", sample)
        )
    }

    @Test
    fun `comments, strings and allowed forms are not reported`() {
        val sample = """
            // Ancienne version : Text(fontSize = 16.sp, color = Color(0xFF000000))
            /** Jamais de `Color.White` ni de `FontFamily(` ici ; voir /* R1 */ 14.sp. */
            fun ok() {
                val text = "fontSize = 16.sp, Color.Black, Color(0xFF00FF00), FontFamily(x)"
                val raw = ""${'"'}PaletteMaterialTheme 12.sp""${'"'}
                val c = '"'
                Spacer(Modifier.height(16.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { }
                Text("a", style = MaterialTheme.typography.bodyLarge, color = palette.onSurface)
                Text("b", style = FuelTheme.textStyles.figureHero, color = Color.Unspecified)
                val alpha = Color.Transparent
                val item1 = row1.spacing
                val fontFamily = MaterialTheme.typography.bodyLarge.fontFamily
            }
        """.trimIndent()

        assertEquals(emptyList<String>(), VisualTokenRules.violations("Ok.kt", sample))
    }

    @Test
    fun `code inside a string template is still checked`() {
        val sample = "val label = \"taille : \${16.sp}\" // 18.sp en commentaire"

        assertEquals(listOf("T.kt:1 : 16.sp (taille de texte en dur)"), VisualTokenRules.violations("T.kt", sample))
    }
}

/** Règle R1 de l'ADR 009 (J5) appliquée à un fichier source de `feature/` ; retourne une ligne par violation. */
internal object VisualTokenRules {
    const val REMINDER =
        "couleurs par la palette du thème (LocalFuelPalette.current, MaterialTheme.colorScheme), " +
            "tailles de texte et polices par les styles du thème (MaterialTheme.typography, FuelTheme.textStyles) ; " +
            "jamais de Color(0x…), Color.Black/White, de .sp ni de FontFamily( dans feature/."

    private val rules = listOf(
        Regex("""\b\d+(?:\.\d+)?[fF]?\s*\.\s*sp\b""") to "taille de texte en dur",
        Regex("""\bimport\s+androidx\.compose\.ui\.unit\.sp\b""") to "taille de texte en dur",
        // QA 061 (BUG-102) : `TextUnit(16f, TextUnitType.Sp)` contourne `.sp`.
        Regex("""\bTextUnitType\s*\.\s*Sp\b""") to "taille de texte en dur",
        Regex("""\bColor\s*\(\s*0[xX]""") to "couleur en dur",
        Regex("""\bColor\s*\.\s*(?:Black|White)\b""") to "couleur en dur",
        Regex("""\bFontFamily\s*\(""") to "police en dur",
        // QA 061 (BUG-102) : familles génériques du système, hors de la police du thème.
        Regex("""\bFontFamily\s*\.\s*(?:Monospace|Serif|SansSerif|Cursive)\b""") to "police en dur",
        Regex("""\bPaletteMaterialTheme\b""") to "thème supprimé, ADR 009 J1"
    )

    fun violations(fileName: String, source: String): List<String> {
        val code = BackgroundScopeRules.codeOnly(source)
        return rules.flatMap { (regex, reason) ->
            regex.findAll(code).map { match ->
                val line = code.substring(0, match.range.first).count { it == '\n' } + 1
                line to "$fileName:$line : ${match.value} ($reason)"
            }
        }.sortedBy { it.first }.map { it.second }
    }
}
