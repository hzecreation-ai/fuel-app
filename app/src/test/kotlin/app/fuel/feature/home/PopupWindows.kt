package app.fuel.feature.home

import android.view.KeyEvent
import android.view.View

/**
 * Vues racines de toutes les fenêtres ouvertes (activité, popups des menus), lues par réflexion sur
 * `WindowManagerGlobal` (API cachée, accessible sous Robolectric). Sert aux tests du ticket 033.
 */
internal fun windowRootViews(): List<View> {
    val clazz = Class.forName("android.view.WindowManagerGlobal")
    val global = clazz.getMethod("getInstance").invoke(null)
    val getRootView = clazz.getMethod("getRootView", String::class.java)

    @Suppress("UNCHECKED_CAST")
    val names = clazz.getMethod("getViewRootNames").invoke(global) as Array<String>
    return names.mapNotNull { getRootView.invoke(global, it) as View? }
}

/** Retour système envoyé à une fenêtre (appui puis relâchement de la touche « Retour »). */
internal fun View.pressBack() {
    dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
    dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
}
