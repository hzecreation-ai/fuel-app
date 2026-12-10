# Ticket 024 — Direction K « Cadran » (la donnée comme héros)

> Proposition du designer, 3e série (01/12/2026). Maquette : `024-direction-k-cadran.svg`, rendus `rendus/024-k-cadran*.png`. **À valider par le porteur avant tout code.** Illustration de thème, pas l'appli finale.

## Intention
Un seul geste graphique, visible au premier coup d'œil : **un arc de 210°, gradué, à bouts ronds**. Il porte la prochaine séance sur l'accueil, se remplit pendant l'effort, et devient jauge au résultat et au ravito.
On garde le noir charbon, le citron et les gros chiffres condensés de A, avec les arrondis, les pastilles et le ton amical de B.

## L'idée neuve par rapport à AB1 et AB2
- **Plus de carte « prochaine séance »** : un grand cadran posé directement sur le fond, large comme l'écran. Au centre, « Demain 08:30 » en 88 sp. L'arc représente les 2 h 30 de la séance (une graduation toutes les 5 min, une longue toutes les 30 min). **Les 6 prises du ravito sont des graduations ambre**, placées à leur heure.
- **Le même objet change d'état** : arc « armé » avant le départ (lumière citron qui s'éteint vers la fin), puis rempli en citron pendant la séance. Les prises faites passent en citron, la prise en cours est une grosse graduation ambre, les prises à venir sont en contour.
- **Ravito : un « cadran d'équilibre »** à la place des trois anneaux. Un seul arc, la cible au sommet (zone verte de 90 à 110 %), trois repères ronds (glucides, eau, sodium). À gauche il en manque, à droite il y en a trop. Le centre dit quoi corriger en premier (« Il manque 500 mL d'eau »).
- **Résultat : des jauges d'échelle.** Chaque besoin est placé sur une échelle (ex. 75 g/h sur 0 à 120, le repère 60 au sommet fait écho au conseil « À savoir »).

## Couleurs ajoutées ou modifiées (contrastes WCAG 2.1 calculés)
La palette décidée est reprise telle quelle. Ajouts :

| Élément | Valeur | Sur | Ratio |
|---|---|---|---|
| Canal de l'arc (décor, non porteur d'information) | `#262B31` | fond `#0A0C0F` / noir | 1,4 / 1,5 |
| Canal de l'arc en clair (encre) | `#14171A` | fond `#F4F5F0` | 16,4 |
| Lumière citron | `#C8F03C` | fond sombre / canal encre (clair) | 14,9 / 13,7 |
| Graduations fines | `#6B747E` | fond sombre / noir / fond clair | 4,1 / 4,4 / 4,3 |
| Graduations longues | `#A0A8B0` (sombre), `#4A5058` (clair) | fond | 8,1 / 7,4 |
| Prises (graduations ambre) | `#FFB870`, clair `#9A4A00` | fond sombre / noir / fond clair | 11,5 / 12,3 / 5,7 |
| « 6 prises » sur bouton tonal | ambre | `#2A3311` / `#EEF7CF` | 7,8 / 5,6 |
| Zone cible du cadran d'équilibre | `#3E7E59` | surface `#181C20` | 3,5 |
| Pictogramme encre sur repère | `#0A0C0F` | vert / jaune / corail | 11,9 / 15,0 / 7,7 |
| Texte secondaire sur tuile glucides | `#A0A8B0` | `#262A12` | 6,1 |

