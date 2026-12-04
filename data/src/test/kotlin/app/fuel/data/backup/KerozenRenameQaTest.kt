package app.fuel.data.backup

import app.fuel.data.db.FuelDatabase
import app.fuel.data.prefs.PROFILE_DATASTORE_NAME
import app.fuel.data.secrets.SECRET_STORE_NAME
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * QA ticket 021 (nom « Kerozen », décision D4) : le renommage visible ne touche à aucun identifiant de stockage ni au
 * format d'export. Un export fait par « Fuel » (`app.fuel`) doit s'importer dans « Kerozen » (`com.hze.kerozen`) :
 * c'est le seul chemin de reprise des données entre les deux applicationId (docs/deploiement.md).
 */
class KerozenRenameQaTest {
    @Test
    fun `storage and export identifiers keep their Fuel names`() {
        assertEquals("app.fuel.backup", BACKUP_FORMAT_ID)
        assertEquals("fuel.db", FuelDatabase.NAME)
        assertEquals("profile", PROFILE_DATASTORE_NAME)
        assertEquals("secret_store", SECRET_STORE_NAME)
    }

    @Test
    fun `a real export made by Fuel is accepted by the renamed app`() {
        val fuelExport =
            requireNotNull(javaClass.classLoader?.getResource("backup/export-format1-ticket017.json")).readText()
        assertTrue(fuelExport.contains("\"format\": \"app.fuel.backup\""))
        val check = BackupCodec.decode(fuelExport, FuelDatabase.SCHEMA_VERSION)
        assertTrue("fichier refusé : $check", check is BackupCheck.Valid)
    }
}
