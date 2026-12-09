# Corpus figé du moteur v10 (ticket 085-c, triathlon)

Décision écrite : fiche [085-c](../../../../../../docs/tickets/085-c-triathlon-moteur-multisport.md) et
[ADR 014](../../../../../../docs/decisions/014-seance-multisport-a-segments.md) § 2. Le moteur v10 ajoute le triathlon
(`MultisportEngine`, bloc `multisport` des paramètres) ; les séances simples sont **identiques à la v9**. Les corpus v7
(`../engine-v7/`), v8 (`../engine-v8/`, rejoué avec `parameters-v8.json`) et v9 (`../engine-v9/`, rejoué avec
`parameters-v9.json`) restent figés et verts.

| Fichier | Contenu | Test |
|---|---|---|
| `cases.jsonl` | séances simples : les **3 224 cas du corpus v9, à l'identique** (identifiants, entrées, paramètres, variantes, ordre), recalculés par le moteur v10 | `GoldenCorpusV10Test` |
| `multisport.jsonl` | triathlon : 250 cas (régénéré pour le plafond de la course, puis pour BUG-211 : voir « Génération ») | `GoldenMultisportCorpusV10Test` |

## `cases.jsonl`
Même format que les corpus v7 à v9 (README du v7, ajouts des v8 et v9). Seule différence avec `../engine-v9/cases.jsonl` :
les clés `engineVersion` valent 10 (3 075 succès). Vérifié par `GoldenCorpusV10Test` (« no simple session output changes
between v9 and v10 ») et, à la génération, par un contrôle hors code de test : `engine-v9/cases.jsonl` dont
`"engineVersion":9` est remplacé par `"engineVersion":10` est identique octet pour octet à ce fichier.

## `multisport.jsonl`
Une ligne JSON par cas : `id`, `family`, `note`, `parameters` (`DEFAULT`), `composition` (présent et vrai pour le
sous-ensemble), `request` (la `MultisportRequest` enregistrée dans `inputsJson`, par `PersistenceJson`), `expected`.

| Famille | Cas | Contenu |
|---|---|---|
| `tri-presets` | 64 | Sprint, M, 70.3, Ironman (durées types du PO) × natation Tempo / Course × vélo avec puissance (IF 0,90 / 0,85 / 0,78 / 0,70, FTP 230 W) / au ressenti Course × intestin entraîné non / oui × air par défaut / 30 °C 60 % ; 70 kg |
| `tri-free` | 60 | saisie libre tirée au sort, graine `GoldenMultisportFactory.SEED` = 20261209 (durées, transitions de 0 à 10 min, intensités, conditions) |
| `tri-catch-up` | 30 | natation Course de 20 à 100 min × vélo de 5 h à IF 0,60 / 0,75 / 0,85 × intestin entraîné : rattrapage complet, borné ou nul |
| `tri-surplus` | 10 | vélo au plafond (IF 1,0, 5 h) avec natation de 15 à 90 min, Ironman IF 0,70 et 0,80 : surplus abandonné ≤ 10 g et > 10 g |
| `tri-short` | 27 | total 74, 75, 76, 149, 150, 151 min × vélo IF 0,55 / 1,0 × course Facile / Course ; vélo ramené à 60 g/h ; rattrapage au-dessus du plancher ; vélo de 30 min avec déficit |
| `tri-short-segments` | 8 | vélo puis course de 29, 30, 31 min en format court ; course et vélo de 30 min hors format court |
| `tri-run-cap` | 40 | plafond de la course du triathlon (60 g/h, 90 g/h intestin entraîné ; décision du porteur du 09/12/2026) : vélo d'un 70.3 et d'un Ironman × course Course de 60 à 300 min × intestin entraîné, course Tempo de 285 min |
| `tri-invalid` | 11 | erreurs d'un segment (natation, vélo, course), transitions négatives, conditions communes hors bornes, cumul |

`expected` : `outcome` (`SUCCESS` / `INVALID`), `errors` ; sinon `engineVersion`, `totalDurationMinutes`, `t1Minutes`,
`t2Minutes`, `shortFormat`, `catchUp` `[déficit, ajouté, abandonné]`, `totalCarbsCap` `[g/h, g, retiré]`, `totals`,
`warnings`, `advice` (collation `[min g, max g, fenêtre min, au plus tard min]`), `recovery` `[min g, max g, min]`, et
`segments` (natation, vélo, course) : `leg`, durée, `baseCarbsGramsPerHour`, `adjustments`, `intakesDuring`,
`theoreticalCarbs` `[g/h, g]` (natation), `carbs` et `hydration` (valeurs, étapes, codes), `schedule` (réglages
d'échéancier du segment), `targets` (`compositionTargets()`), et pour le sous-ensemble `plan` (vélo et course :
`PlanComposer` sur les produits du corpus puis échéancier, piste de boisson et rappels avec les réglages du segment,
intervalles par défaut, 15 et 30 min — même format que les autres corpus). 120 cas dans le sous-ensemble.

