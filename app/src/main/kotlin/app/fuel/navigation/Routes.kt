package app.fuel.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import app.fuel.R
import app.fuel.data.model.ProductType
import app.fuel.engine.Sport
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Routes typées de l'appli (ticket 092, Navigation 2.9) : une classe `@Serializable` par écran, arguments en
 * propriétés. Le `@SerialName` de chaque route reprend le chemin des anciennes routes en chaînes (« home/fueling »…) :
 * les routes restent lisibles dans les journaux et l'état sauvegardé ne dépend pas du nom des classes. Les arguments
 * gardent aussi leurs anciens noms (clés lues par les `SavedStateHandle` des ViewModels).
 *
 * Arguments facultatifs : `null` par défaut (types nullables pris en charge par Navigation 2.9), au lieu des
 * anciennes valeurs « absentes » (-1, `Long.MIN_VALUE`).
 */
object Routes {
    // Onglets (écrans racines, ADR 009 J4).
    @Serializable
    @SerialName("home")
    data object Home : TopLevelRoute

    @Serializable
    @SerialName("history")
    data object History : TopLevelRoute

    @Serializable
    @SerialName("products")
    data object Products : TopLevelRoute

    @Serializable
    @SerialName("settings")
    data object Settings : TopLevelRoute

    /**
     * Nouvelle séance (route de l'accueil), ouverte aussi par le « + » de la barre depuis Historique et Réglages : elle
     * s'empile sur l'onglet d'origine, le retour y ramène (ticket 062). Arguments facultatifs : modèle de départ avec
     * son sport et sa durée (ticket 013), séance Intervals.icu de l'accueil (ticket 022, seul l'id de l'événement
     * passe), jour vide à planifier (ticket 082 / BUG-159, en epoch day).
     */
    @Serializable
    @SerialName("home/new-session")
    data class NewSession(
        @SerialName("template") val templateId: Long? = null,
        val sport: Sport? = null,
        @SerialName("duration") val durationMin: Int? = null,
        @SerialName("intervals") val intervalsEventId: String? = null,
        @SerialName("day") val epochDay: Long? = null
    )

    /**
     * Modifier une séance enregistrée (ticket 023), sous-écran de l'onglet Accueil. [showResult] : ouverte sur son
     * résultat, conseils compris (ticket 084-g, « Voir les conseils » d'une séance sans prise pendant).
     */
    @Serializable
    @SerialName("home/session/edit")
    data class EditSession(val sessionId: Long, @SerialName("result") val showResult: Boolean = false)

    /** Composer le ravito d'une séance enregistrée (ticket 013), sous-écran de l'onglet Accueil ; modèle facultatif. */
    @Serializable
    @SerialName("home/fueling")
    data class Fueling(val sessionId: Long, @SerialName("template") val templateId: Long? = null)

    /** Horaires des prises d'une séance enregistrée (ticket 014), sous-écran de l'onglet Accueil. */
    @Serializable
    @SerialName("home/schedule")
    data class Schedule(val sessionId: Long)

    /**
     * Détail d'une séance Intervals.icu (ticket 082), sous-écran de l'onglet Accueil : id de l'événement et, facultatif,
     * jour de la séance (epoch day) pour charger son mois s'il n'est pas déjà en mémoire.
     */
    @Serializable
    @SerialName("home/intervals")
    data class IntervalsDetail(val eventId: String, @SerialName("date") val epochDay: Long? = null)

    /**
     * Séance en cours (ticket 015) : plein écran, hors onglets (pas de barre du bas). Retour = accueil, la séance
     * continue.
     */
    @Serializable
    @SerialName("live")
    data class Live(val sessionId: Long)

    /** Carte accompagnateur (ticket 084-g) : plan d'une séance sans rappel, en thème clair, hors onglets. */
    @Serializable
    @SerialName("live/companion")
    data class CompanionCard(val sessionId: Long)

    /** Fin de séance (ticket 015) : formulaire de ressenti du ticket 016, sous-écran de l'accueil. */
    @Serializable
    @SerialName("home/session/done")
    data class SessionDone(val sessionId: Long)

    /** Fiche d'une séance de l'historique (ticket 016), sous-écran de l'onglet Historique. */
    @Serializable
    @SerialName("history/session")
    data class Record(override val sessionId: Long) : RecordDestination

    /** Ressenti noté depuis la fiche de l'historique. */
    @Serializable
    @SerialName("history/session/feedback")
    data class RecordFeedback(override val sessionId: Long) : FeedbackDestination

    /** Même fiche ouverte depuis une vignette Intervals.icu terminée (ticket 045), sous-écran de l'onglet Accueil. */
    @Serializable
    @SerialName("home/record")
    data class HomeRecord(override val sessionId: Long) : RecordDestination

    /** Ressenti noté depuis la fiche ouverte par l'accueil. */
    @Serializable
    @SerialName("home/record/feedback")
    data class HomeRecordFeedback(override val sessionId: Long) : FeedbackDestination

    /** Éditeur de produit, sous-écran de l'onglet Produits : création, modification (`id`) ou copie (`from`). */
    @Serializable
    @SerialName("products/edit")
    data class ProductEditor(
        @SerialName("id") val productId: Long? = null,
        @SerialName("from") val copyFromId: Long? = null,
        val type: ProductType? = null
    )

    @Serializable
    @SerialName("settings/profile")
    data object SettingsProfile

    @Serializable
    @SerialName("settings/intervals")
    data object SettingsIntervals

    @Serializable
    @SerialName("settings/data")
    data object SettingsData

    @Serializable
    @SerialName("settings/about")
    data object SettingsAbout

    @Serializable
    @SerialName("settings/method")
    data object SettingsMethod

    @Serializable
    @SerialName("settings/reminders")
    data object SettingsReminders

    @Serializable
    @SerialName("settings/watch")
    data object SettingsWatch
}

/** Route d'un écran racine (onglet de la barre flottante). */
sealed interface TopLevelRoute

/** Fiche d'une séance (ticket 016), ouverte depuis l'historique ou depuis l'accueil (ticket 045). */
sealed interface RecordDestination {
    val sessionId: Long
}

/** Ressenti noté depuis une fiche (ticket 016). */
sealed interface FeedbackDestination {
    val sessionId: Long
}

/** Onglets de la barre flottante (architecture §7, ticket 062). */
enum class TopLevelDestination(
    val route: TopLevelRoute,
    @StringRes val labelRes: Int,
    @StringRes val titleRes: Int,
    @DrawableRes val iconRes: Int
) {
    HOME(Routes.Home, R.string.tab_home, R.string.tab_home, R.drawable.ic_tab_home),
    HISTORY(Routes.History, R.string.tab_history, R.string.history_title, R.drawable.ic_tab_history),
    PRODUCTS(Routes.Products, R.string.tab_products, R.string.products_title, R.drawable.ic_tab_products),
    SETTINGS(Routes.Settings, R.string.tab_settings, R.string.settings_title, R.drawable.ic_tab_settings)
}
