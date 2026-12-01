package app.fuel.feature.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.fuel.BuildConfig
import app.fuel.R
import app.fuel.engine.ENGINE_VERSION
import app.fuel.feature.onboarding.DisclaimerText
import app.fuel.ui.components.BodyParagraph
import app.fuel.ui.components.SectionHeader
import app.fuel.ui.components.SubScreen

/**
 * « À propos » (INF-1 CA2, ticket 019) : nom et version de l'appli, version du moteur, avertissement santé,
 * attributions (Open-Meteo CC BY 4.0, Intervals.icu, Material Icons Apache 2.0, police Google Sans Flex SIL OFL 1.1,
 * ticket 057) et licences open source.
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

        SectionHeader(R.string.about_disclaimer_title)
        DisclaimerText()

        SectionHeader(R.string.about_services_title)
        BodyParagraph(stringResource(R.string.about_open_meteo))
        LinkButton(R.string.about_open_meteo_link) { open(Attributions.OPEN_METEO_URL) }
        LinkButton(R.string.about_cc_by_link) { open(Attributions.OPEN_METEO_LICENSE.url) }
        BodyParagraph(stringResource(R.string.about_intervals), Modifier.padding(top = 12.dp))
        LinkButton(R.string.about_intervals_link) { open(Attributions.INTERVALS_URL) }

        SectionHeader(R.string.about_icons_title)
        BodyParagraph(stringResource(R.string.about_icons))
        LinkButton(R.string.about_icons_link) { open(Attributions.MATERIAL_ICONS_URL) }

        // Ticket 057 : police embarquée ; l'OFL 1.1 demande que la licence accompagne chaque copie de la police.
        SectionHeader(R.string.about_font_title)
        Text(
            stringResource(R.string.about_font_item, Attributions.FONT_NAME, Attributions.FONT_LICENSE.label),
            style = MaterialTheme.typography.bodyMedium
        )
        BodyParagraph(stringResource(R.string.about_font), Modifier.padding(top = 4.dp))
        LinkButton(R.string.about_font_link) { open(Attributions.FONT_URL) }
        LinkButton(R.string.about_ofl_link) { open(Attributions.FONT_LICENSE.url) }
        BodyParagraph(stringResource(R.string.about_font_notice_intro), Modifier.padding(top = 12.dp))
        Text(
            fontLicenseText(),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 4.dp)
        )

        SectionHeader(R.string.about_licenses_title)
        BodyParagraph(stringResource(R.string.about_licenses_intro))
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
                Attributions.License.BSD_3_CLAUSE -> R.string.about_bsd_link
                Attributions.License.MPL_2_0 -> R.string.about_mpl_link
                Attributions.License.CC_BY_4_0 -> R.string.about_cc_by_link
                Attributions.License.OFL_1_1 -> R.string.about_ofl_link
            }
            LinkButton(label) { open(license.url) }
        }
        // BUG-086 : la MPL 2.0 demande d'indiquer où obtenir la forme source de la Public Suffix List.
        BodyParagraph(stringResource(R.string.about_public_suffix_source), Modifier.padding(top = 12.dp))
        LinkButton(R.string.about_public_suffix_link) { open(Attributions.PUBLIC_SUFFIX_URL) }
        LicenseNotice(R.string.about_mit_notice_intro, R.string.about_slf4j_notice)
        // BUG-086 : la BSD 3-Clause impose de reproduire l'avis dans la documentation d'une distribution binaire.
        LicenseNotice(R.string.about_bsd_notice_intro, R.string.about_protobuf_notice)
        Spacer(Modifier.height(24.dp))
    }
}

/** Avis de licence reproduit tel quel, précédé d'une phrase d'introduction. */
@Composable
private fun LicenseNotice(@StringRes intro: Int, @StringRes notice: Int) {
    BodyParagraph(stringResource(intro), Modifier.padding(top = 12.dp))
    Text(
        stringResource(notice),
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(top = 4.dp)
    )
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

/** Texte de la licence de la police, lu dans `res/raw` (le fichier livré avec l'appli). */
@Composable
private fun fontLicenseText(): String {
    val resources = LocalResources.current
    return remember(resources) {
        resources.openRawResource(R.raw.ofl_google_sans_flex).bufferedReader().use { it.readText() }.trim()
    }
}
