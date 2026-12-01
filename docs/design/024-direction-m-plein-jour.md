# Ticket 024 — Direction M « Plein jour » (clair d'abord)

> Proposition du designer-ux du 01/12/2026 (3e série), **à valider par le porteur avant tout code**. Maquette : `024-direction-m-plein-jour.svg`, rendus `rendus/024-m-plein-jour*.png`. Valeurs d'exemple du brief.

## Intention
Une appli faite d'abord pour le plein soleil : page claire, texte encre, et **une seule chose noire à l'écran, ce qui compte maintenant**.
Ce bloc encre à chiffres citron porte la prochaine séance, puis le résultat, puis le ravito ; pendant l'effort, il devient tout l'écran.

## L'idée neuve par rapport à AB1 et AB2
AB1 et AB2 recolorent en sombre la structure de B. M garde les couleurs de A mais les concentre dans **un objet** posé sur une page claire à la B.
1. **Le bloc encre** (`InkBlock`) : un par écran, jamais deux. Dedans, le chiffre qu'on est venu chercher est citron (heure de départ en 96 sp, besoins par heure en 50 sp, « 1 sur 3 dans la cible » au ravito). Quand l'action principale est dans le bloc (« Démarrer », « Pris »), c'est le seul aplat citron de l'écran.
2. **Le tiroir** (`BlockTray`) : une tuile claire glissée sous le bloc, dont 60 dp dépassent. Elle porte l'état et la suite : « Ravito prêt », « Horaires prêts », « Voir le plan » ; au résultat, les conditions du calcul et « Après l'effort et hypothèses ».
3. **Le niveau à bulle** (`BubbleLevel`) remplace anneaux et barres : la cible est une fenêtre au centre du tube, la bulle part à gauche s'il manque, à droite s'il y a trop. Composer son ravito, c'est « viser le centre ». Le même composant sert en séance (en retard, OK, en avance).
4. **Le bloc qui grandit** : à l'effort, le bloc encre prend tout l'écran (même chiffre citron en haut à gauche) et la prochaine prise devient le bloc ambre, son miroir.

## Couleurs ajoutées ou modifiées (contrastes WCAG calculés)
La palette du brief est reprise telle quelle. Ajouts, tous liés au bloc :

| Élément | Valeur | Contrastes |
|---|---|---|
| Bloc encre en clair : dégradé au lieu d'un aplat, plus un reflet blanc à 5 %, pour le volume | `#1F2429` → `#14171A` → `#0C0E11` | reflet compris : chiffres citron de 11,2 à 14,7 (13,7 au milieu) ; texte `#F5F7F5` ≥ 10,8 (pire cas : pastille du compte à rebours) ; secondaire `#A0A8B0` ≥ 6,0 ; bloc sur le fond `#F4F5F0` ≥ 12 |
| Champ dans le bloc (blanc à 6 %) | ≈ `#222528` | texte 14,3 ; secondaire 6,4 |
| Bloc en sombre : liseré citron de 1,5 dp et lueur citron | `#232A31` → `#161A1E` | chiffres citron ≥ 11,0 ; texte ≥ 10,4 ; secondaire ≥ 5,8 (dans les champs) ; liseré sur le fond `#0A0C0F` 14,9 |
| Contour des boutons secondaires en clair | `#70777F` | 4,5 sur blanc, 4,1 sur le fond (3 demandé) |
| Niveau à bulle : bulles aux couleurs d'état du brief, sur un tube blanc à 8 % et une fenêtre à 15 % | vert `#5BE38A`, jaune `#FFE066`, corail `#FF7A6E` | bulle sur le tube : vert 5,1 (dans la fenêtre), jaune 11,0, corail 5,9 (3 demandé) ; phrase d'état sur encre : 11,0 / 13,8 / 7,1 ; pictogramme encre dans la bulle ≥ 7,7 |
| Capsule des pictogrammes sur la carte ambre | `#E9A35E` | pictogramme `#2B1700` : 8,0 |

Le citron n'est jamais posé sur du clair. En clair : liens en olive `#4A6B00` (6,2 sur blanc, 5,6 sur le fond), bouton tonal `#EEF7CF` à texte `#3D5800` (7,3). Pire contraste de texte : 5,1 (« À composer » ambre sur sa pastille, inchangé).

## Polices
- Texte : **Figtree** 500, 600, 700 et 800 (Google Fonts, SIL OFL 1.1). Chiffres : **Barlow Condensed** 700, tabulaires (Google Fonts, SIL OFL 1.1). Replis : Roboto et Roboto Condensed. Le SVG charge les deux polices : le rendu montre les vraies.
- Échelle : chiffre géant 96 à 104 sp (départ, chrono, compte à rebours), chiffre clé 50 sp (résultat), 24 à 30 sp (champs, niveaux, pas-à-pas) ; titres 28, 20 et 18 sp ; corps 15 à 16 sp ; légendes 14 sp ; barre de navigation 12 sp.

