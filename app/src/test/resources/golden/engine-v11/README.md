# Corpus figé du moteur v11 (ticket 123, perte de poids attendue cumulée du triathlon)

Décision écrite : fiche [123](../../../../../../docs/tickets/123-triathlon-perte-poids-cumulee.md) (décision du porteur
du 10/12/2026, revue du PO du 085-d1, point 4). Le moteur v11 calcule la perte de poids attendue **cumulée** du
triathlon (`MultisportResult.expectedBodyMassLoss`) et émet `EXPECTED_LOSS_ABOVE_TARGET` une fois pour le triathlon
(`hydrationWarnings`), plus jamais par segment. **Aucun paramètre ne change** (formule seulement) : pas de
`parameters-v10.json`. Les séances simples sont **identiques à la v10**. Les corpus v7, v8, v9 et v10 restent figés et
verts.

| Fichier | Contenu | Test |
|---|---|---|
| `cases.jsonl` | séances simples : les **3 224 cas du corpus v10, à l'identique**, recalculés par le moteur v11 | `GoldenCorpusV11Test` |
| `multisport.jsonl` | triathlon : les 250 cas du v10 (mêmes identifiants, entrées, ordre), puis 35 cas `tri-cumulative-loss` | `GoldenMultisportCorpusV11Test` |

## `cases.jsonl`
Seule différence avec `../engine-v10/cases.jsonl` : les clés `engineVersion` valent 11 (3 075 succès). Vérifié par
`GoldenCorpusV11Test` (« no simple session output changes between v10 and v11 ») et, à la génération, hors code de
test : `engine-v10/cases.jsonl` dont `"engineVersion":10` est remplacé par `"engineVersion":11` est identique octet pour
octet à ce fichier (`cmp`).

## `multisport.jsonl`
Format du v10 (README `../engine-v10/`), plus deux clés au niveau du triathlon :
- `expectedBodyMassLoss` : `segmentsMl` `[natation, T1, vélo, T2, course]` (mL), `totalMl`, `bodyMassKg`, `percent`,
  `targetPercent`, `aboveTarget`, `steps` (`BODY_MASS`, `EXPECTED_BODY_MASS_LOSS`) ;
- `hydrationWarnings` : `["EXPECTED_LOSS_ABOVE_TARGET"]` ou `[]`.

| Famille | Cas | Contenu |
|---|---|---|
| (familles du v10) | 250 | identiques au v10 (voir son README) |
| `tri-cumulative-loss` | 35 | L et XXL à 30 °C 60 %, 35 °C 40 %, 27 °C 75 % × sudation par défaut / forte × 60 / 85 kg ; M de 10 à 25 °C (70 kg) ; S à 30 °C avec T2 de 2, 4, 4,5, 6 min (cumul 1,93 / 1,99 / 2,01 / 2,06 %) ; XXL à 30 °C avec T1 et T2 de 0 et 10 min ; natation de 4 h sans boisson (50 kg) |

Règles revérifiées sur chaque succès (en plus de celles du v10), recalculées depuis le fichier : perte cumulée =
somme des (sueur − eau) × durée des segments + sueur du vélo × T1 + sueur de la course × T2, / poids ;
`hydrationWarnings` = `[EXPECTED_LOSS_ABOVE_TARGET]` si et seulement si cumul > 2 % ; ce code n'est sur aucun segment.
Couverture : avertissement présent et absent ; au moins 10 cas « chaque segment ≤ 2 %, cumul au-dessus » (193 dans le
fichier). Les 250 premiers cas = ceux du v10 ; leurs résultats ne diffèrent que par `engineVersion`, le code retiré des
segments et les deux nouvelles clés (test « the v10 triathlon cases are kept and only their loss warning moves »).

## Génération
- Générateur : `GoldenCorpusGenerator` (`GoldenCaseFactory.v11()` et `GoldenMultisportFactory.v11()`), hors de la suite
  normale (`FUEL_GOLDEN_OUT`), refuse d'écraser un fichier existant.
- Lancé **une seule fois** le 10/12/2026 sur le commit `c5f313c` (branche `feature/123-triathlon-perte-cumulee`) :
  ```sh
  FUEL_GOLDEN_OUT="$PWD/app/src/test/resources/golden/engine-v11" \
    ./gradlew :app:testDebugUnitTest --tests app.fuel.domain.golden.GoldenCorpusGenerator --rerun
  ```
- `cases.jsonl` : 3 224 cas, 12 688 567 octets, SHA-256
  `50b19c60f0bde96149a94a6a296ffc5117a51322053aa1d2c01a3bd0bb823acf`.
- `multisport.jsonl` : 285 cas, 3 299 026 octets, SHA-256
  `eff79d6020336bafcbfc18ed726616f079e62a8f3378ce9678e2fdcb2e43f71f`.
- Par rapport au `multisport.jsonl` v10 (`65aed977…165c`), sur ses 250 cas (239 succès) : **189 cas changent
  d'avertissement** (tri-presets 52, tri-free 51, tri-catch-up 30, tri-surplus 10, tri-short 4, tri-short-segments 2,
  tri-run-cap 40) — `EXPECTED_LOSS_ABOVE_TARGET` émis au niveau du triathlon (189 cas, perte cumulée > 2 %) et retiré
  de 13 segments (12 cas) qui l'avaient en v10. Aucun autre écart (cibles, eau, sodium, étapes, plans identiques), hors
  `engineVersion` et les deux nouvelles clés (script Node, comparaison champ par champ).

## Comparaison
Comme aux v7 à v10, **sans aucune exception** : codes, noms, booléens à l'égalité exacte, listes dans l'ordre, nombres
à `1e-9` près en relatif.

## Rejeu des corpus v10 depuis la v11 (fichiers v10 inchangés)
- `GoldenCorpusV10Test` : seule exception, `engineVersion` (figée à 10) comparée à `ENGINE_VERSION`, comme aux v7 à v9.
- `GoldenMultisportCorpusV10Test` : `engineVersion`, plus l'exception du ticket 123, nommée dans le test : le code
  `EXPECTED_LOSS_ABOVE_TARGET` retiré des avertissements d'eau des segments figés et les clés `expectedBodyMassLoss` /
  `hydrationWarnings` retirées du résultat recalculé. Le changement est une formule (aucun paramètre), il ne peut donc
  pas être neutralisé par un fichier de paramètres figé comme aux v8 et v9 ; un test vérifie sur le fichier v10 que les
  avertissements retirés suivaient exactement l'ancienne règle « perte du segment > 2 % ».
