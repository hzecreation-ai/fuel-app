package app.fuel.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Seule source de couleurs de l'appli : direction J « Expressif » (charbon, citron, ambre), valeurs des §1.1 et §1.2
 * de `docs/design/024-j-specs.md` (ticket 056, ADR 009 J1). [FuelTheme] en construit tout le schéma Material 3.
 *
 * Transition (ADR 009 J1) : les noms lus par les écrans actuels sont gardés et reçoivent les valeurs de J ; ils seront
 * renommés au ticket 080 : [surface] = carte (`surfaceContainer` de J), [outline] = filet (`outlineVariant` de J),
 * [belowTarget] = `below`, [skeleton] = `surfaceContainerHigh`.
 */
@Immutable
data class FuelPalette(
    /** Fond d'écran (`background` et `surface` du schéma Material 3). */
    val background: Color,
    /** Carte, bloc (`surfaceContainer` de J). */
    val surface: Color,
    /** Barre flottante, champs. */
    val surfaceContainerHigh: Color,
    /** Piste, bouton « − ». */
    val surfaceContainerHighest: Color,
    /** Filet, bord de cellule (`outlineVariant` de J) : décoratif. */
    val outline: Color,
    val onSurface: Color,
    /** Texte secondaire ; aussi contour de bouton (`outline` du schéma). */
    val onSurfaceVariant: Color,
    /** Action principale : citron en sombre, charbon en clair. */
    val primary: Color,
    val onPrimary: Color,
    /** Conteneur tonal (= `secondaryContainer`). */
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    /** Liens, 1re ligne du titre, icône d'info. Jamais le citron sur une surface claire. */
    val accentText: Color,
    /** Libellé de bouton tonal, pictogramme de badge. */
    val onContainerAccent: Color,
    /** Unité dans une forme, 2e ligne de bouton tonal. */
    val onContainerVariant: Color,
    /** Ravito (ambre), prochaine prise : réservé à cet usage. */
    val tertiary: Color,
    val onTertiary: Color,
    val tertiaryContainer: Color,
    val onTertiaryContainer: Color,
    /** Sous la cible, « en retard » (`below` de J). */
    val belowTarget: Color,
    val belowTargetContainer: Color,
    /** Au-dessus de la cible, danger. */
    val error: Color,
    val onError: Color,
    val errorContainer: Color,
    val onErrorContainer: Color,
    /**
     * État « dans la cible » (`principes.md`) ; ticket 047 : coche verte d'une étape faite (« Ravito », « Horaires »).
     * Toujours doublée d'un libellé lu à voix haute.
     */
    val inTarget: Color,
    val inTargetContainer: Color,
    /**
     * Statut « Terminée » d'une séance Intervals.icu (ticket 045) : texte [done] sur pastille [doneContainer], bleu
     * indigo distinct des états de cible, de l'ambre « ravito » et des teintes d'icônes. Toujours doublé du mot.
     */
    val done: Color,
    val doneContainer: Color,
    /**
     * « À planifier » (ticket 082) : séance Intervals.icu pas encore planifiée dans l'appli, cyan d'attention distinct
     * du vert (prête), de l'ambre (ravito), de l'indigo (terminée), du citron (action, aujourd'hui) et du corail.
     * Réservé à cet usage, toujours doublé du mot « Pas encore planifiée » ou du bouton « Planifier ».
     */
    val toPlan: Color,
    val onToPlan: Color,
    val toPlanContainer: Color,
    val onToPlanContainer: Color,
    /** Chiffre posé sur une forme remplie. */
    val gaugeFillText: Color,
    /** Partie vide d'une forme : décoratif. */
    val gaugeTrack: Color,
    /** Liseré de la forme qui déborde : décoratif. */
    val overflowRim: Color,
    /** Message en bas d'écran (Snackbar) et son action. */
    val inverseSurface: Color,
    val inverseOnSurface: Color,
    val inversePrimary: Color,
    /** Teintes propres aux icônes de produits (ticket 035), sans signification d'état. */
    val iconTeal: Color,
    val iconPlum: Color,
    /** Bloc en attente de chargement, bandeau d'erreur (`surfaceContainerHigh` de J). */
    val skeleton: Color
)

