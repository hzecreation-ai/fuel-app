# Corpus figé du calcul de séance — moteur v7 (ticket 109)

**Ne jamais régénérer ni modifier ces fichiers pour faire passer un test.** Un écart signalé par `GoldenCorpusTest`
veut dire que le calcul a changé : on corrige le code. Une régénération exige une **décision écrite** (fiche de ticket,
et ADR si le calcul change volontairement, par exemple `ENGINE_VERSION = 8`) ; elle oblige à changer l'empreinte
SHA-256 et le nombre de cas, constantes de `GoldenCorpusTest`, ce qui se voit en revue.

Origine : [ADR 013](../../../../../../docs/decisions/013-regles-par-sport-et-calcul-de-seance.md) § 3, fiche
[109](../../../../../../docs/tickets/109-corpus-fige-non-regression-moteur-v7.md). Le corpus protège les tickets 110 à
112 (porte d'entrée `SessionEngine`, règles par sport, échéancier par sport) : ils ne doivent changer aucun chiffre,
aucun avertissement, aucune erreur, aucun horaire.

## Fichiers
| Fichier | Contenu |
|---|---|
| `cases.jsonl` | une ligne JSON par cas (voir « Format ») |
| `parameters-v1.json` … `parameters-v7.json` | `EngineParameters.DEFAULT` sérialisé (configuration de `PersistenceJson`) au commit qui a fixé chaque `ENGINE_VERSION`, tel qu'une séance de cette version le porte dans `paramsJson` (copié de l'historique, jamais reconstruit) |

Commits sources des paramètres (premier commit portant `ENGINE_VERSION = N`) :

| Version | Commit | Remarque |
|---|---|---|
| 1 | `40e8bf5` | bloc `homemadeGel` (gels maison), ignoré à la relecture |
| 2 | `049881b` | gels maison retirés |
| 3 | `10de5c9` | boissons par 250 mL, `minDrinkPlanMinutes` et `minHydrationPlanMinutes` = 60 |
| 4 | `42deacc` | pic de la prévision (BUG-033), aucun paramètre changé |
| 5 | `44bf0fe` | `sodiumLowerTolerance`, `maxSolidsPerHourForDrinkSwap` |
| 6 | `cdbe1f2` | sorties courtes : 60 → 0 min ; pas de tables de plafond selon la durée |
| 7 | `e502b85` | plafond selon la durée ; courbe « intestin entraîné » **d'origine** (point 2 h → 80 g/h), corrigée ensuite sans changer de version (`f0b699a`, BUG-172) : elle diffère donc de `EngineParameters.DEFAULT` |

Extraction : pour chaque commit, `git archive` dans un dossier temporaire (module `:engine` seul), un test ajouté hors
dépôt écrit `Json { encodeDefaults = true; ignoreUnknownKeys = true }` (configuration de `PersistenceJson`, identique
à ces sept commits) appliqué à `EngineParameters.serializer()` et `EngineParameters.DEFAULT`.

## Génération
- Générateur : `app/src/test/kotlin/app/fuel/domain/golden/GoldenCorpusGenerator.kt`, **hors de la suite normale**
  (ignoré sans la variable d'environnement `FUEL_GOLDEN_OUT`) ; il refuse d'écraser un `cases.jsonl` existant.
- Lancé une seule fois le 08/12/2026 sur le commit `34f21ec` (branche `test/109-corpus-fige`) : code identique à
  `develop` `92defd7` (seuls des documents diffèrent), avant toute modification des tickets 110 à 112.
- Cas : grilles déterministes et tirage à graine fixe (`GoldenCaseFactory.SEED` = 20261208), catalogue de produits
  fixe (`GoldenProducts`).

## Format d'une ligne
`{ "id", "family", "note", "parameters": "DEFAULT" | "v1"…"v7", ["storage"], ["composition": true], "request", "expected" }`
- `request` : `SessionRequest` sérialisée par `PersistenceJson` (le test vérifie aussi que ce format ne bouge pas).
- `storage` (absent = séance telle qu'enregistrée) : variante de relecture par `SessionTargets.of` (`PARAMS_UNREADABLE`,
  `INPUT_UNREADABLE`, `TARGETS_DIFFER`, `ENGINE_VERSION_6`), pour atteindre chaque `TargetsSource`. Les cas `params-vN`
  sont relus avec le texte exact de `parameters-vN.json` et `engineVersion = N`.
- `expected` : `outcome` (`SUCCESS` / `INVALID`) ; `errors` (liste ordonnée) ; sinon `durationMinutes`,
  `engineVersion`, `carbs` (valeurs, `steps` en `[id, valeur]`, avertissements, hypothèses, récupération),
  `hydration` (valeurs, conditions, étapes, avertissements, hypothèses), `warnings` et `assumptions` fusionnés,
  `targets` (`source` et `CompositionTargets`) ; toujours `schedule` (`ScheduleParameters` effectifs).
- `plan` (sous-ensemble `composition`) : lignes proposées `[produit, quantité]`, raisons, totaux, jauges
  `[nutriment, prévu, cible, ratio, état]`, avertissements, piste hydratation (rythme par défaut), et pour l'intervalle
  par défaut (`preference: null`), 15 et 30 min : prises `[minute, portions]`, non placés, avertissements, rappels
  `[minute, n° de prise, + boire, n° de contenant, gorgée mL]` sans et avec gorgées.

## Comparaison
Codes, noms, booléens : égalité exacte, listes dans l'ordre. Nombres : `|a − b| ≤ 1e-9 × max(1, |b|)`. Le message
d'échec liste tous les écarts (`id : chemin : attendu …, obtenu …`), 50 lignes au plus, avec le total.
