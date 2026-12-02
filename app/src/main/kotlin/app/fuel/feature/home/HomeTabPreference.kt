package app.fuel.feature.home

import android.content.Context
import androidx.core.content.edit

/**
 * Onglet de « Mes séances » mémorisé d'un lancement à l'autre (ticket 082, CA1) : préférence locale de l'écran, hors
 * profil et hors export (comme la demande de position de la météo). Liste par défaut.
 */
class HomeTabPreference(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun read(): HomeTab = prefs.getString(KEY_TAB, null)
        ?.let { name -> HomeTab.entries.firstOrNull { it.name == name } }
        ?: HomeTab.LIST

    fun write(tab: HomeTab) = prefs.edit { putString(KEY_TAB, tab.name) }

    private companion object {
        const val FILE = "home_ui"
        const val KEY_TAB = "sessions_tab"
    }
}