private val Ink = Color(0xFF0A0C0F)
private val Lime = Color(0xFFC8F03C)
private val Amber = Color(0xFFFFB870)
private val Scrim = Color(0xFF000000)

internal val LightPalette = FuelPalette(
    background = Color(0xFFF4F5F0),
    surface = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFF1F2EE),
    surfaceContainerHighest = Color(0xFFE3E6E0),
    outline = Color(0xFFE3E6E0),
    onSurface = Color(0xFF0E1113),
    onSurfaceVariant = Color(0xFF4A5058),
    primary = Color(0xFF14171A),
    onPrimary = Lime,
    primaryContainer = Color(0xFFE0F08C),
    onPrimaryContainer = Color(0xFF0E1113),
    accentText = Color(0xFF4A6B00),
    onContainerAccent = Color(0xFF3D5800),
    onContainerVariant = Color(0xFF3D5800),
    tertiary = Color(0xFF9A4A00),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFE3C7),
    onTertiaryContainer = Color(0xFF9A4A00),
    belowTarget = Color(0xFF6B5A00),
    belowTargetContainer = Color(0xFFFFF4B8),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFCE3E0),
    onErrorContainer = Color(0xFFB3261E),
    inTarget = Color(0xFF1E6B3A),
    inTargetContainer = Color(0xFFDDF3E4),
    done = Color(0xFF3A4A9F),
    doneContainer = Color(0xFFE1E5FF),
    toPlan = Color(0xFF006A80),
    onToPlan = Color(0xFFFFFFFF),
    toPlanContainer = Color(0xFFD4F3FA),
    onToPlanContainer = Color(0xFF006A80),
    gaugeFillText = Color(0xFFFFFFFF),
    gaugeTrack = Color(0xFFE3E6E0),
    overflowRim = Color(0xFFF2B8B5),
    inverseSurface = Color(0xFF14171A),
    inverseOnSurface = Color(0xFFF5F7F5),
    inversePrimary = Lime,
    iconTeal = Color(0xFF00677F),
    iconPlum = Color(0xFF7B3A6E),
    skeleton = Color(0xFFF1F2EE)
)

internal val DarkPalette = FuelPalette(
    background = Ink,
    surface = Color(0xFF181C20),
    surfaceContainerHigh = Color(0xFF1E2329),
    surfaceContainerHighest = Color(0xFF2A3037),
    outline = Color(0xFF2A3037),
    onSurface = Color(0xFFF5F7F5),
    onSurfaceVariant = Color(0xFFA0A8B0),
    primary = Lime,
    onPrimary = Ink,
    primaryContainer = Color(0xFF36451A),
    onPrimaryContainer = Color(0xFFF5F7F5),
    accentText = Lime,
    onContainerAccent = Lime,
    onContainerVariant = Color(0xFFCFDCA6),
    tertiary = Amber,
    onTertiary = Color(0xFF2B1700),
    tertiaryContainer = Color(0xFF3A2410),
    onTertiaryContainer = Amber,
    belowTarget = Color(0xFFFFE066),
    belowTargetContainer = Color(0xFF3A3410),
    error = Color(0xFFFF7A6E),
    onError = Ink,
    errorContainer = Color(0xFF46182A),
    onErrorContainer = Color(0xFFFF7A6E),
    inTarget = Color(0xFF5BE38A),
    inTargetContainer = Color(0xFF173A28),
    done = Color(0xFFB4C0FF),
    doneContainer = Color(0xFF28316A),
    toPlan = Color(0xFF52D6F4),
    onToPlan = Ink,
    toPlanContainer = Color(0xFF0E3640),
    onToPlanContainer = Color(0xFF52D6F4),
    gaugeFillText = Ink,
    gaugeTrack = Color(0xFF2A3037),
    overflowRim = Color(0xFF8A3038),
    inverseSurface = Color(0xFFF5F7F5),
    inverseOnSurface = Color(0xFF0E1113),
    inversePrimary = Color(0xFF4A6B00),
    iconTeal = Color(0xFF6FCFEA),
    iconPlum = Color(0xFFDDA6E0),
    skeleton = Color(0xFF1E2329)
)

