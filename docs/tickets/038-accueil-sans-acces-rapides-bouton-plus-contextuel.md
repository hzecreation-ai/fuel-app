# Ticket 038 — Accueil : retirer les accès rapides, bouton « + » masqué quand « Nouvelle séance » est visible

- **Statut** : à faire — demande du porteur (30/11/2026)
- **Taille** : S
- **Dépendances** : 031 (accueil revu), 033 (bouton « + »)

## Besoin (porteur)
- La dernière section de l'accueil, « Accès rapides », est supprimée. On ne garde que le bouton **« Nouvelle séance »**. « Mes produits » et « Mon historique » sont déjà accessibles par les onglets du bas.
- Le **bouton flottant « + »** doit **disparaître dès que le bouton « Nouvelle séance » apparaît à l'écran**, et réapparaître quand il en sort (par défilement).

## Critères d'acceptation
- [ ] CA1 : plus de titre « Accès rapides » ni de texte d'aide, ni de boutons « Mes produits » et « Mon historique ». « Nouvelle séance » reste en fin d'accueil, bouton plein vert sapin de 56 dp, pleine largeur.
- [ ] CA2 : le « + » est masqué, avec une animation courte, tant que le bouton « Nouvelle séance » est visible, même partiellement, dans la zone affichée. Il réapparaît dès qu'il ne l'est plus. Si l'accueil est court et que « Nouvelle séance » est visible d'entrée, le « + » n'apparaît pas.
- [ ] CA3 : la marge basse réservée au « + » (88 dp, ticket 033) est ajustée pour ne pas laisser de vide inutile.
- [ ] CA4 : aucune régression : séance en cours en tête, vignettes Intervals.icu, séances prévues, modèles, onglets Produits et Historique.
- [ ] CA5 : tests (section retirée, « + » visible ou masqué selon le défilement, accueil court) ; captures `docs/captures/038-*.png` (haut de l'accueil avec le « + », bas avec « Nouvelle séance » sans le « + »). Les tests 031 et 033 sont mis à jour en conséquence.
