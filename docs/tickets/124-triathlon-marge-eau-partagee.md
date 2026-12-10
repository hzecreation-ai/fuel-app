# Ticket 124 — Moteur v12 : marge de 2 % partagée sur tout le triathlon

- **Statut** : Revue + QA verte (10/12/2026) ; relecture diététicien avant publication
- **Taille** : M
- **Type** : moteur (`:engine`, package `multisport`)
- **Priorité** : **bloquant pour le 085-d4** (triathlon visible) — décision du porteur du 10/12/2026 « viser 2 % sur tout le triathlon », sur recommandation du PO
- **Dépendances** : 123 (moteur v11, perte de poids attendue cumulée)
- **Bloque** : 085-d4
- **Source** : revue du PO du ticket 123 (`docs/revues/2026-12-10-123-po.md`, § 2, choix (b))

## Contexte
Depuis le moteur v11 (ticket 123), la perte de poids attendue est cumulée sur le triathlon (natation sans boisson, T1 et
T2 sans boisson au débit du segment suivant, vélo et course = sueur − eau prévue). Mais l'eau prévue de chaque segment
(`HydrationCalculator`, étape `ALLOWED_FLUID_DEFICIT`) tolère **2 % de perte sur ce segment** : un triathlon de 12 h est
planifié pour ≈ 4 à 5 %, et l'avertissement « perte attendue au-delà de 2 % » s'affiche sur tous les L et XXL, même à
10 °C, et sur la plupart des M. Or l'objectif < 2 % du poids vaut pour l'effort entier **[F]** (Sawka 2007 ; Thomas,
Erdman, Burke 2016) : l'appli ne doit pas prescrire un plan dont elle annonce elle-même qu'il dépasse l'objectif
(principe « prescrire, pas contrôler »), et un avertissement permanent perd sa valeur le jour où il compte (chaleur,
forte sudation).

## Objectif
Répartir **une seule** marge de 2 % du poids sur tout le triathlon, au lieu d'une marge par segment. Seule la répartition
de l'eau du vélo et de la course change ; les séances simples sont inchangées.

## Règle (revue du PO du 10/12/2026)
- Marge du triathlon = 2 % du poids (`hydration.allowedBodyMassLossFraction`) − perte de la natation − perte des
  transitions (T1, T2 : règle du ticket 123, validée par le PO le 10/12/2026 [P]).
- Le reste est réparti entre vélo et course **au prorata de la sueur estimée** de chaque segment **[P]** ; si le reste
  est ≤ 0, vélo et course visent leur plafond.
- Garde-fous inchangés : eau ≤ 80 % de la sueur estimée et ≤ 1 200 mL/h, la limite liée à la sueur passant avant le
  plancher de 300 mL/h. Boire **moins que la perte** reste garanti : aucun risque d'hyponatrémie ajouté **[F]**
  (Hew-Butler 2015 ; Hoffman et Stuempfle 2015).
- Point de vigilance digestif **[P]** : plus d'eau prévue sur la course, l'effort le moins tolérant. Le plafond de la
  course du triathlon (famille `tri-run-cap`) reste appliqué **après** le partage.
- Texte de l'avertissement au niveau du triathlon : clé `engine_warning_expected_loss_above_target_triathlon` (livrée au
  ticket 123), inchangée.

## Critères d'acceptation
- [x] Marge du triathlon = 2 % du poids − natation − transitions ; reste réparti entre vélo et course au prorata de la
  sueur estimée ; reste ≤ 0 ⇒ vélo et course à leur plafond. Étapes de calcul lisibles par le détail.
- [x] Garde-fous : sur chaque segment, eau ≤ 80 % de la sueur estimée et ≤ 1 200 mL/h ; la limite liée à la sueur passe
  avant le plancher de 300 mL/h ; eau totale prévue < sueur totale estimée (tests aux bornes).
- [x] Plafond de la course du triathlon (`tri-run-cap`) appliqué après le partage (test).
- [x] M et L tempérés (≤ 20 °C, sudation par défaut, 70 kg) : perte cumulée < 2 %, **aucun** avertissement ; XXL chaud
  (30 °C) : toujours averti (tests).