/**
 * Palette de la séance en cours (§1.2, dernière ligne ; ticket 015) : fixe, hors thème, fond noir pur (OLED, plein
 * soleil) quel que soit le mode du téléphone. Texte `#F5F7F5`, secondaire `#A0A8B0`, piste `#2A3037`, prise ambre,
 * action citron, pause `#1E2329` ([FuelPalette.skeleton]), danger `#FF7A6E`, OK `#5BE38A`, retard `#FFE066`.
 */
val LiveSessionPalette: FuelPalette = DarkPalette.copy(background = Color(0xFF000000))

/** Palette J du thème courant. */
val LocalFuelPalette = staticCompositionLocalOf { LightPalette }

/**
 * Schéma Material 3 complet construit depuis la palette (ADR 009 J1). Les rôles que J ne donne pas sont dérivés des
 * mêmes valeurs : `secondary` = `primary` (une seule couleur d'action), `surfaceVariant` = piste, conteneurs bas et
 * hauts alignés sur le fond et la carte, rôles « fixes » (inutilisés par l'appli) sur les conteneurs tonals. Pas de
 * teinte d'élévation (`surfaceTint` = fond) : la profondeur vient des surfaces tonales (§1.6).
 */
fun FuelPalette.toColorScheme(dark: Boolean): ColorScheme = ColorScheme(
    primary = primary,
    onPrimary = onPrimary,
    primaryContainer = primaryContainer,
    onPrimaryContainer = onPrimaryContainer,
    inversePrimary = inversePrimary,
    secondary = primary,
    onSecondary = onPrimary,
    secondaryContainer = primaryContainer,
    onSecondaryContainer = onPrimaryContainer,
    tertiary = tertiary,
    onTertiary = onTertiary,
    tertiaryContainer = tertiaryContainer,
    onTertiaryContainer = onTertiaryContainer,
    background = background,
    onBackground = onSurface,
    surface = background,
    onSurface = onSurface,
    surfaceVariant = surfaceContainerHighest,
    onSurfaceVariant = onSurfaceVariant,
    surfaceTint = background,
    inverseSurface = inverseSurface,
    inverseOnSurface = inverseOnSurface,
    error = error,
    onError = onError,
    errorContainer = errorContainer,
    onErrorContainer = onErrorContainer,
    outline = onSurfaceVariant,
    outlineVariant = outline,
    scrim = Scrim,
    surfaceBright = if (dark) surfaceContainerHighest else surface,
    surfaceDim = if (dark) background else surfaceContainerHighest,
    surfaceContainer = surface,
    surfaceContainerHigh = surfaceContainerHigh,
    surfaceContainerHighest = surfaceContainerHighest,
    surfaceContainerLow = surface,
    surfaceContainerLowest = if (dark) background else surface,
    primaryFixed = primaryContainer,
    primaryFixedDim = primaryContainer,
    onPrimaryFixed = onPrimaryContainer,
    onPrimaryFixedVariant = onContainerAccent,
    secondaryFixed = primaryContainer,
    secondaryFixedDim = primaryContainer,
    onSecondaryFixed = onPrimaryContainer,
    onSecondaryFixedVariant = onContainerAccent,
    tertiaryFixed = tertiaryContainer,
    tertiaryFixedDim = tertiaryContainer,
    onTertiaryFixed = onTertiaryContainer,
    onTertiaryFixedVariant = onTertiaryContainer
)

/** Thème de l'appli : suit le mode clair/sombre du téléphone, sans couleurs dynamiques (même identité partout). */
@Composable
fun FuelTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val palette = if (darkTheme) DarkPalette else LightPalette
    CompositionLocalProvider(LocalFuelPalette provides palette) {
        MaterialTheme(
            colorScheme = palette.toColorScheme(darkTheme),
            // Ticket 057 : typographie, styles de chiffres et formes de la direction J.
            typography = FuelTypography,
            shapes = FuelMaterialShapes
        ) { CompositionLocalProvider(LocalFuelTextStyles provides FuelTextStyles(), content = content) }
    }
}
