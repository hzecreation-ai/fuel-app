# Corpus figé du moteur v12 (ticket 124, marge d'eau de 2 % partagée sur tout le triathlon)

Décision écrite : fiche [124](../../../../../../docs/tickets/124-triathlon-marge-eau-partagee.md) (décision du porteur
du 10/12/2026, revue du PO du ticket 123, § 2, choix (b) ; puis recette PO du 124 et décision du porteur du même jour :
plafond d'eau de la course du triathlon). Le moteur v12 donne **une seule** marge de 2 % du poids à tout le triathlon :
2 % − perte de la natation − perte des transitions, le reste réparti entre vélo et course au prorata de leur sueur
estimée et donné comme déficit toléré de leur calcul d'eau (`MultisportResult.sharedFluidDeficit`). L'eau de la course
est ensuite plafonnée à **800 mL/h** (`multisport.runMaxWaterMlPerHour`, nouveau paramètre) : l'eau retirée est
reportée sur le vélo, dans ses garde-fous. `parameters-v11.json` (dans `../engine-v11/`) est figé avant ce paramètre
(commit `cafb4b0`). Les séances simples sont **identiques à la v11**. Les corpus v7, v8, v9, v10 et v11 restent figés et
verts.

| Fichier | Contenu | Test |
|---|---|---|
| `cases.jsonl` | séances simples : les **3 224 cas du corpus v11, à l'identique**, recalculés par le moteur v12 | `GoldenCorpusV12Test` |
| `multisport.jsonl` | triathlon : les **285 cas du v11** (mêmes identifiants, entrées, ordre), recalculés par le moteur v12 | `GoldenMultisportCorpusV12Test` |

## `cases.jsonl`
Seule différence avec `../engine-v11/cases.jsonl` : les clés `engineVersion` valent 12 (3 075 succès). Vérifié par
`GoldenCorpusV12Test` (« no simple session output changes between v11 and v12 ») et, à la génération, hors code de
test : `engine-v11/cases.jsonl` dont `"engineVersion":11` est remplacé par `"engineVersion":12` (`sed`) est identique
octet pour octet à ce fichier (`cmp` : aucune différence). La seconde génération (plafond de la course) l'a reproduit
octet pour octet (`cmp`) ; il n'a pas été réécrit.

## `multisport.jsonl`
Format du v11 (README `../engine-v11/`), plus deux clés au niveau du triathlon :
- `sharedFluidDeficit` : `allowedMl` (2 % du poids), `swimMl`, `transitionsMl`, `remainingMl` (négatif si la natation
  et les transitions dépassent déjà 2 %), `bikeShareMl`, `runShareMl` (parts au prorata de la sueur, 0 si le reste est
  ≤ 0), `runWaterCapMlPerHour` (800), `movedToBikeMl` (eau retirée de la course par ce plafond et reportée sur le vélo,
  0 s'il ne lie pas), `bikeMl`, `runMl` (déficits finalement donnés aux segments = leur étape `ALLOWED_FLUID_DEFICIT` :
  vélo = max(0, part − report), course = (sueur − 800) × durée si le plafond lie), `steps` (`ALLOWED_FLUID_DEFICIT` du
  triathlon) ;
- `waterBeforeSharingMlPerHour` : `[vélo, course]`, eau (mL/h) du segment calculé **seul** (marge de 2 % par segment,
  l'eau du moteur v11), calculée par le test, à lire à côté de `segments[].hydration.waterMlPerHour` (après le partage
  et le plafond). **Pour chaque cas, l'eau de la course avant / après se lit donc dans la ligne.**

Règles revérifiées sur chaque succès, recalculées depuis le fichier (en plus de celles du v10 et du v11) : marge =
2 % × poids − sueur de la natation − transitions (débit du segment suivant) ; parts au prorata de la sueur du vélo et
de la course ; déficits du vélo et de la course comme ci-dessus, égaux à l'étape `ALLOWED_FLUID_DEFICIT` du segment ;
**eau de la course ≤ 800 mL/h** ; eau ≤ 80 % de la sueur et ≤ 1 200 mL/h ; eau totale < sueur du vélo et de la course ;
course ≤ son plafond de glucides du triathlon (60 / 90 g/h) ; `hydrationWarnings` = `[EXPECTED_LOSS_ABOVE_TARGET]` si et
seulement si cumul > 2 %, jamais sur un segment. `waterBeforeSharingMlPerHour` = eau du vélo et de la course du corpus
v11, cas par cas (test « the water before sharing is the v11 water of bike and run »).

## Génération
- Générateur : `GoldenCorpusGenerator` (`GoldenCaseFactory.v12()` et `GoldenMultisportFactory.v12()`, = v11), hors de
  la suite normale (`FUEL_GOLDEN_OUT`), refuse d'écraser un fichier existant.
- Première génération le 10/12/2026 sur `b93a2d8` (marge partagée seule) : `multisport.jsonl` `42ccda0c…902b`,
  3 404 807 octets ; remplacé avant toute publication du v12, sur décision écrite (recette PO du 124, décision du
  porteur du 10/12/2026).
- **Génération retenue**, une seule fois, le 10/12/2026 sur le commit `8cb76f6` (plafond de la course), dans un dossier
  temporaire (le générateur refuse d'écraser), puis `multisport.jsonl` copié ici :
  ```sh
  FUEL_GOLDEN_OUT="<dossier temporaire vide>" \
    ./gradlew :app:testDebugUnitTest --tests app.fuel.domain.golden.GoldenCorpusGenerator --rerun
  ```
- `cases.jsonl` : 3 224 cas, 12 688 567 octets, SHA-256
  `78f70dbaf399be38a5be60ae4dd26b11860a842d7b2e15415d24e133c7dfce87` (inchangé).
- `multisport.jsonl` : 285 cas, 3 428 454 octets, SHA-256
  `0a4c20cb721954b0817268d31b49f2a7b1ab4ede8c68402c528de1fe46562ce9`.

## Écarts avec le `multisport.jsonl` v11 (`eff79d60…`), script Node, comparaison champ par champ
- 285 cas, 274 succès, 11 saisies refusées (identiques). **Les 274 succès changent** dans l'eau du vélo et de la course
  (au moins l'étape `ALLOWED_FLUID_DEFICIT`), avec les deux nouvelles clés et `engineVersion`.
- **Eau prévue changée dans 227 cas** : tri-presets 52, tri-free 53, tri-catch-up 30, tri-surplus 10, tri-short 7,
  tri-short-segments 2, tri-run-cap 40, tri-cumulative-loss 33.
- **Avertissement de perte retiré dans 61 cas** (tri-presets 24, tri-free 16, tri-short 4, tri-short-segments 2,
  tri-run-cap 10, tri-cumulative-loss 5) ; jamais ajouté. Cas avertis : 221 en v11, **160 en v12**.
- Effet du seul plafond de la course (première génération `42ccda0c…` → celle-ci) : **147 cas reportent de l'eau de
  la course sur le vélo** ; 9 cas de plus sont avertis (tri-presets 4, tri-free 3, tri-run-cap 2 : 151 → 160), aucun
  n'en perd. Eau de la course maximale du fichier : 800 mL/h (1 200 avant le plafond).
- Aucun autre écart : natation, glucides (dont le plafond des glucides de la course, famille `tri-run-cap`),
  échéanciers, rattrapage, plafond total, conseils, récupération identiques (test « the v11 triathlon cases are kept
  and only the water of bike and run moves », exception `GoldenSharedWater`).

Eau de la course et du vélo (mL/h) et perte cumulée : v11 (2 % par segment) → v12 marge partagée seule → **v12 retenu**
(marge partagée et course ≤ 800 mL/h) ; report = eau retirée de la course et reportée sur le vélo (mL) :

| Cas | Situation | Course | Vélo | Perte | Report |
|---|---|---|---|---|---|
| `tri-presets-0001` | S, air par défaut | 300 → 300 → **300** | 300 → 300 → **300** | 1,35 → 1,35 → **1,35 %** | 0 |
| `tri-presets-0017` | M, air par défaut | 300 → 444 → **444** | 300 → 376 → **376** | 2,31 → 2,00 → **2,00 %** | 0 |
| `tri-presets-0018` | M, 30 °C | 300 → 813 → **800** | 300 → 688 → **697** | 3,33 → 2,00 → **2,00 %** | 11 |
| `tri-presets-0033` | L, air par défaut | 368 → 783 → **783** | 300 → 572 → **572** | 4,37 → 2,00 → **2,00 %** | 0 |
| `tri-presets-0034` | L, 30 °C | 721 → 1 114 → **800** | 538 → 814 → **814** | 4,51 → 2,18 → **3,12 %**, averti | 654 |
| `tri-presets-0049` | XXL, air par défaut | 745 → 832 → **800** | 376 → 480 → **480** | 4,81 → 3,29 → **3,51 %**, averti | 152 |
| `tri-presets-0050` | XXL, 30 °C | 1 098 → 1 114 → **800** | 579 → 643 → **643** | 4,89 → 4,21 → **6,35 %**, averti | 1 492 |
| `tri-free-0005` | saisie libre, course courte à la chaleur | 300 → 1 200 → **800** | 861 → 988 → **1 021** | 3,19 → 2,07 → **2,14 %**, averti | 160 |
| `tri-free-0049` | saisie libre, course courte à la chaleur | 300 → 1 200 → **800** | 1 038 → 1 062 → **1 062** | 3,79 → 2,94 → **3,25 %**, averti | 233 |
| `tri-run-cap-0001` | vélo 70.3, course 60 min | 300 → 694 → **694** | 300 → 507 → **507** | 3,42 → 2,00 → **2,00 %** | 0 |
| `tri-cumulative-loss-0016` | XXL 30 °C, forte sudation, 85 kg | 1 200 → 1 200 → **800** | 1 171 → 1 171 → **1 171** | 10,57 → 10,57 → **12,80 %**, averti | 1 900 |
| `tri-cumulative-loss-0027` | M 20 °C 60 %, 70 kg | 300 → 477 → **477** | 300 → 403 → **403** | 2,40 → 2,00 → **2,00 %** | 0 |
| `tri-cumulative-loss-0035` | natation de 4 h, 50 kg (reste −200 mL) | 300 → 459 → **459** | 300 → 309 → **309** | 2,77 → 2,60 → **2,60 %**, averti | 0 |

Le vélo n'absorbe le report que s'il est sous ses garde-fous. Avec le prorata, les deux segments boivent la même part
de leur sueur : une course au-delà de 800 mL/h signale souvent un vélo déjà proche de 80 % de sa sueur, et le report
reste alors en perte (L et XXL chauds : perte plus haute qu'avec la marge partagée seule).

Familles relues (CA du ticket) : `tri-cumulative-loss` (M de 10 à 25 °C à 2 % au plus, L et XXL chauds toujours
avertis, natation de 4 h : reste négatif, eau au plafond) et `tri-run-cap` (40 cas : course toujours ≤ 60 / 90 g/h et
≤ 800 mL/h).

## Comparaison
Comme aux v7 à v11, **sans aucune exception** : codes, noms, booléens à l'égalité exacte, listes dans l'ordre, nombres
à `1e-9` près en relatif.

## Rejeu des corpus v10 et v11 depuis la v12 (fichiers inchangés)
- `GoldenCorpusV11Test` : cas `DEFAULT` rejoués avec `../engine-v11/parameters-v11.json` (empreinte épinglée), seule
  exception `engineVersion` (figée à 11), comme aux v7 à v10.
- `GoldenMultisportCorpusV11Test` et `GoldenMultisportCorpusV10Test` : en plus de leurs exceptions, l'exception nommée
  du ticket 124, `GoldenSharedWater` (code de test), appliquée des deux côtés : bloc `hydration`, `targets.hydration` et
  `plan` du vélo et de la course, totaux `waterMl` / `sodiumMg`, `expectedBodyMassLoss`, `hydrationWarnings` et les deux
  clés du v12. Le partage est une formule ; le plafond de la course est un paramètre, mais absent des paramètres
  enregistrés il se relit à sa valeur par défaut (800) : un fichier de paramètres figé ne peut donc neutraliser ni l'un
  ni l'autre. Tout le reste (natation entière, glucides et leurs étapes, échéanciers, rattrapage, plafond total,
  conseils, récupération, avertissements du triathlon) est comparé tel quel. L'exception est bornée par
  `GoldenMultisportCorpusV12Test` : l'eau « avant le partage » recalculée en v12 est exactement l'eau figée du v11.
