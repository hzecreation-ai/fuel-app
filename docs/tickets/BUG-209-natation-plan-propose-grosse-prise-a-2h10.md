# BUG-209 — Natation 2 h 10 Seuil / Course à 22 °C : le plan proposé met 80 g sur un arrêt (CA6 du 119)

- **Statut** : ouvert (09/12/2026, développeur du ticket 119) — **signalé à l'architecte**, aucune tolérance ajoutée
- **Gravité** : mineure — l'appli **avertit** (`LARGE_INTAKE`, « Grosse prise d'un coup (80 g de glucides) ») ; rien de faux n'est caché, mais la règle du PO « la composition ne doit jamais arrondir au-dessus du plafond » n'est pas tenue sur ces deux cas
- **Lié à** : [119](119-moteur-v9-plafond-par-prise-natation.md) (CA6, avis du PO Q3), `SwimmingStopLoadTableTest` (`KNOWN_LARGE_INTAKES`)

## Constat (mesuré, `SwimmingStopLoadTableTest`, favoris du corpus, 70 kg, intervalle du sport 30 min)
| Séance | Arrêts | Cible v9 | Plan proposé | Prises de l'échéancier |
|---|---|---|---|---|
| Eau libre avec ravitaillement 2 h 10, Seuil, eau 22 °C | 2 | 115,6 g · 520 mL | 3 barres de 40 g + 1 eau 500 mL | 60 min : 40 g · 250 mL ; 90 min : **80 g** · 250 mL |
| Idem, Course | 2 | 120 g · 520 mL | idem | idem |

La cible par arrêt est sous le plafond (57,8 et 60 g). C'est la **composition** (`PlanComposer.proposePlan`, produits entiers) qui choisit 3 barres de 40 g pour 2 arrêts : aucune répartition de 120 g en 2 prises de 66 g au plus n'est possible avec ces produits. Les autres lignes du tableau (1 h 31 à 3 h, 22 et 30 °C) sont sous 66 g / 330 mL.

## Attendu (avis du PO, fiche 119, Q3)
« Si l'arrondi des produits dépasse 66 g ou 330 mL, on corrige la composition (en restant sous le plafond), pas la tolérance. »

## Pourquoi ce n'est pas corrigé dans le 119
La fiche (CA6) demande de s'arrêter et de le signaler à l'architecte : la correction touche `PlanComposer` (qui ne connaît ni les arrêts ni le plafond par prise : il faudrait lui passer `n` arrêts et `maxCarbsPerIntakeGrams`, ou contraindre la proposition par arrêt), donc la composition de **tous** les cas de natation avec prises figés dans le corpus v9 (régénération ou version 10). Décision d'architecture, hors du périmètre écrit du 119.

## Pistes (pour l'architecte)
1. `CompositionTargets` porte le nombre d'arrêts et le plafond par prise (lus dans le résultat de la séance) ; `proposePlan` refuse un ajout qui rendrait une répartition sous le plafond impossible (solides entiers : `ceil(unités / arrêts) × glucides par unité ≤ plafond × (1 + tolérance)`).
2. À défaut, l'échéancier répartit autrement (inchangé : il pose déjà unité par unité au moins chargé ; ici aucune répartition ne tient).
Dans les deux cas : corpus v9 à régénérer ou v10, `KNOWN_LARGE_INTAKES` à vider.
