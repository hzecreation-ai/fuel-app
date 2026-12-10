package app.fuel.feature.history

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.SessionStatus
import app.fuel.data.repository.ProfileRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.Sport
import app.fuel.testing.InMemoryPreferencesDataStore
import app.fuel.testing.LiveFixtures
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.assertHoldsFor
import app.fuel.testing.awaitCondition
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * QA BUG-126 (`docs/tests.md` §93) : choix de période fait pendant que la **première requête est réellement en cours**.
 *
 * Le test du développeur (`HistoryViewModelTest`, « a period chosen before the history has loaded is kept ») choisit
 * en général avant même l'abonnement (`WhileSubscribed` : aucune requête lancée), et `loading = true` n'est alors que
 * la valeur initiale. Ici, la lecture du profil (combinée à la requête) est retenue par une barrière : on attend que la
 * requête « Tout » soit lancée, on choisit « 7 jours », puis on libère. Une réponse de « Tout » arrivée après le choix
 * ne doit jamais être affichée (vérifié par mutation : `flatMapMerge` au lieu de `flatMapLatest` fait échouer ce test).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HistoryFilterLoadingQaTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()
    private val now = Instant.parse("2026-11-29T14:00:00Z")
    private val clock = Clock.fixed(now, ZoneId.of("Europe/Paris"))
    private val day = 24 * 3_600_000L
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository

    /** Profil dont chaque lecture attend [gate] ; [reads] compte les lectures commencées (une par requête). */
    private class GatedStore(private val store: InMemoryPreferencesDataStore = InMemoryPreferencesDataStore()) :
        DataStore<Preferences> by store {
        val gate = CompletableDeferred<Unit>()
        val reads = AtomicInteger()

        override val data: Flow<Preferences> = flow {
            reads.incrementAndGet()
            gate.await()
            emitAll(store.data)
        }
    }

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao(), clock = { now.toEpochMilli() })
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    private fun done(daysAgo: Int): Long = runBlocking {
        val start = now.toEpochMilli() - daysAgo * day
        sessions.create(
            LiveFixtures.session(id = 0, status = SessionStatus.DONE, startedAt = start).copy(
                sport = Sport.CYCLING,
                plannedStartAt = start,
                endedAt = start + 2 * 3_600_000L
            )
        )
    }

    @Test
    fun `a period chosen while the first query is in flight is kept`() {
        val ride = done(daysAgo = 2)
        done(daysAgo = 60)
        val store = GatedStore()
        val vm = viewModels.track(HistoryViewModel(sessions, ProfileRepository(store), SavedStateHandle(), clock))
        val seen = Collections.synchronizedList(mutableListOf<HistoryUi>())
        viewModels.launchInBackground { vm.state.collect { seen += it } }

        // La requête « Tout » est lancée et attend sa réponse.
        awaitCondition("requête « Tout » en cours") { store.reads.get() == 1 }
        assertTrue(vm.state.value.loading)
        vm.selectPeriod(HistoryPeriod.WEEK)
        store.gate.complete(Unit)

        awaitCondition("liste filtrée") { vm.state.value.records.map { it.session.id } == listOf(ride) }
        assertEquals(HistoryFilters(period = HistoryPeriod.WEEK), vm.state.value.filters)
        assertHoldsFor("filtre gardé") { vm.state.value.filters.period == HistoryPeriod.WEEK }
        val loaded = synchronized(seen) { seen.filter { !it.loading } }
        assertTrue(
            "aucune réponse de « Tout » affichée après le choix : $loaded",
            loaded.all { it.filters.period == HistoryPeriod.WEEK }
        )
    }
}
