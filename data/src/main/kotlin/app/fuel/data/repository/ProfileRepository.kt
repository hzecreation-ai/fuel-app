package app.fuel.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import app.fuel.data.model.UserProfile
import app.fuel.data.prefs.ProfilePreferences
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen

/**
 * Profil et réglages (PRO-1 CA4 : conservés après redémarrage).
 *
 * Erreurs de lecture : un fichier **corrompu** est remplacé par un profil vide (gestionnaire de corruption du
 * DataStore, cf. `profileCorruptionHandler`) ; une erreur d'E/S **passagère** est retentée indéfiniment avec
 * un délai croissant (plafonné à [MAX_RETRY_DELAY_MS]) : le flux ne se termine jamais silencieusement et
 * n'émet jamais de faux profil vide (qui renverrait l'utilisateur vers l'accueil). Les autres erreurs remontent.
 */
class ProfileRepository(private val dataStore: DataStore<Preferences>) {
    /** Profil courant ; valeurs par défaut si rien n'est encore enregistré. */
    val profile: Flow<UserProfile> = dataStore.data
        .retryWhen { cause, attempt ->
            if (cause !is IOException) return@retryWhen false
            delay(minOf(INITIAL_RETRY_DELAY_MS shl attempt.coerceAtMost(MAX_SHIFT).toInt(), MAX_RETRY_DELAY_MS))
            true
        }
        // Lecture normalisée : une valeur hors bornes déjà stockée (BUG-026) est ramenée au défaut.
        .map { ProfilePreferences.read(it).normalized() }
        .distinctUntilChanged()

    suspend fun current(): UserProfile = profile.first()

    /**
     * Modifie le profil atomiquement. Garantit `sports ⊇ mainSport` (architecture §5.1).
     * Les bornes de saisie sont vérifiées par l'écran (ticket 009) avant l'appel.
     */
    suspend fun update(transform: (UserProfile) -> UserProfile): UserProfile {
        var result = UserProfile()
        dataStore.updateData { prefs ->
            val updated = transform(ProfilePreferences.read(prefs)).normalized()
            result = updated
            prefs.toMutablePreferences().also { ProfilePreferences.write(it, updated) }
        }
        return result
    }

    /** Efface le profil (« Supprimer toutes mes données », ENF-4, ticket 017). */
    suspend fun clear() {
        dataStore.updateData { emptyPreferences() }
    }

    /**
     * `sports ⊇ mainSport` ; intervalle des prises hors bornes (5–120 min) ramené au défaut de 20 min (BUG-026 :
     * une valeur hors bornes empêchait de calculer les horaires des séances suivantes) ; rythme de boisson hors choix
     * ramené à 10 min (ticket 028).
     */
    private fun UserProfile.normalized(): UserProfile {
        val withSports = mainSport?.let { copy(sports = sports + it) } ?: this
        val intervalOk = reminderIntervalMin in
            UserProfile.MIN_REMINDER_INTERVAL_MIN..UserProfile.MAX_REMINDER_INTERVAL_MIN
        val withInterval = if (intervalOk) {
            withSports
        } else {
            withSports.copy(reminderIntervalMin = UserProfile.DEFAULT_REMINDER_INTERVAL_MIN)
        }
        // Ticket 028 : rythme hors des choix (10, 15, 20 min) ramené au défaut.
        val rhythmOk = hydrationRhythmMin in UserProfile.HYDRATION_RHYTHM_CHOICES_MIN
        return if (rhythmOk) {
            withInterval
        } else {
            withInterval.copy(hydrationRhythmMin = UserProfile.DEFAULT_HYDRATION_RHYTHM_MIN)
        }
    }

    private companion object {
        const val INITIAL_RETRY_DELAY_MS = 100L
        const val MAX_RETRY_DELAY_MS = 5_000L
        const val MAX_SHIFT = 6L
    }
}
