package app.fuel.data.db

import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.Symptom
import app.fuel.engine.WaterVenue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConvertersTest {
    private val converters = Converters()

    @Test
    fun `symptoms round trip, sorted and tolerant to unknown names`() {
        val encoded = converters.symptomsToString(setOf(Symptom.URGENCY, Symptom.BLOATING))
        assertEquals("BLOATING,URGENCY", encoded)
        assertEquals(setOf(Symptom.URGENCY, Symptom.BLOATING), converters.stringToSymptoms(encoded))
        assertEquals(emptySet<Symptom>(), converters.stringToSymptoms(converters.symptomsToString(emptySet())))
        assertEquals(setOf(Symptom.NAUSEA), converters.stringToSymptoms("NAUSEA,FUTURE_SYMPTOM"))
    }

    @Test
    fun `water venue round trip by name, tolerant to unknown names (ticket 084-d)`() {
        for (venue in WaterVenue.entries) {
            assertEquals(venue.name, converters.waterVenueToString(venue))
            assertEquals(venue, converters.stringToWaterVenue(venue.name))
        }
        assertNull(converters.waterVenueToString(null))
        assertNull(converters.stringToWaterVenue(null))
        assertNull(converters.stringToWaterVenue("LAKE_FROM_THE_FUTURE"))
        assertNull(converters.stringToWaterVenue("pool"))
    }

    @Test
    fun `product snapshot round trip and ignores unknown fields`() {
        val snapshot = ProductSnapshot("Gel", ProductType.GEL, carbsG = 25.0, caffeineMg = 75.0)
        assertEquals(snapshot, ProductSnapshot.fromJson(snapshot.toJson()))

        val newer = """{"name":"Barre","type":"BAR","carbsG":40.0,"formatVersion":2,"fiberG":3.0}"""
        assertEquals(
            ProductSnapshot("Barre", ProductType.BAR, carbsG = 40.0, formatVersion = 2),
            ProductSnapshot.fromJson(newer)
        )
    }

    @Test
    fun `snapshot JSON always writes its format version and default values`() {
        val json = ProductSnapshot("Gel", ProductType.GEL, carbsG = 25.0).toJson()

        assertTrue(json, json.contains("\"formatVersion\":1"))
        assertTrue(json, json.contains("\"sodiumMg\":null"))
    }
}
