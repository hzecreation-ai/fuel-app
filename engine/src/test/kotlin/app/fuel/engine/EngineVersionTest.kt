package app.fuel.engine

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

// Test exemple du squelette (ticket 001) : vérifie que JUnit 5 tourne sur :engine. Ticket 089 : `EngineInfo` supprimé,
// la version se lit dans `ENGINE_VERSION`.
class EngineVersionTest {
    @Test
    fun `engine version is positive`() {
        assertTrue(ENGINE_VERSION >= 1)
    }
}
