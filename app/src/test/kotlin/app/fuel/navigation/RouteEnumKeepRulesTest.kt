package app.fuel.navigation

import app.fuel.data.model.ProductType
import app.fuel.engine.Sport
import java.io.File
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.descriptors.elementDescriptors
import kotlinx.serialization.serializerOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Ticket 103 (QA) : garde-fou contre le plantage trouvé en release minifiée. Navigation (routes typées) retrouve la
 * classe d'un argument enum par `Class.forName(descriptor.serialName)` : si R8 renomme l'enum, l'appli plante dès la
 * construction du graphe (« Cannot find class with name "app.fuel.data.model.ProductType?" »). Chaque enum utilisé
 * dans une route doit donc avoir sa règle `-keep enum <nom complet>` dans `app/proguard-rules.pro`.
 *
 * Méthode : réflexion sur les classes de [Routes] (toutes les routes de l'appli y sont, ce que vérifie
 * [allNavigationDestinationsAreRoutesMembers] sur le source), puis parcours des descripteurs kotlinx.serialization,
 * exactement ce que lit Navigation : un élément de type `SerialKind.ENUM` donne le nom de la classe recherchée à
 * l'exécution. Les arguments imbriqués (listes, classes) sont parcourus aussi.
 *
 * Test JVM pur (pas de Robolectric) : rapide, tourne dans `testDebugUnitTest` et donc dans la CI.
 */
class RouteEnumKeepRulesTest {
    /** Classe de route d'essai : vérifie que la détection trouve les enums, nullables ou en liste. */
    @Serializable
    internal data class FixtureRoute(val sport: Sport? = null, val types: List<ProductType> = emptyList(), val id: Long)

    @Test
    fun everyEnumUsedInATypedRouteIsKeptByR8() {
        val enums = routeClasses().flatMap { enumClassNames(serializerOf(it).descriptor) }.toSortedSet()
        assertTrue("Aucun enum trouvé dans les routes : la détection ne fonctionne plus", enums.isNotEmpty())

        val kept = keptEnums()
        val missing = enums - kept
        assertTrue(
            "Enums utilisés comme arguments de routes typées sans règle R8 : $missing. Ajouter pour chacun " +
                "« -keep enum <nom complet> » dans app/proguard-rules.pro (sinon la release minifiée plante, ticket 103).",
            missing.isEmpty()
        )
    }

    @Test
    fun enumSerialNamesAreTheClassNamesNavigationLooksUp() {
        // Un @SerialName posé sur un enum casserait la recherche par nom de Navigation, même en debug.
        routeClasses().flatMap { enumClassNames(serializerOf(it).descriptor) }.forEach { name ->
            val cls = runCatching { Class.forName(name) }.getOrNull()
            assertTrue("$name : classe introuvable par son serialName", cls?.isEnum == true)
        }
    }

    @Test
    fun keepEnumRulesPointToExistingEnums() {
        // Une règle restée après le renommage ou le déplacement d'un enum ne protégerait plus rien.
        keptEnums().forEach { name ->
            val cls = runCatching { Class.forName(name) }.getOrNull()
            assertTrue("Règle « -keep enum $name » : enum introuvable (renommé ou déplacé ?)", cls?.isEnum == true)
        }
    }

    @Test
    fun detectionFindsNullableAndNestedEnums() {
        assertEquals(
            setOf(Sport::class.java.name, ProductType::class.java.name),
            enumClassNames(serializerOf(FixtureRoute::class.java).descriptor).toSet()
        )
    }

    @Test
    fun allNavigationDestinationsAreRoutesMembers() {
        // Le test ci-dessus ne voit que les classes de Routes : une destination déclarée avec une autre classe
        // échapperait au contrôle. Les paramètres génériques (une lettre, ex. `composable<R>` borné par
        // RecordDestination) sont admis : leurs bornes sont des interfaces de Routes.
        val destination = Regex("""\b(?:composable|dialog|navigation)<\s*([A-Za-z0-9_.]+)\s*>""")
        val offenders = sourceRoot().walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { file ->
                destination.findAll(file.readText()).map { it.groupValues[1] }
                    .filterNot { it.startsWith("Routes.") || it.matches(Regex("[A-Z]")) }
                    .map { "${file.name} : $it" }
            }
            .toList()
        assertTrue("Destinations hors de Routes (à ajouter à ce test) : $offenders", offenders.isEmpty())
        assertTrue("Aucune destination trouvée dans le source : expression à revoir", sourceHasDestinations())
    }

    private fun sourceHasDestinations(): Boolean = sourceRoot().walkTopDown()
        .any { it.isFile && it.extension == "kt" && it.readText().contains("composable<Routes.") }

    /** Classes imbriquées de [Routes] (récursivement) qui ont un sérialiseur. */
    private fun routeClasses(): List<Class<*>> {
        fun nested(c: Class<*>): List<Class<*>> = c.declaredClasses.flatMap { listOf(it) + nested(it) }
        return nested(Routes::class.java).filter { serializerOrNull(it) != null }
            .also { assertTrue("Aucune route trouvée dans Routes", it.isNotEmpty()) }
    }

    @Suppress("UNCHECKED_CAST")
    private fun serializerOf(c: Class<*>): KSerializer<Any> = serializerOrNull(c) as KSerializer<Any>

    /** Noms de classes des enums rencontrés dans [descriptor], comme Navigation les calcule (sans le « ? »). */
    private fun enumClassNames(descriptor: SerialDescriptor, seen: MutableSet<String> = mutableSetOf()): List<String> {
        if (!seen.add(descriptor.serialName)) return emptyList()
        if (descriptor.kind == SerialKind.ENUM) return listOf(descriptor.serialName.removeSuffix("?"))
        return descriptor.elementDescriptors.flatMap { enumClassNames(it, seen) }
    }

    /** Enums nommés par une règle `-keep enum` (ou `-keepnames enum`) active de `app/proguard-rules.pro`. */
    private fun keptEnums(): Set<String> {
        val rule = Regex("""^-keep(?:names)?(?:,\w+)*\s+enum\s+([A-Za-z0-9_.$]+)""")
        return moduleFile("proguard-rules.pro").readLines()
            .map { it.trim() }
            .filterNot { it.startsWith("#") }
            .mapNotNull { rule.find(it)?.groupValues?.get(1) }
            .toSet()
    }

    private fun sourceRoot(): File = moduleFile("src/main/kotlin")

    /** Fichier du module `app` : les tests Gradle tournent dans `app/`, l'IDE parfois à la racine du dépôt. */
    private fun moduleFile(path: String): File = listOf(File(path), File("app/$path")).firstOrNull { it.exists() }
        ?: run {
            fail("$path introuvable depuis ${File(".").absolutePath}")
            error("")
        }
}
