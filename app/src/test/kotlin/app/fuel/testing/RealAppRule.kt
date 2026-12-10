package app.fuel.testing

import android.app.Activity
import android.app.Application
import android.os.Bundle
import androidx.lifecycle.ViewModel
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import app.fuel.AppContainer
import app.fuel.FuelApplication
import java.util.Collections
import java.util.IdentityHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.job
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.MultipleFailureException
import org.junit.runners.model.Statement
import org.robolectric.RuntimeEnvironment

/**
 * Règle commune des tests qui composent l'**appli réelle** (`MainScaffold()`, `FuelApp()`, `FuelRoot(…)`, un graphe
 * de `navigation/`) : BUG-197, ADR 012. À poser en `@get:Rule(order = 0)`, **autour** de la règle Compose
 * (`order = 1`).
 *
 * Une coroutine de l'appli qui finit après le test (ViewModel annulé à la destruction de l'activité mais réveillé
 * depuis Room ou `Dispatchers.Default`, travail de `appScope`) lit `Dispatchers.Main` pendant le `setMain` / `resetMain`
 * d'un autre test : « Dispatchers.Main is used concurrently with setting it ». La règle attend donc la fin de tout ce
 * travail **avant** de rendre la main :
 * - avant le test : `setMain(mainDispatcher)` s'il est donné (remplace `MainDispatcherRule`), crochet
 *   `AppContainer.onViewModelCreated` sur le conteneur de **ce** test (chaque ViewModel de `screenViewModelFactory` est
 *   noté), suivi des activités ;
 * - après le test (donc après le démontage de la règle Compose) : contrôle que toutes les activités sont détruites
 *   (sinon la règle est mal placée), annulation puis attente (≤ 5 s, `ViewModelTracker`) des ViewModels notés et des
 *   coroutines de `appScope`, fermetures demandées par [closeAfterStop], crochet retiré, `resetMain` **en dernier**.
 * Les erreurs du test et de l'arrêt sont toutes remontées ; `resetMain` est toujours appelé.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RealAppRule(private val mainDispatcher: TestDispatcher? = null) : TestRule {
    private val tracker = ViewModelTracker()
    private val closeables = mutableListOf<() -> Unit>()

    /** ViewModel créé à la main par le test (hors fabrique de l'appli) : arrêté avec ceux de l'appli. */
    fun <T : ViewModel> track(viewModel: T): T = tracker.track(viewModel)

    /** Ressource du test (base en mémoire…) à fermer **après** l'arrêt des ViewModels qui la lisent. */
    fun closeAfterStop(close: () -> Unit) {
        closeables += close
    }

    override fun apply(base: Statement, description: Description): Statement = object : Statement() {
        override fun evaluate() {
            mainDispatcher?.let { Dispatchers.setMain(it) }
            val errors = mutableListOf<Throwable>()
            val activities = LiveActivities()
            var application: Application? = null
            var container: AppContainer? = null
            try {
                val app = RuntimeEnvironment.getApplication() as FuelApplication
                application = app
                container = app.container
                app.container.onViewModelCreated = { tracker.track(it) }
                app.registerActivityLifecycleCallbacks(activities)
                base.evaluate()
            } catch (e: Throwable) {
                errors += e
            }
            collect(errors) { activities.assertAllDestroyed(application) }
            collect(errors) {
                tracker.stopAll(container?.appScope?.coroutineContext?.job?.children?.toList().orEmpty())
            }
            closeables.forEach { close -> collect(errors) { close() } }
            closeables.clear()
            collect(errors) {
                container?.onViewModelCreated = {}
                application?.unregisterActivityLifecycleCallbacks(activities)
            }
            if (mainDispatcher != null) collect(errors) { Dispatchers.resetMain() }
            MultipleFailureException.assertEmpty(errors)
        }
    }

    private inline fun collect(errors: MutableList<Throwable>, block: () -> Unit) {
        try {
            block()
        } catch (e: Throwable) {
            errors += e
        }
    }

    /** Activités créées pendant le test et pas encore détruites (contrôle de l'ordre des règles). */
    private class LiveActivities : Application.ActivityLifecycleCallbacks {
        private val alive = Collections.synchronizedSet(Collections.newSetFromMap(IdentityHashMap<Activity, Boolean>()))

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
            alive += activity
        }

        override fun onActivityDestroyed(activity: Activity) {
            alive -= activity
        }

        override fun onActivityStarted(activity: Activity) = Unit

        override fun onActivityResumed(activity: Activity) = Unit

        override fun onActivityPaused(activity: Activity) = Unit

        override fun onActivityStopped(activity: Activity) = Unit

        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

        /**
         * Activités créées pendant le test (rappels) et, pour une règle posée **dans** la règle Compose (activité créée
         * avant les rappels), celles de l'application de ce test que le moniteur d'androidx.test voit encore vivantes.
         */
        fun assertAllDestroyed(application: Application?) {
            val monitored = runCatching {
                val monitor = ActivityLifecycleMonitorRegistry.getInstance()
                Stage.entries.filter { it != Stage.DESTROYED }.flatMap { monitor.getActivitiesInStage(it) }
                    .filter { it.application === application }
            }.getOrDefault(emptyList())
            val names = (synchronized(alive) { alive.toList() } + monitored).distinct().map { it::class.simpleName }
            if (names.isNotEmpty()) {
                throw AssertionError(
                    "$ORDER_MESSAGE ; activité(s) encore vivante(s) à l'arrêt : ${names.joinToString()}"
                )
            }
        }
    }

    companion object {
        /** Début du message d'échec du contrôle d'ordre (testé par `RealAppRuleTest`). */
        const val ORDER_MESSAGE = "RealAppRule doit englober la règle Compose (order plus petit)"
    }
}
