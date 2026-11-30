package app.fuel.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Palette provisoire (pas de couleurs dynamiques : rendu identique sur tous les appareils).
private val LightColors =
    lightColorScheme(
        primary = Color(0xFF00658E),
        onPrimary = Color(0xFFFFFFFF),
        secondary = Color(0xFF8A5100),
        onSecondary = Color(0xFFFFFFFF)
    )

private val DarkColors =
    darkColorScheme(
        primary = Color(0xFF84CFFF),
        onPrimary = Color(0xFF00344C),
        secondary = Color(0xFFFFB86E),
        onSecondary = Color(0xFF4A2800)
    )

/**
 * Couleurs validées par le porteur (`docs/design/principes.md`, vert sapin + ambre « ravito »), appliquées pour
 * l'instant aux seuls éléments de l'accueil et du résultat Intervals.icu (ticket 022). Le ticket 024 les reportera
 * dans le schéma Material 3 de toute l'appli. Toutes les paires texte/fond dépassent 4,5:1.
 */
@Immutable
data class FuelPalette(
    val background: Color,
    val surface: Color,
    val outline: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val tertiary: Color,
    val onTertiary: Color,
    val belowTarget: Color,
    val belowTargetContainer: Color,
    val error: Color,
    /**
     * État « dans la cible » (`principes.md`) ; ticket 047 : coche verte d'une étape faite (« Ravito », « Horaires »).
     * Toujours doublée d'un libellé lu à voix haute.
     */
    val inTarget: Color,
    /**
     * Statut « Terminée » d'une séance Intervals.icu (ticket 045) : texte [done] sur pastille [doneContainer], bleu
     * indigo distinct des états de cible, de l'ambre « ravito » et des teintes d'icônes. Toujours doublé du mot.
     */
    val done: Color,
    val doneContainer: Color,
    /** Teintes propres aux icônes de produits (ticket 035), sans signification d'état. */
    val iconTeal: Color,
    val iconPlum: Color,
    val skeleton: Color
)

private val LightPalette = FuelPalette(
    background = Color(0xFFF7F8F6),
    surface = Color(0xFFFFFFFF),
    outline = Color(0xFFDDE2DF),
    onSurface = Color(0xFF1A1D1B),
    onSurfaceVariant = Color(0xFF4A524E),
    primary = Color(0xFF1F5F4A),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD6EDE3),
    onPrimaryContainer = Color(0xFF1F5F4A),
    tertiary = Color(0xFF9A4A00),
    onTertiary = Color(0xFFFFFFFF),
    belowTarget = Color(0xFF7A5200),
    belowTargetContainer = Color(0xFFFBEFD6),
    error = Color(0xFFB3261E),
    inTarget = Color(0xFF1E6B3A),
    done = Color(0xFF3A4A9F),
    doneContainer = Color(0xFFE1E5FF),
    iconTeal = Color(0xFF00677F),
    iconPlum = Color(0xFF7B3A6E),
    skeleton = Color(0xFFECEFED)
)

private val DarkPalette = FuelPalette(
    background = Color(0xFF0E1110),
    surface = Color(0xFF1A1E1C),
    outline = Color(0xFF3A413D),
    onSurface = Color(0xFFECEFED),
    onSurfaceVariant = Color(0xFFB5BDB8),
    primary = Color(0xFF7FD6B4),
    onPrimary = Color(0xFF00382A),
    primaryContainer = Color(0xFF00382A),
    onPrimaryContainer = Color(0xFF7FD6B4),
    tertiary = Color(0xFFFFB870),
    onTertiary = Color(0xFF2B1700),
    belowTarget = Color(0xFFF2C14E),
    belowTargetContainer = Color(0xFF3A2C00),
    error = Color(0xFFFFB4AB),
    inTarget = Color(0xFF7DD99A),
    done = Color(0xFFB4C0FF),
    doneContainer = Color(0xFF28316A),
    iconTeal = Color(0xFF6FCFEA),
    iconPlum = Color(0xFFDDA6E0),
    skeleton = Color(0xFF2A302D)
)

/**
 * Palette de la séance en cours (ticket 015, principes.md) : toujours sombre, fond noir pur (OLED, plein soleil),
 * quel que soit le thème de l'appli.
 */
val LiveSessionPalette: FuelPalette = DarkPalette.copy(background = Color(0xFF000000))

/** Palette 022 / 024 du thème courant. */
val LocalFuelPalette = staticCompositionLocalOf { LightPalette }

/**
 * Palette validée (`principes.md`) appliquée aux composants Material 3 d'un écran (puces, boutons, champs, barre de
 * titre, dialogues) tant que le schéma M3 global n'est pas aligné (ticket 024). Écrans 016 (historique, ressenti) et
 * 017 (mes données).
 */
@Composable
fun PaletteMaterialTheme(content: @Composable () -> Unit) {
    val palette = LocalFuelPalette.current
    val scheme = MaterialTheme.colorScheme.copy(
        primary = palette.primary,
        onPrimary = palette.onPrimary,
        primaryContainer = palette.primaryContainer,
        onPrimaryContainer = palette.onPrimaryContainer,
        secondaryContainer = palette.primaryContainer,
        onSecondaryContainer = palette.onPrimaryContainer,
        background = palette.background,
        onBackground = palette.onSurface,
        surface = palette.background,
        onSurface = palette.onSurface,
        onSurfaceVariant = palette.onSurfaceVariant,
        surfaceContainer = palette.surface,
        surfaceContainerHigh = palette.surface,
        surfaceContainerHighest = palette.surface,
        outline = palette.onSurfaceVariant,
        outlineVariant = palette.outline,
        error = palette.error
    )
    MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography, content = content)
}

/** Thème Material 3 de l'appli : suit le mode clair/sombre du système. */
@Composable
fun FuelTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalFuelPalette provides if (darkTheme) DarkPalette else LightPalette) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            content = content
        )
    }
}
