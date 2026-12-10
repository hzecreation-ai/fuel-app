package app.fuel.ui.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import app.fuel.R
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.LocalFuelPalette

/**
 * Sous-écran d'un onglet : barre du haut de la direction J (flèche retour libellée « Retour », titre), contenu
 * défilant, action du bas facultative ([bottomBar]). Pas de barre d'onglets sur un sous-écran (ADR 009 J4, ticket
 * 062) : on en sort par la flèche ou le retour système. Les marges système sont déjà appliquées par `MainScaffold`.
 * [title] remplace [titleRes] quand le titre dépend des données (ticket 027).
 *
 * [floatingAction] (ticket 065) : action du bas flottante du kit J (`FloatingBottomAction` : dégradé de 32 dp, élévation,
 * au-dessus de l'encart système et du clavier) ; le contenu défilant s'arrête au-dessus d'elle. Si elle est donnée,
 * [bottomBar] est ignoré.
 *
 * [header] (ticket 066) : bloc posé sous la barre du haut, **hors du défilement** (il reste visible pendant que le
 * contenu défile ; ex. les jauges du ravito). Marges latérales de l'écran appliquées.
 *
 * [onClose] (BUG-138) : croix « Fermer » en haut à droite, pour quitter tout un parcours (plan, ravito, horaires) d'un
 * appui ; absente si `null`. La flèche [onBack] garde son rôle (écran précédent).
 */
@Composable
fun SubScreen(
    @StringRes titleRes: Int,
    onBack: () -> Unit,
    snackbar: SnackbarHostState? = null,
    bottomBar: @Composable () -> Unit = {},
    scrollState: ScrollState = rememberScrollState(),
    title: String? = null,
    floatingAction: (@Composable () -> Unit)? = null,
    header: (@Composable () -> Unit)? = null,
    onClose: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val barTitle = title ?: stringResource(titleRes)
    val topBar: @Composable () -> Unit = { SubScreenTopBarWithHeader(barTitle, onBack, onClose, header) }
    if (floatingAction != null) {
        FloatingSubScreen(topBar, snackbar, scrollState, floatingAction, content)
        return
    }
    val dismissKeyboard = rememberDismissKeyboard()
    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = topBar,
        bottomBar = bottomBar,
        snackbarHost = { snackbar?.let { SnackbarHost(it) } }
    ) { padding ->
        Surface(Modifier.padding(padding)) {
            Column(
                Modifier
                    .fillMaxSize()
                    // BUG-055 : appui hors d'un champ ⇒ clavier fermé (il peut masquer l'action du bas).
                    .onTapOutside(dismissKeyboard)
                    // BUG-018 : le contenu rétrécit au-dessus du clavier, donc le champ saisi défile en vue.
                    // consumeWindowInsets(padding) : quand la barre du bas suit déjà le clavier (écrans du 010),
                    // sa hauteur compte déjà la marge du clavier ; on ne l'ajoute pas une seconde fois.
                    .consumeWindowInsets(padding)
                    .imePadding()
                    .verticalScroll(scrollState)
                    .padding(horizontal = FuelDimens.screenMargin)
            ) {
                content()
            }
        }
    }
}

/**
 * Sous-écran à action flottante : la barre du haut, puis [FloatingBottomAction] qui pose l'action au-dessus de
 * l'encart système et du clavier. Pas d'`imePadding` sur le contenu : la zone de contenu s'arrête déjà au-dessus de
 * l'action, elle-même au-dessus du clavier (pas de double marge, cf. `docs/tests.md` § 058).
 */
@Composable
private fun FloatingSubScreen(
    topBar: @Composable () -> Unit,
    snackbar: SnackbarHostState?,
    scrollState: ScrollState,
    action: @Composable () -> Unit,
    content: @Composable () -> Unit
) {
    val dismissKeyboard = rememberDismissKeyboard()
    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = topBar
    ) { padding ->
        Surface(Modifier.padding(padding)) {
            FloatingBottomAction(action = action, modifier = Modifier.fillMaxSize()) { end ->
                Box(Modifier.fillMaxSize()) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .onTapOutside(dismissKeyboard)
                            .verticalScroll(scrollState)
                            .padding(horizontal = FuelDimens.screenMargin)
                            .padding(end)
                    ) {
                        content()
                    }
                    // Message éphémère posé au-dessus de l'action, jamais sur elle.
                    snackbar?.let { SnackbarHost(it, Modifier.align(Alignment.BottomCenter)) }
                }
            }
        }
    }
}

/**
 * Barre du haut de J (§1.5) : 56 dp de haut, bouton retour de 44 dp dans une cible de 48, titre en `titleMedium`
 * qui passe à la ligne plutôt que d'être coupé (police à 200 %), croix « Fermer » facultative à droite (BUG-138).
 */
@Composable
private fun SubScreenTopBar(title: String, onBack: () -> Unit, onClose: (() -> Unit)?) {
    val palette = LocalFuelPalette.current
    Surface(color = palette.background, contentColor = palette.onSurface) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = FuelDimens.topBarHeight)
                .padding(horizontal = FuelDimens.gridUnit)
        ) {
            TopBarIconButton(R.drawable.ic_arrow_back, stringResource(R.string.navigate_back), onBack)
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = FuelDimens.gridUnit, vertical = FuelDimens.gridUnit)
                    .semantics { heading() }
            )
            onClose?.let { TopBarIconButton(R.drawable.ic_close, stringResource(R.string.navigate_close), it) }
        }
    }
}

/** Bouton icône de la barre du haut : voile d'appui de 44 dp dans une cible de 48 dp, libellé [label]. */
@Composable
private fun TopBarIconButton(@DrawableRes icon: Int, label: String, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(FuelDimens.minTouchTarget)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                // Voile d'appui de 44 dp (bouton), dans la cible de 48.
                indication = ripple(bounded = false, radius = FuelDimens.backButton / 2),
                role = Role.Button,
                onClick = onClick
            )
            .semantics { contentDescription = label }
    ) {
        Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(FuelDimens.icon))
    }
}

/** Barre du haut, puis le bloc épinglé facultatif ([header], ticket 066), hors du défilement. */
@Composable
private fun SubScreenTopBarWithHeader(
    title: String,
    onBack: () -> Unit,
    onClose: (() -> Unit)?,
    header: (@Composable () -> Unit)?
) {
    if (header == null) {
        SubScreenTopBar(title, onBack, onClose)
        return
    }
    Surface(color = LocalFuelPalette.current.background, contentColor = LocalFuelPalette.current.onSurface) {
        Column {
            SubScreenTopBar(title, onBack, onClose)
            Box(Modifier.fillMaxWidth().padding(horizontal = FuelDimens.screenMargin)) { header() }
        }
    }
}
