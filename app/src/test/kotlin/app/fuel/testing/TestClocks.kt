package app.fuel.testing

import app.fuel.AppContainer
import app.fuel.feature.session.SessionPrecalculator
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Horloges des tests (ticket 090, BUG-079) : un test ne lit pas l'heure réelle, il fixe la sienne et la passe aux
 * composants (ViewModels, dépôts, `AppContainer.clock`). Garde-fou : `TestClockGuardTest`.
 */
object TestClocks {
    /** Fuseau des utilisateurs : heure d'été et d'hiver. */
    val PARIS: ZoneId = ZoneId.of("Europe/Paris")

    /** Mercredi 25/11/2026, 12:00 à Paris : loin de minuit et de tout changement d'heure. */
    val NOON_PARIS: Instant = Instant.parse("2026-11-25T11:00:00Z")

    /** Horloge arrêtée à [instant] (par défaut [NOON_PARIS]) dans [zone]. */
    fun fixed(instant: Instant = NOON_PARIS, zone: ZoneId = PARIS): Clock = Clock.fixed(instant, zone)

    /**
     * Horloge arrêtée à **midi du jour réel**, dans le fuseau de l'appareil : pour les parcours de l'appli complète
     * (`MainScaffold`), où quelques écrans lisent encore l'horloge système (historique, nouvelle séance, rappels) et
     * doivent voir le même jour. L'heure est fixée à midi : une séance placée à quelques heures près reste le même
     * jour, quelle que soit l'heure du test (avant : échec vers minuit). Seule lecture de la date réelle permise dans
     * les tests (exception justifiée du garde-fou).
     */
    fun noonToday(zone: ZoneId = ZoneId.systemDefault()): Clock =
        Clock.fixed(LocalDate.now(zone).atTime(12, 0).atZone(zone).toInstant(), zone)
}

/**
 * Remplace une dépendance `by lazy` de l'[AppContainer] (par ex. `clock`, `sessionPrecalculator`) avant son premier
 * usage. Le conteneur n'offre pas de point d'injection (DI manuelle, ADR 001) : on passe par la réflexion.
 */
fun AppContainer.replaceLazy(name: String, value: Any) = setLazyDelegate(name, lazyOf(value))

private fun AppContainer.setLazyDelegate(name: String, value: Lazy<Any>) {
    val field = AppContainer::class.java.getDeclaredField("$name\$delegate")
    field.isAccessible = true
    field.set(this, value)
}

/**
 * Donne [clock] à l'appli complète avant le premier écran : horloge de l'accueil (`clock`) et du pré-calcul des
 * séances (`sessionPrecalculator`, mêmes services météo et position que l'appli). Renvoie [clock].
 */
fun AppContainer.useClock(clock: Clock = TestClocks.noonToday()): Clock {
    replaceLazy("clock", clock)
    setLazyDelegate(
        "sessionPrecalculator",
        lazy {
            SessionPrecalculator(weatherProvider, locationProvider, clock = clock)
        }
    )
    return clock
}
