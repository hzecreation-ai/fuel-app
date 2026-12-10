# Corpus figé du moteur v12 (ticket 124, marge d'eau de 2 % partagée sur tout le triathlon)

Décision écrite : fiche [124](../../../../../../docs/tickets/124-triathlon-marge-eau-partagee.md) (décision du porteur
du 10/12/2026, revue du PO du ticket 123, § 2, choix (b)). Le moteur v12 donne **une seule** marge de 2 % du poids à
tout le triathlon : 2 % − perte de la natation − perte des transitions, le reste réparti entre vélo et course au
prorata de leur sueur estimée et donné comme déficit toléré de leur calcul d'eau (`MultisportResult.sharedFluidDeficit`).
**Aucun paramètre ne change** (formule seulement) : pas de `parameters-v11.json`. Les séances simples sont **identiques
à la v11**. Les corpus v7, v8, v9, v10 et v11 restent figés et verts.

| Fichier | Contenu | Test |
|---|---|---|
| `cases.jsonl` | séances simples : les **3 224 cas du corpus v11, à l'identique**, recalculés par le moteur v12 | `GoldenCorpusV12Test` |
| `multisport.jsonl` | triathlon : les **285 cas du v11** (mêmes identifiants, entrées, ordre), recalculés par le moteur v12 | `GoldenMultisportCorpusV12Test` |

## `cases.jsonl`
Seule différence avec `../engine-v11/cases.jsonl` : les clés `engineVersion` valent 12 (3 075 succès). Vérifié par
`GoldenCorpusV12Test` (« no simple session output changes between v11 and v12 ») et, à la génération, hors code de
test : `engine-v11/cases.jsonl` dont `"engineVersion":11` est remplacé par `"engineVersion":12` (`sed`) est identique
octet pour octet à ce fichier (`cmp` : aucune différence).

## `multisport.jsonl`
Format du v11 (README `../engine-v11/`), plus deux clés au niveau du triathlon :
- `sharedFluidDeficit` : `allowedMl` (2 % du poids), `swimMl`, `transitionsMl`, `remainingMl` (négatif si la natation
  et les transitions dépassent déjà 2 %), `bikeMl`, `runMl` (part de chaque segment, 0 si le reste est ≤ 0), `steps`
  (`ALLOWED_FLUID_DEFICIT` du triathlon) ; la part de chaque segment est aussi son étape `ALLOWED_FLUID_DEFICIT` ;