- [x] Avertissement `EXPECTED_LOSS_ABOVE_TARGET` toujours émis une fois au niveau du triathlon, jamais par segment ;
  règle « avertissement ⇔ perte cumulée > seuil » vérifiée sur chaque succès du corpus.
- [x] Séances simples inchangées (`cases.jsonl` v12 = v11 à `engineVersion` près, `cmp`).
- [x] **Version du moteur** incrémentée (v11 → v12), fichier de paramètres figé si un paramètre change, corpus v7 à
  v11 inchangés et verts (exception de rejeu nommée, étroite et justifiée comme au 123).
- [x] **Corpus multisport régénéré une fois** (`multisport.jsonl` v12) ; pour chaque cas, l'eau de la course **avant /
  après** le partage est visible (README v12 ou champ du corpus) ; familles `tri-cumulative-loss` et `tri-run-cap`
  relues.
- [x] Couverture `:engine` ≥ 90 %, package `multisport` à 100 % des branches.
- [x] Appli : l'eau affichée du vélo et de la course du résultat du triathlon est celle du moteur v12 (aucun calcul dans
  l'appli) ; avertissement du triathlon avec le texte du 123.
- [x] `engine/SOURCES.md` : règle de partage, garde-fous, sources ; limite connue du 123 retirée.
- [ ] Relecture par un diététicien du sport (Q12/R5) avant publication : seuil cumulé, transitions, répartition de la
  marge et eau de la course.

## Hors périmètre
Rattrapage de l'eau de la natation au-delà de la marge (pas de « reboire » ce qui est perdu) ; affichage de la perte par
segment ; tout changement des séances simples.

## Réalisation (développeur, 10/12/2026)
Branche `feature/124-triathlon-marge-eau` (partie de `develop` `a04fe07`), non poussée.

- **Moteur v12** (`b93a2d8`) : `MultisportEngine` calcule la marge (`MultisportResult.sharedFluidDeficit` :
  `allowedMl`, `swimMl`, `transitionsMl`, `remainingMl`, `bikeMl`, `runMl`, étape `ALLOWED_FLUID_DEFICIT` du triathlon)
  sur les segments calculés seuls (la sueur ne dépend pas du déficit toléré), puis recalcule le vélo et la course par
  `SessionEngine` avec leur part comme déficit toléré (`SessionEngine.calculate(input, déficit)`, **interne** au moteur ;
  `HydrationInput.allowedFluidDeficitMl`, `null` = séance simple). La part de chaque segment est son étape
  `ALLOWED_FLUID_DEFICIT` : le détail la lit déjà. Garde-fous, sodium, avertissements d'eau : ceux de
  `HydrationCalculator`, inchangés. Perte cumulée et avertissement du 123 inchangés (calculés sur les segments rendus).
  **Aucun paramètre ne change** (formule seulement) : pas de `parameters-v11.json` (rien à figer, comme au 123).
  `ENGINE_VERSION` 11 → 12 (historique dans `EngineInfo.kt`).
- **Corpus** (`50ada0c`, généré une fois sur `b93a2d8`) : `golden/engine-v12/cases.jsonl` 3 224 cas, SHA-256
  `78f70dba…ce87` = v11 octet pour octet avec `engineVersion` 11 → 12 (`sed` + `cmp`, aucune différence) ;
  `multisport.jsonl` 285 cas (ceux du v11), SHA-256 `42ccda0c…902b`, avec `sharedFluidDeficit` et
  `waterBeforeSharingMlPerHour` (eau du vélo et de la course **avant / après** le partage, dans chaque ligne). Sur 274
  succès : tous changent d'étape `ALLOWED_FLUID_DEFICIT`, **217 changent d'eau prévue**, **70 perdent l'avertissement**
  (221 avertis en v11, 151 en v12), aucun n'en gagne ; aucun autre écart (glucides, `tri-run-cap`, natation,
  échéanciers identiques). Détail et tableau avant / après : README v12. Corpus v7 à v11 inchangés (SHA-256 relus).
  Rejeu des corpus triathlon v10 et v11 : exception nommée `GoldenSharedWater` (eau et sodium du vélo et de la course,
  perte cumulée, clés du v12), bornée par le test « water before sharing is the v11 water ».
