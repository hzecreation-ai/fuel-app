package app.fuel.feature.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import app.fuel.BuildConfig
import app.fuel.R
import app.fuel.engine.ENGINE_VERSION
import app.fuel.feature.onboarding.DisclaimerText
import app.fuel.ui.components.SectionHeader
import app.fuel.ui.components.SegmentPosition
import app.fuel.ui.components.SegmentedBlock
import app.fuel.ui.components.SubScreen
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.LocalFuelPalette

/**
 * Politique de confidentialité publiée par hze creation (ticket 102) : seul endroit où l'adresse est écrite.
 * Page du site Kerozen, la même que celle déclarée dans la Play Console (ticket 120) ; la copie Google Sites reste
 * en ligne pour les versions antérieures de l'appli.
 */
internal const val PRIVACY_POLICY_URL: String = "https://kerozen.pages.dev/confidentialite"

/**
 * « À propos » (INF-1 CA2, ticket 019 ; refait en J au ticket 079) : nom et version de l'appli, version du moteur,
 * avertissement santé, lien vers la politique de confidentialité (ticket 102), attributions (Open-Meteo CC BY 4.0, Intervals.icu, Material Icons Apache 2.0, police Google Sans
 * Flex SIL OFL 1.1, ticket 057) et licences open source. Titres de section du kit, textes en `bodyLarge` pleine
 * largeur, liens en `accentText` ; les avis de licence reproduits tels quels restent en `bodySmall`.
 *
 * [onOpenUrl] ouvre un lien externe ; par défaut, le navigateur du téléphone (un téléphone sans navigateur ne
 * fait rien plutôt que de planter).
 */
@Composable
fun AboutScreen(onBack: () -> Unit, onOpenUrl: ((String) -> Unit)? = null) {
    val uriHandler = LocalUriHandler.current
    val open: (String) -> Unit = onOpenUrl ?: { url -> runCatching { uriHandler.openUri(url) } }
    SubScreen(titleRes = R.string.about_title, onBack = onBack) {
        SegmentedBlock(position = SegmentPosition.Single, modifier = Modifier.padding(top = FuelDimens.targetGap)) {
            Column(
                verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(FuelDimens.blockPadding)
            ) {
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
                Text(
                    stringResource(R.string.about_version, BuildConfig.VERSION_NAME),
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    stringResource(R.string.about_engine_version, ENGINE_VERSION.toString()),
                    style = MaterialTheme.typography.bodyLarge,
                    color = LocalFuelPalette.current.onSurfaceVariant
                )
            }
        }

        SectionHeader(R.string.about_disclaimer_title)
        DisclaimerText()

        // Ticket 102 : Google Play exige un lien vers la politique de confidentialité dans l'appli.
        SectionHeader(R.string.about_privacy_title)
        ReadingText(stringResource(R.string.about_privacy))
        LinkRow(R.string.about_privacy_link) { open(PRIVACY_POLICY_URL) }

        SectionHeader(R.string.about_services_title)
        ReadingText(stringResource(R.string.about_open_meteo))
        LinkRow(R.string.about_open_meteo_link) { open(Attributions.OPEN_METEO_URL) }
        LinkRow(R.string.about_cc_by_link) { open(Attributions.OPEN_METEO_LICENSE.url) }
        ReadingText(stringResource(R.string.about_intervals), Modifier.padding(top = FuelDimens.blockGap))
        LinkRow(R.string.about_intervals_link) { open(Attributions.INTERVALS_URL) }

        SectionHeader(R.string.about_icons_title)
        ReadingText(stringResource(R.string.about_icons))
        LinkRow(R.string.about_icons_link) { open(Attributions.MATERIAL_ICONS_URL) }

        // Ticket 057 : police embarquée ; l'OFL 1.1 demande que la licence accompagne chaque copie de la police.
        SectionHeader(R.string.about_font_title)
        Text(
            stringResource(R.string.about_font_item, Attributions.FONT_NAME, Attributions.FONT_LICENSE.label),
            style = MaterialTheme.typography.titleSmall
        )
        ReadingText(stringResource(R.string.about_font), Modifier.padding(top = FuelDimens.gridUnit))
        LinkRow(R.string.about_font_link) { open(Attributions.FONT_URL) }
        LinkRow(R.string.about_ofl_link) { open(Attributions.FONT_LICENSE.url) }
        LicenseNotice(R.string.about_font_notice_intro, fontLicenseText())

        SectionHeader(R.string.about_licenses_title)
        ReadingText(stringResource(R.string.about_licenses_intro))
        Attributions.LIBRARIES.forEach { library ->
            Text(
                "• " + stringResource(R.string.about_license_item, library.name, library.license.label),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(top = FuelDimens.gridUnit)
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
            LinkRow(label) { open(license.url) }
        }
        // BUG-086 : la MPL 2.0 demande d'indiquer où obtenir la forme source de la Public Suffix List.
        ReadingText(stringResource(R.string.about_public_suffix_source), Modifier.padding(top = FuelDimens.blockGap))
        LinkRow(R.string.about_public_suffix_link) { open(Attributions.PUBLIC_SUFFIX_URL) }
        LicenseNotice(R.string.about_mit_notice_intro, stringResource(R.string.about_slf4j_notice))
        // BUG-086 : la BSD 3-Clause impose de reproduire l'avis dans la documentation d'une distribution binaire.
        LicenseNotice(R.string.about_bsd_notice_intro, stringResource(R.string.about_protobuf_notice))
        Spacer(Modifier.height(FuelDimens.sectionGap))
    }
}

/** Texte courant d'une page de lecture : `bodyLarge`, pleine largeur. */
@Composable
internal fun ReadingText(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodyLarge, modifier = modifier.fillMaxWidth())
}

/** Avis de licence reproduit tel quel (`bodySmall`), précédé d'une phrase d'introduction. */
@Composable
private fun LicenseNotice(@StringRes intro: Int, notice: String) {
    ReadingText(stringResource(intro), Modifier.padding(top = FuelDimens.blockGap))
    Text(
        notice,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(top = FuelDimens.gridUnit)
    )
}

/**
 * Lien externe : libellé explicite en `accentText` et chevron, ligne pleine largeur annoncée comme bouton, cible
 * ≥ 48 dp (gants, mouvement). Le libellé passe à la ligne plutôt que d'être coupé (police à 200 %).
 */
@Composable
private fun LinkRow(@StringRes label: Int, onClick: () -> Unit) {
    val accent = LocalFuelPalette.current.accentText
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = FuelDimens.minTouchTarget)
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Text(
            stringResource(label),
            style = MaterialTheme.typography.titleSmall,
            color = accent,
            modifier = Modifier
                .weight(1f)
                .padding(vertical = FuelDimens.targetGap)
        )
        Icon(
            painterResource(R.drawable.ic_kit_chevron_right),
            contentDescription = null,
            tint = accent,
            modifier = Modifier
                .padding(start = FuelDimens.targetGap)
                .size(FuelDimens.icon)
        )
    }
}

/** Texte de la licence de la police, lu dans `res/raw` (le fichier livré avec l'appli). */
@Composable
private fun fontLicenseText(): String {
    val resources = LocalResources.current
    return remember(resources) {
        resources.openRawResource(R.raw.ofl_google_sans_flex).bufferedReader().use { it.readText() }.trim()
    }
}
