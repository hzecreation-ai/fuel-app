package app.fuel.testing

import app.fuel.AppContainer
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

    /** Horloge arrêtée à midi du jour [day] dans [zone] (écrans réglés sur un jour donné, ticket 100). */
    fun noonOf(day: LocalDate, zone: ZoneId = PARIS): Clock = fixed(day.atTime(12, 0).atZone(zone).toInstant(), zone)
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
 * Donne [clock] à l'appli complète avant le premier écran : horloge commune (`AppContainer.clock`, ticket 100), que
 * le conteneur passe à tous les écrans, dépôts et services. Renvoie [clock].
 */
fun AppContainer.useClock(clock: Clock = TestClocks.fixed()): Clock {
    replaceLazy("clock", clock)
    return clock
}
