package app.fuel.ui.navigation

import app.fuel.reminders.StartResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * BUG-184 : les issues des démarrages restent en attente jusqu'à leur acquittement par la coque. Un événement lu puis
 * abandonné (coque détruite avant de l'avoir traité) n'est donc pas perdu, et un événement acquitté n'est jamais relu.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StartSessionViewModelTest {
    private val scope = TestScope(StandardTestDispatcher())

    private fun viewModel(result: (Long) -> StartResult) = StartSessionViewModel(scope) { result(it) }

    @Test
    fun `an event read but not consumed is still pending for the next shell`() {
        val vm = viewModel { StartResult.Started }
        vm.start(7L, openOnStarted = true)
        scope.advanceUntilIdle()

        // Première coque : lit l'événement puis disparaît sans l'acquitter.
        assertEquals(listOf(StartSessionEvent.OpenLive(7L, otherActive = false)), vm.events.value)
        // Nouvelle coque : le même événement l'attend toujours.
        assertEquals(listOf(StartSessionEvent.OpenLive(7L, otherActive = false)), vm.events.value)
    }

    @Test
    fun `a consumed event is never read again`() {
        val vm = viewModel { StartResult.Started }
        vm.start(7L, openOnStarted = true)
        scope.advanceUntilIdle()

        vm.consume(vm.events.value.first())

        assertEquals(emptyList<StartSessionEvent>(), vm.events.value)
    }

    @Test
    fun `events are kept in order and consumed one occurrence at a time`() {
        val vm = viewModel { if (it == 1L) StartResult.NotStartable else StartResult.OtherActive(9L) }
        vm.start(1L, openOnStarted = true)
        scope.advanceUntilIdle()
        vm.start(1L, openOnStarted = true)
        scope.advanceUntilIdle()
        vm.start(2L, openOnStarted = true)
        scope.advanceUntilIdle()
        val other = StartSessionEvent.OpenLive(9L, otherActive = true)
        assertEquals(listOf(StartSessionEvent.Failed, StartSessionEvent.Failed, other), vm.events.value)

        // Deux échecs identiques : chacun donne son message, un acquittement n'en retire qu'un.
        vm.consume(StartSessionEvent.Failed)
        assertEquals(listOf(StartSessionEvent.Failed, other), vm.events.value)
        vm.consume(StartSessionEvent.Failed)
        vm.consume(other)
        assertEquals(emptyList<StartSessionEvent>(), vm.events.value)
    }

    @Test
    fun `a start that needs no navigation leaves nothing pending`() {
        val vm = viewModel { StartResult.Started }
        vm.start(7L, openOnStarted = false)
        scope.advanceUntilIdle()

        assertEquals(emptyList<StartSessionEvent>(), vm.events.value)
    }
}
