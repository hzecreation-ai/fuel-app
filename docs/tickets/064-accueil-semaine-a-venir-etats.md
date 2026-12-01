# Ticket 064 — Accueil J (2/2) : bande de la semaine, séances à venir, états, « Tout voir »

- **Statut** : à faire
- **Taille** : M
- **Dépendances** : 063 (mêmes fichiers), 060 (`WeekStrip`)
- **Réf.** : ticket 024 ; `docs/design/024-j-specs.md` §2 (`WeekStrip`, `SegmentedGroup`, `StatusPill`, `EmptyState`, `ErrorBanner`, `LoadingBlock`), §3.2 ; planche 1 écrans 1 et 4 ; tickets 022, 025, 026, 036, 043, 045, RAV-2 (modèles)
- **Parallélisme** : en même temps que les tickets d'autres écrans (065 à 079), pas avec 063.

## Objectif
Sous le bloc héros : la semaine en bande de 7 jours, puis les séances à venir en liste segmentée qui commence par le jour ; états vide, chargement et erreur d'Intervals.icu dans le style de J ; même style pour l'écran « Tout voir ».

## Périmètre
- `UpcomingSection.kt`, `UpcomingTiles.kt` (dont `UpcomingWeekScreen`), `HomeScreen.kt` (section « Cette semaine », modèles) : adoption de `WeekStrip`, `SegmentedGroup` / `SegmentedItem`, `SectionHeader` (« Tout voir »), `StatusPill` (« À composer » ambre, « Terminée » indigo 045, « Enregistrée »), `EmptyState` (« Rien de prévu. On planifie ? »), `LoadingBlock`, `ErrorBanner` (hors ligne, clé refusée, « Connecter Intervals.icu »).
- Contenu d'une ligne : jour (abrégé + numéro), nom, sport (icône + mot), heure, durée, origine (Intervals.icu écrit en toutes lettres) ; profil d'intensité du 026 conservé s'il tient (sinon reporté dans « Tout voir », à valider avec le porteur).
- Modèles de séance (RAV-2) : en liste segmentée, même action qu'aujourd'hui.
- Un appui sur un jour de la bande : fait défiler jusqu'à la première séance de ce jour (proposition ; à défaut, la bande n'est qu'indicative — à trancher avec le porteur à la validation).
- Garde-fou 061 : retrait des exceptions `UpcomingSection.kt` et `UpcomingTiles.kt`.

## Critères d'acceptation
- [ ] CA1 : la bande montre la semaine en cours du lundi au dimanche (comme la maquette), aujourd'hui repérable sans la couleur, un point sous chaque jour qui a une séance (test JVM de la construction des 7 jours, test Compose des descriptions).
- [ ] CA2 : une séance à venir = une ligne entière cliquable ≥ 56 dp, même destination qu'aujourd'hui (fiche 045, séance enregistrée 022, calcul direct) — tests existants verts.
- [ ] CA3 : le dernier élément n'est jamais caché par la barre flottante (marge de 062).
- [ ] CA4 : états vide, chargement et erreur : le reste de l'accueil reste utilisable ; l'erreur propose l'action actuelle (réessayer ou connecter).
- [ ] CA5 : « Tout voir » : même style de liste, groupée par jour, barre du haut de J.
- [ ] CA6 : rendu clair / sombre, 100 % / 200 % ; aucune valeur ni nom de séance tronqué en ellipse au point de devenir illisible (2 lignes max puis ellipse sur le nom seulement).

## Tests existants impactés
`UpcomingQaTest`, `HomeUpcomingScreenTest`, `UpcomingDoneTest`, `UpcomingTilesCaptureTest` : textes conservés ; mises à jour limitées aux libellés que J renomme (listés ici). Tests de couleur des zones d'intensité (`ThemeContrastTest`, barres du 026) : paires mises à jour si les barres changent de fond.

## Captures et validation du porteur
Captures avant / après, clair et sombre, 100 % et 200 % : accueil complet (semaine chargée, vide, hors ligne), « Tout voir » → `docs/captures/064-*.png`. Installation sur le S25 ; accord du porteur noté ici avant le merge.

## Décision du porteur (01/12/2026)
Un appui sur un jour de la bande de la semaine fait **défiler jusqu'aux séances de ce jour** (proposition de l'architecte retenue). La bande devient donc interactive : chaque jour doit offrir une cible d'au moins 48 dp (bande qui défile ou cible élargie, à régler avec les spécifications 024-j-specs.md).
