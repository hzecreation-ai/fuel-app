# BUG-117 — Résultat Intervals.icu : les avertissements de santé passent sous le pli (au-dessous des chiffres)

- **Statut** : corrigé (developpeur, 02/12/2026, branche `feature/065-resultat-et-detail-du-calcul`, PR #81) — constaté en revue + QA du ticket 065 (PR #81)
- **Gravité** : moyenne (sécurité : aucun texte perdu, mais un avertissement de santé n'est plus visible sans défiler sur le résultat Intervals.icu, alors que « Enregistrer la séance » l'est)
- **Lié à** : ticket 065 (CA3), ticket 022 (maquette : « avertissements de sécurité avant les chiffres »), `docs/design/024-j-specs.md` §3.5

## Étapes
1. Branche 065, écran de 360 × 780 dp, police à 100 %.
2. Ouvrir depuis l'accueil une séance Intervals.icu un jour chaud (≥ 30 °C) ou qui déclenche un avertissement de santé (perte de poids au-delà du toléré, eau limitée par la sueur).
3. Regarder le résultat sans défiler (capture `065-resultat-intervals-*-apres.png` : le totem finit sous le dégradé de l'action).

## Attendu
Ticket 022 : sur le résultat Intervals.icu, les avertissements de sécurité sont **avant** les chiffres, visibles d'emblée (la séance arrive d'un appui depuis l'accueil, l'utilisateur n'a pas vu le formulaire).

## Obtenu
Le 065 applique la règle de la planche J à tous les résultats : totem, puis avertissements, puis conseil (CA3 « au-dessus du conseil »). Avec les deux bandeaux de source et de météo, le totem occupe tout l'écran : l'avertissement de chaleur ou `Safety` (corail) n'apparaît qu'après défilement. Avant le 065, il était juste sous les bandeaux, au-dessus des valeurs. Les textes sont inchangés et présents (vérifié par `ResultScreenQaTest`), seul l'ordre change.

## Pistes (au choix du PO / designer)
1. Garder l'ordre J (CA3 satisfait) : décision explicite que l'ordre du 022 est abandonné.
2. Résultat Intervals.icu : avertissements `Safety` (au moins) entre les bandeaux et le totem ; CA1 (totaux visibles sans défiler) alors à revérifier.
3. Rappel compact (icône + « 1 avertissement ↓ ») sous le titre quand un avertissement existe.

## Décision du PO (02/12/2026)

**Piste 2, étendue à tous les résultats.** Un avertissement de santé doit être lu avant les chiffres : sur Intervals.icu, la séance arrive d'un appui depuis l'accueil, l'utilisateur n'a saisi ni la température ni l'intensité et peut ignorer qu'il fera chaud. Le rappel compact (piste 3) est écarté : il ajoute un geste et ne délivre pas la consigne (ralentir, se mouiller, s'arrêter en cas de malaise). Ordre de la planche J abandonné pour ces seuls avertissements.

- **Avertissements de santé** = ceux en `Safety` (aujourd'hui `EXPECTED_LOSS_ABOVE_TARGET`, voir décision 1 du 065) **et** `HEAT_STRESS` (reste en `Warning` jaune, change seulement de place). Ils s'affichent **entre l'en-tête (titre, bandeaux de source et de météo) et le totem**, sur le résultat manuel comme sur le résultat Intervals.icu, `Safety` en premier.
- **Autres avertissements** (plafonds, bornes, eau limitée par la sueur, sodium relevé…) et « Horaires des prises à recalculer » : inchangés, sous le totem, au-dessus du conseil.
- CA1 est maintenu sans avertissement de santé ; avec un avertissement de santé, il est remplacé par le critère 3 ci-dessous (les totaux peuvent demander de défiler : la sécurité passe avant).

## Critères d'acceptation de la correction
1. Résultat Intervals.icu un jour chaud (≥ 30 °C, `HEAT_STRESS`), 360 × 780 dp, police à 100 % : le texte de chaleur, mot pour mot, est entièrement visible sans défiler, au-dessus du segment des glucides (test Compose : position verticale de l'avertissement < celle du totem, et bas de l'avertissement au-dessus du haut de la paire d'actions).
2. Même vérification pour `EXPECTED_LOSS_ABOVE_TARGET` (bloc corail) sur un résultat Intervals.icu et sur un résultat manuel ; si les deux sont présents, le bloc `Safety` est au-dessus du bloc chaleur.
3. Avec un avertissement de santé, à 100 % sur 360 × 780 : l'avertissement et au moins le segment des glucides en entier (besoin par heure et total) sont visibles sans défiler ; les trois segments restent atteignables en défilant, jamais masqués par la paire flottante en bas de défilement.
4. Sans avertissement de santé : CA1 du 065 inchangé (trois besoins par heure et trois totaux visibles sans défiler), test existant vert.
5. Un avertissement hors santé (ex. `WATER_LIMITED_BY_SWEAT_LOSS`, `CAPPED_AT_SOFT_CAP`) reste sous le totem et au-dessus du conseil (test d'ordre).
6. À 200 % : aucun texte d'avertissement tronqué ; l'avertissement de santé reste avant le totem.
7. Captures `065-resultat-intervals-*` et `065-resultat-chaleur-*` régénérées (clair, sombre, 100 %, 200 %) ; ajouter un cas Intervals.icu avec chaleur.

## Correction (developpeur, 02/12/2026)
- `ResultScreenModel` : `isHealthWarning` (`Safety` + `HEAT_STRESS`), `healthWarnings` (`Safety` d'abord, puis l'ordre du moteur), `otherWarnings`. `SAFETY_WARNINGS` = `EXPECTED_LOSS_ABOVE_TARGET` seul (décision 1 du 065).
- `ResultScreens.kt` : avertissements de santé entre l'en-tête (titre, bandeaux) et le totem, sur tous les résultats ; les autres et « Horaires des prises à recalculer » restent sous le totem, au-dessus du conseil. Aucun texte modifié.
- Tests (`ResultScreenTest`) : critère 1 `BUG-117 heat on an Intervals result is read before the figures, without scrolling` (chaleur au-dessus des glucides, au-dessus de l'action ; glucides entiers au-dessus de l'action = critère 3) ; critère 2 `BUG-117 safety block comes first, then heat, then the totem, manual and Intervals` ; critère 3 `BUG-117 the three segments stay reachable above the action when scrolled` ; critère 4 `CA1 three needs per hour and three totals are visible without scrolling, Intervals without health warning` et `CA1 manual result also fits` ; critère 5 `CA3 other warnings stay under the totem and above the advice` ; critère 6 `BUG-117 at 200 percent the health warning stays before the totem` + `ResultScreenQaTest` (aucun texte tronqué à 200 %). Modèle : `ResultScreenModelTest` (parcours de tous les `WarningCode`).
- `ResultScreenQaTest` : le test CA1 « nom très long » passe de 33 °C à 20 °C (CA1 vaut sans avertissement de santé, critère 4) ; aucun test retiré.
- Critère 7 : captures `065-resultat-intervals-*`, `065-resultat-chaleur-*` et nouveau cas `065-resultat-intervals-chaleur-*` régénérées (clair, sombre, 100 %, 200 %).
