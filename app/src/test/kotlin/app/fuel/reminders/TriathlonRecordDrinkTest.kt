package app.fuel.reminders

import android.app.Application
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SegmentSchedule
import app.fuel.data.model.IntakeKind
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.UserProfile
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlannedIntake
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.toSegments
import app.fuel.domain.toSessionEntity
import app.fuel.engine.Sport
import app.fuel.engine.composition.Nutrient
import app.fuel.engine.multisport.MultisportLeg
import app.fuel.feature.history.HistoryModel
import app.fuel.feature.history.PlanGap
import app.fuel.feature.history.RecordComparisonModel
import app.fuel.feature.history.SessionRecord
import app.fuel.feature.history.recordOf
import app.fuel.testing.LiveFixtures
import app.fuel.testing.TriathlonLiveFixtures
import app.fuel.testing.TriathlonLiveFixtures.BIKE_MIN
import app.fuel.testing.TriathlonLiveFixtures.BIKE_START_MIN
import app.fuel.testing.TriathlonLiveFixtures.RUN_MIN
import app.fuel.testing.TriathlonLiveFixtures.RUN_START_MIN
import app.fuel.testing.inMemoryProfileRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

/**
 * BUG-216 : bilan d'un triathlon terminé (écran de fin et fiche de l'historique, `recordOf`). Les boissons emportées
 * sur le vélo et la course comptent dans le prévu (glucides, eau, sodium) et, au rythme prévu de leur segment, dans le
 * réalisé estimé, comme la boisson d'une séance simple. Vraie base Room en mémoire et vrai contrôleur de la séance en
 * cours (appuis « Je pars à vélo » / « Je pars courir », arrêt).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TriathlonRecordDrinkTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private var now = 1_700_000_000_000L
    private var elapsed = 5_000_000L
    private val min = 60_000L

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var products: ProductRepository
    private lateinit var controller: LiveSessionController

    private object NoEffects : LiveEffects {
        override fun showReminder(sessionId: Long, reminder: LiveReminder) = Unit

        override fun cancelReminder(key: String) = Unit

        override fun cancelReminders() = Unit

        override fun syncService(snapshot: LiveSnapshot?) = Unit
    }

    private class MemoryDevice : LiveSessionDevice(RuntimeEnvironment.getApplication()) {
        var owner: Long? = null

        override fun owns(sessionId: Long) = owner == sessionId

        override fun mark(sessionId: Long) {
            owner = sessionId
        }

        override fun clear() {
            owner = null
        }
    }

    @Before
    fun setUp() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        db = FuelDatabase.createInMemory(context)
        sessions = SessionRepository(db.sessionDao()) { now }
        products = ProductRepository(db.productDao())
        controller = LiveSessionController(
            context,
            sessions,
            inMemoryProfileRepository(),
            clock = { now },
            elapsedClock = { elapsed },
            device = MemoryDevice(),
            effects = NoEffects
        )
    }

    @After
    fun tearDown() = db.close()

    private fun advance(ms: Long) {
        now += ms
        elapsed += ms
    }

    private fun start(id: Long) = assertEquals(StartResult.Started, runBlocking { controller.start(id) })

    private fun press(id: Long) = assertTrue(runBlocking { controller.startNextSegment(id) })

    private fun stop() = assertNotNull(runBlocking { controller.stop() })

    private fun record(id: Long): SessionRecord = recordOf(runBlocking { sessions.getDetails(id)!! }, UserProfile())

    private fun library(key: String): ProductEntity =
        runBlocking { products.products.first() }.first { it.builtInKey == key }

    private val drink by lazy { library("generic_drink_500ml_60gpl") }
    private val salt by lazy { library("generic_salt_tablet_200mg") }

    /** Quantités de boisson du cas trouvé sur le S25 : 750 mL au vélo, 250 mL en course (bidons de 500 mL). */
    private val bikeDrinkUnits = 1.5
    private val runDrinkUnits = 0.5

    private val drinkCarbs get() = drink.carbsG * (bikeDrinkUnits + runDrinkUnits)
    private val drinkWater get() = drink.volumeMl!! * (bikeDrinkUnits + runDrinkUnits)
    private val drinkSodium get() = (drink.sodiumMg ?: 0.0) * (bikeDrinkUnits + runDrinkUnits)
    private val pillSodium get() = salt.sodiumMg!!

    /**
     * Triathlon M du constat (ravito composé) : vélo = boisson 750 mL + 2 pastilles de sel (à 20 et 40 min du vélo),
     * course = boisson 250 mL + 2 pastilles de sel (à 15 et 35 min de la course) ; horaires enregistrés.
     */
    private fun triathlonWithDrinks(): Long = runBlocking {
        val calculation = TriathlonLiveFixtures.calculation()
        val id = sessions.createMultisport(
            calculation.toSessionEntity(0L, WeatherSource.NONE),
            calculation.toSegments(emptyMap())
        )
        val bike = MultisportLeg.BIKE.position
        val run = MultisportLeg.RUN.position
        val items = listOf(
            PlannedItem(drink, bikeDrinkUnits).copy(segmentPosition = bike),
            PlannedItem(salt, 2.0).copy(segmentPosition = bike),
            PlannedItem(drink, runDrinkUnits).copy(segmentPosition = run),
            PlannedItem(salt, 2.0).copy(segmentPosition = run)
        )
        val intakes = listOf(20, 40).map { pill(1, BIKE_START_MIN + it, bike) } +
            listOf(15, 35).map { pill(3, RUN_START_MIN + it, run) }
        check(sessions.replaceMultisportSchedule(id, items, intakes, mapOf(bike to SegmentSchedule(20, 10))))
        id
    }

    private fun pill(itemIndex: Int, minutes: Int, position: Int) = PlannedIntake(
        itemIndex,
        ScheduledIntakeEntity(
            sessionId = 0,
            plannedOffsetSec = minutes * 60,
            kind = IntakeKind.EAT,
            label = "Pastille de sel",
            carbsG = 0.0,
            waterMl = 0.0,
            sodiumMg = pillSodium,
            segmentPosition = position
        )
    )

    @Test
    fun `BUG-216 - S25 case - the drinks of the bike and the run count in the planned and the estimated realized`() {
        val id = triathlonWithDrinks()
        start(id)
        // « Je pars à vélo » à 1 min, « Je pars courir » à 2 min, arrêt à 3 min (essai sur le S25).
        advance(min)
        press(id)
        advance(min)
        press(id)
        advance(min)
        stop()

        val record = record(id)
        assertEquals(SessionStatus.DONE, record.session.status)
        assertTrue("boisson prévue", record.drinkPlanned)
        // Prévu : boissons des deux segments + 4 pastilles (constat : 0 g, 0 mL, 800 mg seulement).
        assertEquals(drinkCarbs, record.carbs.planned, 1e-6)
        assertEquals(drinkWater, record.water.planned, 1e-6)
        assertEquals(4 * pillSodium + drinkSodium, record.sodium.planned, 1e-6)
        assertFalse("l'eau n'est plus « à la soif »", record.water.byThirst)
        assertFalse(record.sodium.byThirst)
        // Réalisé estimé : 1 min de vélo sur 75, 1 min de course sur 52, au rythme prévu de chaque segment.
        val bikeShare = 1.0 / BIKE_MIN
        val runShare = 1.0 / RUN_MIN
        assertEquals(
            drink.carbsG * (bikeDrinkUnits * bikeShare + runDrinkUnits * runShare),
            record.carbs.estimatedDrink,
            1e-6
        )
        assertEquals(
            drink.volumeMl!! * (bikeDrinkUnits * bikeShare + runDrinkUnits * runShare),
            record.water.estimatedDrink,
            1e-6
        )
        assertEquals(0.0, record.carbs.taken, 0.0)
        assertTrue(record.realizedCarbsPerHour!! > 0.0)
        // Bilan : plus de « Non prévu » ni de « Bu à la soif » ; « 0 sur 4 » inchangé (rien marqué « Pris »).
        val comparison = RecordComparisonModel.of(record)
        assertTrue(comparison.showsGauges)
        assertEquals(PlanGap.LESS, comparison.carbs.gap)
        assertEquals(PlanGap.LESS, comparison.water.gap)
        assertEquals(PlanGap.LESS, comparison.sodium.gap)
        assertEquals(listOf(Nutrient.CARBS, Nutrient.WATER, Nutrient.SODIUM), comparison.summary!!.gaps)
        assertEquals(0, record.takenCount)
        assertEquals(4, record.intakes.size)
    }

    @Test
    fun `BUG-216 - a triathlon done as planned estimates the whole drink of each segment`() {
        val id = triathlonWithDrinks()
        start(id)
        advance(BIKE_START_MIN * min)
        press(id)
        advance((RUN_START_MIN - BIKE_START_MIN) * min)
        press(id)
        advance(RUN_MIN * min)
        stop()

        val record = record(id)
        assertEquals(drinkCarbs, record.carbs.estimatedDrink, 1e-6)
        assertEquals(drinkWater, record.water.estimatedDrink, 1e-6)
        assertEquals(drinkSodium, record.sodium.estimatedDrink, 1e-6)
        val comparison = RecordComparisonModel.of(record)
        assertEquals(PlanGap.AS_PLANNED, comparison.carbs.gap)
        assertEquals(PlanGap.AS_PLANNED, comparison.water.gap)
        // Pastilles non marquées « Pris » : le sodium reste en dessous du prévu.
        assertEquals(PlanGap.LESS, comparison.sodium.gap)
        // Pastilles marquées « Pris » depuis la fiche : tout « Comme prévu ».
        runBlocking { sessions.markAllTaken(id) }
        val corrected = RecordComparisonModel.of(record(id))
        assertTrue(corrected.summary!!.asPlanned)
        assertEquals(4, record(id).takenCount)
    }

    @Test
    fun `BUG-216 - D3 - intakes removed by Je pars courir stay planned, in the plan and in the count`() {
        val id = triathlonWithDrinks()
        start(id)
        advance(BIKE_START_MIN * min)
        press(id)
        // « Je pars courir » 30 min après le départ du vélo : la pastille de 40 min du vélo est retirée (D3).
        advance(30 * min)
        press(id)
        advance(10 * min)
        stop()

        val record = record(id)
        val statuses = record.intakes.map { it.status }
        // Vélo : pastille de 20 min « Non confirmé », celle de 40 min retirée reste « prévue » ; course : « Non confirmé ».
        assertEquals(
            listOf(IntakeStatus.MISSED, IntakeStatus.PENDING, IntakeStatus.MISSED, IntakeStatus.MISSED),
            statuses
        )
        assertEquals(0, record.takenCount)
        assertEquals(4, record.intakes.size)
        // Le prévu reste le plan entier (comme une séance simple arrêtée plus tôt) ; la boisson estimée suit le temps
        // passé dans chaque segment : 30 min de vélo sur 75, 10 min de course sur 52.
        assertEquals(4 * pillSodium + drinkSodium, record.sodium.planned, 1e-6)
        assertEquals(
            drink.volumeMl!! * (bikeDrinkUnits * 30.0 / BIKE_MIN + runDrinkUnits * 10.0 / RUN_MIN),
            record.water.estimatedDrink,
            1e-6
        )
    }

    // --- Non-régression ---

    @Test
    fun `BUG-216 - a simple ride with a drink keeps its record, drink estimated over the actual duration`() {
        val entity = LiveFixtures.plannedEntity(120.0)
        val id = runBlocking {
            sessions.create(
                entity,
                listOf(PlannedItem(drink, 2.0), PlannedItem(salt, 1.0)),
                listOf(PlannedIntake(1, LiveFixtures.intake(0, 60, label = "Pastille", carbs = 0.0, sessionId = 0)))
            )
        }
        start(id)
        advance(60 * min)
        stop()

        val details = runBlocking { sessions.getDetails(id)!! }
        assertTrue(details.segments.isEmpty())
        val record = recordOf(details, UserProfile())
        // Même résultat que le calcul de la séance simple, piste de la séance entière.
        assertEquals(HistoryModel.recordOf(details, LiveReminders.hydrationOf(details, UserProfile())), record)
        assertEquals(drink.carbsG * 2.0, record.carbs.planned, 1e-6)
        assertEquals(drink.carbsG * 2.0 * 0.5, record.carbs.estimatedDrink, 1e-6)
        assertEquals(drink.volumeMl!! * 2.0 * 0.5, record.water.estimatedDrink, 1e-6)
    }

    @Test
    fun `BUG-216 - a swimming session alone keeps the planned only, without a drink track`() {
        val entity = LiveFixtures.plannedEntity(60.0).copy(sport = Sport.SWIMMING, status = SessionStatus.DONE)
        val id = runBlocking { sessions.create(entity, listOf(PlannedItem(drink, 1.0))) }

        val details = runBlocking { sessions.getDetails(id)!! }
        val record = recordOf(details, UserProfile())
        assertNull(LiveReminders.hydrationOf(details, UserProfile()))
        assertFalse(record.drinkPlanned)
        assertEquals(0.0, record.water.estimatedDrink, 0.0)
        assertFalse(record.tracksIntakes)
    }
}
