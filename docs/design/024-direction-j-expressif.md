# Ticket 024 — Direction J « Expressif » (Material 3 Expressive poussé)

> designer-ux, 01/12/2026. Planches : `024-direction-j-expressif.svg` (accueil, résultat, ravito, accueil clair, séance en cours) et `024-direction-j-expressif-2.svg` (nouvelle séance, horaires, historique, fiche, produits). Référence de mise en œuvre : `024-j-specs.md`. Maquettes indicatives : chaque écran reste à valider par le porteur avant code.

## Intention
Les couleurs de A (charbon, citron, ambre) et la douceur de B, dites avec le langage Android le plus récent : des formes qui portent le sens, de très grandes actions, un titre qui te parle.
Une grammaire à retenir en une phrase : **la forme dit le nutriment, la couleur dit l'état, le citron dit l'action, l'ambre dit le ravito.**

## L'idée neuve par rapport à AB1 et AB2
- **Trois formes pour trois nutriments** : fleur festonnée = glucides (énergie), arche = eau (bidon), gemme = sodium (cristal de sel). Elles reviennent partout : besoins de l'accueil, « totem » du résultat, jauges du ravito, repères de la séance en cours, pastilles des produits. AB1 et AB2 codaient le nutriment par la couleur ; ici la couleur est libérée pour l'état, la palette de A reste intacte et la silhouette se lit même quand le soleil délave les teintes.
- **Blocs connectés** : groupes de surfaces séparées de 4 dp, grands coins dehors (24 à 36), petits coins dedans (8 à 10). Remplace les cartes à filets d'AB1.
- **La paire d'actions** : une pilule coupée en deux, action secondaire tonale à gauche, action principale citron à droite, 56 à 76 dp de haut, toujours en bas (zone du pouce) ou à la base du bloc.
- **Formes qui se remplissent** au ravito : la forme pleine = la cible ; elle déborde (liseré corail) quand on dépasse.
- **Le titre qui te parle** : « Demain à 08:30, tu roules 2 h 30. » remplace « Bonjour ! ». **L'onde** (trait ondulé) est réservée au temps qui passe : frise de la séance en cours.
- **Barre flottante** arrondie pour les 4 onglets, avec le bouton « + » (Nouvelle séance) accolé.

