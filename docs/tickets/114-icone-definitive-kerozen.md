# Ticket 114 — Icône définitive de Kerozen dans l'appli

- **Statut** : à faire — décision du porteur (08/12/2026) : il valide l'icône « fleur citron » proposée par le designer pour la fiche Play Store
- **Taille** : S
- **Agent** : developpeur (avis du designer UX sur les rendus)
- **Dépendances** : 021 (publication), BUG-098 (écran de démarrage, corrigé)

## Besoin
L'icône de l'appli est encore la goutte blanche provisoire sur fond bleu `#00658E` (`ic_launcher_foreground.xml`, « à remplacer avec le nom définitif »). Google demande que l'icône de la fiche Play Store corresponde à celle de l'appli installée. Le porteur a validé l'icône du designer : fleur citron `#C8F03C` à 8 lobes, anneau encre, cœur ambre `#FFB870`, sur fond encre `#0A0C0F` (`docs/design/store-icone.svg`, 512 × 512).

## Critères d'acceptation
- [ ] CA1 : icône adaptative (`mipmap-anydpi/ic_launcher.xml`) : fond encre `#0A0C0F`, premier plan = la fleur, l'anneau et le cœur de `store-icone.svg`, en vecteur, dans la zone sûre de 66 dp sur 108 dp (rien de coupé en rond, en carré arrondi, en goutte).
- [ ] CA2 : icône monochrome (icônes thématiques d'Android 13+) : silhouette lisible de la fleur et de l'anneau, sans le cœur si besoin.
- [ ] CA3 : icône ronde et icônes de repli pour les anciennes versions d'Android si le projet en déclare (minSdk du projet) ; aucune trace de la goutte provisoire ni du bleu `#00658E` dans `res`.
- [ ] CA4 : écran de démarrage (SplashScreen) cohérent avec la nouvelle icône, en clair et en sombre ; BUG-098 reste corrigé (aucune couleur hors palette J).
- [ ] CA5 : la version debug « Kerozen dev » reste distinguable de la version publiée sur le téléphone (par exemple un petit marqueur sur l'icône debug, ou une teinte), proposition du designer.
- [ ] CA6 : les couleurs viennent de la palette J (pas de couleur en dur hors `ui/theme` ou ressources de couleur prévues) ; garde-fous existants verts (`HardcodedColorsGuardTest` ou équivalent).
- [ ] CA7 : rendus PNG de l'icône (lanceur rond et carré, monochrome, démarrage clair et sombre) dans `docs/design/rendus/` pour l'avis du designer et du porteur ; essai sur le S25.
- [ ] CA8 : suite complète verte ; build release (R8) vert.

## Hors périmètre
Visuels de la fiche Play Store (fiche 021 et `docs/design/store-*`).
