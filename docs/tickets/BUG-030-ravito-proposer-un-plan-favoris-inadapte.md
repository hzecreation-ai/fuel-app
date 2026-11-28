# BUG-030 — « Proposer un plan » à partir des favoris donne un résultat inadapté

- **Statut** : ouvert — signalé par le porteur en test sur S25 (28/11/2026) ; **à reproduire et préciser** (séance, favoris et plan obtenu à demander au porteur si non reproductible)
- **Gravité** : majeure (fonction cœur RAV-2)
- **Lié à** : 006 (`PlanComposer.proposePlan`), 013 (écran composition)

## Constat
Sur une séance ouverte, « Proposer un plan » à partir des favoris « ne fonctionne pas bien ».

## À faire
1. Reproduire avec plusieurs séances (vélo 1 h 30 / 3 h, course 2 h, chaleur) et des jeux de favoris réalistes (gel 25 g, barre 40 g, bidon 500 mL boisson, pastille de sel).
2. Vérifier : cible glucides atteinte quand c'est possible, répartition solides/boissons sensée, eau et sodium, demi-bidons (hypothèse M4 validée « bidons entiers » à reconsidérer si c'est la cause), gels maison, raisons affichées quand une cible n'est pas atteinte, cohérence avec les plafonds de sécurité.
3. Corriger l'algorithme (moteur) et/ou l'écran ; tests de non-régression avec les cas reproduits.
