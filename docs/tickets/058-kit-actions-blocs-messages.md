# Ticket 058 — Kit J (1/3) : boutons, paire d'actions, blocs connectés, messages (P3)

- **Statut** : à faire
- **Taille** : M
- **Dépendances** : 056, 057
- **Réf.** : ticket 024 ; ADR 009 (R2, J3) ; `docs/design/024-j-specs.md` §2 (règle commune « 200 % »), lignes `FuelButton`, `ActionPair`, `SegmentedGroup`, `SectionHeader`, `InfoBlock`, `StatusPill`, `EmptyState` / `ErrorBanner` / `LoadingBlock` ; §1.6, §1.7
- **Parallélisme** : en même temps que 059, 060, 061 et 062 (nouveaux fichiers dans `ui/components`, aucun écran touché).

## Objectif
Créer les composants de structure et d'action communs à presque tous les écrans de J. Aucun écran ne les adopte encore : rendu de l'appli inchangé.

## Périmètre (nouveaux fichiers dans `ui/components/`, plus `SectionHeader.kt`)
- `FuelButton` : variantes `Primary`, `Tonal`, `Outline`, `Danger`, `Ravito`, `Text` ; hauteurs 48 / 56 / 68 ; icône et 2e ligne facultatives ; états appuyé (coins 10 → 16), désactivé, chargement (largeur conservée).
- `ActionPair` : secondaire tonal ≈ 1/3, principal ≈ 2/3, écart 4 ; principal `Primary`, `Ravito` ou `Danger` ; sans secondaire → pilule entière ; empilement vertical si un libellé dépasse 2 lignes.
- `FloatingBottomAction` : conteneur de l'action du bas d'un écran de détail (`FuelButton` géant ou `ActionPair`), au-dessus de l'encart système et du clavier, avec le dégradé de 32 dp et l'élévation du §1.6.
- `SegmentedGroup` / `SegmentedItem` : positions `First`, `Middle`, `Last`, `Single` ; variante héros (coins 36 / 10, dégradé en sombre) ; ligne cliquable, sélectionnée, désactivée ; pied d'action tonal ; élément de fin qui passe sous le titre faute de place.
- `SectionHeader` : style J + lien facultatif à droite (cible 48) ; garde la sémantique « titre ».
- `InfoBlock` : `Info`, `Warning`, `Safety`. `StatusPill` : `Ready`/`InTarget`, `Below`, `Above`, `ToCompose`, `NotStarted`, `Done`, `Neutral` (icône + mot, jamais tronquée).
- `EmptyState`, `ErrorBanner` (avec « Réessayer » facultatif), `LoadingBlock` (blocs fantômes).
- Icônes au trait 2 dp nécessaires à ces composants (`res/drawable/ic_*.xml`, dessins originaux).
- Test de capture « catalogue » (`KitCaptureTest`, ignoré sans `FUEL_CAPTURES_DIR`).

## Hors périmètre
Formes de nutriment et jauges (059), choix, compteur, champs, semaine (060), barre de navigation (062), adoption dans les écrans (063 et suivants).

## Critères d'acceptation
- [ ] CA1 : chaque composant est paramétré par son sens (variante, état, position), jamais par une couleur ; aucune couleur, taille de texte ni valeur système en dur (jetons 056 / 057).
- [ ] CA2 : toute cible fait ≥ 48 dp ; les boutons exposent le rôle « bouton », leur libellé et l'état désactivé ; une `StatusPill` est lue par son mot (tests Compose).
- [ ] CA3 : à 200 % de police sur 360 dp de large : aucun libellé de bouton ni de pastille tronqué ou en ellipse ; `ActionPair` passe en colonne, principal en bas (tests Compose avec `fontScale = 2`).
- [ ] CA4 : bouton en chargement : même largeur, non cliquable, indicateur annoncé.
- [ ] CA5 : `FloatingBottomAction` ne masque jamais le dernier élément du contenu ni le champ actif au-dessus du clavier (test Compose avec contenu défilant).
- [ ] CA6 : animations d'appui en 150 ms et désactivées si « Supprimer les animations » est actif (test ou vérification documentée de l'échelle d'animation système).
- [ ] CA7 : `SectionHeader` existant : « À propos » et « Comment c'est calculé » s'affichent toujours, tests existants verts.
- [ ] CA8 : catalogue de captures produit en clair et en sombre, à 100 % et à 200 % → `docs/captures/058-kit-*.png`.

## Tests existants impactés
Aucun attendu (composants nouveaux ; `SectionHeader` garde sa signature).

## Captures et validation du porteur
Le catalogue (`docs/captures/058-kit-*.png`) est montré au porteur avec ceux de 059 et 060 : c'est la première vue « en vrai » des composants de J. Ses retours sont notés ici et corrigés avant l'adoption dans les écrans. Pas d'installation sur le S25 nécessaire (aucun écran modifié).
