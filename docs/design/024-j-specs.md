# Ticket 024 — Direction J « Expressif » : spécifications

> designer-ux, 01/12/2026. Référence pour l'architecte et les développeurs. Vue d'ensemble et faisabilité : `024-direction-j-expressif.md`. Planches : `024-direction-j-expressif.svg` (P1) et `024-direction-j-expressif-2.svg` (P2). Les planches montrent 360 × 780 dp ; en cas d'écart, **ce document fait foi**. Tout reste à valider par le porteur écran par écran. Règles de l'ADR 009 (R1 à R5) applicables partout.

## 1. Jetons

### 1.1 Couleurs — rôles Material 3 (`ColorScheme`)
Contrastes WCAG 2.1 calculés (luminance relative). « carte » = `surfaceContainer`.

| Rôle | Sombre | Clair | Contraste sombre | Contraste clair |
|---|---|---|---|---|
| `background`, `surface` | `#0A0C0F` | `#F4F5F0` | — | — |
| `surfaceContainer` (cartes, blocs) | `#181C20` | `#FFFFFF` | — | — |
| `surfaceContainerHigh` (barre flottante, champs) | `#1E2329` | `#F1F2EE` | — | — |
| `surfaceContainerHighest` (piste, bouton « − ») | `#2A3037` | `#E3E6E0` | — | — |
| `onSurface` | `#F5F7F5` | `#0E1113` | 18,2 fond · 15,9 carte | 17,3 fond · 19,0 carte |
| `onSurfaceVariant` | `#A0A8B0` | `#4A5058` | 8,1 fond · 7,1 carte · 5,5 piste | 7,4 fond · 8,1 carte |
| `outline` (contours de bouton) | `#A0A8B0` | `#4A5058` | 8,1 | 7,4 |
| `outlineVariant` (filets, bord de cellule) | `#2A3037` | `#E3E6E0` | décoratif | décoratif |
| `primary` (action) | `#C8F03C` | `#14171A` | 14,9 fond · 13,0 carte | 16,4 fond |
| `onPrimary` | `#0A0C0F` | `#C8F03C` | 14,9 | 13,7 |
| `primaryContainer` = `secondaryContainer` (tonal) | `#36451A` | `#E0F08C` | 1,7 sur carte (décoratif) | 1,2 sur carte (décoratif) |
| `onPrimaryContainer` | `#F5F7F5` | `#0E1113` | 9,6 | 15,3 |
| `tertiary` (ravito, ambre) | `#FFB870` | `#9A4A00` | 11,5 fond · 10,1 carte | 6,3 carte |
| `onTertiary` | `#2B1700` | `#FFFFFF` | 10,1 | 6,3 |
| `tertiaryContainer` / `onTertiaryContainer` | `#3A2410` / `#FFB870` | `#FFE3C7` / `#9A4A00` | 8,6 | 5,1 |
| `error` (au-dessus, danger) | `#FF7A6E` | `#B3261E` | 7,7 fond · 6,7 carte | 6,5 carte |
| `errorContainer` / `onErrorContainer` | `#46182A` / `#FF7A6E` | `#FCE3E0` / `#B3261E` | 5,8 | 5,4 |
| `inverseSurface` / `inverseOnSurface` | `#F5F7F5` / `#0E1113` | `#14171A` / `#F5F7F5` | 17,3 | 16,4 |

### 1.2 Couleurs — rôles maison (`FuelPalette`)
| Rôle | Sombre | Clair | Usage | Contraste |
|---|---|---|---|---|
| `accentText` | `#C8F03C` | `#4A6B00` | liens, 1re ligne du titre, icône d'info | 14,9 · 5,7 fond (6,2 carte) |
| `onContainerAccent` | `#C8F03C` | `#3D5800` | libellé de bouton tonal, pictogramme de badge | 7,9 · 6,6 sur tonal |
| `onContainerVariant` | `#CFDCA6` | `#3D5800` | unité dans une forme, 2e ligne de bouton tonal | 7,1 · 6,6 |
| `inTarget` / conteneur | `#5BE38A` / `#173A28` | `#1E6B3A` / `#DDF3E4` | dans la cible, « prêt », « OK » | 11,9 fond · 7,7 pastille / 6,5 · 5,6 |
| `below` / conteneur | `#FFE066` / `#3A3410` | `#6B5A00` / `#FFF4B8` | sous la cible, « en retard » | 15,0 fond · 9,6 pastille / 6,8 · 6,1 |
| `above` / conteneur | = `error` | = `error` | au-dessus | voir 1.1 |
| `ravito` / conteneur | = `tertiary` | = `tertiary` | ravito, prochaine prise, « À composer » | voir 1.1 |
| `gaugeFillText` | `#0A0C0F` | `#FFFFFF` | chiffre posé sur une forme remplie | ≥ 7,7 sombre · ≥ 6,5 clair |
| `gaugeTrack` | `#2A3037` | `#E3E6E0` | partie vide d'une forme | décoratif |
| `overflowRim` | `#8A3038` | `#F2B8B5` | liseré de la forme qui déborde | décoratif |
| `done` / conteneur (ticket 045) | `#B4C0FF` / `#28316A` | `#3A4A9F` / `#E1E5FF` | statut « Terminée » — inchangé | 6,9 · 6,3 |
| **Séance en cours** (fixe, hors thème) | fond `#000000` · texte `#F5F7F5` (19,5) · secondaire `#A0A8B0` (8,7) · piste `#2A3037` · prise `#FFB870` / `#2B1700` (10,1) · action `#C8F03C` / `#0A0C0F` (14,9) · pause `#1E2329` · danger `#FF7A6E` (8,3) · OK `#5BE38A` · retard `#FFE066` | | | |