- **Appli** : rien à changer dans le code (les cartes lisent déjà `segment.result.hydration`) ; test d'écran ajouté.
- **Docs** : `engine/SOURCES.md` (règle, garde-fous, sources, effet chiffré, limite du 123 retirée), `docs/tests.md` § 143.

### Effet chiffré (70 kg, sudation par défaut, formats préremplis, 60 % sauf mention)
| Format | v11 (2 % par segment) | v12 (marge partagée) | Eau de la course v11 → v12 |
|---|---|---|---|
| M, air par défaut (20 °C, 50 %) | 2,31 %, averti | 2,00 %, non averti | 300 → 444 mL/h |
| M, 20 °C | 2,40 %, averti | 2,00 %, non averti | 300 → 477 mL/h |
| L, air par défaut | 4,37 %, averti | 2,00 %, non averti | 368 → 783 mL/h |
| L, 30 °C | 4,51 %, averti | 2,18 %, averti | 721 → 1 114 mL/h |
| XXL, air par défaut | 4,81 %, averti | 3,29 %, averti | 745 → 832 mL/h |
| XXL, 30 °C | 4,89 %, averti | 4,21 %, averti | 1 098 → 1 114 mL/h |

**Critère du PO tenu** : M et L jusqu'à 20 °C (5 à 20 °C, 30 à 80 % d'humidité) ≤ 2 % sans avertissement ; XXL chaud
toujours averti. Le plan vise **2 % pile** (comme une séance simple, comparaison stricte : pas d'avertissement), sauf
si l'eau reste au plancher de 300 mL/h (S, M au frais : sous 2 %).

### Points pour le PO / l'architecte
1. **XXL toujours averti, même à 10 °C** (2,6 à 2,7 %) : sur ≈ 12 h, la part non remplaçable de la sueur (20 %, garde-fou
   « ≤ 80 % ») dépasse à elle seule la marge. Conforme à la revue (« XXL chaud toujours averti ») ; à savoir pour la
   recette du 085-d4 : l'avertissement reste quasi permanent sur les XXL.
2. **Vigilance digestive [P]** : l'eau de la course double sur un L tempéré (368 → 783 mL/h) ; la limite liée à la sueur
   et 1 200 mL/h tiennent toujours. Le plafond des glucides de la course (`tri-run-cap`) est inchangé.
3. **ADR 014 § 2** dit « `SessionEngine` une fois par segment sportif » : le vélo et la course sont maintenant calculés
   deux fois (seuls pour la sueur, puis avec leur part), même `SessionInput`. Le principe (aucune règle de séance dans le
   triathlon, entrée inchangée) est respecté ; formulation à mettre à jour par l'architecte s'il le juge utile.
4. Détail du calcul du triathlon : `sharedFluidDeficit.steps` exposé, aucun écran de détail du triathlon ne l'affiche
   encore (comme `expectedBodyMassLoss.steps`, point ouvert du 123).
5. Relecture diététicien (Q12/R5) : non faite (avant publication).

### Comment tester
- `./gradlew :engine:test --tests '*MultisportSharedFluidMarginTest*' --tests '*MultisportExpectedLossTest*'` ;
  `./gradlew :app:testDebugUnitTest --tests 'app.fuel.domain.golden.*' --tests '*TriathlonScreensTest*'`.
- Preuve « séances simples inchangées » :
  `sed 's/"engineVersion":11/"engineVersion":12/g' app/src/test/resources/golden/engine-v11/cases.jsonl | cmp - app/src/test/resources/golden/engine-v12/cases.jsonl`.
- Suite complète (JDK 21) verte : app 2 701 (201 ignorés), data 222 (1 ignoré), engine 736, network 153, 0 échec ;
  spotless, lint, `:engine:check`, debug, release + `checkReleaseApiKeyEntryAbsent`. Couverture `:engine` 98,7 % ;
  `multisport` 0 branche manquée sur 117. Contre-épreuve (parts du vélo et de la course inversées) : 5 tests moteur et
  `GoldenMultisportCorpusV12Test` rouges ; annulée.
- Visuel : triathlon encore invisible (085-d4) ; le résultat d'un 70.3 à l'air par défaut n'affiche plus le bloc corail
  de perte, et l'eau de la course y est ≈ 780 mL/h.

## Revue + QA (10/12/2026)
Commits relus : `b93a2d8`, `50ada0c`, `f5f1e16` (branche `feature/124-triathlon-marge-eau`, non poussée).

**Verdict : vert.** Aucun bug bloquant ; points pour le PO et le diététicien ci-dessous.

### Revue de code
- `MultisportEngine.sharedFluidDeficit` conforme à la règle : 2 % × poids − natation − T1 − T2 (transitions au débit du
  segment suivant, comme `expectedLoss`), reste ≤ 0 ramené à 0, prorata de la sueur (débit × durée). Vélo et course
  recalculés par `SessionEngine.calculate(input, déficit)` (interne) : seule l'étape `ALLOWED_FLUID_DEFICIT` change ;
  garde-fous de `HydrationCalculator` intacts. Séance simple : `allowedFluidDeficitMl = null` ⇒ formule d'avant.
- Mineur (non bloquant) : `HydrationInput.allowedFluidDeficitMl` est un champ public d'une classe publique (seule la
  surcharge de `SessionEngine` est `internal`) ; sans usage hors moteur aujourd'hui.