## Ce qui change sur l'accueil
La prochaine séance est dite dès le titre (quand, quoi, combien de temps), puis détaillée dans un bloc héros : nom, compte à rebours, trois formes de besoins, états « prêt », et la paire « Voir le plan · 6 prises » / « Démarrer » qui forme la base du bloc. La semaine devient un groupe connecté de 7 jours (aujourd'hui en citron, jours avec séance en olive + point), suivie de la liste segmentée « à venir » qui commence par le jour. L'ambre reste réservé à « À composer ».

## Couleurs ajoutées ou modifiées (les autres sont celles du brief)
| Jeton | Sombre | Clair | Usage | Contrastes vérifiés (WCAG 2.1) |
|---|---|---|---|---|
| Conteneur citron | `#36451A` | `#E0F08C` | formes de nutriment, bouton tonal, jours avec séance | sombre : texte `#F5F7F5` 9,6 · citron `#C8F03C` 7,9 · secondaire `#CFDCA6` 7,1 — clair : encre `#0E1113` 15,3 · olive `#3D5800` 6,6 |
| Surface 3 | `#2A3037` | `#E3E6E0` | partie vide des jauges, bouton « − », piste | icône `#F5F7F5` 12,4 ; 1,5:1 sur le fond (décoratif, l'info est dans le chiffre et le mot) |
| Encre sur état | `#0A0C0F` | — | chiffres dans une forme remplie | sur vert `#5BE38A` 11,9 · jaune `#FFE066` 15,0 · corail `#FF7A6E` 7,7 |
| Liseré de débordement | `#8A3038` | `#B3261E` | forme « au-dessus » agrandie | 2,4:1 sur le fond (décoratif, doublé d'une flèche et de mots) |
| Titre d'accent | `#C8F03C` | `#4A6B00` | 1re ligne du titre | 14,9 sur `#0A0C0F` · 5,7 sur `#F4F5F0` |

Le citron n'est jamais posé sur du blanc : en clair, il n'apparaît que sur l'encre (boutons, jour courant, onglet actif).

## Police
**Google Sans Flex**, police variable (axes graisse, largeur, taille optique, inclinaison, arrondi `ROND`), publiée par Google le 18/11/2025 sous **SIL Open Font License 1.1** (vérifié sur Google Fonts le 01/12/2026). Titres et chiffres : graisse 800, `ROND` 100. Texte : 400 à 700. Chiffres tabulaires. Une seule famille, un seul fichier à embarquer (`res/font`, variations dès l'API 26). **Repli** : Roboto du système (aucun fichier), ou Manrope (OFL, déjà vue dans B et AB1) si le porteur préfère. Constat de maquette : l'axe de largeur ne resserre pas les chiffres tabulaires ; la direction n'utilise donc **pas** de chiffres condensés, le chrono est dimensionné en largeur normale.

## Formes et composants (noms proposés pour le kit P3 de l'ADR 009)
| Nom | Rôle | Base |
|---|---|---|
| `NutrientShape` (Flower, Arch, Gem) | badge, héros, jauge, repère | formes maison (voir faisabilité) |
| `NutrientBadge`, `ShapeGauge` | chiffre dans sa forme ; forme qui se remplit, couleur = état | maison (`Box` + `clip`) |
| `SegmentedGroup` / `SegmentedItem` | blocs connectés, listes | `Surface` + coins selon la position |
| `ActionPair`, `FuelButton` | pilule entière ou coupée en deux | `Button` + `RoundedCornerShape` |
| `StatusPill` | état : couleur + icône + mot | `Surface` + `Row` |
| `WeekStrip`, `QuantityStepper` | groupes connectés (jours ; − n +) | `Row` de `Surface` cliquables |
| `FloatingNavBar` + bouton « + » | 4 onglets flottants | `Surface` + `Row` ; `FloatingActionButton` |
| `WavyTimeline` | onde du temps + perles des prises | dessin (`Canvas`) |
| `HomeHeadline` | titre en phrase | `Text` + objet pur `HomeHeadlineModel` |

## Faisabilité en Compose — recherche du 01/12/2026
Sources : notes de version et référence d'API `androidx.compose.material3` (developer.android.com), fiche Google Fonts.
- **Material 3 1.5.0 est stable depuis le 18/11/2026.** Y sont stables : `ButtonGroup`, `ToggleButton` (tailles `ButtonSize`), `SplitButton`, boutons à forme animée à l'appui (`ButtonShapes`), `FloatingToolbar` / `HorizontalFloatingToolbar`, `FlexibleBottomAppBar`, indicateurs ondulés (`LinearWavyProgressIndicator`, écrit `WavyLinearProgressIndicator` dans les notes : nom à vérifier), `FloatingActionButtonMenu`, `ListItem` segmenté, champs `TextFieldDefaults.roundedShape`, thème `MaterialExpressiveTheme`, `MaterialTheme.motionScheme`.
- **Encore expérimentaux en 1.5.0** : `MaterialShapes` (35 formes, dont `Arch`, `Gem`, `Flower`, `Cookie9Sided`, avec `toShape()`), `LoadingIndicator`, `AppBarWithSearch`.
- **Le projet** est sur le BOM `2026.06.01`, donc Material 3 1.4.x (correspondance exacte à lire dans le POM du BOM), compileSdk 36. Les API Expressive ont été retirées de la 1.4 avant sa sortie : `ButtonGroup`, barre flottante, onde et `MaterialShapes` n'y sont **pas**. D'après l'en-tête de `gradle/libs.versions.toml` (AAR vérifiés le 25/11), Material 3 1.5 exige compileSdk 37.
- **Conclusion : la direction J n'a besoin d'aucune montée de version.** Tout ce qui est dessiné se fait en 1.4.x : `Button`, `Surface`, `RoundedCornerShape` à coins inégaux, `Text(autoSize)` (1.4), `Canvas`. Les trois formes se font en maison : l'arche est un simple `RoundedCornerShape(50 %, 50 %, 14 %, 14 %)` ; la fleur et la gemme sont deux `Shape` tracées (ou `RoundedPolygon` de `androidx.graphics:graphics-shapes`, version à vérifier). Je déconseille de dépendre de `MaterialShapes` tant qu'elle est expérimentale.
- **Ce qu'apporterait la 1.5** (plus tard, avec le passage à compileSdk 37) : remplacer `ActionPair`, `FloatingNavBar` et les listes segmentées par les composants standard, et gagner le changement de forme à l'appui. Rien de bloquant.
- **Dessin** : `WavyTimeline` (≈ 60 lignes), vague à la surface des jauges (facultative), icône de l'appli.

## Avantages
- Identité forte et mémorisable (les trois formes, la fleur citron en icône) sans une couleur de plus ; cohérente du plan à l'effort.
- Très Android 2026 et pourtant peu coûteuse : composants simples, thème et kit de l'ADR 009, aucune dépendance expérimentale.
- Grandes cibles (56 à 76 dp), états toujours triplés couleur + icône + mot, repères validés de la séance en cours conservés.

## Risques
- Le code des trois formes s'apprend : garder le mot à côté de la forme partout (c'est le cas) et le dire au premier lancement.
- Le titre en phrase demande une règle par sport et par jour, et un repli quand il n'y a pas de séance ; il change un texte cherché par les tests.
- Barre flottante : Material réserve la barre d'outils flottante aux actions ; ici c'est une barre de navigation maison. Elle masque le bas des listes : prévoir la marge de fin de liste.
- Poids de la police (un fichier variable, à mesurer) ; rendu de l'arrondi à vérifier sur le S25 et en API 28.
- Les formes en conteneur citron sont peu contrastées avec leur carte (1,7:1) : assumé, le chiffre porte l'information.

## Effort
**L pour toute l'appli**, à découper : jetons et thème **S** (après P1 et P2), kit **M**, puis **S à M** par écran principal. Accueil, ravito et séance en cours sont les trois plus gros.
