# Corpus figé du calcul de séance — moteur v9 (ticket 119)

**Ne jamais régénérer ni modifier ces fichiers pour faire passer un test.** Un écart signalé par `GoldenCorpusV9Test`
veut dire que le calcul a changé : on corrige le code. Une régénération exige une **décision écrite** (fiche de ticket,
et ADR si le calcul change volontairement, par exemple `ENGINE_VERSION = 10`) ; elle oblige à changer l'empreinte
SHA-256 et le nombre de cas, constantes de `GoldenCorpusV9Test`, ce qui se voit en revue.

Origine : fiche [119](../../../../../../docs/tickets/119-moteur-v9-plafond-par-prise-natation.md) (CA10), plafond par
prise de la natation. Les corpus v7 (`../engine-v7/`) et v8 (`../engine-v8/`, rejoué avec `parameters-v8.json`) restent
intacts et verts ; ce corpus v9 a sa propre empreinte et son propre test.

## Fichiers
| Fichier | Contenu |
|---|---|
| `cases.jsonl` | une ligne JSON par cas, même format que le corpus v8 (voir `../engine-v7/README.md` et `../engine-v8/README.md`) avec l'ajout ci-dessous |

Les paramètres enregistrés sont lus dans `../engine-v7/` (v1 à v7) et `../engine-v8/` (v8), non copiés.

## Contenu
- **3 224 cas** : les **3 073 cas du corpus v8, à l'identique** (mêmes identifiants, entrées, paramètres, variantes,
  ordre ; vérifié par `GoldenCorpusV9Test`), recalculés par le moteur v9 ; puis **151 cas** de la famille
  `swim-intake-cap`, tous dans le sous-ensemble composition / échéancier :

| Famille | Cas | Contenu |
|---|---|---|
| `swim-intake-cap` | 144 | eau libre avec ravitaillement × 91, 94, 95, 100, 104, 105, 120, 130, 150, 151, 180, 240 min × Tempo, Seuil, Course × eau 22 et 30 °C × intestin entraîné non / oui |
| `swim-intake-cap` | 5 | 3 h Course, eau 22 °C, intestin entraîné, intervalle imposé de 20, 30, 35, 40, 45 min (CA5) |
| `swim-intake-cap` | 2 | 1 h 31 et 1 h 34 Seuil, eau 22 °C, intervalle imposé de 40 min : aucun arrêt (CA7) |

- Sous-ensemble composition / échéancier : 697 cas (les 546 du v8 et les 151 de `swim-intake-cap`).

