package app.fuel.testing

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import app.fuel.FuelApplication
import app.fuel.navigation.screenViewModelFactory
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Témoins déterministes de BUG-197 (avis de l'architecte, § 5) : une coroutine de l'appli encore active à la fin du
 * test (ViewModel annulé ou travail de `appScope`, bloqué hors du fil principal) reprend sur `Dispatchers.Main`
 * **après** le `resetMain` sans [RealAppRule] (contre-épreuve), **avant** avec elle.
 *
 * Le témoin est bloqué dans un `withContext(NonCancellable + Dispatchers.Default)` sur un verrou ouvert par un fil
 * séparé, qui attend la dernière ligne du corps du test : la coroutine est **forcément encore active** quand le corps
 * se termine, sans aucune attente en temps réel. Les règles sont exécutées à la main (`apply(…).evaluate()`).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RealAppRuleTest {
    private val app get() = RuntimeEnvironment.getApplication() as FuelApplication
    private val mainThread: Thread = Looper.getMainLooper().thread
    private val description = Description.createTestDescription(RealAppRuleTest::class.java, "témoin")

    /** ViewModel témoin : bloqué hors du fil principal sur [gate], puis note le fil de sa reprise sur `Main`. */
    class WitnessViewModel(gate: CompletableDeferred<Unit>) : ViewModel() {
        @Volatile
        var resumedOn: Thread? = null

        val job: Job = viewModelScope.launch {
            try {
                withContext(NonCancellable + Dispatchers.Default) { gate.await() }
            } finally {
                // Reprise sur Dispatchers.Main(.immediate) de viewModelScope, même annulée.
                resumedOn = Thread.currentThread()
            }
        }
    }

    /**
     * Témoin de `appScope` : bloqué, puis repasse par `Dispatchers.Main` (nettoyage), même annulé. Lancé sans attente
     * (`UNDISPATCHED`) : il est déjà bloqué quand le corps du test se termine (sinon annulé avant d'avoir démarré).
     */
    private class AppScopeWitness(scope: CoroutineScope, gate: CompletableDeferred<Unit>) {
        @Volatile
        var resumedOn: Thread? = null

        val job: Job = scope.launch(CoroutineName("témoin"), start = CoroutineStart.UNDISPATCHED) {
            try {
                withContext(NonCancellable) { gate.await() }
            } finally {
                withContext(NonCancellable + Dispatchers.Main) { resumedOn = Thread.currentThread() }
            }
        }
    }

    /** Témoin créé par la fabrique de production, rangé dans un `ViewModelStore` vidé à la fin du corps. */
    private fun createWitness(gate: CompletableDeferred<Unit>): WitnessViewModel {
        val store = ViewModelStore()
        val witness = ViewModelProvider(store, screenViewModelFactory(app.container) { WitnessViewModel(gate) })[
            WitnessViewModel::class.java
        ]
        store.clear()
        return witness
    }

    private fun statement(block: () -> Unit) = object : Statement() {
        override fun evaluate() = block()
    }

    /**
     * Exécute [body] sous [rule] ; [gate] est ouvert par un fil séparé dès que la dernière ligne du corps est passée
     * (au plus près de la sortie du test). Rend le fil d'ouverture, à joindre.
     */
    private fun runWithGate(rule: TestRule, gate: CompletableDeferred<Unit>, body: () -> Unit) {
        val bodyDone = CountDownLatch(1)
        val opener = thread(name = "ouvreur du témoin") {
            bodyDone.await()
            gate.complete(Unit)
        }
        try {
            rule.apply(
                statement {
                    try {
                        body()
                    } finally {
                        bodyDone.countDown()
                    }
                },
                description
            ).evaluate()
        } finally {
            bodyDone.countDown()
            opener.join()
        }
    }

    /** Vrai si `Dispatchers.Main` est le vrai fil principal (faux `Main` non confiné retiré). */
    private fun mainIsReset(): Boolean = Dispatchers.Main.isDispatchNeeded(EmptyCoroutineContext)

    private fun assertOnlyCancelled(job: Job) {
        assertTrue("témoin terminé", job.isCompleted)
        // Sur une tâche terminée, le gestionnaire est appelé tout de suite avec sa cause (null : fin normale).
        var cause: Throwable? = null
        job.invokeOnCompletion { cause = it }
        val causes = generateSequence(cause) { it.cause }.toList()
        assertTrue("échec du témoin : $causes", causes.all { it is CancellationException })
    }

    // Cas 1 : contre-épreuve, état d'avant BUG-197 (MainDispatcherRule seule).
    @Test
    fun `without RealAppRule a cleared ViewModel is still active after resetMain`() {
        val gate = CompletableDeferred<Unit>()
        lateinit var witness: WitnessViewModel

        MainDispatcherRule().apply(statement { witness = createWitness(gate) }, description).evaluate()

        // Annulé par store.clear() (donc plus « isActive »), mais pas terminé : il reprendra après resetMain.
        assertFalse("la fuite est reproduite : témoin encore en cours après resetMain", witness.job.isCompleted)
        assertEquals(null, witness.resumedOn)
        gate.complete(Unit)
        awaitCondition("témoin terminé après ouverture") { witness.job.isCompleted }
    }

    // Cas 2 : avec RealAppRule(faux Main), la reprise a lieu avant resetMain.
    @Test
    fun `RealAppRule waits for a cleared ViewModel before resetMain`() {
        val gate = CompletableDeferred<Unit>()
        lateinit var witness: WitnessViewModel

        runWithGate(RealAppRule(UnconfinedTestDispatcher()), gate) { witness = createWitness(gate) }

        assertOnlyCancelled(witness.job)
        // Repris par le faux Main non confiné (sur le fil qui a ouvert le verrou), donc avant resetMain.
        val resumedOn = witness.resumedOn
        assertTrue("reprise notée", resumedOn != null)
        assertNotSame(mainThread, resumedOn)
        assertTrue(mainIsReset())
    }

    // Cas 3 : même paire avec une coroutine de appScope.
    @Test
    fun `without RealAppRule an appScope coroutine is still active after resetMain`() {
        val gate = CompletableDeferred<Unit>()
        lateinit var witness: AppScopeWitness

        MainDispatcherRule().apply(
            statement { witness = AppScopeWitness(app.container.appScope, gate) },
            description
        ).evaluate()

        assertTrue(
            "la fuite est reproduite : coroutine de appScope encore active après resetMain",
            witness.job.isActive
        )
        gate.complete(Unit)
        awaitCondition("témoin terminé après ouverture") { witness.job.isCompleted }
    }

    @Test
    fun `RealAppRule waits for appScope coroutines before resetMain`() {
        val gate = CompletableDeferred<Unit>()
        lateinit var witness: AppScopeWitness

        runWithGate(RealAppRule(UnconfinedTestDispatcher()), gate) {
            witness = AppScopeWitness(app.container.appScope, gate)
        }

        assertOnlyCancelled(witness.job)
        val resumedOn = witness.resumedOn
        assertTrue("reprise notée", resumedOn != null)
        assertNotSame(mainThread, resumedOn)
        assertTrue(mainIsReset())
    }

    // Cas 4 : sans faux Main, la reprise passe par le looper principal de Robolectric, que l'attente fait tourner.
    @Test
    fun `without a test Main dispatcher the wait runs the main looper`() {
        val gate = CompletableDeferred<Unit>()
        lateinit var witness: WitnessViewModel

        runWithGate(RealAppRule(), gate) { witness = createWitness(gate) }

        assertOnlyCancelled(witness.job)
        assertSame(mainThread, witness.resumedOn)
    }

    // Cas 5 : règle posée dans la règle Compose (activité encore vivante à l'arrêt) ⇒ échec explicite.
    @Test
    fun `RealAppRule inside the compose rule fails with a clear message`() {
        val composeRule = createAndroidComposeRule<ComponentActivity>()
        val inner = RealAppRule().apply(statement { composeRule.setContent {} }, description)

        val error = runCatching { composeRule.apply(inner, description).evaluate() }.exceptionOrNull()

        assertTrue("échec attendu, obtenu : $error", error?.message.orEmpty().contains(RealAppRule.ORDER_MESSAGE))
    }

    // Cas 6 : un témoin qui ne s'arrête jamais ⇒ échec dans le délai, classe nommée, resetMain quand même appelé.
    @Test
    fun `a coroutine that never stops fails within the timeout and Main is still reset`() {
        val gate = CompletableDeferred<Unit>()
        lateinit var witness: WitnessViewModel
        val dispatcher: TestDispatcher = UnconfinedTestDispatcher()
        val start = System.nanoTime()

        val error = runCatching {
            RealAppRule(dispatcher).apply(statement { witness = createWitness(gate) }, description).evaluate()
        }.exceptionOrNull()
        val elapsedMs = (System.nanoTime() - start) / 1_000_000

        try {
            if (error == null) fail("échec attendu")
            assertTrue("message : ${error?.message}", error?.message.orEmpty().contains("WitnessViewModel"))
            assertTrue("délai de 5 s : $elapsedMs ms", elapsedMs in 5_000L until 15_000L)
            assertTrue("resetMain appelé malgré l'échec", mainIsReset())
        } finally {
            gate.complete(Unit)
            awaitCondition("témoin terminé après ouverture") { witness.job.isCompleted }
        }
    }

    // Cas 7 : charge, le cas 2 enchaîné 200 fois dans la même JVM (setMain / resetMain à chaque tour).
    @Test
    fun `RealAppRule survives 200 consecutive runs`() {
        val failures = mutableListOf<String>()
        repeat(LOAD_RUNS) { run ->
            val gate = CompletableDeferred<Unit>()
            var witness: WitnessViewModel? = null
            val error = runCatching {
                runWithGate(RealAppRule(UnconfinedTestDispatcher()), gate) { witness = createWitness(gate) }
            }.exceptionOrNull()
            if (error != null) failures += "tour $run : $error"
            witness?.let { w ->
                if (!w.job.isCompleted) failures += "tour $run : témoin encore actif"
                if (w.resumedOn == null) failures += "tour $run : reprise non notée"
                runCatching { assertOnlyCancelled(w.job) }.onFailure { failures += "tour $run : $it" }
            }
        }

        assertEquals(emptyList<String>(), failures)
        assertTrue(mainIsReset())
    }

    private companion object {
        const val LOAD_RUNS = 200
    }
}
