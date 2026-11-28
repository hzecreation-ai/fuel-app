package app.fuel.feature.settings

import app.fuel.data.secrets.AndroidKeystoreAeadProvider
import app.fuel.data.secrets.SECRET_STORE_NAME
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/**
 * QA du ticket 018 (ADR 002) : les règles de sauvegarde excluent **les fichiers réellement écrits** par le coffre
 * (noms tirés des constantes du code, pas recopiés), pour le cloud, le transfert d'appareil et Android 9-11.
 */
class SecretBackupRulesQaTest {
    private val dataStoreFile = "datastore/$SECRET_STORE_NAME.preferences_pb"
    private val keysetFile = "${AndroidKeystoreAeadProvider.KEYSET_PREFS}.xml"

    private fun excludes(file: String, section: String?): Set<Pair<String, String>> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/xml/$file"))
        val root = section?.let { doc.getElementsByTagName(it).item(0) as Element } ?: doc.documentElement
        val nodes = root.getElementsByTagName("exclude")
        return (0 until nodes.length).map { nodes.item(it) as Element }
            .map { it.getAttribute("domain") to it.getAttribute("path") }
            .toSet()
    }

    private fun assertSecretsExcluded(rules: Set<Pair<String, String>>, where: String) {
        assertTrue("$where : $dataStoreFile non exclu ($rules)", ("file" to dataStoreFile) in rules)
        assertTrue("$where : $keysetFile non exclu ($rules)", ("sharedpref" to keysetFile) in rules)
    }

    @Test
    fun `secret files are excluded from cloud backup, device transfer and legacy backup`() {
        assertSecretsExcluded(excludes("data_extraction_rules.xml", "cloud-backup"), "cloud-backup")
        assertSecretsExcluded(excludes("data_extraction_rules.xml", "device-transfer"), "device-transfer")
        assertSecretsExcluded(excludes("backup_rules.xml", null), "full-backup-content")
    }

    @Test
    fun `manifest points to both rule files`() {
        val manifest = File("src/main/AndroidManifest.xml").readText()

        assertTrue(manifest.contains("android:dataExtractionRules=\"@xml/data_extraction_rules\""))
        assertTrue(manifest.contains("android:fullBackupContent=\"@xml/backup_rules\""))
    }
}
