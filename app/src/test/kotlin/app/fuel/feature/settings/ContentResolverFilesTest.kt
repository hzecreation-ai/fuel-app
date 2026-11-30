package app.fuel.feature.settings

import android.net.Uri
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Lecture / écriture d'un document (ticket 017) : BOM UTF-8 retiré (BUG-041), taille bornée, UTF-8 conservé. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ContentResolverFilesTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val files = ContentResolverFiles(RuntimeEnvironment.getApplication().contentResolver)

    private fun file(bytes: ByteArray): Uri = Uri.fromFile(tmp.newFile().apply { writeBytes(bytes) })

    @Test
    fun `a leading UTF-8 BOM is removed (BUG-041)`() {
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        val text = """{"format":"app.fuel.backup","nom":"Gel « été »"}"""
        assertEquals(text, runBlocking { files.read(file(bom + text.toByteArray()), 1_000) })
        assertEquals(text, runBlocking { files.read(file(text.toByteArray()), 1_000) })
    }

    @Test
    fun `a file larger than the limit is not read`() {
        assertNull(runBlocking { files.read(file(ByteArray(2_000) { 'a'.code.toByte() }), 1_000) })
    }

    @Test
    fun `writing replaces a longer existing content`() {
        val target = tmp.newFile().apply { writeText("x".repeat(500)) }
        runBlocking { files.write(Uri.fromFile(target), "{\"é\":1}") }
        assertEquals("{\"é\":1}", File(target.path).readText())
    }
}
