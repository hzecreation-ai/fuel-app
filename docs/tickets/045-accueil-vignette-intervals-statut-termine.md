# Ticket 045 — Accueil : vignette Intervals.icu « Terminée » et badge « Enregistrée »

- **Statut** : à faire — demande du porteur (30/11/2026), à planifier
- **Taille** : S
- **Dépendances** : 026 (vignettes Intervals.icu), 036 (liste de Nouvelle séance), 016 (séance terminée)

## Besoin (porteur)
1. Quand une séance est **terminée**, son statut sur la vignette Intervals.icu de l'accueil passe à **« Terminée »**, écrit dans une **couleur différente** de celle des autres statuts.
2. Le badge « Déjà enregistrée » devient simplement **« Enregistrée »**.

## Critères d'acceptation
- [ ] CA1 : une séance Intervals.icu liée à une séance de l'appli au statut DONE affiche « Terminée » sur sa vignette, à la place de « Enregistrée », dans une couleur propre à la palette. Le texte est toujours présent, la couleur ne porte jamais seule l'information. Contraste AA en clair et en sombre.
- [ ] CA2 : le badge « Déjà enregistrée » est renommé « Enregistrée » partout : accueil, liste « Tout voir », liste de Nouvelle séance (036), descriptions d'accessibilité.
- [ ] CA3 : même règle dans la liste de Nouvelle séance (036). Toucher une séance terminée ouvre sa fiche dans l'historique ; le comportement exact est à confirmer avec le porteur.
- [ ] CA4 : tests (statuts Enregistrée et Terminée, couleur, libellés) ; captures `docs/captures/045-*.png`.
