# BUG-042 — Ravito : la proposition de plan ne fait pas le meilleur choix de produits

- **Statut** : à analyser — remarque du porteur (30/11/2026)
- **Gravité** : majeure (cœur de l'appli)
- **Dépendances** : 006 (moteur de composition), BUG-030 (proposition de plan revue), 028, 029

## Constat (porteur)
« Le calcul du ravito n'est pas top : il ne fait pas le meilleur choix dans les produits. »

## À faire
1. **Reproduire avec le porteur** : relever 2 ou 3 séances réelles (sport, durée, conditions), les produits disponibles et ce que l'appli propose, puis noter ce que le porteur attendait.
2. **Analyse PO** : définir les critères de « meilleur choix » et leur ordre de priorité. Par exemple :
   - atteindre la cible de glucides et le ratio glucose/fructose ;
   - limiter le nombre de produits différents ;
   - privilégier les favoris ;
   - utiliser des quantités réalistes (sachets entiers, bidons) ;
   - couvrir le sodium par la boisson ;
   - varier les textures sur les longues durées.
3. **Analyse développeur** : expliquer, à partir des cas relevés, pourquoi `:engine` choisit autrement aujourd'hui.
4. **Corriger** ensuite, avec des tests sur les cas réels du porteur.

## Cas réel n° 1 (porteur, S25, 30/11/2026)
- **Cible sur 3 h 00** : 167 g de glucides, 900 mL d'eau, 765 mg de sodium.
- **Favoris** :

  | Produit | Type | Glucides | Eau | Sodium |
  |---|---|---|---|---|
  | Gaume | Autre | 15 g | — | — |
  | ISO ta | Boisson | 30 g | 750 mL | 0 mg |
  | ISO ta sodium | Boisson | 30 g | 750 mL | 200 mg |
  | Protein bar | Barre | 20 g | — | — |
  | Protein bar X | Barre | 20 g | — | 200 mg |

- **Proposé par l'appli** : ISO ta 1 000 mL (40 g) + Protein bar ×6 (120 g). Résultat : 160 g de glucides, 1 000 mL d'eau, **0 mg de sodium**.
- **Message affiché** : « Sodium sous la cible : aucun favori ne permet de le compléter » — **faux**, puisque deux favoris contiennent du sodium.
- **Attendu par le porteur** : **ISO ta sodium plutôt qu'ISO ta**. Mêmes glucides et même eau, environ 267 mg de sodium sur 1 000 mL. Le reste du sodium peut venir d'une barre salée (Protein bar X).
- **Constats** :
  1. Entre deux produits équivalents en glucides et en eau, le moteur ne préfère pas celui qui rapproche le sodium de la cible.
  2. Le message de diagnostic sur le sodium est faux.
  3. Eau à 1 000 mL pour une cible de 900 mL, à cause du pas de 250 mL du ticket 028. C'est acceptable, mais le message pourrait l'expliquer plus simplement.
