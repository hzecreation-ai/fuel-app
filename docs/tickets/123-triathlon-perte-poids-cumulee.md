# Ticket 123 — Moteur : perte de poids attendue cumulée sur le triathlon

- **Statut** : Revue + QA verte (10/12/2026), prêt pour la PR ; relecture diététicien avant publication
- **Taille** : M
- **Type** : moteur (`:engine`, package `multisport`)
- **Priorité** : **bloquant pour le 085-d4** (triathlon visible) — décision du porteur du 10/12/2026, sur recommandation du PO
- **Dépendances** : 085-c (moteur v10, fusionné)
- **Bloque** : 085-d4
- **Source** : revue du PO des points du 085-d1, point 4, § « Risque santé à traiter avant 085-d4 » (`docs/revues/2026-12-10-085d1-po-points.md`)

## Contexte et risque
`EXPECTED_LOSS_ABOVE_TARGET` (perte de poids attendue au-delà de l'objectif de 2 % du poids) est calculé aujourd'hui **par segment** (`HydrationCalculator`, appelé par `SessionEngine` pour le vélo et la course). La perte n'est pas cumulée sur le triathlon : natation sans boisson, puis déficit du vélo, puis déficit de la course. Sur un L ou un XXL à la chaleur, chaque segment peut rester sous 2 % alors que le cumul le dépasse : l'appli n'avertit pas, alors qu'elle avertit pour une séance simple de même durée. Objectif < 2 % du poids **[F]** (Sawka 2007 ; Thomas, Erdman, Burke 2016).

## Objectif
Calculer dans le moteur la perte de poids attendue **cumulée** du triathlon (somme des pertes attendues des segments, natation comprise, rapportée au poids) et émettre l'avertissement au niveau du résultat du triathlon (`MultisportResult`), au lieu de par segment. Le calcul reste dans le moteur, jamais dans l'appli.

## Critères d'acceptation
- [x] Perte attendue de chaque segment (mL) = sueur estimée − eau prévue, la natation comprise (aucune boisson pendant la nage) ; transitions : sans boisson, au débit de sueur du segment suivant, **validée par le PO le 10/12/2026 [P]**, documenté dans `engine/SOURCES.md`.
- [x] Perte cumulée (% du poids) = somme des pertes des segments / poids ; exposée dans `MultisportResult` (champ et étape de calcul lisibles par le détail).
- [x] `EXPECTED_LOSS_ABOVE_TARGET` émis **une fois**, au niveau du triathlon, si la perte cumulée dépasse le seuil des paramètres (2 %) ; plus jamais par segment (retiré des avertissements des segments vélo et course, comme ceux de la natation).
- [x] Tests aux bornes : cumul juste sous le seuil (pas d'avertissement), juste au-dessus (avertissement) ; cas où chaque segment est sous 2 % mais le cumul au-dessus (avertissement : le cas du risque) ; natation seule au-dessus impossible à ignorer.
- [x] Séances simples inchangées (corpus `cases.jsonl` produit identique).
- [x] **Version du moteur** incrémentée (v10 → v11), `parameters-v10.json` figé avant la modification, corpus v7 à v10 inchangés et verts.
- [x] **Corpus multisport régénéré une fois** (`multisport.jsonl` v11), nouvelle famille de cas sur la perte cumulée (L et XXL à la chaleur, sudation forte), règle « avertissement ⇔ perte cumulée > seuil » vérifiée sur chaque succès.
- [x] Couverture `:engine` ≥ 90 %, package `multisport` à 100 % des branches.
- [x] Appli : le résultat du triathlon affiche l'avertissement du niveau triathlon (une seule fois) ; `TriathlonResultModel.warnings` lit le nouvel emplacement (test).
- [x] Texte propre au triathlon (revue du PO du 10/12/2026, § 2) : clé `engine_warning_expected_loss_above_target_triathlon`, utilisée seulement par le résultat du triathlon ; la séance simple garde `engine_warning_expected_loss_above_target` (test `TriathlonScreensTest`).
- [ ] Relecture par un diététicien du sport (Q12/R5) du seuil cumulé avant publication.

## Hors périmètre
Rattrapage de l'eau de la natation sur le vélo (l'eau n'est pas reportée, ticket 085-c) ; affichage de la perte par segment.

## Transitions T1 / T2 — règle validée par le PO le 10/12/2026 [P] (`docs/revues/2026-12-10-123-po.md` § 1)
**Règle appliquée** : une transition compte **sans boisson**, avec la sueur au débit du **segment suivant** (T1 au débit du vélo, T2 à celui de la course), × sa durée. Simple (aucun paramètre nouveau, rien à saisir) et prudente (on court en portant le vélo, on s'habille, souvent au soleil : le débit du segment qui commence est un ordre de grandeur raisonnable ; les négliger sous-estimerait la perte).

Effet chiffré (moteur v11, 70 kg, sudation par défaut, formats préremplis) :

| Cas | T1 + T2 | Perte des transitions | Cumul sans → avec transitions |
|---|---|---|---|
| XXL, 30 °C, 60 % | 8 + 5 min | 107 + 116 = 223 mL | 4,57 % → **4,89 %** (+ 0,32 point) |
| XXL, 30 °C, 60 %, forte sudation | 8 + 5 min | 161 + 174 = 335 mL | 8,76 % → 9,23 % (+ 0,48 point) |
| M, 20 °C, 60 % | 4 + 2 min | 96 mL | 2,27 % → 2,40 % |
| S, 30 °C, 60 % | 3 + 2 min | 110 mL | 1,77 % → 1,93 % |

L'effet (0,1 à 0,5 point) n'est pas négligeable devant un seuil de 2 % : 1/6 de la marge sur un XXL chaud. Il ne fait basculer l'avertissement que près du seuil (S chaud : de part et d'autre selon la durée de T2, cas du corpus `tri-cumulative-loss`).

## Constat du développeur — avertissement quasi systématique sur les formats longs (tranché : ticket 124, moteur v12)
L'eau prévue de chaque segment (`HydrationCalculator`, inchangé) est calculée pour **tolérer 2 % de perte sur ce segment** (étape `ALLOWED_FLUID_DEFICIT`). Un vélo ou une course long finit donc à ≈ 2 % chacun, et le cumul atteint 4 à 5 % : avec la règle du ticket, l'avertissement apparaît sur **tous** les L et XXL, même à 10 °C, et sur un M dès ≈ 15 °C (70 kg ; au-dessus de 2 % dès l'air par défaut, 20 °C, 50 %). C'est exact (c'est bien la perte attendue en suivant l'appli), mais l'avertissement devient permanent sur ces formats.

Mesures (70 kg, 60 % d'humidité, sudation par défaut) : S 0,96 % (10 °C) à 1,67 % (25 °C) ; M 1,63 % (10 °C), 2,02 % (15 °C), 2,40 % (20 °C), 2,87 % (25 °C) ; L 3,1 à 4,5 % ; XXL 4,2 à 4,9 %.

Piste (hors périmètre de ce ticket, nouvelle version du moteur) : **partager la marge de 2 % entre les segments** (déficit toléré du triathlon réparti au prorata de la sueur estimée) : l'eau prévue du vélo et de la course monterait, toujours ≤ 80 % de la sueur et ≤ 1 200 mL/h (aucun risque d'hyponatrémie ajouté) ; le cumul retomberait sous 2 % pour un M ou un L tempéré, l'avertissement resterait pour un XXL (la part non remplaçable de 20 % de la sueur suffit à dépasser 2 % sur 12 h). Décision du PO attendue avant le 085-d4.

## Réalisation (développeur, 10/12/2026)
Branche `feature/123-triathlon-perte-cumulee` (partie de `develop` `481ece7`), non poussée.

- **Moteur v11** (`6f6a0cc`) : `MultisportResult.expectedBodyMassLoss` (`ExpectedBodyMassLoss` : pertes en mL de la natation, T1, vélo, T2, course, total, poids, %, seuil, `aboveTarget`, étapes `BODY_MASS` / `EXPECTED_BODY_MASS_LOSS` pour le détail) et `MultisportResult.hydrationWarnings` (`EXPECTED_LOSS_ABOVE_TARGET` une fois si cumul > 2 %, comparaison stricte comme la séance simple). Code retiré des avertissements d'eau du vélo et de la course ; valeur et étape de perte du segment gardées. Seuil = `hydration.allowedBodyMassLossFraction` : **aucun paramètre ne change**, donc pas de `parameters-v10.json` (rien à figer). `ENGINE_VERSION` 10 → 11 (historique dans `EngineInfo.kt`), `engine/SOURCES.md` (section Triathlon : perte cumulée, transitions, limite connue).
- **Appli** (`c5f313c`) : `TriathlonResultModel.warnings` lit d'abord `result.hydrationWarnings` (union avec les segments, sans doublon) : l'avertissement (corail, `Safety`) s'affiche une fois, en premier. Aucun autre écran touché (le ravito du 085-d2 non plus).
- **Corpus** (`38e914f`, généré une fois sur `c5f313c`, reproduit à l'identique en dossier temporaire) : `golden/engine-v11/cases.jsonl` 3 224 cas, SHA-256 `50b19c60f0bde96149a94a6a296ffc5117a51322053aa1d2c01a3bd0bb823acf` = v10 octet pour octet avec `engineVersion` 10 → 11 (`sed` + `cmp`) ; `multisport.jsonl` 285 cas (250 du v10 + 35 `tri-cumulative-loss`), SHA-256 `eff79d6020336bafcbfc18ed726616f079e62a8f3378ce9678e2fdcb2e43f71f`. Sur les 250 cas du v10 (239 succès), **189 changent d'avertissement** (émis au niveau du triathlon ; retiré de 13 segments dans 12 cas) : tri-presets 52, tri-free 51, tri-catch-up 30, tri-surplus 10, tri-short 4, tri-short-segments 2, tri-run-cap 40 ; aucun autre écart. Corpus v7, v8, v9, v10 inchangés (SHA-256 vérifiés). Rejeu du v10 triathlon avec une exception nommée (formule, pas de paramètre) : voir README v11.
- **Couverture** : `:engine` 98,6 % des instructions ; package `multisport` 0 branche manquée sur 117.
- **Contre-épreuve** : `aboveTarget` forcé à faux ⇒ 6 tests moteur, 1 test appli et le corpus v11 rouges ; annulée.
- Détail des tests : `docs/tests.md` § 141.

### Comment tester
- `./gradlew :engine:test --tests '*MultisportExpectedLossTest*'` ; `./gradlew :app:testDebugUnitTest --tests 'app.fuel.domain.golden.*' --tests '*TriathlonResultModelTest*'`.
- Suite complète (JDK 21) verte : app 2 658 (201 ignorés), data 222 (1 ignoré), engine 724, network 153, 0 échec ; lint, spotless, debug, release + `checkReleaseApiKeyEntryAbsent`.
- Visuel : le triathlon est encore invisible (085-d4) ; le résultat d'un XXL à 30 °C montre un seul bloc corail « perte de poids attendue au-delà de 2 % ».

### Points ouverts
1. **PO** : règle des transitions (ci-dessus) et **constat de l'avertissement quasi systématique** sur L / XXL (et M dès ≈ 15 °C) ; piste « marge de 2 % partagée entre segments » = autre ticket, nouvelle version du moteur.
2. Détail du calcul du triathlon : `expectedBodyMassLoss.steps` est exposé mais aucun écran de détail du triathlon ne l'affiche encore (hors périmètre ; à reprendre avec le détail du triathlon).
3. Relecture diététicien (Q12/R5) du seuil cumulé et des transitions : non faite (avant publication).

## Revue + QA (10/12/2026)
**Verdict : vert**, prêt pour la PR (le triathlon reste invisible jusqu'au 085-d4, lui-même bloqué par le 124).

- **Revue de code** : perte d'un segment sportif = (sueur − eau prévue) × durée, natation à eau nulle (vérifié par test), T1 / T2 au débit de sueur du vélo / de la course × durée, total / poids (celui du vélo) ; comparaison stricte à `EPSILON` près, seuil lu dans `hydration.allowedBodyMassLossFraction` ; `withoutLossWarning` ne retire que `EXPECTED_LOSS_ABOVE_TARGET` du vélo et de la course, le reste de l'eau et du sodium intact ; `hydrationWarnings` une seule fois au niveau du triathlon. `ENGINE_VERSION` = 11, historique dans `EngineInfo.kt`. Rien de bloquant.
- **Exception de `GoldenMultisportCorpusV10Test`** : étroite et justifiée — seul le code `EXPECTED_LOSS_ABOVE_TARGET` est retiré des avertissements d'eau des segments figés, seules les clés `expectedBodyMassLoss` / `hydrationWarnings` sont retirées du recalcul, `engineVersion` figée vérifiée à 10 ; un test borne l'exception (les avertissements retirés suivaient exactement « perte du segment > 2 % »). Le reste (cibles, eau, sodium, étapes, plans) est comparé tel quel.
- **Corpus** : v7 à v10 inchangés (aucune ligne de diff, SHA-256 relus, dont v10 `cases` `ef0fceb9…` et `multisport` `65aed977…`) ; `cases.jsonl` v11 = v10 à `engineVersion` près (`sed` + `cmp` : identique) ; régénération en dossier temporaire : `cases.jsonl` `50b19c60…` et `multisport.jsonl` `eff79d60…`, identiques au dépôt.
- **Contre-épreuves** (annulées, `git diff` vide) : (1) T1 au débit de la natation au lieu du vélo ⇒ 1 test de `:engine` (multisport) rouge ; (2) avertissement de perte laissé sur la course ⇒ 3 tests moteur et `GoldenMultisportCorpusV11Test` rouges.
- **Décisions du PO appliquées** (`docs/revues/2026-12-10-123-po.md`) : règle des transitions « validée par le PO le 10/12/2026 [P] » (`engine/SOURCES.md`, KDoc de `ExpectedBodyMassLoss`, cette fiche) ; nouveau texte `engine_warning_expected_loss_above_target_triathlon` (texte exact du PO), choisi par `TriathlonResultModel.warningTextRes` et utilisé seulement par le résultat du triathlon, la séance simple garde le sien (test `TriathlonScreensTest` « XXL result - cumulative loss warning uses the triathlon text once… ») ; fiche **124** (moteur v12, marge de 2 % partagée sur tout le triathlon, bloquant pour le 085-d4) créée, ajoutée aux dépendances du 085-d4 ; limite connue de `SOURCES.md` renvoyée au 124.
- **Écart accepté** : critère « `parameters-v10.json` figé » non applicable (aucun paramètre ne change en v11, la formule seule change ; justifié au README v11).
- **Suite complète** (JDK 21, `--rerun-tasks`) verte : app 2 659 (201 ignorés), data 222 (1 ignoré), engine 724, network 153, 0 échec ; spotless, lint, `:engine:check`, `assembleDebug` ; `assembleRelease` + `checkReleaseApiKeyEntryAbsent` verts.
- **Non vérifié** : rendu sur appareil (triathlon invisible avant le 085-d4) ; relecture diététicien (Q12/R5), avant publication.
