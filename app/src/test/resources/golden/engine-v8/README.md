# Corpus figé du calcul de séance — moteur v8 (ticket 084-c)

**Ne jamais régénérer ni modifier ces fichiers pour faire passer un test.** Un écart signalé par `GoldenCorpusV8Test`
veut dire que le calcul a changé : on corrige le code. Une régénération exige une **décision écrite** (fiche de ticket,
et ADR si le calcul change volontairement, par exemple `ENGINE_VERSION = 9`) ; elle oblige à changer l'empreinte
SHA-256 et le nombre de cas, constantes de `GoldenCorpusV8Test`, ce qui se voit en revue.

Origine : fiche [084-c](../../../../../../docs/tickets/084-c-natation-moteur-regles-version-8.md) (CA8), décision D9
du 084 : le corpus v7 (`../engine-v7/`) reste intact et vert ; ce corpus v8 a sa propre empreinte et son propre test.

## Fichiers
| Fichier | Contenu |
|---|---|
| `cases.jsonl` | une ligne JSON par cas, même format que le corpus v7 (voir `../engine-v7/README.md`) avec les ajouts ci-dessous |
| `parameters-v8.json` | `EngineParameters.DEFAULT` du moteur v8 sérialisé par `PersistenceJson` (ajouté au ticket 119, voir « Rejeu depuis la v9 ») |

Les paramètres enregistrés `parameters-v1.json` … `parameters-v7.json` sont lus dans `../engine-v7/` (non copiés).

## Contenu
- **3 073 cas** : les **2 553 cas du corpus v7, à l'identique** (mêmes identifiants, entrées, paramètres, variantes,
  ordre ; vérifié par `GoldenCorpusV8Test` et `GoldenCorpusTest`), recalculés par le moteur v8 ; puis **520 cas de
  natation** :

| Famille | Cas | Contenu |
|---|---|---|
| `swim-durations` | 78 | piscine, eau libre sans / avec ravitaillement × 30, 60, 74, 75, 89, 90, 91, 120, 121, 150, 151, 180, 240 min × intestin entraîné |
| `swim-water` | 78 | les trois situations × eau absente, 15, 18, 21, 22, 24, 24,1, 26, 28, 28,1, 30, 0, 40 °C × combinaison (3 h) |
| `swim-intensity` | 75 | niveaux et RPE 1 à 10 : eau libre avec ravitaillement (1 h 45, 3 h, intestin entraîné) et piscine 2 h |
| `swim-profiles` | 40 | profil de sudation × poids × air saisi ou non (la perte dans l'eau ne les lit pas) |
| `swim-reference` | 27 | cas nommés de la fiche 084 (CA3 à CA9, Q3 à Q11) |
| `swim-invalid` | 22 | contrôles du catalogue (eau hors natation, lieu manquant, ravitaillement hors eau libre), eau hors bornes, cumuls |
| `swim-random` | 200 | tirage à graine fixe `GoldenCaseFactory.SWIM_SEED` = 20261284 |

- Sous-ensemble composition / échéancier : 546 cas (ceux du v7, tous les `swim-reference` et `swim-durations`, les
  40 premiers `swim-random`, un cas sur quatre des autres familles valides de natation).

## Ajouts au format (natation seulement)
Écrits **seulement hors de leur valeur commune**, si bien qu'une séance à terre a exactement les clés du v7 :
- `request` : `waterVenue`, `waterTemperatureCelsius`, `wetsuit`, `feedSupport` (absents à leur valeur par défaut) ;
- `expected.intakesDuring` : raison de « rien pendant » (`NO_FEED_SUPPORT`, `DURATION`), absent si les prises sont
  permises ;
- `expected.advice` : conseils `before`, collation `snack` `[min g, max g, fenêtre min]`, `after`, `warnings` ;
  absent sans conseil ;
- `expected.hydration.conditions.water` : `{temperatureCelsius, wetsuit}` pour une sudation dans l'eau ;
- `plan` : `null` pour une séance sans prise pendant (la composition n'a rien à proposer ; `PlanComposer` exige
  l'étape `WATER_CEILING`, absente sans prise — composition de la natation au 084-g) ; sans boisson en continu
  (natation), pas de piste de boisson (`hydration: null`) et les boissons sont des prises de l'échéancier, avec
  l'intervalle du sport (30 min, prioritaire sur la préférence rejouée).

## Génération
- Générateur : `GoldenCorpusGenerator` (`GoldenCaseFactory.v8()`), **hors de la suite normale** (variable
  d'environnement `FUEL_GOLDEN_OUT`), refuse d'écraser un `cases.jsonl` existant.
- Lancé **une seule fois** le 08/12/2026 sur le commit `e497165` (branche `feature/084-c-natation-regles-v8`) :
  ```sh
  FUEL_GOLDEN_OUT="$PWD/app/src/test/resources/golden/engine-v8" \
    ./gradlew :app:testDebugUnitTest --tests app.fuel.domain.golden.GoldenCorpusGenerator --rerun
  ```
- Résultat : 3 073 cas, 11 823 379 octets, SHA-256
  `c51f9d366f36fba8b004011aa3d6508a99420fd393c658914730df43842ad6aa`.

## Comparaison
Comme au v7, **sans aucune exception** : codes, noms, booléens à l'égalité exacte, listes dans l'ordre, nombres à
`1e-9` près en relatif ; les codes de l'eau (`WATER_*`, `WARM_WATER`, `BODY_MASS_USED_IN_WATER`, étapes de l'eau,
contrôles du catalogue) doivent y être atteints.

## Rejeu depuis la v9 (ticket 119)
Décision écrite : fiche [119](../../../../../../docs/tickets/119-moteur-v9-plafond-par-prise-natation.md), D3. Le moteur
v9 change les paramètres par défaut de la natation (plafond par prise) : rejoués avec `EngineParameters.DEFAULT` actuel,
les cas de natation avec ravitaillement de ce corpus changeraient. Ils sont donc rejoués **avec les paramètres du
moteur v8**, comme une séance enregistrée en v8.
- `parameters-v8.json` : `EngineParameters.DEFAULT` sérialisé par `PersistenceJson` (`encodeDefaults`,
  `ignoreUnknownKeys`), produit **sur la base du ticket** (commit `93f9664`, `ENGINE_VERSION = 8`), avant toute
  modification du moteur, par un test temporaire hors dépôt. 8 124 octets, SHA-256
  `4e92827c738465e4b1e18cfbb1b18cf93c8a661b8bb4895ea0b732f7ace7cdd6` (vérifié par `GoldenCorpusV8Test`).
- `GoldenCorpusV8Test` relit les cas `DEFAULT` avec ce fichier (`GoldenParameters.V8`) ; la séance est enregistrée
  comme à l'époque (`toSessionEntity` avec ces paramètres). Les cas `v1` … `v7` gardent leurs fichiers.
- `cases.jsonl` **inchangé** : 3 073 cas, SHA-256 `c51f9d36…2ad6aa`. Une seule exception, celle déjà admise au corpus
  v7 : les clés `engineVersion` figées à 8 sont comparées à `ENGINE_VERSION`.
