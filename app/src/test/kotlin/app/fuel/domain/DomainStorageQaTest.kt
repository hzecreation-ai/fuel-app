package app.fuel.domain

import app.fuel.data.model.IntensityMode
import app.fuel.data.model.PersistenceJson
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.WeatherSource
import app.fuel.engine.Sport
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.descriptors.PolymorphicKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * QA ticket 094 : les classes `@Serializable` passées de `feature/` à `domain/` écrivent et relisent le même JSON
 * (Room `inputsJson`, `calcDetailsJson`, état sauvegardé des écrans). Le nom du package n'entre dans le JSON que pour
 * une classe polymorphe : on vérifie qu'aucune ne l'est, puis un JSON écrit avant le déplacement est relu et réécrit
 * à l'identique.
 */
class DomainStorageQaTest {
    private val movedSerializers: List<KSerializer<*>> = listOf(
        SessionRequest.serializer(),
        SessionForm.serializer(),
        ForecastWindow.serializer(),
        SessionOriginInfo.serializer(),
        StepSnapshot.serializer(),
        CalcDetailsSnapshot.serializer(),
        SavedSessionRecord.serializer(),
        ListSerializer(PlanItem.serializer())
    )

    @Test
    fun `no moved class is serialized polymorphically or contextually`() {
        val offenders = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        fun walk(descriptor: SerialDescriptor) {
            if (!seen.add(descriptor.serialName)) return
            if (descriptor.kind is PolymorphicKind || descriptor.kind == SerialKind.CONTEXTUAL) {
                offenders += descriptor.serialName
            }
            for (i in 0 until descriptor.elementsCount) walk(descriptor.getElementDescriptor(i))
        }
        movedSerializers.forEach { walk(it.descriptor) }

        assertEquals(emptyList<String>(), offenders)
    }

    /** `SavedSessionRecord` (état sauvegardé de Nouvelle séance) et son `SessionRequest` (`inputsJson`), écrits au 093. */
    private val recordWrittenBefore094 =
        """{"id":7,"request":{"sport":"CYCLING","intensityMode":"IF","durationMinutes":120.0,"ftpWatts":250.0,""" +
            """"intensityFactor":0.75,"averagePowerWatts":null,"variabilityIndex":null,"rpe":null,"level":null,""" +
            """"distanceKm":null,"elevationGainM":null,"temperatureCelsius":null,"relativeHumidityPercent":null,""" +
            """"sweatProfile":null,"bodyMassKg":null,"plannedWorkJoules":null,"formatVersion":1,""" +
            """"peakTemperatureCelsius":null,"peakRelativeHumidityPercent":null,"blocksAveragePowerWatts":null,""" +
            """"trainedGut":false},"startAtMillis":1700000000000}"""

    @Test
    fun `saved record and session inputs written before the move are read and rewritten identically`() {
        val record = PersistenceJson.decodeFromString(SavedSessionRecord.serializer(), recordWrittenBefore094)

        assertEquals(7L, record.id)
        assertEquals(Sport.CYCLING, record.request.sport)
        assertEquals(IntensityMode.IF, record.request.intensityMode)
        assertEquals(0.75, record.request.intensityFactor!!, 0.0)
        assertEquals(
            recordWrittenBefore094,
            PersistenceJson.encodeToString(SavedSessionRecord.serializer(), record)
        )
    }

    @Test
    fun `stored calculation, form and plan round trip without package names`() {
        val request = SessionRequest(
            sport = Sport.TRAIL,
            intensityMode = IntensityMode.RPE,
            rpe = 6,
            durationMinutes = 180.0,
            distanceKm = 30.0,
            elevationGainM = 1500.0
        )
        val outcome = SessionCalculator().calculate(request)
        assertTrue(outcome is SessionOutcome.Success)
        val calculation = (outcome as SessionOutcome.Success).calculation
        val entity = calculation.toSessionEntity(
            plannedStartAt = 1_700_000_000_000,
            weatherSource = WeatherSource.MANUAL
        )
        val form = SessionForm(sport = Sport.RUNNING, startTimeText = "07:30", durationHoursText = "1")
        val plan = listOf(
            PlanItem("p3", 3, ProductSnapshot("Gel", ProductType.GEL, carbsG = 25.0, sodiumMg = 50.0), 2.0),
            PlanItem("p4", 4, ProductSnapshot("Boisson", ProductType.DRINK, carbsG = 40.0, volumeMl = 500.0), 1.5)
        )

        val texts = listOf(
            entity.inputsJson,
            entity.calcDetailsJson,
            PersistenceJson.encodeToString(SessionForm.serializer(), form),
            PersistenceJson.encodeToString(ListSerializer(PlanItem.serializer()), plan)
        )
        texts.forEach { assertFalse(it, it.contains("app.fuel")) }

        assertEquals(request, PersistenceJson.decodeFromString(SessionRequest.serializer(), entity.inputsJson))
        assertEquals(
            CalcDetailsSnapshot.of(calculation),
            PersistenceJson.decodeFromString(CalcDetailsSnapshot.serializer(), entity.calcDetailsJson)
        )
        assertEquals(form, PersistenceJson.decodeFromString(SessionForm.serializer(), texts[2]))
        assertEquals(plan, PersistenceJson.decodeFromString(ListSerializer(PlanItem.serializer()), texts[3]))
    }
}
