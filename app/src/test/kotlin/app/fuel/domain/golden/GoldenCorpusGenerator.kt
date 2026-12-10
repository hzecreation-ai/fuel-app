package app.fuel.domain.golden

import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Générateur du corpus figé (ticket 109). Depuis le ticket 124, il écrit le corpus **v12** : `cases.jsonl`
 * ([GoldenCaseFactory.v12] : cas v11 à l'identique, recalculés en v12) et `multisport.jsonl`
 * ([GoldenMultisportFactory.v12] : triathlon du v11, marge d'eau partagée) ; les corpus v7 à v11 restent tels qu'ils ont
 * été produits (109, 084-c, 119, 085-c, 123). **Hors de la suite
 * normale** : ignoré sauf si la variable d'environnement `FUEL_GOLDEN_OUT` désigne le dossier où écrire (même mécanisme
 * que `FUEL_CAPTURES_DIR`).
 *
 * Lancé **une seule fois** par corpus (commit noté dans le README du dossier et la fiche du ticket). Ne jamais le
 * relancer pour faire passer `GoldenCorpusV12Test` ou `GoldenMultisportCorpusV12Test` : une régénération exige une
 * décision écrite (fiche de ticket, et ADR si le calcul change volontairement, par exemple `ENGINE_VERSION = 13`). Il
 * refuse d'écraser un fichier existant ; après la génération, les empreintes et nombres de cas des tests sont à changer à
 * la main, ce qui se voit en revue.
 *
 * ```sh
 * FUEL_GOLDEN_OUT="$PWD/app/src/test/resources/golden/engine-v12" \
 *   ./gradlew :app:testDebugUnitTest --tests app.fuel.domain.golden.GoldenCorpusGenerator --rerun
 * ```
 */
class GoldenCorpusGenerator {
    @Test
    fun `write the frozen corpus`() {
        val out = System.getenv(ENV)
        assumeTrue("générateur désactivé ($ENV absent)", !out.isNullOrBlank())
        val file = File(out!!, GoldenResources.CASES)
        val multisportFile = File(out, GoldenResources.MULTISPORT_CASES)
        for (f in listOf(file, multisportFile)) {
            check(!f.exists()) {
                "$f existe déjà : une régénération exige une décision écrite (fiches 109, 084-c, 119, 085-c, 123 et 124)"
            }
        }

        val cases = GoldenCaseFactory.v12()
        check(cases.map { it.id }.toSet().size == cases.size) { "identifiants en double" }
        val text = cases.joinToString(separator = "\n", postfix = "\n") { case ->
            GoldenResources.encode(case, GoldenSnapshot.of(case)).also { line ->
                check("NaN" !in line && "Infinity" !in line) { "valeur non finie dans ${case.id}" }
            }
        }
        val multisport = GoldenMultisportFactory.v12()
        check(multisport.map { it.id }.toSet().size == multisport.size) { "identifiants en double (triathlon)" }
        val multisportText = multisport.joinToString(separator = "\n", postfix = "\n") { case ->
            GoldenMultisportResources.encode(case, GoldenMultisportSnapshot.of(case)).also { line ->
                check("NaN" !in line && "Infinity" !in line) { "valeur non finie dans ${case.id}" }
            }
        }
        file.parentFile.mkdirs()
        file.writeText(text, Charsets.UTF_8)
        multisportFile.writeText(multisportText, Charsets.UTF_8)
        val byFamily = cases.groupingBy { it.family }.eachCount()
        println("cas : ${cases.size} ; composition : ${cases.count { it.composition }} ; familles : $byFamily")
        println("SHA-256 : ${GoldenResources.sha256(text)} ; taille : ${file.length()} octets")
        val byTriFamily = multisport.groupingBy { it.family }.eachCount()
        println(
            "triathlon : ${multisport.size} ; composition : ${multisport.count { it.composition }} ; " +
                "familles : $byTriFamily"
        )
        println("SHA-256 : ${GoldenResources.sha256(multisportText)} ; taille : ${multisportFile.length()} octets")
    }

    private companion object {
        const val ENV = "FUEL_GOLDEN_OUT"
    }
}
