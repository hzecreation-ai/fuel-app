package app.fuel.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.fuel.R

/**
 * Sous-écran d'un onglet : barre de titre avec flèche retour (libellée pour TalkBack), contenu défilant,
 * barre du bas facultative. Les marges système sont déjà appliquées par le Scaffold principal (onglets).
 * [title] remplace [titleRes] quand le titre dépend des données (ticket 027).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubScreen(
    @StringRes titleRes: Int,
    onBack: () -> Unit,
    snackbar: SnackbarHostState? = null,
    bottomBar: @Composable () -> Unit = {},
    scrollState: ScrollState = rememberScrollState(),
    title: String? = null,
    content: @Composable () -> Unit
) {
    val dismissKeyboard = rememberDismissKeyboard()
    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0),
                title = { Text(title ?: stringResource(titleRes)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painterResource(R.drawable.ic_arrow_back),
                            contentDescription = stringResource(R.string.navigate_back)
                        )
                    }
                }
            )
        },
        bottomBar = bottomBar,
        snackbarHost = { snackbar?.let { SnackbarHost(it) } }
    ) { padding ->
        Surface(Modifier.padding(padding)) {
            Column(
                Modifier
                    .fillMaxSize()
                    // BUG-055 : appui hors d'un champ ⇒ clavier fermé (il masque la barre d'onglets).
                    .onTapOutside(dismissKeyboard)
                    // BUG-018 : le contenu rétrécit au-dessus du clavier, donc le champ saisi défile en vue.
                    // consumeWindowInsets(padding) : quand la barre du bas suit déjà le clavier (écrans du 010),
                    // sa hauteur compte déjà la marge du clavier ; on ne l'ajoute pas une seconde fois.
                    .consumeWindowInsets(padding)
                    .imePadding()
                    .verticalScroll(scrollState)
                    .padding(horizontal = 16.dp)
            ) {
                content()
            }
        }
    }
}