## Formes et composants (kit P3 de l'ADR 009)
- Rayons : bloc 32, tuile et tiroir 24, tuile de liste et champ 20, boutons et pastilles en pilule. Grille de 8, marges de 16, contenu du bloc à 20.
- Profondeur en clair : page, puis tuiles blanches (ombre de 6 dp à 7 %), puis bloc encre (ombre de 16 dp à 26 %). En sombre, pas d'ombre : le bloc se détache par son liseré et sa lueur citron.
- `InkBlock`, `BlockTray`, `HeroFigure` (chiffre géant citron), `FieldRow` (trois champs séparés par un filet), `SportBadge`.
- `BubbleLevel` : tube de 22 dp, fenêtre « cible » au centre entre deux repères, bulle de 19 dp portant la couleur et l'icône de l'état. La phrase d'état reste écrite dessous (« Sous la cible · il manque 500 mL »).
- `PrimaryButton` (citron sur encre, ou encre à libellé citron sur clair), `OutlineButton`, `TonalButton`, `StatusPill`, `Stepper` (128 × 48, « + » encre), `WeekStrip` (7 jours de 40 × 50, informative), `SessionTile`, `IntakeCard` (carte ambre) et sa capsule de pictogrammes.
- Bas d'écran : une feuille blanche à coins hauts arrondis porte l'action de l'écran et la barre de navigation (indicateur encre, icône citron).
- Pictogrammes au trait de 2 dp à bouts ronds : Material Symbols Rounded (Apache 2.0) et pictogrammes produits existants.
- Icône d'appli proposée, sans lettre : carré clair, bloc encre posé dessus avec son tiroir, goutte citron.

## Ce qui change sur l'accueil
- La prochaine séance arrive dès le haut, dans le bloc encre : « Demain », **08:30 en 96 sp citron**, « dans 21 h 12 », nom, sport, durée, source, les trois besoins par heure, et « Démarrer » sur toute la largeur (56 dp).
- Le tiroir dit si tout est prêt (ravito, horaires, 6 prises prévues) et mène au plan. Si le ravito manque, il passe à l'ambre avec « Composer le ravito ».
- « À venir » : la bande de la semaine sert d'en-tête, puis une tuile par séance (pastille ambre « À composer », source en pastille grise).
- « Nouvelle séance » : bouton « + » encre en haut à droite. Sans séance prévue, le bloc invite à en créer une.

## Avantages et risques
- **+** Une idée lisible d'un coup d'œil et tenable partout : un bloc noir par écran, donc une hiérarchie imposée.
- **+** Plein soleil : texte encre sur clair (≥ 17:1), chiffres citron sur encre (≥ 11:1), jamais de citron sur clair.
- **+** L'entrée en séance devient naturelle : le bloc s'agrandit, l'appli ne change pas de visage.
- **−** Le bloc reste une grande zone sombre : reflets possibles au soleil, à vérifier dehors sur un téléphone.
- **−** Le niveau à bulle est nouveau : il montre la zone, pas la proportion exacte. À faire essayer avant de le retenir ; la barre classique reste un repli possible dans le même bloc.
- **−** En sombre, l'écart avec AB1 se réduit. Le clair devient le mode de référence, à l'inverse d'AB1 et AB2.
- **−** À 200 % de police, les chiffres géants doivent se réduire à la largeur disponible au lieu de déborder.

## Faisabilité en Compose Material 3 (thème maison, ADR 009)
- **Standard** : couleurs, typographie et formes dans le thème ; `Scaffold` avec `bottomBar` (action et `NavigationBar`) ; `Surface`, boutons, pastilles ; polices dans `res/font` avec `fontFeatureSettings = "tnum"` ; ombres du mode clair (`Modifier.shadow`).
- **Composant maison**, petits : `InkBlock` (dégradé et bordure), `BlockTray` (tuile décalée sous le bloc, `Box` ou `Layout` simple), `Stepper`, `WeekStrip`, `FieldRow`, chiffre géant en taille automatique.
- **Dessin** (`Canvas`) : `BubbleLevel` (un tube, deux repères, une bulle animée), frise des prises, lueur citron du mode sombre (`Modifier.dropShadow` de Compose 1.9, ou dessin flouté).
- Aucune logique nouvelle : mêmes états d'écran, mêmes libellés. La position de la bulle (zone, puis position dans la zone) et le compteur « 1 sur 3 » se déduisent des trois états, dans un `…Model` pur.

**Effort : M** après P1 à P3 : S pour le thème et le bloc, S pour le niveau, M pour reprendre accueil, résultat et ravito ; la séance en cours ne demande qu'un habillage.

## Critères d'acceptation propres à M (en plus de ceux de `024-directions.md`)
- [ ] Un seul `InkBlock` par écran ; aucun texte ni pictogramme citron sur une surface claire.
- [ ] Accueil : le bloc de la prochaine séance et « Démarrer » sont visibles sans défilement sur 360 × 780 dp.
- [ ] `BubbleLevel` : la bulle est dans la fenêtre si et seulement si l'état est « dans la cible » ; l'état est toujours écrit (mot et icône).
- [ ] Séance en cours : fond `#000000`, chrono ≥ 64 sp, compte à rebours ≥ 56 sp, Pris et Sauté ≥ 72 dp de haut.
- [ ] Cibles ≥ 48 dp partout ; à 200 % de police, aucun chiffre tronqué.
