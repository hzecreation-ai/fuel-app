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
