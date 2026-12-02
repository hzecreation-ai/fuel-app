package app.fuel.feature.home

import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.feature.home.HomeSessionsFixtures.clock
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** Ticket 081 (CA2, CA7) : l'accueil suit en direct le réglage du profil, désactivé par défaut. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlanProductsViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()
    private lateinit var db: FuelDatabase

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    @Test
    fun `the home view model follows the profile setting live`() {
        val profiles = inMemoryProfileRepository()
        val vm = viewModels.track(
            HomeViewModel(
                SessionRepository(db.sessionDao()),
                PlanTemplateRepository(db.planTemplateDao()),
                clock,
                profileRepository = profiles
            )
        )
        viewModels.launchInBackground { vm.showPlanProducts.collect {} }
        ShadowLooper.idleMainLooper()
        assertFalse(vm.showPlanProducts.value)

        runBlocking { profiles.update { it.copy(showPlanProducts = true) } }
        waitFor { vm.showPlanProducts.value }

        runBlocking { profiles.update { it.copy(showPlanProducts = false) } }
        waitFor { !vm.showPlanProducts.value }
    }

    @Test
    fun `without a profile repository the setting stays off`() {
        val vm = viewModels.track(
            HomeViewModel(SessionRepository(db.sessionDao()), PlanTemplateRepository(db.planTemplateDao()), clock)
        )
        viewModels.launchInBackground { vm.showPlanProducts.collect {} }
        ShadowLooper.idleMainLooper()
        assertFalse(vm.showPlanProducts.value)
    }

    private fun waitFor(condition: () -> Boolean) {
        repeat(500) {
            ShadowLooper.idleMainLooper()
            if (condition()) return
            Thread.sleep(10)
        }
        throw AssertionError("condition jamais remplie")
    }
}
