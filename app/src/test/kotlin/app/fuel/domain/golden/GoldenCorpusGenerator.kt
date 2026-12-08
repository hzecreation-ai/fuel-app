package app.fuel.domain.golden

import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Générateur du corpus figé (ticket 109). **Hors de la suite normale** : ignoré sauf si la variable d'environnement
 * `FUEL_GOLDEN_OUT` désigne le dossier où écrire `cases.jsonl` (même mécanisme que `FUEL_CAPTURES_DIR`).
 *
 * Lancé **une seule fois**, sur `develop` non modifié (commit noté dans le README du dossier et la fiche 109). Ne
 * jamais le relancer pour faire passer `GoldenCorpusTest` : une régénération exige une décision écrite (fiche de
 * ticket, et ADR si le calcul change volontairement, par exemple `ENGINE_VERSION = 8`). Il refuse d'écraser un
 * `cases.jsonl` existant ; après la régénération, l'empreinte et le nombre de cas de `GoldenCorpusTest` sont à
 * changer à la main, ce qui se voit en revue.
 *
 * ```sh
 * FUEL_GOLDEN_OUT="$PWD/app/src/test/resources/golden/engine-v7" \
 *   ./gradlew :app:testDebugUnitTest --tests app.fuel.domain.golden.GoldenCorpusGenerator --rerun
 * ```
 */
class GoldenCorpusGenerator {
    @Test
    fun `write the frozen corpus`() {
        val out = System.getenv(ENV)
        assumeTrue("générateur désactivé ($ENV absent)", !out.isNullOrBlank())
        val file = File(out!!, GoldenResources.CASES)
        check(!file.exists()) { "$file existe déjà : une régénération exige une décision écrite (fiche 109)" }

        val cases = GoldenCaseFactory.all()
        check(cases.map { it.id }.toSet().size == cases.size) { "identifiants en double" }
        val text = cases.joinToString(separator = "\n", postfix = "\n") { case ->
            GoldenResources.encode(case, GoldenSnapshot.of(case)).also { line ->
                check("NaN" !in line && "Infinity" !in line) { "valeur non finie dans ${case.id}" }
            }
        }
        file.parentFile.mkdirs()
        file.writeText(text, Charsets.UTF_8)
        val byFamily = cases.groupingBy { it.family }.eachCount()
        println("cas : ${cases.size} ; composition : ${cases.count { it.composition }} ; familles : $byFamily")
        println("SHA-256 : ${GoldenResources.sha256(text)} ; taille : ${file.length()} octets")
    }

    private companion object {
        const val ENV = "FUEL_GOLDEN_OUT"
    }
}
