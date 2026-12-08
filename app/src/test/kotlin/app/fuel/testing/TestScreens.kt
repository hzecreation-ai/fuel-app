package app.fuel.testing

/**
 * Écrans de test nommés (BUG-198). L'écran par défaut de la suite est le téléphone de référence, 360 × 780 dp
 * (`robolectric.properties`) ; tout autre écran est un cas voulu, fixé par `@Config(qualifiers = …)`.
 */
object TestScreens {
    /**
     * Piège Robolectric (`docs/tests.md` § 59.1 et 66.1, revérifié en rendu `NATIVE` par BUG-198) : un dialogue
     * contenant un champ de texte ne se met jamais « au repos » sur 360 dp de large (« Compose did not get idle after
     * … 60 SECONDS ») ; il passe sur 320 dp. Un `AlertDialog` Material 3 nu avec un `OutlinedTextField`, sans
     * aucun code de l'appli, bloque de la même façon : ce n'est pas un défaut de l'appli. Les tests qui ouvrent un
     * tel dialogue fixent cet écran.
     */
    const val DIALOG_WITH_FIELD = "w320dp-h780dp"

    /**
     * Téléphone de référence en paysage (BUG-200) : 780 × 360 dp, sous la hauteur « compacte » de Material (480 dp).
     * Pour vérifier qu'un écran à éléments fixes laisse encore une zone qui défile.
     */
    const val PHONE_LANDSCAPE = "w780dp-h360dp-land"
}
