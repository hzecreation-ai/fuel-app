package app.fuel.feature.settings

/**
 * Attributions et licences affichées dans « À propos » (ticket 019, ENF-12).
 *
 * La liste des bibliothèques reprend les dépendances embarquées dans l'appli (`:app:dependencies`, configuration
 * `releaseRuntimeClasspath`, relevée le 01/12/2026), y compris le code ou les données repris à l'intérieur d'une
 * autre bibliothèque (BUG-086 : Protocol Buffers dans DataStore et Tink, Public Suffix List dans OkHttp). À tenir à
 * jour à chaque nouvelle dépendance ; la génération automatique est prévue au ticket 021.
 */
object Attributions {
    /** Licences citées, avec le lien vers leur texte officiel. */
    enum class License(val label: String, val url: String) {
        APACHE_2_0("Apache 2.0", "https://www.apache.org/licenses/LICENSE-2.0"),
        MIT("MIT", "https://opensource.org/license/mit"),
        BSD_3_CLAUSE("BSD 3-Clause", "https://opensource.org/license/bsd-3-clause"),
        MPL_2_0("MPL 2.0", "https://mozilla.org/MPL/2.0/"),
        CC_BY_4_0("CC BY 4.0", "https://creativecommons.org/licenses/by/4.0/"),
        OFL_1_1("SIL Open Font License 1.1", "https://openfontlicense.org")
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

    /**
     * Police Google Sans Flex (ticket 057), embarquée non modifiée dans `res/font`, avec le texte de sa licence dans
     * `res/raw/ofl_google_sans_flex.txt`. Source : dépôt officiel Google Fonts, dossier `ofl/googlesansflex`.
     */
    const val FONT_NAME: String = "Google Sans Flex"
    val FONT_LICENSE: License = License.OFL_1_1
    const val FONT_URL: String = "https://github.com/google/fonts/tree/main/ofl/googlesansflex"

    /** Forme source de la Public Suffix List (exigence de la MPL 2.0). */
    const val PUBLIC_SUFFIX_URL: String = "https://publicsuffix.org/list/"

    val LIBRARIES: List<Library> = listOf(
        Library(
            "Android Jetpack (AndroidX, Jetpack Compose, Material 3, Navigation, Room, DataStore)",
            License.APACHE_2_0
        ),
        Library(
            "Kotlin, kotlinx.coroutines, kotlinx.serialization, kotlinx-io, atomicfu, JetBrains annotations",
            License.APACHE_2_0
        ),
        Library("Ktor", License.APACHE_2_0),
        Library("OkHttp, Okio", License.APACHE_2_0),
        Library("Tink", License.APACHE_2_0),
        Library("Gson, Guava (ListenableFuture), Error Prone annotations, JSR 305, JSpecify", License.APACHE_2_0),
        Library("SLF4J", License.MIT),
        Library("Protocol Buffers (Google, inclus dans DataStore et Tink)", License.BSD_3_CLAUSE),
        Library("Public Suffix List (Mozilla, incluse dans OkHttp)", License.MPL_2_0)
    )

    /** Licences des bibliothèques, sans doublon, dans l'ordre de première apparition. */
    val LIBRARY_LICENSES: List<License> get() = LIBRARIES.map { it.license }.distinct()
}