- `waterBeforeSharingMlPerHour` : `[vélo, course]`, eau (mL/h) du segment calculé **seul** (marge de 2 % par segment,
  l'eau du moteur v11), calculée par le test, à lire à côté de `segments[].hydration.waterMlPerHour` (après le partage).
  **Pour chaque cas, l'eau de la course avant / après le partage se lit donc dans la ligne.**

Règles revérifiées sur chaque succès, recalculées depuis le fichier (en plus de celles du v10 et du v11) : marge =
2 % × poids − sueur de la natation − transitions (débit du segment suivant) ; parts au prorata de la sueur du vélo et
de la course, 0 si le reste est ≤ 0, égales à l'étape `ALLOWED_FLUID_DEFICIT` du segment ; eau ≤ 80 % de la sueur et
≤ 1 200 mL/h ; eau totale < sueur du vélo et de la course ; course ≤ son plafond de glucides du triathlon (60 / 90 g/h)
après le partage ; `hydrationWarnings` = `[EXPECTED_LOSS_ABOVE_TARGET]` si et seulement si cumul > 2 %, jamais sur un
segment. `waterBeforeSharingMlPerHour` = eau du vélo et de la course du corpus v11, cas par cas (test « the water
before sharing is the v11 water of bike and run »).

## Génération
- Générateur : `GoldenCorpusGenerator` (`GoldenCaseFactory.v12()` et `GoldenMultisportFactory.v12()`, = v11), hors de
  la suite normale (`FUEL_GOLDEN_OUT`), refuse d'écraser un fichier existant.
- Lancé **une seule fois** le 10/12/2026 sur le commit `b93a2d8` (branche `feature/124-triathlon-marge-eau`) :
  ```sh
  FUEL_GOLDEN_OUT="$PWD/app/src/test/resources/golden/engine-v12" \
    ./gradlew :app:testDebugUnitTest --tests app.fuel.domain.golden.GoldenCorpusGenerator --rerun
  ```
- `cases.jsonl` : 3 224 cas, 12 688 567 octets, SHA-256
  `78f70dbaf399be38a5be60ae4dd26b11860a842d7b2e15415d24e133c7dfce87`.
- `multisport.jsonl` : 285 cas, 3 404 807 octets, SHA-256
  `42ccda0c973c851d8dbfe0aaab6fbb9a1192f3838af771b95ed8f81ac38a902b`.

## Écarts avec le `multisport.jsonl` v11 (`eff79d60…`), script Node, comparaison champ par champ
- 285 cas, 274 succès, 11 saisies refusées (identiques). **Les 274 succès changent** dans l'eau du vélo et de la course
  (au moins l'étape `ALLOWED_FLUID_DEFICIT`, la part de la marge), avec les deux nouvelles clés et `engineVersion`.
- **Eau prévue changée dans 217 cas** : tri-presets 52, tri-free 52, tri-catch-up 30, tri-surplus 10, tri-short 7,
  tri-short-segments 2, tri-run-cap 40, tri-cumulative-loss 24. Les 57 autres gardent leur eau, garde-fou déjà
  atteint en v11 : plancher de 300 mL/h sur les deux segments (45 : S, M au frais), plafond de 1 200 mL/h ou de 80 % de
  la sueur sur au moins un segment (12).
- **Avertissement de perte retiré dans 70 cas** (tri-presets 28, tri-free 19, tri-short 4, tri-short-segments 2,
  tri-run-cap 12, tri-cumulative-loss 5) ; jamais ajouté. Cas avertis : 221 en v11, 151 en v12.
- Aucun autre écart : natation, glucides (dont le plafond de la course du triathlon, famille `tri-run-cap`),
  échéanciers, rattrapage, plafond total, conseils, récupération identiques (test « the v11 triathlon cases are kept
  and only the water of bike and run moves », exception [GoldenSharedWater]).

Eau de la course (et du vélo) avant → après le partage, quelques cas (mL/h ; perte cumulée v11 → v12) :

| Cas | Situation | Course | Vélo | Perte |
|---|---|---|---|---|
| `tri-presets-0001` | S, air par défaut | 300 → 300 | 300 → 300 | 1,35 → 1,35 % |
| `tri-presets-0017` | M, air par défaut | 300 → 444 | 300 → 376 | 2,31 → 2,00 % |
| `tri-presets-0018` | M, 30 °C | 300 → 813 | 300 → 688 | 3,33 → 2,00 % |
| `tri-presets-0033` | L, air par défaut | 368 → 783 | 300 → 572 | 4,37 → 2,00 % |
| `tri-presets-0034` | L, 30 °C | 721 → 1 114 | 538 → 814 | 4,51 → 2,18 % |
| `tri-presets-0049` | XXL, air par défaut | 745 → 832 | 376 → 480 | 4,81 → 3,29 % |
| `tri-presets-0050` | XXL, 30 °C | 1 098 → 1 114 | 579 → 643 | 4,89 → 4,21 % |
| `tri-run-cap-0001` | vélo 70.3, course 60 min | 300 → 694 | 300 → 507 | 3,42 → 2,00 % |
| `tri-cumulative-loss-0016` | XXL 30 °C, forte sudation, 85 kg | 1 200 → 1 200 | 1 171 → 1 171 | 10,57 → 10,57 % |
| `tri-cumulative-loss-0027` | M 20 °C 60 %, 70 kg | 300 → 477 | 300 → 403 | 2,40 → 2,00 % |
| `tri-cumulative-loss-0035` | natation de 4 h, 50 kg (reste −200 mL) | 300 → 459 | 300 → 309 | 2,77 → 2,60 % |

Familles relues (CA du ticket) : `tri-cumulative-loss` (M de 10 à 25 °C à 2 % au plus, L et XXL chauds toujours
avertis, natation de 4 h : reste négatif, eau au plafond) et `tri-run-cap` (40 cas : course toujours ≤ 60 / 90 g/h,
eau de la course montée dans les 40).

## Comparaison
Comme aux v7 à v11, **sans aucune exception** : codes, noms, booléens à l'égalité exacte, listes dans l'ordre, nombres
à `1e-9` près en relatif.

## Rejeu des corpus v10 et v11 depuis la v12 (fichiers inchangés)
- `GoldenCorpusV11Test` : seule exception, `engineVersion` (figée à 11) comparée à `ENGINE_VERSION`, comme aux v7 à v10.
- `GoldenMultisportCorpusV11Test` et `GoldenMultisportCorpusV10Test` : en plus de leurs exceptions, l'exception nommée
  du ticket 124, `GoldenSharedWater` (code de test), appliquée des deux côtés : bloc `hydration`, `targets.hydration` et
  `plan` du vélo et de la course, totaux `waterMl` / `sodiumMg`, `expectedBodyMassLoss`, `hydrationWarnings` et les deux
  clés du v12. Le changement est une formule (aucun paramètre) : il ne peut pas être neutralisé par un fichier de
  paramètres figé. Tout le reste (natation entière, glucides et leurs étapes, échéanciers, rattrapage, plafond total,
  conseils, récupération, avertissements du triathlon) est comparé tel quel. L'exception est bornée par
  `GoldenMultisportCorpusV12Test` : l'eau « avant le partage » recalculée en v12 est exactement l'eau figée du v11.
