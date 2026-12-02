package app.fuel.data.backup

import app.fuel.data.db.FuelDatabase
import app.fuel.data.model.UserProfile
import app.fuel.engine.SweatProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** QA ticket 086 (CA3) : un **vrai** export du ticket 017 (profil « Fort ») se relit avec le même profil de sudation. */
class SweatProfileBackupQaTest {
    private val format1: String =
        requireNotNull(javaClass.classLoader?.getResource("backup/export-format1-ticket017.json")).readText()

    @Test
    fun `real 017 export keeps its HEAVY sweat profile`() {
        assertTrue(format1.contains("\"sweatProfile\": \"HEAVY\""))
        val check = BackupCodec.decode(format1, FuelDatabase.SCHEMA_VERSION)
        assertTrue("fichier refusé : $check", check is BackupCheck.Valid)
        val restored = (check as BackupCheck.Valid).backup.profile.applyTo(UserProfile())
        assertEquals(SweatProfile.HEAVY, restored.sweatProfile)
    }
}
