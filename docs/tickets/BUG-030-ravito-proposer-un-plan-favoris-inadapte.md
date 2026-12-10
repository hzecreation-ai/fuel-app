# BUG-030 — « Proposer un plan » à partir des favoris donne un résultat inadapté

- **Statut** : terminé (fusionné, PR #9, 28–29/11/2026) ; était en revue (branche `fix/BUG-030-proposer-un-plan`) — signalé par le porteur en test sur S25 (28/11/2026)
- **Gravité** : majeure (fonction cœur RAV-2)
- **Lié à** : 006 (`PlanComposer.proposePlan`), 013 (écran composition)

## Constat
Sur une séance ouverte, « Proposer un plan » à partir des favoris « ne fonctionne pas bien ».

## À faire
1. Reproduire avec plusieurs séances (vélo 1 h 30 / 3 h, course 2 h, chaleur) et des jeux de favoris réalistes (gel 25 g, barre 40 g, bidon 500 mL boisson, pastille de sel).
2. Vérifier : cible glucides atteinte quand c'est possible, répartition solides/boissons sensée, eau et sodium, demi-bidons (hypothèse M4 validée « bidons entiers » à reconsidérer si c'est la cause), gels maison, raisons affichées quand une cible n'est pas atteinte, cohérence avec les plafonds de sécurité.
3. Corriger l'algorithme (moteur) et/ou l'écran ; tests de non-régression avec les cas reproduits.

## Reproduction (28/11/2026)
Favoris : gel 25 g, barre 40 g, bidon 500 mL (30 g), pastille de sel 215 mg ; `PlanComposer.proposePlan` avec les cibles du calculateur.

| Séance | Cible C / eau / Na | Plan proposé | Problème |
|---|---|---|---|
| Vélo 1 h 30, RPE 5 | 52,5 g / 450 mL / 383 mg | 1 barre, 1 sel (40 g, **0 mL**, 215 mg) | aucun bidon : 500 mL > cible + 10 % (495) ; glucides sous la cible alors que 2 gels (50 g) conviennent |
| Vélo 3 h, RPE 6 | 188 g / 1 240 mL / 1 054 mg | 3 barres, 2 bidons, 5 sels | eau 1 000 mL (un 3ᵉ bidon dépasse, ½ bidon jamais proposé) |
| Course 2 h, RPE 6 | 95 g / 600 mL / 510 mg | 1 gel, 1 barre, 1 bidon, 2 sels | eau 500 mL, sodium 430 mg (sous la cible) |
| Vélo 3 h, 32 °C | 188 g / 2 190 mL / 1 862 mg | 2 barres, 4 bidons, 8 sels | correct (avertissement glucose : ratio des génériques inconnu) |
| Course 2 h, 30 °C | 100 g / 1 096 mL / 932 mg | 1 barre, 2 bidons, 4 sels | correct |

Sans pastille de sel, le sodium reste à 0 (génériques sans sodium) : la raison est affichée, comportement attendu.

## Causes identifiées
1. **Eau** : un ajout n'est permis que sous « cible + 10 % » ; un bidon entier qui dépasse de peu est refusé, même sous le plafond conseillé ⇒ 0 mL sur une sortie de 1 h 30.
2. **Bidons entiers** (hypothèse M4) : ½ bidon jamais proposé alors que l'écran sait l'ajouter ⇒ eau sous la cible sur 3 h.
3. **Glucides** : glouton « plus grosse unité d'abord » ⇒ 1 barre (40 g) au lieu de 2 gels (50 g) quand la barre suivante dépasse.

## Correction (validée par le porteur le 28/11/2026, hypothèses D1 du 006 révisées)
1. Étape eau : dernier ajout permis s'il rapproche de la cible, sous le plafond conseillé (jamais au-delà).
2. Boissons proposées par ½ bidon.
3. Étape glucides : essayer chaque solide en premier (fructose d'abord au-delà de 60 g/h) et garder le plan le plus proche de la cible, à unités égales le plus court.
Plafonds de sécurité inchangés ; `ENGINE_VERSION` inchangé (tables identiques).

Réalisé dans `PlanComposer.proposePlan` ; la limite de 200 unités compte désormais les ½ bidons.

## Résultat après correction
| Séance | Plan proposé | Jauges glucides / eau / sodium |
|---|---|---|
| Vélo 1 h 30 | 1 gel, 1 bidon, 1 sel (55 g, 500 mL, 215 mg) | dans la cible / au-dessus (sous le plafond conseillé) / sous la cible |
| Vélo 3 h | 3 barres, 2,5 bidons, 5 sels | les trois dans la cible |
| Course 2 h | 1 gel, 1 barre, 1 bidon, 2 sels | dans la cible / sous / sous (raisons affichées) |
| Vélo 3 h, 32 °C | 2 barres, 4 bidons, 8 sels | les trois dans la cible |
| Course 2 h, 30 °C | 1 barre, 2 bidons, 4 sels | les trois dans la cible |

- Tests : `ProposalRealisticCasesTest` (app, les 5 cas) ; `PlanComposerQaTest` vert, propriété « quantités entières » remplacée par « unités entières, ½ bidon pour une boisson », 9,5 bidons dans le cas sans estimation ; `PlanComposerTest` : 3 h à 50 g/h ⇒ 6 gels (150 g, la cible) au lieu de 4 barres (160 g).
- Tester : séance vélo 1 h 30 avec les favoris ci-dessus ⇒ « Proposer un plan » donne un bidon et des glucides dans la cible.