Teintes des nutriments (jauges du résultat, pictogrammes) : celles d'AB1, déjà vérifiées (≥ 9,8 sur leur tuile). Pire contraste de texte : 5,1 (pastille « À composer » en clair, reprise d'AB1). En clair, le citron n'apparaît que sur l'encre (canal de l'arc, boutons).

## Polices (licences)
- Texte : **Manrope** 400 / 600 / 800 (Google Fonts, SIL OFL 1.1). Chiffres : **Saira Condensed** 700 (Google Fonts, SIL OFL 1.1), chiffres tabulaires. Replis : Roboto, Roboto Condensed. À embarquer dans `res/font`.
- Échelle : 88 sp (heure du cadran), 84 sp (chrono), 72 à 76 sp (chiffre clé, compte à rebours), 28 à 32 sp (tuiles), titres 26 / 24 / 20 sp, corps 15 à 16 sp, légendes 14 sp, navigation 12 sp.

## Formes et composants (noms pour le kit P3 de l'ADR 009)
- Géométrie commune : arc ouvert en bas, de 165° à 375° (`drawArc(startAngle = 165f, sweepAngle = 210f)`), bouts ronds. Grand cadran : rayon 156 dp, canal 16 dp, lumière 10 dp (16 dp en séance), graduations entre les rayons 131 et 142. Angle d'un instant = 210° × temps / durée.
- `SessionDial(state = Armed | Running, intakes, elapsed)` : le grand cadran. `IntakeMark(state = Upcoming | Current | Done)`.
- `ScaleGauge(value, min, max, size = L | M | S)` : jauge d'échelle (résultat, mini-jauges « réalisé / cible » de la séance, compte à rebours de la carte ambre).
- `BalanceDial(markers)` : cadran d'équilibre, angle = (réalisé / cible − 1) × 210°, borné à ± 105°. `BalanceMarker(nutrient, state)`.
- `MiniDial` (pictogramme du sport dans un petit arc), `WeekRuler` (7 jours, 28 × 40 dp, informative, non cliquable), `NeedsStrip` (trois besoins par heure), `StatusPill`, `Stepper`, `PrimaryButton`, `TonalButton`, `OutlineButton`.
- Rayons : cartes 24 à 28 dp, tuiles 20 à 24 dp, boutons et pastilles en pilule. Ombre douce en clair seulement. Icônes : Material Symbols Rounded (Apache 2.0) et pictogrammes produits existants.

## Ce qui change sur l'accueil
- De haut en bas : « Bonjour ! » et la date ; le cadran (jour, heure en 88 sp, compte à rebours, nom, sport, durée, source) ; les deux pastilles « Ravito prêt » et « Horaires prêts » ; « Voir le plan » (avec « 6 prises ») et « Démarrer » ; la bande des trois besoins ; « À venir » avec la réglette de la semaine et les deux séances.
- La semaine quitte le haut de l'écran : elle accompagne la liste « À venir », à laquelle elle se rapporte. Le « + » (nouvelle séance) reste en haut à droite.
- Ravito non composé : pas de graduation ambre, arc éteint, bouton ambre « Composer le ravito » à la place de « Démarrer ». Séance Intervals.icu non calculée : pas de chiffres, bouton « Calculer mes besoins ».

## Avantages
- Identité forte et propre, reconnaissable à la silhouette (icône d'appli comprise) ; rien de Strava, Garmin ou Bike Fuel.
- La prochaine séance domine l'accueil, et l'arc montre d'un coup d'œil la durée et le rythme des prises.
- Continuité entre préparer et rouler : le cadran de l'accueil est celui de la séance en cours.
- Le cadran d'équilibre se lit en moins de deux secondes (« tout au sommet = c'est bon ») et dit quoi corriger.

## Risques et points à trancher
- **Repères qui se chevauchent** sur le cadran d'équilibre quand deux nutriments ont presque le même écart (moins de 14°). Règle proposée : ils s'empilent, la légende chiffrée sous le cadran reste la référence. À tester sur de vrais plans.
- **Échelles des jauges du résultat** (0–120 g/h, 0–1 000 mL/h, 0–1 000 mg/h) : exemples, à valider par le PO. Une échelle peut être lue comme un jugement ; aucune zone colorée n'est affichée.
- **Glucides plus gros que l'eau et le sodium** au résultat : choix de hiérarchie à confirmer.
- Chrono à 84 sp dans l'arc (92 sp dans AB1) : toujours au-dessus des 64 sp exigés, mais plus petit.
- Police à 200 % : l'heure et le chrono sortiraient de l'arc. Repli prévu : le texte passe sous l'arc, qui devient un bandeau plus plat. À maquetter si la direction est retenue.
- Accueil dense sur 360 × 780 dp : il reste environ 12 dp de marge avant la barre de navigation.
- Valeurs d'exemple : l'accueil annonce 6 prises, la frise de la séance en cours en montre 7 (3 + 1 + 3). Repris tel quel du brief, à harmoniser.

## Faisabilité en Compose
- **Standard Material 3** : barre de navigation, boutons en pilule, pastilles, cartes, liste, pas-à-pas, typographie et couleurs par le thème maison.
- **Composant maison simple** : `WeekRuler`, `NeedsStrip`, `StatusPill`, `MiniDial`.
- **Dessin (`Canvas`)** : `SessionDial`, `ScaleGauge`, `BalanceDial`. Uniquement `drawArc`, `drawLine` et `drawCircle` avec `StrokeCap.Round` ; dégradé de la lumière par `Brush.sweepGradient`. Pas de bibliothèque tierce. Un seul calcul d'angle, testable en JVM.
- Animations facultatives (remplissage de l'arc, déplacement des repères) avec `animateFloatAsState`.
- Accessibilité minimale : une `contentDescription` par cadran (« Demain 08:30, 2 h 30, 6 prises prévues »), cibles ≥ 48 dp, états toujours doublés d'une icône et d'un mot.

## Effort
**M**, après P1 à P3 de l'ADR 009 : trois composants dessinés (environ S chacun) et quatre écrans à recomposer. **L** si l'on ajoute les animations et le repli à 200 %.
