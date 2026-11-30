package app.fuel.data.backup

import app.fuel.data.TestData
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.dao.DatabaseContent
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.IntakePortion
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Stock
import app.fuel.data.model.UserProfile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ticket 049 (CA5) : stock, seuil et parts des prises dans l'export ; anciens fichiers toujours importables. */
class StockBackupTest {
    private val schema = FuelDatabase.SCHEMA_VERSION
    private val gel = ProductEntity(
        id = 10,
        name = "Gel citron",
        type = ProductType.GEL,
        carbsG = 25.0,
        stock = 7.5,
        stockAlertThreshold = 3.0
    )
    private val taken = listOf(IntakePortion(10, 2.0, deducted = 2.0))

    private fun content(portions: List<IntakePortion> = taken, status: IntakeStatus = IntakeStatus.TAKEN) =
        DatabaseContent(
            products = listOf(gel),
            sessions = listOf(TestData.session().copy(id = 3, status = SessionStatus.DONE, startedAt = 1_000_000L)),
            intakes = listOf(
                TestData.intake(offsetSec = 1200, carbsG = 50.0, status = status)
                    .copy(id = 20, sessionId = 3, portionsJson = Stock.encode(portions))
            )
        )

    private fun encode(c: DatabaseContent = content()) = BackupCodec.encode(UserProfile(), c, schema, 1_234L)

    private fun decode(text: String): BackupCheck = BackupCodec.decode(text, schema)

    private fun valid(text: String): DatabaseContent {
        val check = decode(text)
        assertTrue("fichier refusé : $check", check is BackupCheck.Valid)
        return (check as BackupCheck.Valid).backup.content
    }

    /** Modifie le premier produit et la première prise du fichier. */
    private fun edit(
        text: String,
        product: (MutableMap<String, JsonElement>) -> Unit = {},
        intake: (MutableMap<String, JsonElement>) -> Unit = {}
    ): String {
        val root = Json.parseToJsonElement(text).jsonObject
        val p = root.getValue("products").jsonArray[0].jsonObject.toMutableMap().also(product)
        val session = root.getValue("sessions").jsonArray[0].jsonObject
        val i = session.getValue("intakes").jsonArray[0].jsonObject.toMutableMap().also(intake)
        val newSession = JsonObject(session + ("intakes" to JsonArray(listOf(JsonObject(i)))))
        return JsonObject(
            root + ("products" to JsonArray(listOf(JsonObject(p)))) + ("sessions" to JsonArray(listOf(newSession)))
        ).toString()
    }

    @Test
    fun `stock, threshold and intake portions are exported and imported as they are`() {
        val text = encode()
        assertTrue(text.contains("\"stock\": 7.5"))
        assertTrue(text.contains("\"stockAlertThreshold\": 3.0"))
        assertTrue(text.contains("\"deducted\": 2.0"))
        assertEquals(content(), valid(text))
    }

    @Test
    fun `an older file without stock nor portions is still imported, with no stock tracked`() {
        val old = edit(
            encode(),
            product = {
                it.remove("stock")
                it.remove("stockAlertThreshold")
            },
            intake = { it.remove("portions") }
        )
        val imported = valid(old)
        assertNull(imported.products.single().stock)
        assertNull(imported.products.single().stockAlertThreshold)
        assertNull(imported.intakes.single().portionsJson)
    }

    @Test
    fun `a negative stock or threshold, or a stock on a generic product, is refused`() {
        assertEquals(invalid, decode(edit(encode(), product = { it["stock"] = JsonPrimitive(-1.0) })))
        assertEquals(invalid, decode(edit(encode(), product = { it["stockAlertThreshold"] = JsonPrimitive(-2) })))
        val generic = edit(encode(), product = {
            it["isBuiltIn"] = JsonPrimitive(true)
            it["builtInKey"] = JsonPrimitive("generic_gel_25g")
        })
        assertEquals(invalid, decode(generic))
    }

    @Test
    fun `portions must name a product of the file and stay plausible`() {
        val unknown = listOf(IntakePortion(99, 1.0))
        assertEquals(invalid, decode(encode(content(portions = unknown))))
        val tooMuch = listOf(IntakePortion(10, 1.0, deducted = 2.0))
        assertEquals(invalid, decode(encode(content(portions = tooMuch))))
    }

    @Test
    fun `an intake not taken never keeps a deduction on import`() {
        val text = encode(content(status = IntakeStatus.SKIPPED))
        val portions = Stock.decode(valid(text).intakes.single().portionsJson)
        assertEquals(listOf(IntakePortion(10, 2.0, deducted = null)), portions)
    }

    @Test
    fun `stock and threshold above 10 000 are capped on import`() {
        val big = edit(encode(), product = {
            it["stock"] = JsonPrimitive(50_000.0)
            it["stockAlertThreshold"] = JsonPrimitive(20_000.0)
        })
        val product = valid(big).products.single()
        assertEquals(Stock.MAX, product.stock!!, 0.0)
        assertEquals(Stock.MAX, product.stockAlertThreshold!!, 0.0)
    }

    @Test
    fun `a stock on a drink is ignored on import, the file is still accepted (owner decision)`() {
        val drinkFile = edit(encode(), product = {
            it["type"] = JsonPrimitive("DRINK")
            it["volumeMl"] = JsonPrimitive(500.0)
            it["stock"] = JsonPrimitive(-3.0)
        })
        val drink = valid(drinkFile).products.single()
        assertEquals(ProductType.DRINK, drink.type)
        assertNull(drink.stock)
        assertNull(drink.stockAlertThreshold)
    }

    private companion object {
        val invalid = BackupCheck.Invalid(BackupError.INVALID)
    }
}
