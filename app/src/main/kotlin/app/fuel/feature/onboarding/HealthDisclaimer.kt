package app.fuel.feature.onboarding

import app.fuel.data.model.UserProfile

/**
 * Avertissement santé (INF-1, risque R5). Le texte est dans `strings_onboarding.xml` (`disclaimer_*`).
 *
 * Incrémenter [CURRENT_VERSION] à chaque modification de fond du texte : l'utilisateur devra l'accepter à
 * nouveau au lancement suivant (seul l'écran d'avertissement est alors montré).
 */
object HealthDisclaimer {
    const val CURRENT_VERSION: Int = 1

    fun isAccepted(profile: UserProfile): Boolean = (profile.disclaimerAcceptedVersion ?: 0) >= CURRENT_VERSION
}

/** Ce que l'appli doit afficher au démarrage. */
enum class AppGate {
    /** Profil pas encore lu. */
    LOADING,

    /** Avertissement à accepter ou sport principal manquant (PRO-1 CA1). */
    ONBOARDING,

    /** Appli utilisable : onglets principaux. */
    READY;

    companion object {
        fun of(profile: UserProfile): AppGate =
            if (HealthDisclaimer.isAccepted(profile) && profile.mainSport != null) READY else ONBOARDING
    }
}
