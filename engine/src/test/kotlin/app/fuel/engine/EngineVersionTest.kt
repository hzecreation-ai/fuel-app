package app.fuel.engine

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

// Test exemple du squelette (ticket 001) : vérifie que JUnit 5 tourne sur :engine. Ticket 089 : `EngineInfo` supprimé,
// la version se lit dans `ENGINE_VERSION`.
class EngineVersionTest {
    @Test
    fun `engine version is positive`() {
        assertTrue(ENGINE_VERSION >= 1)
    }

    /**
     * Ticket 084-c (CA6) : règles de la natation, version 8 ; ticket 119 (CA10) : plafond par prise en natation, version 9.
     * Changer de version exige un nouveau corpus figé.
     */
    @Test
    fun `engine version is 9, the per-intake cap in swimming`() {
        assertEquals(9, ENGINE_VERSION)
    }
}