## Ajout au format
- Cas : clé facultative `scheduleIntervalMinutes` (intervalle choisi sur l'écran Horaires), écrite **seulement** pour
  les 7 cas à intervalle imposé ; absente = intervalle du sport.
- `plan.chosenInterval` : échéancier et rappels à cet intervalle, passé tel quel à `IntakeScheduler.schedule` (comme
  `ScheduleViewModel`), même format qu'une entrée de `plan.intakes` ; absent sans `scheduleIntervalMinutes`.
- Natation : le bloc `schedule` porte `largeIntakeCarbsGrams` (66) et `largeIntakeWaterMl` (330) ; à terre, ces clés
  sont absentes (`ScheduleParameters` inchangé).

## Écarts avec le corpus v8 (CA8, vérifiés par `GoldenCorpusV9Test`)
Hors `engineVersion` (8 → 9) :
- **186 cas** changent de résultat, **tous** de natation en eau libre avec ravitaillement et prises permises
  (`swim-reference` 11, `swim-durations` 14, `swim-intensity` 60, `swim-profiles` 40, `swim-water` 26,
  `swim-random` 35) ;
- **514 cas** de natation (avec ou sans prise, invalides compris : le bloc est écrit pour tout cas) ont en plus le bloc `schedule` complété des deux seuils
  d'alerte ; aucun cas à terre ne change.

## Génération
- Générateur : `GoldenCorpusGenerator` (`GoldenCaseFactory.v9()`), **hors de la suite normale** (variable
  d'environnement `FUEL_GOLDEN_OUT`), refuse d'écraser un `cases.jsonl` existant.
- Lancé **une seule fois** le 09/12/2026 sur le commit `eb535a7` (branche `feature/119-moteur-v9-plafond-prise`, moteur
  v9, avec la fabrique et le format v9 non encore commités, commités avec ce fichier) :
  ```sh
  FUEL_GOLDEN_OUT="$PWD/app/src/test/resources/golden/engine-v9" \
    ./gradlew :app:testDebugUnitTest --tests app.fuel.domain.golden.GoldenCorpusGenerator --rerun
  ```
- Première génération : 3 224 cas, 12 680 568 octets, SHA-256
  `07335d82b1dedca548f82ca1fb809355af3bd62fdc4710a7a1b717bae57fcdfd` (commit `e39e97f`).
- **Régénéré une fois** le 09/12/2026 pour BUG-209 (décision de l'architecte et du PO, consignée dans la fiche du bug :
  la v9 n'a jamais été livrée, pas de v10), sur le commit du correctif `2a872d7` (même commande, après suppression de
  l'ancien fichier) : 3 224 cas, 12 682 417 octets, SHA-256
  `5a586c9d9d1815cd0ad54c088f6a51c0a5cfb5ce7bc0d03b418a638a586736b0`.

## Régénération BUG-209 (écarts avec `e39e97f`)
Mêmes entrées, identifiants et ordre. **41 cas** changent, tous de natation en eau libre avec ravitaillement et prises
permises, et seulement dans `plan` (lignes, totaux, jauges, raisons, hypothèses, échéanciers) ; calcul de la séance et
étapes identiques : `swim-reference-0012`, `swim-random-0033` et 39 cas `swim-intake-cap` (49 à 60, 79 à 82, 85 à 90,
93, 94, 103, 104, 107, 108, 115, 116, 118 à 120, 127, 128, 131, 132, 140, 144). Aucun cas sans
`scheduleIntervalMinutes` n'a plus `LARGE_INTAKE` à l'intervalle du sport (7 l'avaient) ; les intervalles imposés le
gardent. Le nombre de cas v8 → v9 changés hors `schedule` reste 186.

## Comparaison
Comme aux v7 et v8, **sans aucune exception** : codes, noms, booléens à l'égalité exacte, listes dans l'ordre, nombres
à `1e-9` près en relatif ; les codes du plafond par prise (`INTAKE_STOPS`, `MAX_CARBS_PER_INTAKE`,
`CARBS_INTAKE_CAP_PER_HOUR`, `MAX_WATER_PER_INTAKE`, `WATER_INTAKE_CAP_PER_HOUR`, `CARBS_LIMITED_BY_INTAKE_SIZE`,
`WATER_LIMITED_BY_INTAKE_SIZE`) doivent y être atteints ; `LARGE_INTAKE` est un code de l'échéancier, atteint dans
`plan.chosenInterval`.

## Rejeu depuis la v10 (ticket 085-c)
Décision écrite : fiche [085-c](../../../../../../docs/tickets/085-c-triathlon-moteur-multisport.md) et ADR 014 § 2
(même méthode que le corpus v8 au ticket 119). Le moteur v10 ajoute le bloc `multisport` aux paramètres ; les séances
simples ne changent pas, mais ce corpus est rejoué **avec les paramètres du moteur v9**, comme une séance enregistrée
en v9.
- `parameters-v9.json` : `EngineParameters.DEFAULT` sérialisé par `PersistenceJson` (`encodeDefaults`,
  `ignoreUnknownKeys`), produit **sur la base du ticket** (commit `21db251`, `ENGINE_VERSION = 9`), avant toute
  modification du moteur, par un test temporaire hors dépôt. 8 182 octets, SHA-256
  `7f382c7efa0c0193851ed2a877c6d5d4594a8c9ed556198cda8594a2b1f56fc5` (vérifié par `GoldenCorpusV9Test`).
- `GoldenCorpusV9Test` relit les cas `DEFAULT` avec ce fichier (`GoldenParameters.V9`) ; la séance est enregistrée
  comme à l'époque (`toSessionEntity` avec ces paramètres). Les cas `v1` … `v7` gardent leurs fichiers.
- `cases.jsonl` **inchangé** : 3 224 cas, SHA-256 `5a586c9d…736b0`. Une seule exception, celle déjà admise aux corpus
  v7 et v8 : les clés `engineVersion` figées à 9 sont comparées à `ENGINE_VERSION`.
