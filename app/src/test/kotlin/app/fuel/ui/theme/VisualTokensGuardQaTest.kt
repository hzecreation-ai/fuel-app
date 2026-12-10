package app.fuel.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * QA du ticket 061 (docs/tests.md §50) : cas limites du garde-fou `VisualTokenRules` (faux positifs dans les chaînes,
 * gabarits imbriqués, caractères échappés ; faux négatifs corrigés par BUG-102).
 */
class VisualTokensGuardQaTest {
    @Test
    fun `escaped dollar, char literals and nested templates do not hide or invent a violation`() {
        val sample = """
            val a = "prix : \${'$'}{16.sp} Color(0xFF000000)"
            val b = '\'' ; val c = 'A' ; val d = '"'
            val e = "x ${'$'}{"16.sp" + "Color.White"} y"
            val f = "\"Color.Black\" \\ 12.sp"
        """.trimIndent()

        assertEquals(emptyList<String>(), VisualTokenRules.violations("Q.kt", sample))
    }

    @Test
    fun `code in a raw string template and after an escaped quote is still checked`() {
        val sample = "val r = \"\"\"a \${12.sp} b\"\"\"\n" +
            "val s = \"\\\"\" ; val t = 14.sp\n" +
            "val u = \"\${if (x) 16.sp else 18.sp}\""

        assertEquals(
            listOf(
                "Q.kt:1 : 12.sp (taille de texte en dur)",
                "Q.kt:2 : 14.sp (taille de texte en dur)",
                "Q.kt:3 : 16.sp (taille de texte en dur)",
                "Q.kt:3 : 18.sp (taille de texte en dur)"
            ),
            VisualTokenRules.violations("Q.kt", sample)
        )
    }

    @Test
    fun `spaced and multi-line writings are reported on the right line`() {
        val sample = "val a = 16 .sp\nval b = Color (\n    0xFF112233\n)\nval c = Color . White"

        assertEquals(
            listOf(
                "Q.kt:1 : 16 .sp (taille de texte en dur)",
                "Q.kt:2 : Color (\n    0x (couleur en dur)",
                "Q.kt:5 : Color . White (couleur en dur)"
            ),
            VisualTokenRules.violations("Q.kt", sample)
        )
    }

    @Test
    fun `identifiers that merely contain the patterns are not reported`() {
        val sample = """
            val item1 = list.size
            val spacing = FuelDimens.gap
            val myColor = palette.primary
            val whiteColor = palette.surfaceContainer
            val fontFamilyName = "x"
            val isSp = TextUnit.Unspecified
            val c = Color.Unspecified
            val f = MaterialTheme.typography.bodyLarge.fontFamily
            val customFontFamily = FuelTheme.textStyles.figureHero
            val textUnitTypeSpare = 1
        """.trimIndent()

        assertEquals(emptyList<String>(), VisualTokenRules.violations("Q.kt", sample))
    }

    @Test
    fun `BUG-102 - TextUnit in Sp, uppercase hexadecimal and generic font families are reported`() {
        val sample = """
            val a = TextUnit(16f, TextUnitType.Sp)
            val b = Color(0XFF112233)
            val c = FontFamily.Monospace
            val d = FontFamily.Serif
        """.trimIndent()

        assertEquals(
            listOf(
                "Q.kt:1 : TextUnitType.Sp (taille de texte en dur)",
                "Q.kt:2 : Color(0X (couleur en dur)",
                "Q.kt:3 : FontFamily.Monospace (police en dur)",
                "Q.kt:4 : FontFamily.Serif (police en dur)"
            ),
            VisualTokenRules.violations("Q.kt", sample)
        )
    }
}
