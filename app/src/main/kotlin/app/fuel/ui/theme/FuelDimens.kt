package app.fuel.ui.theme

import androidx.compose.ui.unit.dp

/**
 * Dimensions de la direction J (ticket 057, `docs/design/024-j-specs.md` §1.5 et §1.6). Grille de 4 dp. Valeurs
 * fixes (ADR 009 J2 : pas de `CompositionLocal`, aucune variante prévue). Les tailles de police restent en sp
 * (`Type.kt`).
 */
object FuelDimens {
    /** Pas de la grille. */
    val gridUnit = 4.dp

    // Marges et écarts

    /** Marge gauche et droite d'un écran. */
    val screenMargin = 16.dp

    /** Marge intérieure d'un bloc (carte). */
    val blockPadding = 16.dp

    /** Écart entre deux blocs. */
    val blockGap = 12.dp

    /** Écart avant un titre de section. */
    val sectionGap = 24.dp

    /** Écart minimal entre deux cibles tactiles séparées. */
    val targetGap = 8.dp

    /** Écart entre deux cibles d'un groupe connecté (hors séance en cours). Voir aussi [FuelShapes.gapConnected]. */
    val connectedTargetGap = 4.dp

    // Cibles et boutons

    /** Cible tactile minimale (gants, mouvement), en largeur et en hauteur. */
    val minTouchTarget = 48.dp

    /** Hauteur d'un bouton moyen. */
    val buttonMedium = 48.dp

    /** Hauteur d'un bouton grand. */
    val buttonLarge = 56.dp

    /** Hauteur d'une paire d'actions et du bouton géant. */
    val buttonGiant = 68.dp

    /** Hauteur de « Pris » / « Sauté » à la séance en cours. */
    val intakeAction = 76.dp

    /** Hauteur minimale de « Pris » / « Sauté » (repère validé, ticket 015). */
    val intakeActionMin = 72.dp

    /** Hauteur minimale d'une ligne de liste. */
    val listItemMin = 56.dp

    /** Bouton « + » de la barre flottante. */
    val fabWidth = 60.dp
    val fabHeight = 64.dp

    // Barres

    /** Barre flottante (onglets) : hauteur et distance au bas de l'écran. */
    val floatingBarHeight = 64.dp
    val floatingBarBottomOffset = 12.dp

    /** Marge de fin de liste sous la barre flottante (à ajouter à l'encart système). */
    val listEndClearance = 96.dp

    /** Barre du haut et son bouton retour (cible portée à [minTouchTarget]). */
    val topBarHeight = 56.dp
    val backButton = 44.dp

    // Icônes, pastilles, badges, jauge

    /** Icône standard, dans un badge, dans une pastille ; épaisseur du trait. */
    val icon = 24.dp
    val iconInBadge = 20.dp
    val iconInPill = 16.dp
    val iconStroke = 2.dp

    /** Hauteur d'une pastille d'état. */
    val statusPillHeight = 28.dp

    /** Tailles du badge de nutriment. */
    val nutrientBadgeXSmall = 36.dp
    val nutrientBadgeSmall = 44.dp
    val nutrientBadgeMedium = 56.dp
    val nutrientBadgeLarge = 92.dp
    val nutrientBadgeXLarge = 116.dp

    /** Jauge en forme de nutriment, et rapport du liseré de dépassement (115 %). */
    val gauge = 100.dp
    const val GAUGE_RIM_RATIO: Float = 1.15f

    // Profondeur (§1.6)

    /** Élévation des éléments flottants (barre, bouton « + », action du bas), en clair comme en sombre. */
    val floatingElevation = 6.dp

    /** Élévation des blocs en clair (aucune en sombre). */
    val blockElevationLight = 1.dp

    /** Dégradé du transparent vers le fond sous un élément flottant. */
    val floatingFade = 32.dp
}
