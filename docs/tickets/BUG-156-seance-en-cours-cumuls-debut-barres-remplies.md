# BUG-156 — Séance en cours : au démarrage, cumuls « 0 / 0 g OK » avec des barres déjà remplies

- **Statut** : à corriger — vu par le porteur sur le S25 (02/12/2026, capture à 0:00:09)
- **Gravité** : moyenne (information fausse à l'écran pendant l'effort)
- **Lié à** : 068 (cumuls J), 015/037 (réalisé sur cible)

## Constat
À 0:00:09, la section « Réalisé / cible à 0:00 » affiche « Glucides 0 / 0 g OK », « Eau 1 / 1 mL OK », « Sodium 0 / 1 mg OK », avec des **barres vertes partiellement remplies** (≈ 30 %, 85 %, 25 %) alors que rien n'a été pris. Le « 1 mL » et le « 1 mg » viennent de la boisson en continu comptée sur 9 s.

## Attendu
- Au tout début (cible encore nulle ou quasi nulle), pas de faux « OK » ni de barre remplie : la barre est vide tant que le réalisé est nul, et son remplissage correspond au rapport réalisé / cible (borné), jamais à une valeur arbitraire.
- Tant que la cible cumulée est inférieure au plus petit pas affichable (ex. < 1 g, < 10 mL, < 10 mg), afficher un état neutre (« À venir » ou la cible de la séance), pas « OK ».
- Vérifier le calcul de la largeur de barre (mise à l'échelle, unités, bornes) et la boisson en continu (ne pas afficher « 1 / 1 mL » au bout de quelques secondes).

## Critères d'acceptation
- [ ] CA1 : à 0:00 et pendant les premières minutes, aucune barre n'est remplie sans prise réelle.
- [ ] CA2 : pas de « OK » tant que la cible cumulée est sous le pas d'affichage ; état neutre à la place.
- [ ] CA3 : la largeur de la barre = réalisé / cible, bornée à [0, 1] (test JVM avec plusieurs valeurs).
- [ ] CA4 : principe « prescrire, pas contrôler » respecté (aucun jugement).
