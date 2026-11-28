package app.fuel.engine

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

// Test exemple du squelette (ticket 001) : vérifie que JUnit 5 tourne sur :engine.
class EngineInfoTest {
    @Test
    fun `engine version is positive`() {
        assertTrue(EngineInfo.VERSION >= 1)
    }
}
