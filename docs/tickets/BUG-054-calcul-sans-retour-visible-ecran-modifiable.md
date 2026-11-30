# BUG-054 — Séance : « Calculer » sans retour visible, écran toujours modifiable pendant le calcul

- **Statut** : ouvert — signalé par le porteur sur le S25 (30/11/2026)
- **Gravité** : majeure (confusion, double calcul, résultat incohérent possible)
- **Lié à** : 010 (saisie, résultat), 023 (modifier une séance), BUG-033 et BUG-046 (depuis BUG-033, « Calculer » peut d'abord récupérer la nouvelle prévision météo, donc le calcul dure parfois plusieurs secondes)

## Constat (porteur)
Quand je modifie une séance et que j'appuie sur « Calculer », rien ne montre que le calcul est en cours et l'écran reste le même. On peut relancer le calcul et même modifier les champs, ce qui prête à confusion.

## Attendu (décision du porteur)
Pendant le calcul, **l'écran est bloqué** et le bouton « Calculer » devient une **icône de chargement**.

## Critères d'acceptation
- [ ] CA1 : dès l'appui sur « Calculer », le bouton est remplacé par un indicateur de chargement (même taille, libellé « Calcul en cours » pour l'accessibilité). Un second appui est impossible.
- [ ] CA2 : tous les champs du formulaire sont désactivés pendant le calcul : saisie, sélecteurs, météo, « Récupérer la météo ». La navigation retour reste possible et annule proprement le calcul, sans rien enregistrer.
- [ ] CA3 : fin du calcul, réussi ou en erreur : l'écran est débloqué ; le résultat s'affiche, ou l'erreur est montrée et visible (BUG-016 conservé).
- [ ] CA4 : même comportement en création (Nouvelle séance), en modification (023) et depuis une séance Intervals.icu pré-remplie.
- [ ] CA5 : tests (indicateur visible pendant un calcul retardé, champs désactivés, double appui sans effet, retour pendant le calcul, erreur réseau météo) ; captures `docs/captures/BUG-054-*.png`.