- Exception `GoldenSharedWater` : bornée et nommée, mais elle retire **tout** le `plan` composé du vélo et de la course
  (pas seulement l'eau) au rejeu v10 / v11. Compensé : le v12 est comparé sans exception, et
  `waterBeforeSharingMlPerHour` = eau v11 (test). Constat QA : la composition change sur 150 des 240 plans vélo / course
  (glucides du plan composé différents sur 117, ex. `tri-presets-0017` course : 15 → 25 g pour une cible de 21 g),
  conséquence attendue de l'eau visée plus haute ; les **cibles** de glucides sont identiques partout.

### Vérifications
| Point | Résultat |
|---|---|
| Marge, prorata, reste ≤ 0, étape `ALLOWED_FLUID_DEFICIT` = part (recalcul indépendant en JS sur les 274 succès) | OK, 0 écart |
| Garde-fous vélo et course : eau ≤ 0,8 × sueur et ≤ 1 200 mL/h, plancher 300 sauf limite sueur ; eau totale < sueur totale | OK, 0 violation |
| Avertissement ⇔ `aboveTarget`, jamais par segment | OK |
| Glucides (blocs `carbs` des 3 segments, total) et `tri-run-cap` inchangés v11 → v12 | OK, 0 écart |
| `cases.jsonl` v12 = v11 à `engineVersion` près (`sed` + `cmp`) | OK, SHA `78f70dba…ce87` |
| Corpus v7 à v11 inchangés (`git diff` vide) | OK |
| `multisport.jsonl` régénéré en dossier temporaire (`FUEL_GOLDEN_OUT`) | identique, SHA `42ccda0c…902b` ; `cases.jsonl` aussi |
| Contre-épreuve 1 : `shared = remaining` (sans `maxOf(0, …)`) | rouge (`MultisportSharedFluidMarginTest` 1, `GoldenMultisportCorpusV12Test` 1) ; annulée |
| Contre-épreuve 2 : partage 50 / 50 au lieu du prorata | rouge (moteur 2, corpus 1) ; annulée, tests ciblés reverts verts |
| Suite complète JDK 21 `--rerun-tasks` (spotless, lint, app, data, engine + check, network, debug) | verte : app 2 701 (201 ignorés), data 222 (1 ignoré), engine 736, network 153, 0 échec |
| Release `INTERVALS_CLIENT_ID=fake-xxx` + `checkReleaseApiKeyEntryAbsent` | verte (tâches à jour, mêmes entrées) |
| Relecture diététicien (Q12/R5) | non faite, avant publication |

### Vigilance PO : eau de la course > 800 mL/h (corpus v12, 274 succès)
- **> 1 000 mL/h : 49 cas**, tous en chaleur (≥ 27 °C) ou sudation forte / grand gabarit :
  - 70.3 (HALF), 30 °C / 60 %, 70 kg : 721 → **1 114** mL/h (8 cas `tri-presets` 0034 à 0048) ;
  - IRONMAN (FULL), 30 °C / 60 %, 70 kg : 1 098 → 1 114 mL/h (8 cas, plus `tri-cumulative-loss` 0033, 0034) ;
  - `tri-cumulative-loss` HALF / FULL à 27–35 °C, 85 kg ou sudation forte : jusqu'à **1 200** (plafond) ;
  - plus fort saut : courses **courtes** en chaleur, la part de la marge au prorata étant petite :
    `tri-free-0005` (26 °C, 81 %, sudation forte, course 24 min) **300 → 1 200** ; `tri-free-0049` (35 °C, course
    35 min) **300 → 1 200** ; `tri-free-0058` (27 °C, 85 kg, 105 min) 439 → 1 128 ; `tri-free-0054` (sudation forte,
    91 kg) 498 → 1 092.
- **800 à 1 000 mL/h : 98 cas** :
  - air par défaut (20 °C, 50 %), 70 kg : 70.3 368 → **828**, IRONMAN 745 → **832** ; familles `tri-catch-up`,
    `tri-surplus`, `tri-run-cap` (course 60 à 300 min) : 832 mL/h, dont 300 → 832 sur courses de 60 et 90 min ;
  - Olympique (STANDARD), 30 °C / 60 %, 70 kg : 300 → **813 à 873** (8 cas) ;
  - 60 kg, 27–30 °C : 928 à 955.
- Tous restent ≤ 80 % de la sueur et ≤ 1 200 mL/h. À trancher par le PO / diététicien : tolérance digestive d'une
  course à 800–1 100 mL/h (au-delà des ≈ 400–800 mL/h usuels en course à pied), et le cas des courses courtes en chaleur
  où la part au prorata pousse l'eau au plafond dès le départ.

## Recette PO (10/12/2026)
**Verdict : réserve. Option (b), à faire dans le 124, donc dans le moteur v12, avant la fusion (sinon il faudra un v13 avant le 085-d4).**

- Règle de partage, garde-fous et sécurité acceptés : l'eau reste ≤ 80 % de la sueur et ≤ 1 200 mL/h, et le sportif boit toujours
  moins que ce qu'il perd, donc pas d'hyponatrémie ajoutée **[F]** (Hew-Butler 2015 ; Hoffman et Stuempfle 2015).
- Ce qui ne passe pas : 1 000 à 1 200 mL/h **en courant**, et une course courte en chaleur qui passe de 300 à 1 200 mL/h dès le départ
  (`tri-free-0005`, `tri-free-0049`). Ces débits dépassent la fourchette publiée de 0,4 à 0,8 L/h comme point de départ
  **[F]** (Sawka 2007, ACSM). Les troubles digestifs sont plus fréquents en course à pied qu'à vélo, et surtout en fin de
  triathlon **[F]** (Pfeiffer 2012 ; de Oliveira 2014). Un risque digestif sur le dernier segment n'est pas compensé par
  0,1 à 0,2 % de perte en moins **[P]**.
- Demande :
  - plafond propre à la course du triathlon : **800 mL/h** **[P]**, borne haute de la fourchette ACSM ;
  - la part de la course au-delà de ce plafond (en mL) est **reportée sur le vélo**, dans ses propres garde-fous
    (≤ 80 % de la sueur, ≤ 1 200 mL/h). Boire sur le vélo est mieux toléré et correspond à l'usage réel (boire plus à vélo
    pour préparer la course) **[P]** ;
  - ce qui ne peut pas être reporté reste en perte, avec l'avertissement du triathlon si la perte cumulée dépasse 2 %.
    Séances simples inchangées.
- Critères à ajouter :
  - eau de la course ≤ 800 mL/h sur tous les succès du corpus ;
  - `tri-free-0005` et `tri-free-0049` ≤ 800 ;
  - M et L tempérés toujours sans avertissement (L à l'air par défaut : course ≤ 800, le reste reporté sur le vélo) ;
  - tableau avant / après dans le README v12.
- C'est un vrai choix pour le porteur : la valeur par défaut est visible (D1) et il y aura plus d'avertissements en chaleur.
  Question : « Plafonner l'eau de la course du triathlon à 800 mL/h, en reportant le reste sur le vélo ? » Recommandation
  du PO : **oui**.
- Relecture par un diététicien du sport (Q12/R5) toujours requise avant publication, en particulier sur ce plafond et sur
  le report vers le vélo.
