package app.fuel.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.fuel.data.model.Units
import app.fuel.data.model.UserProfile
import app.fuel.engine.Sport
import app.fuel.engine.SweatProfile

/** Nom du DataStore du profil : fichier `files/datastore/profile.preferences_pb`, inclus dans la sauvegarde. */
const val PROFILE_DATASTORE_NAME: String = "profile"

/**
 * Fichier illisible (corrompu) : remplacé par un profil vide plutôt que de bloquer l'appli ; l'utilisateur
 * repasse par l'accueil (PRO-1). Partagé par le DataStore de production et les tests.
 */
val profileCorruptionHandler: ReplaceFileCorruptionHandler<Preferences>
    get() = ReplaceFileCorruptionHandler { emptyPreferences() }

/** DataStore unique du profil et des réglages (architecture §5.1) : une seule instance par processus. */
val Context.profileDataStore: DataStore<Preferences> by preferencesDataStore(
    name = PROFILE_DATASTORE_NAME,
    corruptionHandler = profileCorruptionHandler
)

/**
 * Correspondance [UserProfile] ↔ préférences. Les énumérations sont stockées par leur nom ; une valeur inconnue
 * (version plus récente, fichier abîmé) retombe sur la valeur par défaut au lieu de faire échouer la lecture.
 */
internal object ProfilePreferences {
    val MAIN_SPORT = stringPreferencesKey("mainSport")
    val SPORTS = stringSetPreferencesKey("sports")
    val FTP_W = intPreferencesKey("ftpW")
    val WEIGHT_KG = doublePreferencesKey("weightKg")
    val SWEAT_PROFILE = stringPreferencesKey("sweatProfile")
    val REMINDER_INTERVAL_MIN = intPreferencesKey("reminderIntervalMin")
    val DISCLAIMER_ACCEPTED_VERSION = intPreferencesKey("disclaimerAcceptedVersion")
    val INTERVALS_ATHLETE_ID = stringPreferencesKey("intervalsAthleteId")
    val UNITS = stringPreferencesKey("units")
    val HYDRATION_RHYTHM_MIN = intPreferencesKey("hydrationRhythmMin")
    val SIP_REMINDERS_ENABLED = booleanPreferencesKey("sipRemindersEnabled")

    /** Ticket 081 : produits du ravito sur les séances planifiées (désactivé si absent). */
    val SHOW_PLAN_PRODUCTS = booleanPreferencesKey("showPlanProducts")

    /** Ticket 097 : intestin entraîné (plafond des glucides vélo plus haut sur sortie longue) ; désactivé si absent. */
    val TRAINED_GUT = booleanPreferencesKey("trainedGut")

    /** Ticket 126 : rappel de départ ; **actif** si absent (installation neuve et mise à jour). */
    val DEPARTURE_REMINDER_ENABLED = booleanPreferencesKey("departureReminderEnabled")

    /** Ratio des gels maison (PRO-2), retiré au ticket 029 : effacé à la prochaine écriture du profil. */
    val LEGACY_GEL_RATIO_FRUCTOSE = doublePreferencesKey("gelRatioFructose")

    fun read(prefs: Preferences): UserProfile = UserProfile(
        mainSport = prefs[MAIN_SPORT]?.let { enumOrNull<Sport>(it) },
        sports = prefs[SPORTS].orEmpty().mapNotNull { enumOrNull<Sport>(it) }.toSet(),
        ftpW = prefs[FTP_W],
        weightKg = prefs[WEIGHT_KG],
        sweatProfile = prefs[SWEAT_PROFILE]?.let { enumOrNull<SweatProfile>(it) } ?: SweatProfile.MEDIUM,
        reminderIntervalMin = prefs[REMINDER_INTERVAL_MIN] ?: UserProfile.DEFAULT_REMINDER_INTERVAL_MIN,
        disclaimerAcceptedVersion = prefs[DISCLAIMER_ACCEPTED_VERSION],
        intervalsAthleteId = prefs[INTERVALS_ATHLETE_ID],
        units = prefs[UNITS]?.let { enumOrNull<Units>(it) } ?: Units.METRIC,
        hydrationRhythmMin = prefs[HYDRATION_RHYTHM_MIN] ?: UserProfile.DEFAULT_HYDRATION_RHYTHM_MIN,
        sipRemindersEnabled = prefs[SIP_REMINDERS_ENABLED] ?: false,
        showPlanProducts = prefs[SHOW_PLAN_PRODUCTS] ?: false,
        trainedGut = prefs[TRAINED_GUT] ?: false,
        departureReminderEnabled = prefs[DEPARTURE_REMINDER_ENABLED] ?: true
    )

    /** Écrit tout le profil ; un champ `null` est retiré du fichier. */
    fun write(prefs: MutablePreferences, profile: UserProfile) {
        prefs.putOrRemove(MAIN_SPORT, profile.mainSport?.name)
        prefs[SPORTS] = profile.sports.map { it.name }.toSet()
        prefs.putOrRemove(FTP_W, profile.ftpW)
        prefs.putOrRemove(WEIGHT_KG, profile.weightKg)
        prefs[SWEAT_PROFILE] = profile.sweatProfile.name
        prefs[REMINDER_INTERVAL_MIN] = profile.reminderIntervalMin
        prefs.putOrRemove(DISCLAIMER_ACCEPTED_VERSION, profile.disclaimerAcceptedVersion)
        prefs.putOrRemove(INTERVALS_ATHLETE_ID, profile.intervalsAthleteId)
        prefs[UNITS] = profile.units.name
        prefs[HYDRATION_RHYTHM_MIN] = profile.hydrationRhythmMin
        prefs[SIP_REMINDERS_ENABLED] = profile.sipRemindersEnabled
        prefs[SHOW_PLAN_PRODUCTS] = profile.showPlanProducts
        prefs[TRAINED_GUT] = profile.trainedGut
        prefs[DEPARTURE_REMINDER_ENABLED] = profile.departureReminderEnabled
        prefs.remove(LEGACY_GEL_RATIO_FRUCTOSE)
    }

    private fun <T> MutablePreferences.putOrRemove(key: Preferences.Key<T>, value: T?) {
        if (value == null) remove(key) else set(key, value)
    }

    private inline fun <reified E : Enum<E>> enumOrNull(name: String): E? =
        enumValues<E>().firstOrNull { it.name == name }
}
