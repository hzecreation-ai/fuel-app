# Ticket 106 — Supprimer un ressenti enregistré

- **Statut** : à faire — décision du porteur (04/12/2026), suite de la revue du 104
- **Taille** : S
- **Dépendances** : 099 (ressenti partiel), 104 (toucher la réponse choisie l'efface)

## Besoin (porteur, 04/12/2026)
Aujourd'hui, un ressenti enregistré ne peut pas être supprimé : retirer toutes ses réponses grise « Enregistrer » (règle du 099) et l'ancien ressenti reste. Le porteur veut un bouton « Supprimer le ressenti », **en gardant** le comportement du 104 (toucher une deuxième fois la même réponse l'efface).

## Critères d'acceptation
- [ ] CA1 : en **modification** d'un ressenti enregistré (depuis la fiche de la séance), un bouton « Supprimer le ressenti » est proposé. Il n'apparaît pas à la première saisie (écran « Séance terminée »), où il n'y a rien à supprimer.
- [ ] CA2 : le bouton suit le modèle des autres actions irréversibles de l'appli (BUG-163 : style corail, boîte de confirmation avec texte clair et tutoyé, « Annuler » / « Supprimer »).
- [ ] CA3 : après confirmation, le ressenti est supprimé (toutes ses réponses, symptômes, note, ancien confort digestif) ; la séance reste ; la fiche et l'historique affichent l'état « sans ressenti », comme une séance jamais renseignée ; retour à l'écran précédent.
- [ ] CA4 : le comportement du 104 et la règle du 099 restent inchangés (toucher la réponse choisie l'efface ; un formulaire vide ne s'enregistre pas).
- [ ] CA5 : export puis import après suppression : la séance revient sans ressenti. La mort du processus pendant la boîte de confirmation ne supprime rien.
- [ ] CA6 : tests du ViewModel/repository (suppression, annulation) et test d'interface (bouton visible seulement en modification, confirmation, retour) ; captures clair/sombre/200 % sur 360 dp.
- [ ] CA7 : accessibilité minimale (libellé du bouton, cible ≥ 48 dp, contraste AA).
