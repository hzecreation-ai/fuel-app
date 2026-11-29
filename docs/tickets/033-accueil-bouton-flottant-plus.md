# Ticket 033 — Accueil : bouton flottant « + » avec menu

- **Statut** : à faire — demande du porteur (29/11/2026)
- **Taille** : S
- **Dépendances** : 031 (accueil revu)
- **Réf.** : ENF-10, docs/design/principes.md

## Besoin (porteur)
Ajouter sur l'accueil un **bouton flottant « + »** pour créer une séance, et d'autres choses plus tard. Un appui ouvre un **petit menu**, qui ne contient pour l'instant qu'un seul élément : « Séance ».

## Critères d'acceptation
- [ ] CA1 : bouton flottant « + » en bas à droite de l'accueil uniquement, aux couleurs de la palette validée, cible ≥ 56 dp, libellé « Ajouter » ; il ne masque pas le dernier élément de la liste (marge basse suffisante).
- [ ] CA2 : un appui ouvre un petit menu ancré au bouton, avec un seul élément « Séance » (icône + texte, cible ≥ 48 dp) ; « Séance » ouvre la saisie d'une nouvelle séance (même destination que « Nouvelle séance ») ; retour système ou appui hors du menu ⇒ menu fermé.
- [ ] CA3 : le menu se construit à partir d'une liste d'éléments, pour pouvoir en ajouter d'autres plus tard sans refonte.
- [ ] CA4 : le bouton « Nouvelle séance » des accès rapides reste en place (pas de régression du 031).
- [ ] CA5 : mode sombre, accessibilité minimale (CLAUDE.md) ; tests (ouverture du menu, navigation, fermeture) ; captures `docs/captures/033-*.png` (menu ouvert, clair et sombre).
