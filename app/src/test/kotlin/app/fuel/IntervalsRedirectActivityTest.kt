package app.fuel

import android.content.Intent
import android.net.Uri
import app.fuel.data.secrets.IntervalsAccountRepository
import app.fuel.data.secrets.IntervalsAuthMode
import app.fuel.network.common.HttpClientFactory
import app.fuel.network.intervals.IntervalsOAuthClient
import app.fuel.repository.IntervalsAuthState
import app.fuel.repository.IntervalsAuthorizer
import app.fuel.repository.IntervalsOAuthConfig
import app.fuel.testing.MemorySecretStore
import app.fuel.testing.TestClocks
import app.fuel.testing.awaitValue
import app.fuel.testing.replaceLazy
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.net.URI
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Retour de la connexion Intervals.icu par le filtre d'intent (ticket 054, CA1 et CA5 ; ADR 008 § 1.4 et § 7) :
 * manifeste, transmission à l'autoriseur, intent vidé, retour à l'appli. Code et jeton inventés.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class IntervalsRedirectActivityTest {
    private val app = RuntimeEnvironment.getApplication()
    private val redirect = IntervalsOAuthConfig.redirectUriFor(BuildConfig.APPLICATION_ID)

    private fun resolve(uri: String): List<String> = app.packageManager.queryIntentActivities(
        Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addCategory(Intent.CATEGORY_BROWSABLE),
        0
    ).map { it.activityInfo.name }

    @Test
    fun `redirect address follows the application id of the build`() {
        assertEquals(app.packageName, BuildConfig.APPLICATION_ID)
        assertEquals("${app.packageName}:/oauth/intervals", redirect)
        assertEquals(redirect, (app as FuelApplication).container.intervalsOAuthConfig.redirectUri)
    }

    @Test
    fun `manifest routes only our private scheme to the redirect activity`() {
        assertEquals(listOf(IntervalsRedirectActivity::class.java.name), resolve("$redirect?code=x&state=y"))
        assertTrue(IntervalsRedirectActivity::class.java.name !in resolve("com.evil.app:/oauth/intervals?code=x"))
        assertTrue(IntervalsRedirectActivity::class.java.name !in resolve("https://intervals.icu/oauth/intervals"))
    }

    @Test
    fun `release keeps no key entry, debug keeps it (build flag)`() {
        assertEquals(BuildConfig.DEBUG, BuildConfig.INTERVALS_API_KEY_ENTRY)
        assertTrue(BuildConfig.INTERVALS_ENABLED)
    }

    @Test
    fun `the activity hands the address to the authorizer, clears the intent and brings the app back`() {
        val container = (app as FuelApplication).container
        val store = MemorySecretStore()
        val account = IntervalsAccountRepository(store)
        val oauth = IntervalsOAuthClient(
            HttpClientFactory.create(
                MockEngine {
                    respond(
                        """{"token_type":"Bearer","access_token":"token-054-not-real-0123","scope":"CALENDAR:READ",
                            "athlete":{"id":"i1","name":"Alex"}}""",
                        HttpStatusCode.OK,
                        headersOf(HttpHeaders.ContentType, "application/json")
                    )
                }
            )
        )
        val authorizer = IntervalsAuthorizer(
            account,
            oauth,
            IntervalsOAuthConfig("fake-client-054", redirect),
            container.appScope,
            TestClocks.fixed()
        )
        container.replaceLazy("intervalsAuthorizer", authorizer)
        val url = runBlocking { authorizer.begin() }!!
        val state = URI(url).rawQuery.split('&').first { it.startsWith("state=") }.substringAfter('=')

        val activity = Robolectric.buildActivity(
            IntervalsRedirectActivity::class.java,
            Intent(Intent.ACTION_VIEW, Uri.parse("$redirect?code=code-abc&state=$state"))
        ).create().get()

        assertTrue(activity.isFinishing)
        assertNull(activity.intent.data)
        val next = shadowOf(activity).nextStartedActivity
        assertEquals(MainActivity::class.java.name, next.component?.className)
        assertTrue(next.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP != 0)
        assertNull(next.data)
        awaitValue("connexion", between = {}) {
            authorizer.state.value.takeIf { it == IntervalsAuthState.Connected }
        }
        assertEquals(IntervalsAuthMode.OAUTH, runBlocking { account.credentials() }?.mode)
    }

    @Test
    fun `an intent without address only brings the app back`() {
        val activity = Robolectric.buildActivity(IntervalsRedirectActivity::class.java, Intent()).create().get()

        assertTrue(activity.isFinishing)
        assertEquals(MainActivity::class.java.name, shadowOf(activity).nextStartedActivity.component?.className)
    }
}