Règles : le nutriment n'a **pas** de couleur (il a une forme) ; un état = couleur + icône + mot ; l'ambre ne sert qu'au ravito ; le citron n'est jamais posé sur une surface claire ; aucune couleur en dur hors de `ui/theme` (R1).

### 1.3 Typographie
Famille **Google Sans Flex** (OFL 1.1), un fichier variable dans `res/font`. Chiffres : `fontFeatureSettings = "tnum"`. « R » = axe `ROND` à 100 (terminaisons rondes), sinon 0. Repli : police du système. Jamais moins de 14 sp, sauf les libellés d'onglet (12 sp).

| Style (jeton) | sp / interligne | Graisse | R | Usage |
|---|---|---|---|---|
| `displayChrono` | 78 / 80 | 800 | R | chrono de la séance en cours (réduction automatique jusqu'à 56) |
| `displayCountdown` | 70 / 72 | 800 | R | compte à rebours de la prochaine prise (jusqu'à 48) |
| `figureHero` | 64 / 64 | 800 | R | chiffre de la fleur du résultat |
| `figureLarge` | 42 / 44 | 800 | R | total principal |
| `figureMedium` | 36 / 38 | 800 | R | chiffre dans une forme (accueil), totaux |
| `figureSmall` | 30 / 32 | 800 | R | chiffre d'une jauge, heure d'une prise |
| `figureXSmall` | 24 / 28 | 800 | R | compteur « × 4 », réalisé / cible |
| `figureDay` | 20 / 22 | 800 | R | numéro du jour |
| `displaySmall` | 34 / 38 | 800 | R | titre en phrase de l'accueil |
| `headlineSmall` | 26 / 32 | 800 | R | titre d'un écran de détail, d'un onglet |
| `titleLarge` | 22 / 28 | 800 | R | bouton principal géant, produit de la prochaine prise |
| `titleMedium` | 18 / 24 | 800 | R | titre de section, nom de la séance (19), titre de barre (700, sans R) |
| `titleSmall` | 16 / 22 | 700 | — | titre de ligne, libellé de bouton |
| `bodyLarge` | 16 / 24 | 400 | — | texte courant des formulaires |
| `bodyMedium` | 15 / 20 | 400 (600 pour un lien) | — | conseil, date, sous-titre |
| `bodySmall` | 14 / 20 | 400 | — | texte secondaire, unité (600) |
| `labelLarge` | 14 / 18 | 700 | — | pastille d'état, mot d'état, lettre du jour (600) |
| `labelSmall` | 12 / 16 | 500 (700 actif) | — | libellé d'onglet uniquement |

Unité toujours plus petite que son chiffre (environ 45 %), en graisse 600, couleur `onSurfaceVariant`. Milliers : espace insécable U+00A0, dès 1 000 (« 1 500 », « 12 345 »), partie entière seulement (« 1 234,5 ») ; pas de séparateur sous 1 000, ni dans les heures, durées, dates, identifiants ou champs en cours de saisie. Posée par le formateur commun (`SessionFormat.number`), jamais U+202F : trop étroite dans Google Sans Flex, « 1 500 » s'y lit « 1500 » (BUG-101, décision du 03/12/2026). (ancienne règle : espace fine insécable ` `, abandonnée). Entre un nombre et son unité : espace insécable U+00A0.

### 1.4 Formes
| Jeton | Valeur | Usage |
|---|---|---|
| `radiusInner` | 8 dp | coins intérieurs d'une liste segmentée, cellule de jour |
| `radiusInnerLarge` | 10 dp | coins intérieurs d'un bloc héros et d'une paire d'actions |
| `radiusBadge` | 16 dp | badge de sport, champ de saisie |
| `radiusFab` | 20 dp | bouton « + » |
| `radiusOuter` | 24 dp | extrémités d'une liste segmentée, barre flottante, bouton « Sauté » |
| `radiusHero` | 36 dp | extrémités d'un bloc héros, carte de la prochaine prise |
| `full` | 50 % | pilules, pastilles, jour courant |
| `gapConnected` | 4 dp (3 dp entre les jours) | écart dans un groupe connecté |

**Les trois formes de nutriment** (`NutrientShape`), dessinées dans un carré, à mettre à l'échelle de la taille demandée. Tracés de référence dans un repère centré, de −50 à +50 :
- **Fleur (glucides)** : 8 lobes. Chaque lobe est un arc de rayon 18,33 centré à 31,67 du centre, tous les 45° ; deux lobes voisins sont raccordés par un arc creux de rayon 6. Rayon extérieur 50, creux à 44,4.
  `M42.87 -14.52A18.33 18.33 0 0 1 42.87 14.52A6 6 0 0 0 40.58 20.05A18.33 18.33 0 0 1 20.05 40.58A6 6 0 0 0 14.52 42.87A18.33 18.33 0 0 1 -14.52 42.87A6 6 0 0 0 -20.05 40.58A18.33 18.33 0 0 1 -40.58 20.05A6 6 0 0 0 -42.87 14.52A18.33 18.33 0 0 1 -42.87 -14.52A6 6 0 0 0 -40.58 -20.05A18.33 18.33 0 0 1 -20.05 -40.58A6 6 0 0 0 -14.52 -42.87A18.33 18.33 0 0 1 14.52 -42.87A6 6 0 0 0 20.05 -40.58A18.33 18.33 0 0 1 40.58 -20.05A6 6 0 0 0 42.87 -14.52Z`
- **Arche (eau)** : `RoundedCornerShape(topStartPercent = 50, topEndPercent = 50, bottomEndPercent = 14, bottomStartPercent = 14)`. Aucun tracé à écrire.
- **Gemme (sodium)** : hexagone pointe en haut et en bas, sommets (0, −56) (46, −26) (48, 24) (0, 54) (−48, 24) (−46, −26), coins arrondis.
  `M-18.43 -43.98Q0 -56 18.43 -43.98L35.95 -32.56Q46 -26 46.48 -14.01L47.52 12.01Q48 24 37.82 30.36L11.87 46.58Q0 54 -11.87 46.58L-37.82 30.36Q-48 24 -47.52 12.01L-46.48 -14.01Q-46 -26 -35.95 -32.56Z`

Obtention conseillée, sans dépendance nouvelle : `PathParser().parsePathString(d).toPath()`, puis une `Shape` qui met le tracé à l'échelle (`createOutline` → `Outline.Generic`). Variante : `RoundedPolygon` (`androidx.graphics:graphics-shapes`) si l'on veut plus tard animer le passage d'une forme à l'autre. Ne pas utiliser `MaterialShapes` (expérimentale, Material 3 1.5).

### 1.5 Dimensions (`FuelDimens`)
| Jeton | dp | | Jeton | dp |
|---|---|---|---|---|
| marge d'écran | 16 | | cible tactile minimale | 48 × 48 |
| marge intérieure d'un bloc | 16 | | bouton moyen / grand | 48 / 56 |
| écart entre deux blocs | 12 | | paire d'actions, bouton géant | 68 |
| écart avant un titre de section | 24 | | Pris / Sauté | 76 (≥ 72) |
| écart entre deux cibles | ≥ 8 (4 dans un groupe connecté, hors séance en cours) | | ligne de liste | ≥ 56 |
| barre flottante | 64 de haut, à 12 du bas | | bouton « + » | 60 × 64 |
| marge de fin de liste sous la barre | 96 + encart système | | barre du haut | 56, bouton retour 44 (cible 48) |
| icône | 24 (20 dans un badge, 16 dans une pastille), trait 2 | | pastille d'état | 28 de haut |
| badge de nutriment | 36 · 44 · 56 · 92 · 116 | | jauge (forme) | 100, liseré à 115 % |

Grille de 4 dp. Les valeurs en police restent en sp, les formes en dp.

### 1.6 Ombres et profondeur
- Sombre : pas d'ombre sur les blocs (la profondeur vient des surfaces tonales et du dégradé vertical du bloc héros, `#1F252A` → `#15191D`). Éléments flottants (barre, bouton « + », action du bas) : élévation 6 dp.
- Clair : blocs à élévation 1 dp (ombre douce, décalage 4, flou 16, encre à 8 %) ; éléments flottants à 6 dp (18 %).
- Sous un élément flottant, le contenu défile ; un dégradé de 32 dp du transparent vers le fond évite que le texte passe sous le bouton.

### 1.7 Mouvement (sobre)
- Durées : 150 ms (appui), 200 ms (changement d'état), 300 ms (remplissage d'une jauge, changement de largeur). Courbes standard de Material 3 (`MotionScheme.standard()`), pas de rebond.
- Appui sur un bouton : les coins intérieurs passent de 10 à 16 dp. Pas de changement de largeur des voisins pour Pris / Sauté (cibles fixes à l'effort).
- Jauge : le niveau monte ou descend en 300 ms quand une quantité change. Vague à la surface : fixe.
- Onde de la séance en cours : **fixe** (aucune animation continue : batterie, ENF-8). Elle n'avance qu'avec le temps.
- Respecter le réglage système « Supprimer les animations » (durées à 0).

## 2. Kit de composants (chantier P3 de l'ADR 009)
Paramétrés par leur sens, jamais par une couleur (R2). « 200 % » = police du système à 200 % sur 360 dp de large. Règle commune : aucun mot coupé, aucune ellipse sur un nombre ; un texte passe à la ligne avant de rétrécir ; une forme à taille fixe ne contient un texte que si l'échelle de police est ≤ 130 %.

| Composant | Rôle et anatomie | Variantes et états | Tailles | À 200 % / 360 dp | Base |
|---|---|---|---|---|---|
| `FuelButton` | action. Icône facultative + libellé (+ 2e ligne facultative) | `Primary` (citron), `Tonal`, `Outline`, `Danger` (contour corail), `Ravito` (ambre), `Text`. États : défaut, appuyé (coins 10 → 16, voile 10 %), désactivé (38 % d'opacité, pas de citron), chargement (libellé remplacé par un indicateur, largeur conservée) | 48, 56, 68 de haut ; largeur au contenu ou pleine | libellé sur 2 lignes max puis le bouton grandit en hauteur ; jamais d'ellipse | `Button` Material 3 + `RoundedCornerShape` |
| `ActionPair` | pilule coupée en deux : secondaire tonal à gauche (≈ 1/3), principal à droite (≈ 2/3), écart 4, coins intérieurs 10 | principal `Primary`, `Ravito` ou `Danger` ; secondaire absent → pilule entière. Flottante (ombre) ou base d'un bloc héros (coins hauts à 10) | 68 de haut ; 56 dans une carte | si un libellé dépasse 2 lignes : empilement vertical, principal en bas, chacun en pleine largeur ≥ 56 | maison (`Row` de 2 `FuelButton`) ; `ButtonGroup` possible en Material 3 1.5 |
| `SegmentedGroup` / `SegmentedItem` | bloc connecté : colonne de surfaces, écart 4, coins extérieurs 24 (36 pour un héros), intérieurs 8 (10). Ligne : début (jour, badge), titre, sous-titre, fin (pastille, chevron, bascule) | position `First`, `Middle`, `Last`, `Single` ; ligne cliquable (voile à l'appui), sélectionnée (conteneur tonal), désactivée ; pied d'action tonal (« Proposer un plan ») | ligne ≥ 56 ; marge 16 | le titre passe sur 2 à 3 lignes ; l'élément de fin passe sous le titre s'il ne reste pas 96 dp au texte | maison (`Surface`) ; `ListItem` segmenté en 1.5 |
| `HeroBlock` | bloc de la prochaine séance : `SegmentedItem` héros (dégradé) + `ActionPair` en base | selon l'étape : voir écran Accueil | — | les trois badges s'empilent en lignes (voir `NutrientBadge`) | maison |
| `NutrientShape` | les trois formes (1.4) | `Flower`, `Arch`, `Gem` | — | — | maison (`Shape`) |
| `NutrientBadge` | forme + contenu : chiffre et unité, ou pictogramme | `Tonal` (défaut), `Hero` (citron, chiffre encre), `State` (couleur d'état + icône), `OnAmber` (brun sur ambre). Mot du nutriment toujours à côté ou dessous | 36, 44, 56 (pictogramme) ; 92, 116 (chiffre) | au-delà de 130 % : la forme repasse à 36 avec pictogramme, et « Glucides — 75 g/h » s'écrit à côté, une ligne par nutriment | maison (`Box` + `clip`) |
| `ShapeGauge` | forme qui se remplit par le bas ; niveau = réalisé ÷ cible, plafonné à 100 % ; chiffre et « / cible » dedans ; badge d'état en haut à droite ; nom et phrase d'état dessous (2 lignes) | `InTarget` (vert, coche), `Below` (jaune, flèche bas), `Above` (corail, flèche haut, forme à 115 % derrière), `Empty` (piste seule, chiffre clair). Chiffre en `gaugeFillText` sur la partie pleine, en `onSurface` sur la partie vide (texte dessiné deux fois, découpé au niveau) | 100 ; 3 de front sur 360 dp | au-delà de 130 % : une ligne par nutriment (jauge 56 sans texte, puis nom, « 1 000 / 1 500 mL », phrase d'état) | maison (≈ 40 lignes) |
| `StatusPill` | état non cliquable : icône 16 + mot | `Ready` / `InTarget` (vert), `Below`, `Above`, `ToCompose` (ambre), `NotStarted` (ambre, sablier), `Done` (indigo), `Neutral` | 28 de haut, coins pleins | passe sur 2 lignes, coins 14 ; jamais tronquée | maison (`Surface` + `Row`) |
| `ChoiceGroup` | choix unique en groupe connecté (sport, jour, Frise / Liste, filtres) | option : défaut (carte), sélectionnée (tonal + libellé citron + coche ; citron plein pour le sport), désactivée | 48 de haut (56 avec icône) | passe en plusieurs rangées ; défilement horizontal pour les filtres de l'historique | maison (`Row` de `Surface` + `selectable`) ; `ToggleButton` en 1.5 |
| `WeekStrip` | 7 jours connectés : lettre + numéro (+ point si séance) | aujourd'hui (citron, pilule), jour avec séance (tonal + point), jour vide, jour sélectionné (contour 2 dp) | cellule 44 × 52 | échelle de police plafonnée à 130 % dans ce composant (la liste dessous redit tout en clair) | maison |
| `QuantityStepper` | « − » (piste), compteur « × n », « + » (tonal), connectés | « − » désactivé à 0 ; appui long = répétition ; erreur de borne : compteur en corail + message sous la ligne | boutons 48 × 48, compteur ≥ 40 | le compteur s'élargit ; le groupe passe sous le nom du produit si la ligne manque de place | maison |
| `FuelTextField` / `FuelNumberField` | champ : libellé au-dessus (14 sp), valeur (16 sp, ou `figureSmall` pour un nombre seul), unité à droite, aide ou erreur dessous | défaut, actif (contour citron 2 dp ; encre en clair), erreur (contour et message corail + icône), désactivé | 56 de haut, coins 16, fond `surfaceContainerHigh` | libellé et aide passent à la ligne ; deux champs côte à côte s'empilent | `TextField` Material 3 habillé |
| `SectionHeader` | titre de section + lien facultatif à droite | — | 48 de haut (cible du lien) | le lien passe sous le titre | maison (existe au P3) |
| `InfoBlock` | conseil « À savoir » : icône d'info citron, titre, texte ; lien de suite en ligne segmentée dessous | `Info`, `Warning` (jaune, triangle), `Safety` (corail) | marge 16 | grandit en hauteur | maison |
| `FloatingNavBar` | 4 onglets : icône 24 dans un indicateur 56 × 32, libellé 12 sp ; bouton « + » accolé | onglet actif (indicateur citron, icône encre, libellé gras), inactif ; « + » : nouvelle séance, ou nouveau produit dans l'onglet Produits | 64 de haut, 260 + 8 + 60 de large | échelle de police plafonnée à 130 % ; hauteur 72 | maison (`Surface` + `Row`) ; `FloatingActionButton` standard |
| `HomeHeadline` | titre en phrase, 2 lignes : quand (accent), quoi et durée | prochaine séance, séance aujourd'hui, séance en cours, aucune séance, chargement | `displaySmall` | réduction automatique jusqu'à 24 sp puis 3 à 4 lignes | `Text(autoSize)` + `HomeHeadlineModel` (objet pur, R3) |
| `WavyTimeline` | séance en cours : onde citron = temps écoulé, piste plate = reste, perles = prises | prise faite (perle citron + coche), sautée (perle creuse grise + trait), en cours (ambre, 20 dp), à venir (anneau ambre) | 24 de haut, trait 4,5 | aucun texte | dessin (`Canvas`) |
| `IntakeTimeline` | horaires : axe du temps, badges des prises, ligne de boisson | prise sélectionnée (ambre plein), autres (conteneur ambre) ; cible de chaque badge 48 | 120 de haut | passe en vue « Liste » au-delà de 130 % | dessin + `Box` |
| `NextIntakeCard` | carte ambre : libellé, compte à rebours, badges de ce qu'on prend, produit, apports | `Waiting` (« Prochaine prise dans »), `Due` (« À prendre », contour clair 4 dp, compte négatif), `Paused` (« Rappels suspendus »), `Done` (« Plus de prise prévue ») | coins 36, marge 20 | le compte à rebours rétrécit jusqu'à 48 sp ; les badges passent sous le chiffre ; le produit sur 2 lignes | maison |
| `FeelingScale` | ressenti : une question, 3 à 5 choix (pictogramme + mot) | choisi (tonal + contour citron), non noté | choix ≥ 56 de haut | les choix s'empilent en colonne | maison (ticket 034 conservé) |
| `EmptyState` / `ErrorBanner` / `LoadingBlock` | vide : grande forme tonale 116 + phrase + action ; erreur : bandeau `errorContainer` avec icône, phrase, « Réessayer » ; chargement : blocs fantômes aux bonnes dimensions (pas de sablier plein écran) | — | — | grandissent en hauteur | maison |

## 3. Règles écran par écran
Pour chaque écran : ce qui change, hiérarchie, composants, états, critères d'acceptation (CA). Sauf mention, un écran de détail a une barre du haut (retour + titre `titleMedium`), un titre `headlineSmall`, et son action principale en `ActionPair` flottante en bas.

### 3.1 Premier lancement (avertissement, sport, profil, notifications)
- **Change** : une étape par écran, titre en phrase (`displaySmall`), une grande forme tonale par étape en illustration (gemme, fleur, arche), progression « 2 sur 4 » en texte. Avertissement santé : texte complet dans un bloc, case à cocher obligatoire. Sport : `ChoiceGroup` de grandes tuiles. Profil : `FuelNumberField` (FTP, poids), tous facultatifs.
- **États** : erreur de saisie sous le champ (corail + icône) ; « Continuer » désactivé tant que l'avertissement n'est pas accepté.
- **CA** : (1) le fond et l'action respectent le thème (citron en sombre, encre en clair) ; (2) « Continuer » est sous le clavier jamais masqué ; (3) à 200 %, le texte de l'avertissement défile sans coupe ; (4) le texte santé est identique à l'actuel, au tutoiement.

### 3.2 Accueil (P1, écrans 1 et 4)
- **Change** : titre en phrase à la place de « Bienvenue ! » ; la prochaine séance devient un `HeroBlock` ; les autres séances passent en liste segmentée précédée du `WeekStrip` ; « Nouvelle séance » devient le bouton « + ».
- **Hiérarchie** : titre → bloc héros (nom, « dans 21 h 12 », 3 `NutrientBadge`, pastilles d'étape, paire) → semaine → à venir.
- **Paire selon l'étape** (logique du ticket 047 inchangée) : ravito à faire → « Modifier » + « Composer le ravito » (`Ravito`) ; horaires à faire → « Voir le plan » + « Caler les horaires » ; tout prêt → « Voir le plan · 6 prises » + « Démarrer ». « Modifier la séance » et « Supprimer » : menu « ⋮ » du bloc et écran du plan.
- **États** : séance en cours → le bloc héros devient un bandeau ambre « Séance en cours · 1:12 » avec « Reprendre » ; aucune séance → `EmptyState` (« Rien de prévu. On planifie ? ») ; chargement Intervals.icu → `LoadingBlock` ; échec → `ErrorBanner` sous le titre, le reste reste utilisable.
- **CA** : (1) le titre donne le jour, l'heure, le sport et la durée de la séance la plus proche ; (2) chaque chiffre de besoin est dans la forme de son nutriment, avec le mot dessous ; (3) l'action principale est celle de la prochaine étape ; (4) le dernier élément de la liste n'est jamais caché par la barre flottante en fin de défilement ; (5) toutes les cibles font ≥ 48 dp ; (6) rendu vérifié en clair et en sombre, à 100 % et 200 %.

### 3.3 Nouvelle séance et modification (P2, écran 1)
- **Change** : raccourci Intervals.icu en première ligne ; sport, jour et mode d'intensité en `ChoiceGroup` ; champs habillés ; « Calculer » en bouton géant flottant. En modification : mêmes champs pré-remplis, titre « Modifier la séance », paire « Supprimer » (`Danger`) + « Recalculer ».
- **États** : erreur de borne sous le champ ; météo en chargement : seulement le bouton grisé « Récupération de la météo… », sans ligne fantôme ni indicateur (BUG-158, décision du porteur 02/12/2026) ; hors ligne → « Météo indisponible : saisis-la » (jaune).
- **CA** : (1) aucun bouton radio brut ; (2) le champ actif reste visible au-dessus du clavier et du bouton flottant ; (3) une erreur indique le champ, par contour + icône + phrase ; (4) à 200 %, les champs côte à côte s'empilent ; (5) libellés existants conservés (tests).

### 3.4 Choisir une séance Intervals.icu
- **Change** : liste segmentée groupée par jour (même ligne que « à venir » : jour, nom, sport, heure, durée) ; séance déjà importée → pastille « Déjà planifiée ».
- **États** : vide (« Aucune séance dans les 7 jours ») ; erreur de clé ou réseau (`ErrorBanner` + « Ouvrir les réglages ») ; chargement (3 lignes fantômes).
- **CA** : (1) une ligne = une cible ≥ 56 dp ; (2) le jour est lisible sans couleur ; (3) l'erreur ne vide pas l'écran précédent ; (4) le retour ne perd pas la saisie en cours.

### 3.5 Résultat (P1, écran 2)
- **Change** : « totem » de trois segments ; besoin par heure dans la forme (fleur en `Hero`, arche et gemme en `Tonal`), total à droite ; conseil et lien en bloc connecté ; « Modifier » + « Enregistrer la séance » en paire flottante.
- **États** : avertissement de chaleur ou de plafond → `InfoBlock` `Warning` au-dessus du conseil ; séance déjà enregistrée → paire « Modifier » + « Composer le ravito ».
- **CA** : (1) les trois valeurs par heure et les trois totaux sont visibles sans défiler sur 360 × 780 ; (2) unité plus petite que le chiffre ; (3) la fleur est le seul aplat citron hors bouton ; (4) à 200 %, les formes passent à 36 dp et les valeurs s'écrivent en lignes.

### 3.6 Détail du calcul et « Après l'effort et hypothèses »
- **Change** : listes segmentées de lignes « libellé — valeur » (valeur en `figureXSmall`, alignée à droite) ; une section par nutriment, marquée par son `NutrientBadge` 36 ; hypothèses en `InfoBlock`. Aucune paire d'actions (lecture seule).
- **CA** : (1) valeurs alignées à droite, chiffres tabulaires ; (2) un libellé long passe à la ligne sans pousser la valeur hors de l'écran ; (3) les textes de santé sont inchangés.

### 3.7 Composer le ravito (P1, écran 3)
- **Change** : trois `ShapeGauge` en tête (restent visibles pendant le défilement du plan) ; plan en liste segmentée avec `QuantityStepper` ; « Proposer un plan » en pied de liste ; « Enregistrer le plan » en bouton géant. Badge du produit = forme de son nutriment principal.
- **États** : plan vide → jauges en `Empty` et `EmptyState` (« Ajoute un produit ou laisse-toi proposer un plan ») ; avertissement du moteur → `InfoBlock` ; enregistrement → bouton en chargement puis retour.
- **CA** : (1) chaque jauge affiche valeur, cible, icône d'état et phrase (« Dans la cible », « Manque 500 mL », « 150 mg de trop ») ; (2) « + » ou « − » met à jour les jauges en moins de 300 ms ; (3) au-dessus de la cible, la forme déborde et la flèche pointe vers le haut ; (4) « − » et « + » font 48 dp et sont séparés par le compteur ; (5) à 200 %, jauges en lignes, aucune valeur tronquée.

### 3.8 Horaires des prises (P2, écran 2)
- **Change** : titre « 6 prises sur 2 h 30 » ; intervalle en `QuantityStepper` (pas de 5 min) avec « Recalculer les horaires » en pied du bloc ; `ChoiceGroup` Frise / Liste et bouton « Ajouter » (une prise) sur la même rangée ; frise `IntakeTimeline` : badges ambre des prises au-dessus de l'axe, boisson en seconde ligne avec un repère en arche par bidon fini et une phrase ; prise choisie en bloc connecté (heure de course, heure d'horloge, contenu) avec paire « Déplacer » + « Supprimer » ; « Enregistrer les horaires » en bouton géant. Le réglage « Boire toutes les 10 / 15 / 20 min » reste sous la frise, en `ChoiceGroup`.
- **États** : horaires modifiés à la main puis recalcul → dialogue de confirmation ; plan modifié depuis → `InfoBlock` `Warning` « Horaires à recalculer » ; aucune prise → `EmptyState`.
- **CA** : (1) le nombre de prises du titre égale celui de la frise et de l'accueil ; (2) chaque prise est atteignable par une cible ≥ 48 dp, et la vue Liste donne les mêmes actions sans geste fin ; (3) heure de course et heure d'horloge affichées pour la prise choisie ; (4) « Supprimer » est en `Danger` et demande confirmation ; (5) l'ambre n'est utilisé que pour les prises.

### 3.9 Séance en cours et pause (P1, écran 5)
- **Inchangé** : fond noir quel que soit le thème, chrono géant, carte ambre, « Pris » citron ≥ 72 dp, « Terminer » par appui d'1 s, annulation 5 s, pas de barre d'onglets. Critères SEC-1 à SEC-12 du design 015 conservés.
- **Change** : frise en `WavyTimeline` ; badges de nutriment dans la carte (ce qu'on prend) et devant chaque ligne « réalisé / cible » (couleur et icône d'état) ; « Pris » en pilule, « Sauté » en carré arrondi à contour, écart 8 dp.
- **Gardé de l'appli actuelle** : la ligne « Eau — À la soif » (badge arche neutre, sans barre) et le bouton « Prises » entre « Pause » et « Terminer » (trois boutons de 56 dp, écart 8).
- **États** : `Due` (voir `NextIntakeCard`) ; pause → pastille « En pause · 3:10 » jaune, chrono à 60 % d'opacité, onde grisée, « Reprendre » devient le bouton citron ; rappels dégradés → bandeau corail en haut.
- **CA** : (1) chrono ≥ 64 sp et compte à rebours ≥ 56 sp sur 360 dp, sans toucher les bords ; (2) nombre de perles = nombre de prises du plan ; (3) aucune animation continue ; (4) Pris et Sauté ne changent ni de taille ni de place à l'appui ; (5) chaque ligne de cumul porte forme + icône + mot.

### 3.10 Séance terminée et ressenti
- **Change** : retour au thème de l'appli ; résumé en trois `ShapeGauge` (réalisé sur prévu) ; une question par bloc en `FeelingScale` ; paire « Plus tard » + « Enregistrer le ressenti ».
- **CA** : (1) faisable en moins de 30 s : 3 appuis + « Enregistrer » ; (2) chaque choix = pictogramme + mot, cible ≥ 56 dp ; (3) « Plus tard » ne perd rien ; (4) pictogrammes du ticket 034 redessinés au trait de 2 dp.

### 3.11 Historique — liste (P2, écran 3)
- **Change** : titre d'onglet + compteur ; filtres en deux `ChoiceGroup` défilants ; une séance = une ligne segmentée haute : jour, nom, sport et durée, mini-jauge fleur « 140 / 190 g », ressenti en trois mots ; statut en `StatusPill`.
- **États** : vide (« Pas encore de séance. Ta première sortie arrivera ici. ») ; filtres sans résultat (« Rien sur cette période » + « Tout afficher ») ; « Pas démarrée » en pastille ambre à sablier.
- **CA** : (1) une ligne entière est cliquable ; (2) le ressenti est lisible en mots, pas seulement en pictogrammes ; (3) le filtre actif est marqué par une coche en plus de la couleur ; (4) la dernière ligne n'est pas cachée par la barre flottante.

### 3.12 Historique — fiche d'une séance (P2, écran 4)
- **Change** : trois `ShapeGauge` « réalisé sur prévu » ; phrase de bilan dessous ; ressenti en trois tuiles connectées + symptômes + note, lien « Modifier » dans l'en-tête de section (description : « Modifier le ressenti ») ; prises en liste segmentée, avec à droite une pastille-bascule « Pris » (verte) ou « Marquer pris » (tonale), cible 48 dp ; « Supprimer la séance » en bouton `Danger` texte en fin de page.
- **Séance « Pas démarrée »** : pas de jauges ; bloc d'explication + paire « Replanifier » + « Enregistrer comme faite ».
- **États** : ressenti absent → tuile « Ajoute ton ressenti » (tonal) ; valeurs estimées → mention « dont ≈ 50 g estimés » sous la jauge.
- **CA** : (1) prévu et réalisé lisibles pour les trois nutriments sans défiler ; (2) l'estimé est distingué du confirmé par un texte ; (3) « Supprimer » demande confirmation ; (4) les deux actions d'une séance « Pas démarrée » sont au pouce, ≥ 56 dp.

### 3.13 Produits — liste et éditeur (P2, écran 5)
- **Liste** : titre d'onglet + phrase d'aide ; sections « Favoris », « Mes produits », « Modèles » en listes segmentées ; badge à la forme du nutriment principal ; valeurs par unité précédées de la petite forme du nutriment (fleur 40 g, arche 500 mL, gemme 350,5 mg) ; étoile de favori à droite (cible 48) ; le « + » ajoute un produit.
- **Éditeur** : `ChoiceGroup` du type ; champs habillés ; aperçu du badge en tête ; paire « Supprimer » (`Danger`, si existant) + « Enregistrer ».
- **États** : « Mes produits » vide → ligne en pointillé « Crée ton premier produit » ; erreur de borne sous le champ ; suppression → dialogue.
- **CA** : (1) favori = étoile pleine + description « Retirer des favoris » ; (2) deux produits du même type restent distincts (nom toujours affiché) ; (3) valeurs par unité complètes, sans ellipse ; (4) un modèle ne se modifie pas : un appui crée une copie.

### 3.14 Réglages (profil, Intervals.icu, rappels, mes données, « Comment c'est calculé », « À propos »)
- **Change** : menu en listes segmentées par thème (icône au trait, titre, valeur actuelle, chevron) ; sous-écrans en formulaires habillés ; actions destructrices (« Supprimer toutes mes données », « Déconnecter ») en `Danger` avec confirmation ; diagnostic des rappels en `StatusPill` ; textes longs en `bodyLarge`, largeur de lecture pleine.
- **États** : test Intervals.icu en cours (bouton en chargement), réussi (pastille verte), échoué (`ErrorBanner` avec la cause) ; import / export : progression puis message.
- **CA** : (1) aucune clé ni identifiant affiché en clair ; (2) chaque ligne du menu ≥ 56 dp ; (3) une action destructrice n'est jamais citron ; (4) les textes de santé et de calcul sont inchangés.

## 4. Ce qui ne change pas
- La navigation à 4 onglets (Accueil, Historique, Produits, Réglages) et tous les parcours ; seule la forme de la barre change.
- Le moteur, les données, les ViewModels, les règles métier, les notifications et leurs textes (≤ 40 caractères).
- Les repères validés de la séance en cours : fond noir, carte ambre de la prochaine prise, chiffres géants, « Pris » / « Sauté » ≥ 72 dp, « Terminer » par appui long, annulation 5 s.
- L'ambre réservé au ravito et aux prises ; un état = couleur + icône + mot ; le tutoiement ; l'accessibilité minimale décidée le 28/11 (libellés, cibles ≥ 48 dp, contrastes AA).
- Les libellés cherchés par les tests, sauf le titre de l'accueil (question 3).
- Le statut « Terminée » en indigo (ticket 045).

## 5. Questions ouvertes
| # | Question | Pour |
|---|---|---|
| 1 | Police : embarquer Google Sans Flex (poids du fichier à mesurer, rendu de l'arrondi à vérifier en API 28 et sur le S25) ou garder la police du système ? | porteur, architecte |
| 2 | Barre flottante : les planches la masquent sur les écrans de détail, alors qu'elle est visible partout aujourd'hui. Garde-t-on le comportement actuel (l'action du bas se place alors au-dessus de la barre) ? | porteur, architecte |
| 3 | Titre en phrase de l'accueil : validé ? Verbes par sport (« tu roules », « tu cours », « tu nages », sinon « tu t'entraînes »), cas de deux séances le même jour, impact sur les tests qui cherchent « Bienvenue ». | porteur, PO, QA |
| 4 | Teintes d'accent des produits (tickets 032 et 035) : le vert par défaut disparaît avec la nouvelle palette. Proposition : garder bleu canard, prune et ardoise pour le pictogramme, et citron par défaut. | porteur |
| 5 | [x] Tolérance de « Dans la cible » et libellés d'état de l'historique (« 50 g de moins », « Comme prévu ») : **tranché par le PO le 01/12/2026** (mêmes bornes que le ravito, comparaison au prévu, libellés « Comme prévu » / « 50 g de moins » / « 50 g de plus ») : voir `docs/tickets/071-historique-liste-et-fiche.md`, section « Décisions du PO (01/12/2026) ». | PO |
| 6 | Séance en cours : confirmer la rangée à trois boutons connectés (Pause, Prises, Terminer) et l'écart de 8 dp entre Pris et Sauté (au lieu de 12 dans le design 015). | porteur |
| 7 | Montée vers Material 3 1.5 et compileSdk 37 : rien ne l'exige pour J. La planifier quand même pour remplacer les composants maison ? | architecte, devops |
| 8 | Mode par défaut : suivre le système, ou sombre d'office (le clair est prévu et dessiné pour l'accueil seulement) ? | porteur |
| 9 | Icône de l'appli (fleur citron, cœur ambre) et nom : à valider avant le lot « identité ». Logo Intervals.icu : les planches écrivent le nom en toutes lettres. | porteur |
| 10 | Le « + » ouvre « Nouvelle séance » partout, sauf dans l'onglet Produits où il ajoute un produit : accepté ? | porteur |
