package app.fuel

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * Retour de la connexion Intervals.icu par le filtre d'intent (ticket 054, CA5 ; ADR 008 § 1.4) : repli quand le
 * navigateur n'a pas d'Auth Tab (Custom Tab, navigateur par défaut). Sans interface : passe l'adresse de retour à
 * l'autoriseur (même traitement que le résultat de l'Auth Tab), **vide l'intent** (il contient le code), ramène
 * `MainActivity` au premier plan (en fermant l'onglet resté au-dessus) et se termine.
 *
 * Fonctionne aussi après la mort du processus : la tentative en attente est relue dans le coffre.
 */
class IntervalsRedirectActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(received: Intent?) {
        val uri = received?.dataString
        // Le code ne doit pas rester dans l'intent (ni dans un état restauré de l'activité).
        received?.data = null
        setIntent(Intent())
        if (uri != null) (application as FuelApplication).container.intervalsAuthorizer.complete(uri)
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        )
        finish()
    }
}
