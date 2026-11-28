package app.fuel.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** Position ponctuelle, utilisée pour un seul appel météo puis oubliée (HYD-2 CA3, ENF-3). */
data class Coordinates(val latitude: Double, val longitude: Double)

/** Position **approximative** de l'appareil, à la demande (ticket 011). */
interface CoarseLocationProvider {
    /** `true` si `ACCESS_COARSE_LOCATION` est accordée. */
    fun hasPermission(): Boolean

    /** Position actuelle approximative ; `null` si refusée, localisation désactivée ou indisponible à temps. */
    suspend fun current(): Coordinates?
}

/**
 * Implémentation avec le `LocationManager` de la plateforme (pas de Google Play Services) : une position
 * courante (fournisseur fusionné, réseau, GPS — Android la dégrade à ~2 km avec la seule permission approximative),
 * sinon la dernière position connue de moins d'une heure. Rien n'est conservé ni journalisé.
 */
class AndroidCoarseLocationProvider(context: Context) : CoarseLocationProvider {
    private val appContext = context.applicationContext

    override fun hasPermission(): Boolean = ContextCompat.checkSelfPermission(
        appContext,
        Manifest.permission.ACCESS_COARSE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission") // Vérifiée par hasPermission() ; SecurityException rattrapée.
    override suspend fun current(): Coordinates? {
        if (!hasPermission()) return null
        val manager = appContext.getSystemService(LocationManager::class.java) ?: return null
        if (!LocationManagerCompat.isLocationEnabled(manager)) return null
        val providers = candidateProviders().filter {
            runCatching { manager.isProviderEnabled(it) }.getOrDefault(false)
        }
        // Fournisseurs interrogés en parallèle : le premier qui répond gagne, les autres sont annulés.
        val current = withTimeoutOrNull(TIMEOUT_MS) {
            channelFlow {
                providers.forEach { provider -> launch { currentLocation(manager, provider)?.let { send(it) } } }
            }.firstOrNull()
        }
        if (current != null) return current.toCoordinates()
        // Dernière position connue seulement si récente (< 1 h, horloge monotone : insensible aux changements
        // d'heure) ; une position de la veille peut être dans une autre ville (R3).
        val now = SystemClock.elapsedRealtimeNanos()
        val lastKnown = candidateProviders()
            .mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }
            .filter { now - it.elapsedRealtimeNanos in 0..MAX_LAST_KNOWN_AGE_NANOS }
            .maxByOrNull { it.elapsedRealtimeNanos }
        return lastKnown?.toCoordinates()
    }

    @SuppressLint("MissingPermission")
    private suspend fun currentLocation(manager: LocationManager, provider: String): Location? =
        suspendCancellableCoroutine { continuation ->
            val signal = CancellationSignal()
            continuation.invokeOnCancellation { signal.cancel() }
            try {
                LocationManagerCompat.getCurrentLocation(
                    manager,
                    provider,
                    signal,
                    ContextCompat.getMainExecutor(appContext)
                ) { location -> if (continuation.isActive) continuation.resume(location) }
            } catch (e: SecurityException) {
                // Avant Android 12, le GPS exige la permission précise : fournisseur ignoré.
                if (continuation.isActive) continuation.resume(null)
            } catch (e: IllegalArgumentException) {
                if (continuation.isActive) continuation.resume(null)
            }
        }

    private fun candidateProviders(): List<String> = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
        add(LocationManager.NETWORK_PROVIDER)
        add(LocationManager.GPS_PROVIDER)
        add(LocationManager.PASSIVE_PROVIDER)
    }

    private fun Location.toCoordinates() = Coordinates(latitude, longitude)

    private companion object {
        const val TIMEOUT_MS = 10_000L
        val MAX_LAST_KNOWN_AGE_NANOS: Long = TimeUnit.HOURS.toNanos(1)
    }
}
