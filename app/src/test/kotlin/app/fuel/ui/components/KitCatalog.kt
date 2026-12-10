package app.fuel.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import app.fuel.R
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelShapes
import app.fuel.ui.theme.LocalFuelPalette

/**
 * Catalogue des composants du ticket 058 (données inventées), en trois pages : actions, blocs, messages. Sert aux
 * tests à 200 % et aux captures (`KitCaptureTest`).
 */
internal object KitCatalog {
    const val TAG = "kitCatalog"

    // Libellés cherchés par les tests.
    const val PAIR_SECONDARY = "Modifier"
    const val PAIR_PRIMARY = "Enregistrer la séance"
    const val DISABLED = "Continuer"
    const val LOADING = "Enregistrer"
    const val TRAILING_ROW = "Course à pied"
    const val TRAILING_PILL = "À composer"

    val pills = listOf(
        StatusPillState.Ready to "Ravito prêt",
        StatusPillState.InTarget to "Dans la cible",
        StatusPillState.Below to "En retard",
        StatusPillState.Above to "150 mg de trop",
        StatusPillState.ToCompose to "À composer",
        StatusPillState.NotStarted to "Pas démarrée",
        StatusPillState.Done to "Terminée",
        StatusPillState.Neutral to "Déjà planifiée"
    )

    enum class Page { Actions, Blocks, Messages }

    @Composable
    fun Show(page: Page, scroll: Boolean = true) {
        val scrollModifier = if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier
        Column(
            verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
            modifier = Modifier
                .fillMaxWidth()
                .background(LocalFuelPalette.current.background)
                .then(scrollModifier)
                .testTag(TAG)
                .padding(FuelDimens.screenMargin)
        ) {
            when (page) {
                Page.Actions -> Actions()
                Page.Blocks -> Blocks()
                Page.Messages -> Messages()
            }
        }
    }

    @Composable
    private fun Actions() {
        SectionHeader("Boutons")
        FuelButton("Calculer", {}, Modifier.fillMaxWidth())
        FuelButton("Voir le plan", {}, variant = FuelButtonVariant.Tonal, secondLine = "6 prises")
        FuelButton("Annuler", {}, variant = FuelButtonVariant.Outline)
        FuelButton("Supprimer la séance", {}, variant = FuelButtonVariant.Danger)
        FuelButton(
            "Composer le ravito",
            {},
            variant = FuelButtonVariant.Ravito,
            icon = R.drawable.ic_kit_add_circle
        )
        FuelButton("Tout afficher", {}, variant = FuelButtonVariant.Text, size = FuelButtonSize.Medium)
        FuelButton("Réessayer", {}, variant = FuelButtonVariant.Tonal, size = FuelButtonSize.Medium)
        FuelButton("Enregistrer le plan", {}, Modifier.fillMaxWidth(), size = FuelButtonSize.Giant)
        FuelButton(DISABLED, {}, Modifier.fillMaxWidth(), enabled = false)
        FuelButton(LOADING, {}, loading = true)
        SectionHeader("Paires d'actions")
        ActionPair(
            primaryText = "Démarrer",
            onPrimary = {},
            primaryIcon = R.drawable.ic_play,
            secondaryText = "Voir le plan",
            secondarySecondLine = "6 prises"
        )
        ActionPair(primaryText = PAIR_PRIMARY, onPrimary = {}, secondaryText = PAIR_SECONDARY)
        ActionPair(
            primaryText = "Composer le ravito",
            onPrimary = {},
            primary = ActionPairPrimary.Ravito,
            secondaryText = "Modifier"
        )
        ActionPair(
            primaryText = "Recalculer",
            onPrimary = {},
            secondaryText = "Supprimer",
            secondary = ActionPairSecondary.Danger
        )
        ActionPair(primaryText = "Enregistrer les horaires", onPrimary = {})
    }

    @Composable
    private fun Blocks() {
        SectionHeader("Prochaine séance", actionLabel = "Tout voir", onAction = {})
        SegmentedGroup {
            SegmentedItem(
                title = "Sortie longue des cols",
                subtitle = "Vélo · dans 21 h 12 · Intervals.icu",
                position = SegmentPosition.First,
                hero = true,
                leading = { Badge(R.drawable.ic_sport_cycling) }
            )
            ActionPair(
                primaryText = "Démarrer",
                onPrimary = {},
                primaryIcon = R.drawable.ic_play,
                secondaryText = "Voir le plan",
                placement = ActionPairPlacement.HeroBase
            )
        }
        SectionHeader("À venir")
        SegmentedGroup {
            SegmentedItem(
                title = TRAILING_ROW,
                subtitle = "ven. 4 · 12:15 · 1 h 15",
                position = SegmentPosition.First,
                onClick = {},
                trailing = { StatusPill(StatusPillState.ToCompose, TRAILING_PILL) }
            )
            SegmentedItem(
                title = "Trail des crêtes",
                subtitle = "dim. 6 · 09:00 · 3 h 00",
                position = SegmentPosition.Middle,
                onClick = {},
                trailing = { Chevron() }
            )
            SegmentedItem(title = "Gel 25 g", subtitle = "Choisi", position = SegmentPosition.Middle, selected = true)
            SegmentedItem(
                title = "Barre 40 g",
                subtitle = "Indisponible",
                position = SegmentPosition.Middle,
                onClick = {},
                enabled = false
            )
            SegmentedFooterAction("Proposer un plan", {}, icon = R.drawable.ic_kit_add_circle)
        }
        SectionHeader("Conseils")
        InfoBlock(
            InfoBlockVariant.Info,
            title = "À savoir",
            text = "Au-delà de 60 g/h, associe glucose et fructose : ton intestin en absorbe davantage.",
            linkLabel = "Après l'effort et hypothèses",
            onLink = {}
        )
        InfoBlock(InfoBlockVariant.Warning, title = "Chaleur", text = "Il fera 31 °C : bois un peu plus souvent.")
        InfoBlock(
            InfoBlockVariant.Safety,
            title = "Santé",
            text = "Ces repères ne remplacent pas l'avis d'un médecin."
        )
    }

    @Composable
    private fun Messages() {
        SectionHeader("Pastilles d'état")
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
            verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap)
        ) {
            pills.forEach { (state, text) -> StatusPill(state, text) }
        }
        SectionHeader("Vide, erreur, chargement")
        EmptyState(
            message = "Rien de prévu. On planifie ?",
            icon = R.drawable.ic_sport_cycling,
            actionLabel = "Nouvelle séance",
            onAction = {}
        )
        ErrorBanner(message = "Intervals.icu ne répond pas. Vérifie ta connexion.", onRetry = {})
        ErrorBanner(message = "Clé Intervals.icu refusée.")
        LoadingBlock()
    }

    @Composable
    private fun Badge(icon: Int) {
        val palette = LocalFuelPalette.current
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(FuelDimens.nutrientBadgeSmall)
                .background(palette.primaryContainer, FuelShapes.badge)
        ) {
            Icon(painterResource(icon), null, tint = palette.onContainerAccent)
        }
    }

    @Composable
    private fun Chevron() {
        Icon(
            painterResource(R.drawable.ic_kit_chevron_right),
            contentDescription = null,
            tint = LocalFuelPalette.current.onSurfaceVariant
        )
    }
}
