package app.fuel.feature.settings

/**
 * Attributions et licences affichées dans « À propos » (ticket 019, ENF-12).
 *
 * La liste des bibliothèques reprend les dépendances embarquées dans l'appli (`:app:dependencies`, configuration
 * `releaseRuntimeClasspath`, relevée le 01/12/2026). À tenir à jour à chaque nouvelle dépendance.
 */
object Attributions {
    /** Licences citées, avec le lien vers leur texte officiel. */
    enum class License(val label: String, val url: String) {
        APACHE_2_0("Apache 2.0", "https://www.apache.org/licenses/LICENSE-2.0"),
        MIT("MIT", "https://opensource.org/license/mit"),
        CC_BY_4_0("CC BY 4.0", "https://creativecommons.org/licenses/by/4.0/")
    }

    /** Une bibliothèque open source embarquée et sa licence. */
    data class Library(val name: String, val license: License)

    /** Données météo (ADR 005, note du ticket 011). */
    const val OPEN_METEO_URL: String = "https://open-meteo.com/"
    val OPEN_METEO_LICENSE: License = License.CC_BY_4_0

    /** Séances planifiées (ADR 004). */
    const val INTERVALS_URL: String = "https://intervals.icu/"

    /** Pictogrammes Material Icons (Google), repris dans `res/drawable` (commentaire « licence Apache 2.0 »). */
    const val MATERIAL_ICONS_URL: String = "https://github.com/google/material-design-icons"
    val MATERIAL_ICONS_LICENSE: License = License.APACHE_2_0

    val LIBRARIES: List<Library> = listOf(
        Library(
            "Android Jetpack (AndroidX, Jetpack Compose, Material 3, Navigation, Room, DataStore)",
            License.APACHE_2_0
        ),
        Library("Kotlin, kotlinx.coroutines, kotlinx.serialization", License.APACHE_2_0),
        Library("Ktor", License.APACHE_2_0),
        Library("OkHttp, Okio", License.APACHE_2_0),
        Library("Tink", License.APACHE_2_0),
        Library("Gson, Guava (ListenableFuture), Error Prone annotations, JSR 305, JSpecify", License.APACHE_2_0),
        Library("SLF4J", License.MIT)
    )

    /** Licences des bibliothèques, sans doublon, dans l'ordre de première apparition. */
    val LIBRARY_LICENSES: List<License> get() = LIBRARIES.map { it.license }.distinct()
}
