# BUG-117 — Résultat Intervals.icu : les avertissements de santé passent sous le pli (au-dessous des chiffres)

- **Statut** : ouvert, à trancher par le PO — constaté en revue + QA du ticket 065 (PR #81)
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
