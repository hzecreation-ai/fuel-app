# Ticket 104 — Ressenti : toucher la réponse choisie l'efface

- **Statut** : à faire — décision du porteur (04/12/2026), suite de la recette PO du 099
- **Taille** : XS
- **Dépendances** : 099 (ressenti partiel)

## Besoin (porteur, 04/12/2026)
« Quand on touche la même icône ça efface, quand on touche une autre ça change. »
Aujourd'hui `FeedbackViewModel.select` (`HistoryViewModels.kt`) remplace toujours la valeur : une réponse touchée par erreur ne peut plus être retirée.

## Critères d'acceptation
- [ ] CA1 : sur chaque échelle du ressenti (effort, digestion, forme, et toute autre échelle à choix unique), toucher la réponse déjà choisie la retire (« non renseigné ») ; toucher une autre réponse la remplace. Partout où le ressenti est saisi ou modifié (écran « Séance terminée » et modification depuis la fiche).
- [ ] CA2 : retirer la dernière réponse rend le formulaire vide : le comportement d'enregistrement du 099 s'applique (rien d'enregistrable tant qu'aucune information n'est donnée).
- [ ] CA3 : la sémantique reste cohérente : l'état sélectionné est annoncé, et le libellé de la réponse choisie indique qu'on peut la retirer (accessibilité minimale).
- [ ] CA4 : tests du ViewModel (sélection, changement, retrait) et test d'interface (double appui sur la même réponse).
- [ ] CA5 : affichage inchangé ailleurs : question sans réponse → « — » ; digestion non renseignée → « Aucun symptôme » reste affiché (décision du porteur, ne pas changer).
