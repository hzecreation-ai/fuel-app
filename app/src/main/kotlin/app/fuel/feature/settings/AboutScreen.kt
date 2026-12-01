package app.fuel.feature.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.fuel.BuildConfig
import app.fuel.R
import app.fuel.engine.ENGINE_VERSION
import app.fuel.feature.onboarding.DisclaimerText
import app.fuel.ui.components.SubScreen

/**
 * « À propos » (INF-1 CA2, ticket 019) : nom et version de l'appli, version du moteur, avertissement santé,
 * attributions (Open-Meteo CC BY 4.0, Intervals.icu, Material Icons Apache 2.0) et licences open source.
 *
 * [onOpenUrl] ouvre un lien externe ; par défaut, le navigateur du téléphone (un téléphone sans navigateur ne
 * fait rien plutôt que de planter).
 */
@Composable
fun AboutScreen(onBack: () -> Unit, onOpenUrl: ((String) -> Unit)? = null) {
    val uriHandler = LocalUriHandler.current
    val open: (String) -> Unit = onOpenUrl ?: { url -> runCatching { uriHandler.openUri(url) } }
    SubScreen(titleRes = R.string.about_title, onBack = onBack) {
        Text(
            stringResource(R.string.app_name),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(top = 8.dp)
        )
        Text(
            stringResource(R.string.about_version, BuildConfig.VERSION_NAME),
            style = MaterialTheme.typography.bodyMedium
        )
        Text(
            stringResource(R.string.about_engine_version, ENGINE_VERSION.toString()),
            style = MaterialTheme.typography.bodyMedium
        )

        AboutHeading(R.string.about_disclaimer_title)
        DisclaimerText()

        AboutHeading(R.string.about_services_title)
        AboutParagraph(stringResource(R.string.about_open_meteo))
        LinkButton(R.string.about_open_meteo_link) { open(Attributions.OPEN_METEO_URL) }
        LinkButton(R.string.about_cc_by_link) { open(Attributions.OPEN_METEO_LICENSE.url) }
        AboutParagraph(stringResource(R.string.about_intervals), Modifier.padding(top = 12.dp))
        LinkButton(R.string.about_intervals_link) { open(Attributions.INTERVALS_URL) }

        AboutHeading(R.string.about_icons_title)
        AboutParagraph(stringResource(R.string.about_icons))
        LinkButton(R.string.about_icons_link) { open(Attributions.MATERIAL_ICONS_URL) }

        AboutHeading(R.string.about_licenses_title)
        AboutParagraph(stringResource(R.string.about_licenses_intro))
        Attributions.LIBRARIES.forEach { library ->
            Text(
                "• " + stringResource(R.string.about_license_item, library.name, library.license.label),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        Attributions.LIBRARY_LICENSES.forEach { license ->
            val label = when (license) {
                Attributions.License.APACHE_2_0 -> R.string.about_apache_link
                Attributions.License.MIT -> R.string.about_mit_link
                Attributions.License.CC_BY_4_0 -> R.string.about_cc_by_link
            }
            LinkButton(label) { open(license.url) }
        }
        AboutParagraph(stringResource(R.string.about_mit_notice_intro), Modifier.padding(top = 12.dp))
        Text(
            stringResource(R.string.about_slf4j_notice),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 4.dp, bottom = 24.dp)
        )
    }
}

/** Titre de section, annoncé comme titre (navigation par titres). */
@Composable
internal fun AboutHeading(@StringRes title: Int) {
    Text(
        stringResource(title),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier
            .padding(top = 24.dp, bottom = 8.dp)
            .semantics { heading() }
    )
}

@Composable
internal fun AboutParagraph(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodyMedium, modifier = modifier)
}

/** Lien externe : bouton pleine largeur, cible tactile ≥ 48 dp (gants, mouvement), libellé explicite. */
@Composable
private fun LinkButton(@StringRes label: Int, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .heightIn(min = 48.dp)
    ) { Text(stringResource(label)) }
}
