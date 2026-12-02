package app.fuel.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.LocalFuelPalette

/** Vrai dans l'action du bas : les boutons y prennent l'élévation des éléments flottants (§1.6). */
internal val LocalFloatingAction = staticCompositionLocalOf { false }

/** Étiquettes de test (structure, R5). */
object FloatingBottomActionTags {
    const val ACTION = "floatingBottomAction"
    const val FADE = "floatingBottomActionFade"
}

/**
 * Action du bas d'un écran de détail (§2, §1.6) : un `FuelButton` géant ou une `ActionPair`, posé au-dessus de
 * l'encart système et du clavier, avec l'élévation des éléments flottants et un dégradé de 32 dp du transparent vers
 * le fond au-dessus de lui.
 *
 * [content] reçoit la marge de fin à ajouter à sa liste (`contentPadding` ou `padding`) : le dernier élément finit
 * au-dessus du dégradé. La zone du contenu s'arrête au-dessus de l'action : un champ amené à l'écran n'est jamais
 * sous le bouton. Clavier ouvert, le dégradé disparaît (le champ actif n'est jamais voilé).
 */
@Composable
fun FloatingBottomAction(
    action: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (PaddingValues) -> Unit
) {
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    FloatingBottomActionLayout(imeVisible = imeVisible, action = action, modifier = modifier, content = content)
}

/** Mise en page de [FloatingBottomAction], clavier ouvert ou non (paramètre explicite pour les tests). */
@Composable
internal fun FloatingBottomActionLayout(
    imeVisible: Boolean,
    action: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (PaddingValues) -> Unit
) {
    val background = LocalFuelPalette.current.background
    Column(modifier) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            content(PaddingValues(bottom = if (imeVisible) NoSpace else FuelDimens.floatingFade))
            if (!imeVisible) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(FuelDimens.floatingFade)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, background)))
                        .testTag(FloatingBottomActionTags.FADE)
                )
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .padding(
                    start = FuelDimens.screenMargin,
                    end = FuelDimens.screenMargin,
                    bottom = FuelDimens.floatingBarBottomOffset
                )
                .testTag(FloatingBottomActionTags.ACTION)
        ) {
            CompositionLocalProvider(LocalFloatingAction provides true, content = action)
        }
    }
}
