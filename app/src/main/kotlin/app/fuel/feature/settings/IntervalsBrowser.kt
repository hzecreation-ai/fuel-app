package app.fuel.feature.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.browser.auth.AuthTabIntent
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext

/**
 * Moyen d'ouvrir la page de connexion d'Intervals.icu (ticket 054, CA4 ; ADR 008 § 1.3), du meilleur au repli.
 * **Jamais de WebView** (RFC 8252 § 8.12 : l'appli verrait le mot de passe).
 */
enum class BrowserKind {
    /** Auth Tab de Chrome : le retour vers le schéma privé revient comme résultat d'activité. */
    AUTH_TAB,

    /** Custom Tab : le retour arrive par le filtre d'intent de `IntervalsRedirectActivity`. */
    CUSTOM_TAB,

    /** Navigateur par défaut (`ACTION_VIEW`) : retour par le filtre d'intent aussi. */
    BROWSER,

    /** Aucun navigateur : « Aucun navigateur pour te connecter ». */
    NONE
}

/** Ce que sait faire le téléphone, remplaçable dans les tests. */
interface BrowserProbe {
    /** Paquet du navigateur qui gère les Custom Tabs (le navigateur par défaut s'il le fait), sinon `null`. */
    fun customTabsPackage(): String?

    fun supportsAuthTab(packageName: String): Boolean

    /** Un navigateur sait ouvrir une adresse https. */
    fun hasBrowser(): Boolean
}

/** Choix du moyen d'ouverture : Auth Tab si possible, sinon Custom Tab, sinon navigateur, sinon rien. */
fun chooseBrowser(probe: BrowserProbe): BrowserKind {
    val customTabs = probe.customTabsPackage()
    return when {
        customTabs != null && probe.supportsAuthTab(customTabs) -> BrowserKind.AUTH_TAB
        customTabs != null -> BrowserKind.CUSTOM_TAB
        probe.hasBrowser() -> BrowserKind.BROWSER
        else -> BrowserKind.NONE
    }
}

/** Sonde réelle (requêtes déclarées dans `<queries>` du manifeste pour Android 11+). */
class AndroidBrowserProbe(context: Context) : BrowserProbe {
    private val appContext = context.applicationContext

    override fun customTabsPackage(): String? = CustomTabsClient.getPackageName(appContext, null)

    override fun supportsAuthTab(packageName: String): Boolean =
        CustomTabsClient.isAuthTabSupported(appContext, packageName)

    override fun hasBrowser(): Boolean =
        Intent(Intent.ACTION_VIEW, Uri.parse(PROBE_URL)).resolveActivity(appContext.packageManager) != null

    private companion object {
        const val PROBE_URL = "https://intervals.icu"
    }
}

/**
 * Ouvre l'URL d'autorisation avec le meilleur moyen disponible et renvoie celui utilisé ([BrowserKind.NONE] si rien
 * n'a pu l'ouvrir). [onAuthTabResult] reçoit le résultat de l'Auth Tab : `ok` et l'adresse de retour (avec le code),
 * à transmettre telle quelle à l'autoriseur, jamais affichée ni gardée.
 */
@Composable
fun rememberIntervalsBrowserLauncher(
    redirectScheme: String,
    probe: BrowserProbe,
    onAuthTabResult: (ok: Boolean, uri: String?) -> Unit
): (String) -> BrowserKind {
    val context = LocalContext.current
    val onResult by rememberUpdatedState(onAuthTabResult)
    val authTab = rememberLauncherForActivityResult(AuthTabIntent.AuthenticateUserResultContract()) { result ->
        onResult(result.resultCode == AuthTabIntent.RESULT_OK, result.resultUri?.toString())
    }
    return remember(context, probe, redirectScheme, authTab) {
        { url ->
            val uri = Uri.parse(url)
            open(context, probe, uri) { intent -> intent.launch(authTab, uri, redirectScheme) }
        }
    }
}

private fun open(context: Context, probe: BrowserProbe, uri: Uri, launchAuthTab: (AuthTabIntent) -> Unit): BrowserKind {
    val kind = chooseBrowser(probe)
    val packageName = probe.customTabsPackage()
    return try {
        when (kind) {
            BrowserKind.AUTH_TAB -> AuthTabIntent.Builder().build().apply { intent.setPackage(packageName) }
                .let(launchAuthTab)

            BrowserKind.CUSTOM_TAB -> CustomTabsIntent.Builder().build().apply { intent.setPackage(packageName) }
                .launchUrl(context, uri)

            BrowserKind.BROWSER -> context.startActivity(
                Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )

            BrowserKind.NONE -> Unit
        }
        kind
    } catch (e: ActivityNotFoundException) {
        BrowserKind.NONE
    }
}