Couverture exigée par le test : toutes les familles et tous les formats préremplis ; toutes les règles
`CarbAdjustment` sauf `TOTAL_CAP` (inatteignable avec les paramètres livrés, couvert par `MultisportTotalCapTest`) ;
`CATCH_UP_SURPLUS_DROPPED` ; format court et non court. Règles revérifiées sur chaque succès du fichier : natation sans
glucide ni eau, vélo sous son plafond, rattrapage ≤ déficit, total ≤ plafond total, fenêtres du vélo 15 / 0 min,
format court entre 30 et 60 g/h (ou 0), course ≤ 60 g/h (90 g/h intestin entraîné), avertissement si et seulement si
surplus > 10 g ; `capped` du vélo et de la course = 0 < cible < besoin, avec `CAPPED_AT_SOFT_CAP` si et seulement si
`capped` (BUG-211).

## Génération
- Générateur : `GoldenCorpusGenerator` (`GoldenCaseFactory.v10()` et `GoldenMultisportFactory.all()`), **hors de la
  suite normale** (variable d'environnement `FUEL_GOLDEN_OUT`), refuse d'écraser un fichier existant.
- Lancé **une seule fois** le 09/12/2026 sur le commit `59ea3e2` (branche `feature/085-c-triathlon-moteur`) :
  ```sh
  FUEL_GOLDEN_OUT="$PWD/app/src/test/resources/golden/engine-v10" \
    ./gradlew :app:testDebugUnitTest --tests app.fuel.domain.golden.GoldenCorpusGenerator --rerun
  ```
- `cases.jsonl` : 3 224 cas, 12 688 567 octets, SHA-256
  `ef0fceb9419b9c521c63721a7bd93dd1d4e2da4b3f00b9608c369d407584a63a`.
- `multisport.jsonl`, première génération (`59ea3e2`) : 210 cas, 2 499 708 octets, SHA-256
  `df596a771c55b21cb8f10b28da6060f00ee7b4943469af1f4146b35af87ab1eb` ; **remplacée** (non poussée, non fusionnée).
- **Régénération unique de `multisport.jsonl`** (décision du porteur du 09/12/2026, recette PO du 085-c, point 3 :
  plafond de la course du triathlon à 60 g/h, 90 g/h si l'intestin est entraîné) sur le commit `4e6bce1` : générateur
  lancé avec `FUEL_GOLDEN_OUT` vers un dossier temporaire, seul `multisport.jsonl` recopié ; le `cases.jsonl` produit
  est identique octet pour octet à celui-ci (séances simples inchangées). 250 cas (+ 40 `tri-run-cap`), 2 909 286
  octets, SHA-256 `8ce164c962e4a492a9e98b03719d9d8d665de7adea23995c67a93ce1bd73a5dc`. Par rapport à la première
  génération : 83 cas changés, tous hors format court (course plafonnée, `RUN_CAP`, ou étape `SOFT_CAP` de la course
  abaissée à 60 / 90 g/h), aucun en format court.
  **Remplacée** à son tour (non poussée, non fusionnée).
- **Régénération unique de `multisport.jsonl` pour BUG-211** (décision du chef de projet du 09/12/2026 : correction dans
  le moteur avant la fusion) sur le commit `930fb03` (correction `ba09c2c` et `930fb03`), même méthode (dossier
  temporaire, seul `multisport.jsonl` recopié, `cases.jsonl` produit identique). 250 cas, 2 911 582 octets, SHA-256
  `65aed977dc479f893625b58274c3d15c8405d1909fabdcbb0311c4a78838165c`. Par rapport à `8ce164c9…`, **178 cas changés**
  (tri-presets 48, tri-free 47, tri-catch-up 27, tri-run-cap 40, tri-surplus 10, tri-short 4, tri-short-segments 2), et
  seulement : `rawTargetGramsPerHour` et `capped` des glucides du vélo et de la course, `CAPPED_AT_SOFT_CAP` (41 → 134
  segments) ; dans 9 cas, un total au dernier chiffre près (au plus 1,4e-14 g : total du segment seul gardé quand le
  triathlon ne change pas sa cible). Aucune cible, aucun total arrondi, aucun ajustement ni conseil changé.

## Comparaison
Comme aux v7 à v9, **sans aucune exception** : codes, noms, booléens à l'égalité exacte, listes dans l'ordre, nombres
à `1e-9` près en relatif ; la `request` relue doit se réécrire à l'identique.
