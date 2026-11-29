package app.fuel.feature.history

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import app.fuel.data.db.BuiltInProducts
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.model.IntakeKind
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.data.repository.PlannedIntake
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.reminders.LiveEffects
import app.fuel.reminders.LiveReminder
import app.fuel.reminders.LiveReminders
import app.fuel.reminders.LiveSessionController
import app.fuel.reminders.LiveSessionDevice
import app.fuel.reminders.LiveSnapshot
import app.fuel.testing.LiveFixtures
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.ownCopiesOfModels
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowLooper

/**
 * QA du ticket 016 (HIS-1, HIS-3) de bout en bout sur une base Room en mémoire : séance déroulée par le vrai
 * `LiveSessionController` (pauses, prise mixte, boisson estimée), séance interrompue, saisie a posteriori, produits
 * supprimés, bornes des filtres (minuit, fuseau, heure d'été), corrections refusées pendant une séance.
 * Règle BUG-036 : ViewModels suivis par [ViewModelTracker], `stopAll()` avant `db.close()`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HistoryQaTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val context: Application = RuntimeEnvironment.getApplication()
    private val viewModels = ViewModelTracker()
    private val paris = ZoneId.of("Europe/Paris")
    private val min = 60_000L
    private val hour = 60 * min
    private val day = 24 * hour

    // Samedi 28/11/2026 09:00 à Paris.
    private var now = Instant.parse("2026-11-28T08:00:00Z").toEpochMilli()
    private var elapsed = 5_000_000L

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var products: ProductRepository
    private val profile = inMemoryProfileRepository()

    private class SilentEffects : LiveEffects {
        override fun showReminder(sessionId: Long, reminder: LiveReminder) = Unit
        override fun cancelReminder(key: String) = Unit
        override fun cancelReminders() = Unit
        override fun syncService(snapshot: LiveSnapshot?) = Unit
    }

    private class MemoryDevice : LiveSessionDevice(RuntimeEnvironment.getApplication()) {
        var id: Long? = null

        override fun owns(sessionId: Long) = id == sessionId

        override fun mark(sessionId: Long) {
            id = sessionId
        }

        override fun clear() {
            id = null
        }
    }

    private fun controller(device: LiveSessionDevice = MemoryDevice()) = LiveSessionController(
        context,
        sessions,
        profile,
        clock = { now },
        elapsedClock = { elapsed },
        device = device,
        effects = SilentEffects()
    )

    private fun advance(ms: Long) {
        now += ms
        elapsed += ms
    }

    private fun clockAt(ms: Long, zone: ZoneId = paris): Clock = Clock.fixed(Instant.ofEpochMilli(ms), zone)

    @Before
    fun setUp() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        db = FuelDatabase.createInMemory(context)
        sessions = SessionRepository(db.sessionDao()) { now }
        products = ProductRepository(db.productDao())
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        repeat(500) {
            ShadowLooper.idleMainLooper()
            if (condition()) return
            Thread.sleep(10)
        }
        throw AssertionError("condition jamais remplie : $what")
    }

    private fun intake(
        offsetMin: Int,
        kind: IntakeKind,
        carbs: Double,
        water: Double = 0.0,
        sodium: Double = 0.0,
        label: String = "Gel"
    ) = LiveFixtures.intake(0, offsetMin, label = label, carbs = carbs, sessionId = 0)
        .copy(kind = kind, waterMl = water, sodiumMg = sodium)

    /** Séance de 2 h prévue maintenant : 2 gels et 2 bidons (1 000 mL) emportés ; gel, prise mixte, gel. */
    private fun plannedWithDrink(): Long = runBlocking {
        val copies = products.ownCopiesOfModels()
        val gel = copies.getValue(BuiltInProducts.KEY_GEL_25G)
        val drink = copies.getValue(BuiltInProducts.KEY_DRINK_500ML_60GPL)
        sessions.create(
            LiveFixtures.plannedEntity().copy(plannedStartAt = now),
            items = listOf(PlannedItem(gel, 2.0), PlannedItem(drink, 2.0)),
            intakes = listOf(
                PlannedIntake(0, intake(20, IntakeKind.EAT, 25.0, label = "Gel")),
                // Prise mixte (manger + boire), hors bidon de la piste hydratation.
                PlannedIntake(null, intake(40, IntakeKind.BOTH, 30.0, 150.0, 200.0, label = "Compote + eau")),
                PlannedIntake(0, intake(60, IntakeKind.EAT, 25.0, label = "Gel"))
            )
        )
    }

    private fun details(id: Long) = runBlocking { sessions.getDetails(id)!! }

    private fun intakes(id: Long): List<ScheduledIntakeEntity> = details(id).orderedIntakes()

    private fun history(
        clock: Clock,
        sport: Sport? = null,
        period: HistoryPeriod = HistoryPeriod.ALL
    ): HistoryViewModel {
        val savedState = SavedStateHandle()
        val vm = viewModels.track(HistoryViewModel(sessions, profile, savedState, clock))
        vm.selectSport(sport)
        vm.selectPeriod(period)
        viewModels.launchInBackground { vm.state.collect {} }
        return vm
    }

    private fun HistoryViewModel.ids(): List<Long> = state.value.records.map { it.session.id }

    // --- Séance terminée, pauses, prise mixte, boisson estimée, produits supprimés ---

    @Test
    fun `a session run live, with a pause, appears in history with the drink estimated over the moving time`() {
        val id = plannedWithDrink()
        val live = controller()
        runBlocking { live.start(id) }
        val (gel, mixed, _) = intakes(id)
        advance(20 * min)
        runBlocking { live.onAlarm(id, "i${gel.id}") }
        runBlocking { live.decide(id, gel.id, IntakeStatus.TAKEN) }
        advance(20 * min)
        runBlocking { live.onAlarm(id, "i${mixed.id}") }
        runBlocking { live.decide(id, mixed.id, IntakeStatus.TAKEN) }
        // Pause de 30 min, puis 10 min de mouvement et arrêt : 50 min de mouvement sur 120 prévues.
        runBlocking { live.pause() }
        advance(30 * min)
        runBlocking { live.resume() }
        advance(10 * min)
        runBlocking { live.stop() }

        val vm = history(clockAt(now))
        waitFor("séance terminée dans l'historique") { vm.ids() == listOf(id) }
        val record = vm.state.value.records.single()
        assertEquals(RecordKind.DONE, record.kind)
        assertEquals(50.0, record.actualMinutes, 1e-6)
        assertEquals(IntakeStatus.MISSED, record.intakes.last().status)
        assertEquals(2, record.takenCount)
        assertNull("pas encore de ressenti", record.feedback)

        val track = LiveReminders.hydrationOf(details(id), runBlocking { profile.profile.first() })
        assertNotNull("bidons emportés : boisson prévue", track)
        assertTrue(track!!.planned)
        assertTrue(record.drinkPlanned)
        // Réalisé déclaratif : gel + prise mixte, en totaux de ligne.
        assertEquals(55.0, record.carbs.taken, 1e-9)
        assertEquals(150.0, record.water.taken, 1e-9)
        assertEquals(200.0, record.sodium.taken, 1e-9)
        // Boisson estimée au prorata de la durée de mouvement (pause exclue) : 50 / 120.
        val fraction = 50.0 / 120.0
        assertEquals(track.totalMl * fraction, record.water.estimatedDrink, 1e-6)
        assertEquals(track.carbsGrams * fraction, record.carbs.estimatedDrink, 1e-6)
        assertEquals(track.sodiumMg * fraction, record.sodium.estimatedDrink, 1e-6)
        assertEquals(80.0 + track.carbsGrams, record.carbs.planned, 1e-6)
        assertFalse(record.water.byThirst)
    }

    @Test
    fun `deleting the products used by a finished session changes neither planned nor realized`() {
        val id = plannedWithDrink()
        val live = controller()
        runBlocking { live.start(id) }
        val gel = intakes(id).first()
        advance(20 * min)
        runBlocking { live.decide(id, gel.id, IntakeStatus.TAKEN) }
        advance(100 * min)
        runBlocking { live.stop() }

        val vm = history(clockAt(now))
        waitFor("séance listée") { vm.ids() == listOf(id) }
        val before = vm.state.value.records.single()

        runBlocking {
            val used = details(id).items.mapNotNull { it.productId }
            // Gel supprimé par l'utilisateur (suppression logique), boisson purgée (ligne effacée : SET NULL).
            products.delete(used.first())
            db.openHelper.writableDatabase.execSQL("DELETE FROM product WHERE id = ${used.last()}")
        }
        assertTrue(details(id).items.any { it.productId == null })

        val record = viewModels.track(SessionRecordViewModel(id, sessions, profile))
        viewModels.launchInBackground { record.state.collect {} }
        waitFor("fiche") { record.state.value.record != null }
        val after = record.state.value.record!!
        assertEquals(before.carbs, after.carbs)
        assertEquals(before.water, after.water)
        assertEquals(before.sodium, after.sodium)
        assertTrue(after.drinkPlanned)
        assertEquals("Gel", after.intakes.first().label)
    }

    @Test
    fun `a missed intake corrected to taken then not taken moves the realized totals both ways`() {
        val id = plannedWithDrink()
        val live = controller()
        runBlocking { live.start(id) }
        advance(120 * min)
        runBlocking { live.stop() }
        val vm = viewModels.track(SessionRecordViewModel(id, sessions, profile))
        viewModels.launchInBackground { vm.state.collect {} }
        waitFor("fiche") { vm.state.value.record != null }
        val record = vm.state.value.record!!
        assertTrue(record.intakes.all { it.status == IntakeStatus.MISSED })
        assertEquals(0.0, record.carbs.taken, 0.0)
        val mixed = record.intakes[1]

        vm.setTaken(mixed.id, true)
        waitFor("prise mixte « Pris »") { vm.state.value.record!!.water.taken == 150.0 }
        assertEquals(30.0, vm.state.value.record!!.carbs.taken, 1e-9)
        assertEquals(200.0, vm.state.value.record!!.sodium.taken, 1e-9)

        vm.setTaken(mixed.id, false)
        waitFor("prise mixte « Pas pris »") { vm.state.value.record!!.intakes[1].status == IntakeStatus.SKIPPED }
        assertEquals(0.0, vm.state.value.record!!.carbs.taken, 0.0)
        assertEquals(0.0, vm.state.value.record!!.water.taken, 0.0)

        vm.markAllTaken()
        waitFor("tout « Pris »") { vm.state.value.record!!.takenCount == 3 }
        assertEquals(80.0, vm.state.value.record!!.carbs.taken, 1e-9)
        // Durée réelle = durée prévue : toute la boisson prévue est estimée.
        val record2 = vm.state.value.record!!
        assertEquals(record2.carbs.planned, record2.carbs.realized, 1e-6)
    }

    @Test
    fun `a session without any drink carried is by thirst for water and sodium in history`() {
        val id = runBlocking {
            val gel = products.ownCopiesOfModels().getValue(BuiltInProducts.KEY_GEL_25G)
            sessions.create(
                LiveFixtures.plannedEntity().copy(plannedStartAt = now),
                items = listOf(PlannedItem(gel, 2.0)),
                intakes = listOf(
                    PlannedIntake(0, intake(30, IntakeKind.EAT, 25.0)),
                    PlannedIntake(0, intake(60, IntakeKind.EAT, 25.0))
                )
            )
        }
        val live = controller()
        runBlocking { live.start(id) }
        advance(30 * min)
        runBlocking { live.decide(id, intakes(id).first().id, IntakeStatus.TAKEN) }
        advance(90 * min)
        runBlocking { live.stop() }

        val vm = history(clockAt(now))
        waitFor("listée") { vm.ids() == listOf(id) }
        val record = vm.state.value.records.single()
        assertFalse(record.drinkPlanned)
        assertTrue(record.water.byThirst)
        assertTrue(record.sodium.byThirst)
        assertEquals(0.0, record.water.estimatedDrink, 0.0)
        assertEquals(25.0, record.carbs.realized, 1e-9)
        assertEquals(50.0, record.carbs.planned, 1e-9)
    }

    // --- Séance interrompue ---

    @Test
    fun `a session restored on another device is listed as interrupted and its intakes can be corrected`() {
        val id = plannedWithDrink()
        runBlocking { controller().start(id) }
        advance(30 * min)
        // Restauration sur un autre appareil : la séance active n'y a pas été démarrée ⇒ interrompue.
        runBlocking { controller(MemoryDevice()).reschedule() }
        assertEquals(SessionStatus.ABANDONED, runBlocking { sessions.get(id)!!.status })

        val vm = history(clockAt(now))
        waitFor("interrompue listée") { vm.ids() == listOf(id) }
        val record = vm.state.value.records.single()
        assertEquals(RecordKind.ABANDONED, record.kind)
        assertTrue(record.correctable)

        val fiche = viewModels.track(SessionRecordViewModel(id, sessions, profile))
        viewModels.launchInBackground { fiche.state.collect {} }
        waitFor("fiche") { fiche.state.value.record != null }
        fiche.markAllTaken()
        waitFor("tout pris") { fiche.state.value.record!!.takenCount == 3 }
    }

    /**
     * BUG-038 : une séance interrompue (restaurée d'un autre appareil) a pour fin l'heure de la **restauration** ;
     * restaurée 2 jours plus tard, sa « durée réelle » vaut 2 jours, sa boisson estimée 100 % et ses g/h réalisés
     * sont dérisoires. Attendu : durée inconnue (durée prévue ou bornée), estimation non gonflée.
     */
    @Ignore("BUG-038 : durée réelle d'une séance interrompue = jusqu'à la restauration")
    @Test
    fun `an interrupted session restored days later does not claim days of activity`() {
        val id = plannedWithDrink()
        runBlocking { controller().start(id) }
        advance(2 * day)
        runBlocking { controller(MemoryDevice()).reschedule() }

        val record = HistoryModel.recordOf(details(id), null)
        assertEquals(RecordKind.ABANDONED, record.kind)
        assertTrue("durée réelle ${record.actualMinutes} min", record.actualMinutes <= 120.0)
    }

    @Test
    fun `BUG-038 reproduction - interrupted two days later reports two days of activity`() {
        val id = plannedWithDrink()
        runBlocking { controller().start(id) }
        advance(2 * day)
        runBlocking { controller(MemoryDevice()).reschedule() }
        val record = HistoryModel.recordOf(details(id), null)
        // Constat actuel (BUG-038) : 2 880 min de « mouvement ». Ce test échouera quand le bug sera corrigé : le
        // retirer et réactiver le test ignoré ci-dessus.
        assertEquals(2 * 24 * 60.0, record.actualMinutes, 1e-6)
    }

    // --- Séance prévue passée « Pas démarrée », puis « Enregistrer comme faite » ---

    @Test
    fun `a planned session appears as not started once its planned end has passed, not before`() {
        val start = now - 2 * hour
        val id = runBlocking {
            sessions.create(LiveFixtures.plannedEntity().copy(plannedStartAt = start, durationMin = 120))
        }
        // Fin prévue = maintenant exactement : incluse.
        val atEnd = history(clockAt(start + 2 * hour))
        waitFor("fin prévue atteinte") { !atEnd.state.value.loading }
        assertEquals(listOf(id), atEnd.ids())
        assertEquals(RecordKind.NOT_STARTED, atEnd.state.value.records.single().kind)
        // 1 ms avant la fin prévue : pas encore dans l'historique.
        val before = history(clockAt(start + 2 * hour - 1))
        waitFor("chargé") { !before.state.value.loading }
        assertTrue(before.ids().isEmpty())
    }

    @Test
    fun `not started then recorded as done afterwards, intakes confirmed one by one then all`() {
        val start = now - day
        val id = runBlocking {
            sessions.create(
                LiveFixtures.plannedEntity().copy(plannedStartAt = start),
                intakes = listOf(
                    PlannedIntake(null, intake(20, IntakeKind.EAT, 25.0)),
                    PlannedIntake(null, intake(40, IntakeKind.BOTH, 30.0, 150.0, 200.0)),
                    PlannedIntake(null, intake(60, IntakeKind.EAT, 25.0))
                )
            )
        }
        val list = history(clockAt(now))
        waitFor("pas démarrée") { list.state.value.records.singleOrNull()?.kind == RecordKind.NOT_STARTED }
        val notStarted = list.state.value.records.single()
        assertEquals(0.0, notStarted.carbs.realized, 0.0)
        assertFalse(notStarted.correctable)

        val fiche = viewModels.track(SessionRecordViewModel(id, sessions, profile))
        viewModels.launchInBackground { fiche.state.collect {} }
        waitFor("fiche") { fiche.state.value.record != null }
        // Pas démarrée : aucune correction possible avant « Enregistrer comme faite ».
        fiche.setTaken(intakes(id).first().id, true)
        fiche.markAllTaken()
        ShadowLooper.idleMainLooper()
        assertTrue(intakes(id).all { it.status == IntakeStatus.PENDING })

        fiche.recordAsDone()
        waitFor("faite") { fiche.state.value.record?.kind == RecordKind.DONE }
        val done = fiche.state.value.record!!
        assertEquals(120.0, done.actualMinutes, 1e-9)
        assertEquals(start, done.session.startedAt)
        assertTrue(done.intakes.all { it.status == IntakeStatus.MISSED })
        // Toujours au même rang dans l'historique (départ réel = départ prévu), plus « Pas démarrée ».
        waitFor("liste à jour") { list.state.value.records.singleOrNull()?.kind == RecordKind.DONE }

        fiche.setTaken(done.intakes[1].id, true)
        waitFor("mixte prise") { fiche.state.value.record!!.carbs.taken == 30.0 }
        fiche.markAllTaken()
        waitFor("tout pris") { fiche.state.value.record!!.carbs.taken == 80.0 }
        // Une seconde fois : refusé (déjà faite).
        assertFalse(runBlocking { sessions.recordAsDone(id) })
    }

    // --- Filtres sport × période aux bornes ---

    @Test
    fun `period filters include local midnight of the first day and exclude the millisecond before`() {
        val clock = clockAt(Instant.parse("2026-11-29T14:00:00Z").toEpochMilli())
        val firstDay = LocalDateTime.parse("2026-11-23T00:00:00").atZone(paris).toInstant().toEpochMilli()
        val atMidnight = doneAt(firstDay, Sport.CYCLING)
        val justBefore = doneAt(firstDay - 1, Sport.CYCLING)
        val runAtMidnight = doneAt(firstDay, Sport.RUNNING)

        val week = history(clock, period = HistoryPeriod.WEEK)
        waitFor("7 jours") { !week.state.value.loading && week.ids().isNotEmpty() }
        assertEquals(setOf(atMidnight, runAtMidnight), week.ids().toSet())

        val rideWeek = history(clock, Sport.CYCLING, HistoryPeriod.WEEK)
        waitFor("vélo 7 jours") { rideWeek.ids() == listOf(atMidnight) }

        val trailWeek = history(clock, Sport.TRAIL, HistoryPeriod.WEEK)
        waitFor("trail : vide") { !trailWeek.state.value.loading }
        assertTrue(trailWeek.ids().isEmpty())

        val all = history(clock)
        waitFor("tout") { all.ids().toSet() == setOf(atMidnight, justBefore, runAtMidnight) }
    }

    @Test
    fun `periods follow the phone time zone, not Paris`() {
        val tokyo = ZoneId.of("Asia/Tokyo")
        val clock = clockAt(Instant.parse("2026-11-29T14:00:00Z").toEpochMilli(), tokyo)
        // 29/11 23:00 à Tokyo : premier jour de la semaine = 23/11 à Tokyo (22/11 15:00 UTC).
        val tokyoMidnight = LocalDateTime.parse("2026-11-23T00:00:00").atZone(tokyo).toInstant().toEpochMilli()
        assertEquals(tokyoMidnight, HistoryPeriod.WEEK.fromMs(clock))
        val inside = doneAt(tokyoMidnight + min, Sport.CYCLING)
        // Dans la semaine à Paris (22/11 16:00), hors semaine à Tokyo.
        doneAt(tokyoMidnight - min, Sport.CYCLING)
        val week = history(clock, period = HistoryPeriod.WEEK)
        waitFor("semaine à Tokyo") { week.ids() == listOf(inside) }
    }

    @Test
    fun `a week across the daylight saving change still starts at local midnight`() {
        // Mardi 31/03/2026 à Paris, passage à l'heure d'été le dimanche 29/03.
        val clock = clockAt(Instant.parse("2026-03-31T10:00:00Z").toEpochMilli())
        assertEquals(Instant.parse("2026-03-24T23:00:00Z").toEpochMilli(), HistoryPeriod.WEEK.fromMs(clock))
        // Fin octobre (retour à l'heure d'hiver le 25/10/2026).
        val autumn = clockAt(Instant.parse("2026-10-27T10:00:00Z").toEpochMilli())
        assertEquals(Instant.parse("2026-10-20T22:00:00Z").toEpochMilli(), HistoryPeriod.WEEK.fromMs(autumn))
    }

    private fun doneAt(startMs: Long, sport: Sport): Long = runBlocking {
        sessions.create(
            LiveFixtures.session(id = 0, status = SessionStatus.DONE, startedAt = startMs, durationMin = 60)
                .copy(sport = sport, plannedStartAt = startMs, endedAt = startMs + hour)
        )
    }

    // --- Corrections refusées pendant une séance en cours ---

    @Test
    fun `no correction is accepted while the session runs, then accepted once it is stopped`() {
        val id = plannedWithDrink()
        val live = controller()
        runBlocking { live.start(id) }
        advance(20 * min)
        val gel = intakes(id).first()
        runBlocking { live.onAlarm(id, "i${gel.id}") }

        val fiche = viewModels.track(SessionRecordViewModel(id, sessions, profile))
        viewModels.launchInBackground { fiche.state.collect {} }
        waitFor("fiche") { fiche.state.value.record != null }
        fiche.setTaken(gel.id, true)
        fiche.markAllTaken()
        fiche.recordAsDone()
        ShadowLooper.idleMainLooper()
        assertEquals(IntakeStatus.FIRED, intakes(id).first().status)
        assertEquals(IntakeStatus.PENDING, intakes(id).last().status)
        assertEquals(SessionStatus.RUNNING, runBlocking { sessions.get(id)!!.status })

        // En pause : toujours refusé.
        runBlocking { live.pause() }
        fiche.markAllTaken()
        ShadowLooper.idleMainLooper()
        assertTrue(intakes(id).none { it.status == IntakeStatus.TAKEN })

        runBlocking { live.resume() }
        runBlocking { live.stop() }
        fiche.setTaken(gel.id, true)
        waitFor("corrigée après l'arrêt") { intakes(id).first().status == IntakeStatus.TAKEN }
    }

    /**
     * BUG-039 : la fiche d'une séance **en cours** (ouverte depuis l'historique quand elle était « Pas démarrée »,
     * puis démarrée depuis l'accueil) la présente comme « Pas démarrée » et laisse la supprimer : la suppression
     * n'est pas gardée et efface la séance en cours.
     */
    @Ignore("BUG-039 : séance en cours vue « Pas démarrée » et supprimable depuis la fiche")
    @Test
    fun `the record of a running session is neither shown as not started nor deletable`() {
        val id = runBlocking {
            sessions.create(LiveFixtures.plannedEntity().copy(plannedStartAt = now - 3 * hour, durationMin = 120))
        }
        val fiche = viewModels.track(SessionRecordViewModel(id, sessions, profile))
        viewModels.launchInBackground { fiche.state.collect {} }
        waitFor("pas démarrée") { fiche.state.value.record?.kind == RecordKind.NOT_STARTED }
        runBlocking { controller().start(id) }
        waitFor("démarrée") { fiche.state.value.record?.session?.status == SessionStatus.RUNNING }
        assertTrue(fiche.state.value.record!!.kind != RecordKind.NOT_STARTED)
        var deleted = false
        fiche.delete { deleted = true }
        waitFor("rappel") { deleted }
        assertNotNull(runBlocking { sessions.get(id) })
    }

    @Test
    fun `BUG-039 reproduction - a running session opened from history is not started and gets deleted`() {
        val id = runBlocking {
            sessions.create(LiveFixtures.plannedEntity().copy(plannedStartAt = now - 3 * hour, durationMin = 120))
        }
        val fiche = viewModels.track(SessionRecordViewModel(id, sessions, profile))
        viewModels.launchInBackground { fiche.state.collect {} }
        waitFor("pas démarrée") { fiche.state.value.record?.kind == RecordKind.NOT_STARTED }
        // Démarrée en retard depuis l'accueil (la séance du jour y reste proposée).
        runBlocking { controller().start(id) }
        waitFor("démarrée") { fiche.state.value.record?.session?.status == SessionStatus.RUNNING }
        // Constat (BUG-039) : toujours « Pas démarrée » (bouton « Enregistrer comme faite » affiché)…
        assertEquals(RecordKind.NOT_STARTED, fiche.state.value.record!!.kind)
        // … et « Supprimer la séance » efface la séance en cours.
        var deleted = false
        fiche.delete { deleted = true }
        waitFor("supprimée") { deleted }
        assertNull(runBlocking { sessions.get(id) })
    }

    // --- Suppression ---

    @Test
    fun `deleting from the record removes the session, its intakes and feedback, and the list updates`() {
        val id = doneAt(now - day, Sport.CYCLING)
        val other = doneAt(now - 2 * day, Sport.RUNNING)
        runBlocking {
            sessions.saveFeedback(app.fuel.data.db.entity.FeedbackEntity(id, 3, 3, createdAt = now))
        }
        val list = history(clockAt(now))
        waitFor("deux séances") { list.ids() == listOf(id, other) }
        val fiche = viewModels.track(SessionRecordViewModel(id, sessions, profile))
        var deleted = false
        fiche.delete { deleted = true }
        waitFor("supprimée") { deleted }
        waitFor("liste à jour") { list.ids() == listOf(other) }
        val feedbackRows = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM feedback WHERE sessionId = $id")
        feedbackRows.moveToFirst()
        assertEquals(0, feedbackRows.getInt(0))
        feedbackRows.close()
    }

    // --- Ressenti : « Plus tard », process death, note très longue ---

    @Test
    fun `later saves nothing, the session stays done and the list asks for the feedback`() {
        val id = doneAt(now - hour, Sport.CYCLING)
        val vm = viewModels.track(FeedbackViewModel(id, sessions, profile, SavedStateHandle(), clockAt(now)))
        viewModels.launchInBackground { vm.state.collect {} }
        waitFor("chargé") { vm.state.value.record != null }
        vm.setEnergy(4)
        // « Plus tard » : l'écran sort sans appeler save().
        val list = history(clockAt(now))
        waitFor("listée") { list.ids() == listOf(id) }
        assertNull(list.state.value.records.single().feedback)
        assertEquals(SessionStatus.DONE, runBlocking { sessions.get(id)!!.status })
    }

    @Test
    fun `a feedback in progress after the session survives process death and is saved with two more taps`() {
        val id = doneAt(now - hour, Sport.CYCLING)
        val savedState = SavedStateHandle()
        val first = viewModels.track(FeedbackViewModel(id, sessions, profile, savedState, clockAt(now)))
        waitFor("chargé") { savedState.get<Boolean>("feedback.loaded") == true }
        first.setEnergy(2)
        first.toggle(app.fuel.data.model.Symptom.CRAMPS)

        // Processus tué : nouveau ViewModel sur le même état sauvegardé.
        val restored = viewModels.track(FeedbackViewModel(id, sessions, profile, savedState, clockAt(now)))
        viewModels.launchInBackground { restored.state.collect {} }
        waitFor("restauré") { restored.state.value.record != null }
        assertEquals(2, restored.currentForm.value.energy)
        assertFalse(restored.state.value.form.canSave)
        restored.setDigestiveComfort(5)
        var saved = false
        restored.save { saved = true }
        waitFor("enregistré") { saved }
        val feedback = details(id).feedback!!
        assertEquals(2, feedback.energy)
        assertEquals(5, feedback.digestiveComfort)
        assertEquals(setOf(app.fuel.data.model.Symptom.CRAMPS), feedback.symptoms)
    }

    @Test
    fun `a pasted comment longer than 500 characters is cut and still saved`() {
        val id = doneAt(now - hour, Sport.CYCLING)
        val vm = viewModels.track(FeedbackViewModel(id, sessions, profile, SavedStateHandle(), clockAt(now)))
        viewModels.launchInBackground { vm.state.collect {} }
        waitFor("chargé") { vm.state.value.record != null }
        vm.setEnergy(3)
        vm.setDigestiveComfort(3)
        vm.setComment("é".repeat(2_000))
        assertEquals(FeedbackForm.COMMENT_MAX_LENGTH, vm.currentForm.value.comment.length)
        var saved = false
        vm.save { saved = true }
        waitFor("enregistré") { saved }
        assertEquals(FeedbackForm.COMMENT_MAX_LENGTH, details(id).feedback!!.comment!!.length)
    }

    @Test
    fun `saving the feedback of a session deleted meanwhile does nothing and does not crash`() {
        val id = doneAt(now - hour, Sport.CYCLING)
        val vm = viewModels.track(FeedbackViewModel(id, sessions, profile, SavedStateHandle(), clockAt(now)))
        viewModels.launchInBackground { vm.state.collect {} }
        waitFor("chargé") { vm.state.value.record != null }
        vm.setEnergy(3)
        vm.setDigestiveComfort(3)
        runBlocking { sessions.delete(id) }
        waitFor("introuvable") { vm.state.value.notFound }
        var saved = false
        vm.save { saved = true }
        waitFor("fin de l'enregistrement") { !vm.state.value.saving }
        ShadowLooper.idleMainLooper()
        assertFalse(saved)
        assertNull(runBlocking { sessions.getDetails(id) })
    }
}
