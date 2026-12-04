# Ticket 102 — Lien vers la politique de confidentialité dans « À propos »

- **Statut** : à faire — décision du porteur (04/12/2026), préalable au test fermé (ticket 021)
- **Taille** : XS
- **Priorité** : 1 (bloque la publication)
- **Dépendances** : partie technique du 021 (nom Kerozen, branche `integration/021-kerozen`) ; politique publiée le 04/12/2026

## Contexte
Le règlement Google Play exige un lien vers la politique de confidentialité **dans l'appli** en plus de la fiche du store. La politique est publiée par hze creation : https://sites.google.com/view/kerozen-confidentialite (source : `docs/publication/politique-de-confidentialite.md`, partie 1).
L'écran « À propos » (`feature/settings/AboutScreen.kt`, `strings_about.xml`) a déjà des liens externes (Open-Meteo, licence CC BY, Intervals.icu) : le nouveau lien suit le même modèle.

## Critères d'acceptation
- [ ] CA1 : « À propos » affiche un lien « Politique de confidentialité » qui ouvre l'URL ci-dessus dans le navigateur, comme les autres liens de l'écran (même composant, même comportement si aucun navigateur).
- [ ] CA2 : l'URL est définie à un seul endroit (ressource non traduisible ou constante), testée.
- [ ] CA3 : le texte `about_intervals` ne parle plus de « ta propre clé d'accès » mais de la connexion à ton compte Intervals.icu (OAuth, ADR 008), sans promettre plus que ce que fait l'appli. Le reste du texte (marque, absence d'affiliation) est inchangé.
- [ ] CA4 : tutoiement, cible ≥ 48 dp, libellé du lien lisible, police 200 % sur 360 dp sans texte coupé (capture).
- [ ] CA5 : test d'interface : le lien est présent et déclenche l'ouverture de la bonne URL.
