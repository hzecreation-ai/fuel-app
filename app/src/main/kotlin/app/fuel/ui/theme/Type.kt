package app.fuel.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import app.fuel.R

/**
 * Typographie de la direction J (ticket 057, `docs/design/024-j-specs.md` §1.3, ADR 009 J2).
 *
 * Police Google Sans Flex (SIL OFL 1.1), un seul fichier variable `res/font/google_sans_flex.ttf`, non modifié.
 * Deux familles tirées du même fichier : [TextFontFamily] (axe `ROND` à 0, texte courant) et [RoundedFontFamily]
 * (`ROND` à 100, titres et chiffres). Une entrée `Font` par graisse utilisée : Compose choisit l'entrée de la graisse
 * demandée et applique les réglages d'axes. Si une graisse absente est demandée, Compose prend la plus proche.
 */
object FuelFonts {
    /** Valeur de l'axe `ROND` (0 à 100 dans le fichier) des titres et des chiffres. */
    const val ROUNDED: Float = 100f

    /** Valeur de l'axe `ROND` du texte courant. */
    const val SHARP: Float = 0f

    /** Graisses déclarées dans chaque famille (§1.3 : 400 à 800). */
    val TEXT_WEIGHTS: List<Int> = listOf(400, 500, 600, 700, 800)
    val ROUNDED_WEIGHTS: List<Int> = listOf(600, 700, 800)

    // `FontVariation.Setting` (axe libre `ROND`) est marquée expérimentale ; `weight` et les autres sont stables.
    @OptIn(ExperimentalTextApi::class)
    internal fun font(weight: Int, rond: Float): Font = Font(
        resId = R.font.google_sans_flex,
        weight = FontWeight(weight),
        variationSettings = FontVariation.Settings(
            FontVariation.weight(weight),
            FontVariation.Setting("ROND", rond)
        )
    )
}

/** Texte courant : Google Sans Flex sans arrondi. */
val TextFontFamily: FontFamily = FontFamily(FuelFonts.TEXT_WEIGHTS.map { FuelFonts.font(it, FuelFonts.SHARP) })

/** Titres et chiffres : Google Sans Flex aux terminaisons rondes (`ROND` 100). */
val RoundedFontFamily: FontFamily =
    FontFamily(FuelFonts.ROUNDED_WEIGHTS.map { FuelFonts.font(it, FuelFonts.ROUNDED) })

/** Chiffres tabulaires : les chiffres gardent la même largeur (chrono, compte à rebours, totaux). */
const val TABULAR_FIGURES: String = "tnum"

private fun style(family: FontFamily, size: TextUnit, lineHeight: TextUnit, weight: Int, tabular: Boolean = false) =
    TextStyle(
        fontFamily = family,
        fontSize = size,
        lineHeight = lineHeight,
        fontWeight = FontWeight(weight),
        // Hypothèse : approche neutre, les valeurs Material 3 (0,1 à 0,5 sp) élargiraient trop Google Sans Flex.
        letterSpacing = 0.sp,
        fontFeatureSettings = if (tabular) TABULAR_FIGURES else null
    )

private fun rounded(size: Int, lineHeight: Int, weight: Int = 800) =
    style(RoundedFontFamily, size.sp, lineHeight.sp, weight)

private fun figure(size: Int, lineHeight: Int) = style(RoundedFontFamily, size.sp, lineHeight.sp, 800, tabular = true)

private fun text(size: Int, lineHeight: Int, weight: Int) = style(TextFontFamily, size.sp, lineHeight.sp, weight)

/**
 * Styles propres à l'appli (§1.3), en plus de la `Typography` Material 3. Tous en graisse 800, arrondis, chiffres
 * tabulaires. Les réductions automatiques (chrono jusqu'à [displayChronoMinSize], compte à rebours jusqu'à
 * [displayCountdownMinSize]) sont faites par les écrans (`Text(autoSize)`), pas ici.
 */
@Immutable
data class FuelTextStyles(
    /** Chrono de la séance en cours (réduction automatique jusqu'à 56 sp). */
    val displayChrono: TextStyle = figure(78, 80),
    /** Compte à rebours de la prochaine prise (jusqu'à 48 sp). */
    val displayCountdown: TextStyle = figure(70, 72),
    /** Chiffre de la fleur du résultat. */
    val figureHero: TextStyle = figure(64, 64),
    /** Total principal. */
    val figureLarge: TextStyle = figure(42, 44),
    /** Chiffre dans une forme (accueil), totaux. */
    val figureMedium: TextStyle = figure(36, 38),
    /** Chiffre d'une jauge, heure d'une prise. */
    val figureSmall: TextStyle = figure(30, 32),
    /** Compteur « × 4 », réalisé / cible. */
    val figureXSmall: TextStyle = figure(24, 28),
    /** Numéro du jour. */
    val figureDay: TextStyle = figure(20, 22),
    /** Taille minimale du chrono après réduction automatique (§1.3, ticket 067). */
    val displayChronoMinSize: TextUnit = 56.sp,
    /** Taille minimale du compte à rebours après réduction automatique (§1.3, ticket 067). */
    val displayCountdownMinSize: TextUnit = 48.sp
) {
    /** Tous les styles, pour les tests et les vérifications globales. */
    val all: Map<String, TextStyle>
        get() = mapOf(
            "displayChrono" to displayChrono,
            "displayCountdown" to displayCountdown,
            "figureHero" to figureHero,
            "figureLarge" to figureLarge,
            "figureMedium" to figureMedium,
            "figureSmall" to figureSmall,
            "figureXSmall" to figureXSmall,
            "figureDay" to figureDay
        )
}

/**
 * `Typography` Material 3 de J (§1.3). Les styles que le tableau ne cite pas sont alignés sur le plus proche :
 * `displayLarge` / `displayMedium` = `displaySmall`, `headlineLarge` / `headlineMedium` = `headlineSmall`,
 * `labelMedium` = `labelLarge` (jamais moins de 14 sp, sauf `labelSmall`, réservé aux libellés d'onglet).
 */
val FuelTypography: Typography = run {
    val displaySmall = rounded(34, 38)
    val headlineSmall = rounded(26, 32)
    val labelLarge = text(14, 18, 700)
    Typography(
        displayLarge = displaySmall,
        displayMedium = displaySmall,
        displaySmall = displaySmall,
        headlineLarge = headlineSmall,
        headlineMedium = headlineSmall,
        headlineSmall = headlineSmall,
        titleLarge = rounded(22, 28),
        titleMedium = rounded(18, 24),
        titleSmall = text(16, 22, 700),
        bodyLarge = text(16, 24, 400),
        bodyMedium = text(15, 20, 400),
        bodySmall = text(14, 20, 400),
        labelLarge = labelLarge,
        labelMedium = labelLarge,
        labelSmall = text(12, 16, 500)
    )
}

/** Styles de chiffres du thème courant (même valeur en clair et en sombre). */
val LocalFuelTextStyles = staticCompositionLocalOf { FuelTextStyles() }

/**
 * Accès aux jetons du thème depuis les écrans, sur le modèle de `MaterialTheme` : `FuelTheme.textStyles.figureHero`.
 * Le composable `FuelTheme(…)` (Theme.kt) fournit les valeurs.
 */
object FuelTheme {
    val textStyles: FuelTextStyles
        @Composable
        @ReadOnlyComposable
        get() = LocalFuelTextStyles.current
}
