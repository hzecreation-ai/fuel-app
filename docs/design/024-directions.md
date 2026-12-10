# Ticket 024 — Directions visuelles proposées

> designer-ux, 01/12/2026. **À choisir par le porteur avant tout code.** Aucune ligne de Kotlin n'est écrite à ce stade.
> Base : `principes.md` (règles d'effort, tutoiement, cibles, « couleur jamais seule »), ADR 009 (R1 à R5, préparation P1 à P3), captures actuelles `docs/captures/031-*`, `047-*`, `013-*`, `qa-010-*`, `015-*`.

## Ce que le porteur a demandé (01/12/2026)
- Voir une direction **« Sport énergique »** (fond sombre, accent vif, gros chiffres, look compteur ou montre GPS), une direction **« Épuré clair »** (blanc, cartes arrondies, couleurs douces, look appli santé), et 1 ou 2 propositions du designer.
- Ce qui gêne aujourd'hui : un look **daté, « Material par défaut », sans identité**, et un **accueil qui ne met pas assez en avant la prochaine séance**.
- Après avoir vu A à D (01/12/2026) : « je veux d'autres propositions ! », sans préciser ce qui déplaît. D'où la 2e série E à H, qui explore d'autres territoires.
- Inspirations aimées : Strava et Garmin Connect, **dans l'esprit seulement**. Aucune reprise de leurs couleurs exactes (l'orange vif de l'un, le bleu de l'autre ne sont utilisés dans aucune direction), de leurs logos ou de leurs mises en page. Rien de Bike Fuel (ENF-12).

## Les maquettes

| Direction | Fichier | Écrans montrés |
|---|---|---|
| A « Compteur » (sport énergique) | `024-direction-a-compteur.svg` | Accueil, Résultat, Ravito (sombre) + Accueil (clair) |
| B « Épuré » (appli santé) | `024-direction-b-epure.svg` | Accueil, Résultat, Ravito (clair) + Accueil (sombre) |
| C « Deux temps » (designer, **recommandée**) | `024-direction-c-deux-temps.svg` | Accueil, Résultat, Ravito (clair) + Accueil (sombre) + Séance en cours |
| D « Topo » (designer) | `024-direction-d-topo.svg` | Accueil, Résultat, Ravito (clair) + Accueil (sombre) |
| **2e série (01/12/2026, après « je veux d'autres propositions »)** | | |
| E « Cockpit » (tableau de bord à tuiles, sombre) | `024-direction-e-cockpit.svg` | Accueil, Résultat, Ravito (sombre) + Accueil (clair) |
| F « Peloton » (clair chaleureux, illustré, cartes d'activité) | `024-direction-f-peloton.svg` | Accueil, Résultat, Ravito (clair) + Accueil (sombre) |
| G « Aurore » (dégradés, verre dépoli, grands chiffres) | `024-direction-g-aurore.svg` | Accueil, Résultat, Ravito (sombre) + Accueil (clair) |
| H « Affiche » (aplats francs, typographie énorme) | `024-direction-h-affiche.svg` | Accueil, Résultat, Ravito (clair) + Accueil (sombre) |
| **Mélange A + B (01/12/2026, après « j'adore les couleurs de A et le design de B »)** | | |
| AB1 « Citron nuit » (fidèle) | `024-direction-ab1-citron-nuit.svg` | Accueil, Résultat, Ravito (sombre) + Accueil (clair) + Séance en cours |
| AB2 « Citron vif » (interprétation du designer) | `024-direction-ab2-citron-vif.svg` | Accueil, Résultat, Ravito (sombre) + Accueil (clair) + Séance en cours |

Chaque fichier est un SVG autonome (1590 × 940, ou 1980 × 940 pour C) : on l'ouvre dans un navigateur, y compris sur le téléphone, et on zoome. Les écrans font 360 × 780, soit 1 px = 1 dp. Les polices citées sont celles visées. Si elles ne sont pas installées, le SVG se rabat sur Roboto ou Arial, et les titres larges sont contraints pour ne pas déborder. Le rendu exact des chiffres condensés peut donc varier un peu.

**Mêmes données dans toutes les maquettes** : prochaine séance « Sortie longue des cols », vélo, demain 08:30, 2 h 30, depuis Intervals.icu. Besoins : 75 g/h de glucides (188 g au total), 600 mL/h d'eau (1 500 mL), 500 mg/h de sodium (1 250 mg). Plan de ravito : 4 gels de 25 g, 2 barres de 40 g, 2 bidons de 500 mL. Les trois états de jauge sont montrés exprès : glucides 180 / 188 g (**dans la cible**), eau 1 000 / 1 500 mL (**sous la cible**), sodium 1 400 / 1 250 mg (**au-dessus**).

## Ce qui est commun aux quatre directions
- **Accueil centré sur la prochaine séance** : une grande carte en tête (sport, jour et heure, nom, besoins par heure, état du ravito et des horaires, bouton **Démarrer**), puis une liste courte « Ensuite ». Le bouton « Nouvelle séance » devient un bouton « + » rond de 48 dp en haut à droite (comme le « + » du ticket 033), pour libérer la place.
- **Résultat** : trois chiffres clés grands et identifiés par une icône et un mot (glucides, eau, sodium), avec le total à côté. Puis « À savoir », puis « Après l'effort et hypothèses » repliés. Un seul bouton principal en bas.
- **Ravito** : un état de jauge est **toujours doublé d'une icône et d'un mot** (coche « Dans la cible », flèche bas « Sous la cible », flèche haut « Au-dessus »). La cible est marquée par un trait sur la jauge. Les boutons − et + font 48 dp.
- **Séance en cours** : reste **sur fond noir** dans toutes les directions (décision du 28/11). Seuls la police des chiffres et l'accent changent. La direction C en montre la version complète.
- Tutoiement, textes courts, cibles ≥ 48 dp, contrastes AA, `contentDescription` sur les icônes et boutons. Pas de critère TalkBack (décision du 28/11/2026).
- Thème Material 3 personnalisé (`ColorScheme`, `Typography`, `Shapes`) et composants maison (ADR 009). Aucune direction n'exige de quitter Compose Material 3.

Méthode de contraste : WCAG 2.1, luminance relative calculée à la main sur les codes hex (arrondie à 0,1 près). Seuil AA : 4,5:1 pour le texte normal, 3:1 pour les gros textes et les éléments graphiques. **Le développeur revérifiera les paires retenues par un test JVM**, comme `ProductAccentColorTest` et `UpcomingDoneTest`.

---

## Direction A — « Compteur » (sport énergique)

**Intention.** L'appli comme un compteur de vélo : fond très sombre, un seul accent citron électrique, des chiffres condensés énormes et des champs de données séparés par des filets fins. On lit d'un coup d'œil, comme sur un écran GPS.

### Palette
| Rôle | Sombre (mode principal) | Clair |
|---|---|---|
| background | `#0A0C0F` | `#F2F3F0` |
| surface (cartes) | `#181C20` | `#FFFFFF` |
| texte | `#F5F7F5` — 15,8 sur surface, 18,0 sur fond | `#0E1113` — 18,9 sur surface, 16,8 sur fond |
| texte secondaire | `#A0A8B0` — 7,1 sur surface | `#4A5058` — 8,1 sur surface, 7,2 sur fond |
| accent (actions, chiffres phares) | `#C8F03C` citron — 14,8 sur fond, 13,0 sur surface | bouton **encre** `#14171A` avec libellé citron `#C8F03C` — 13,7 |
| texte d'accent (liens) | `#C8F03C` | `#4A6B00` — 6,2 sur surface, 5,5 sur fond |
| texte sur accent | `#0A0C0F` sur citron — 14,8 | citron sur encre — 13,7 |
| carte « prochaine séance » | `#181C20`, chiffres citron | **reste encre `#14171A`** en clair : citron 13,7, texte 16,6, secondaire `#A0A8B0` 7,5 |
| dans la cible | `#5BE38A` — 10,4 | `#1B7A3E` — 5,4 |
| sous la cible | `#FFB547` — 9,7 ; pastille `#3A2A00` : 7,9 | `#8A5A00` — 5,9 ; pastille `#FFF0D6` : 5,3 |
| au-dessus / erreur | `#FF7A6E` — 6,7 | `#C0281E` — 5,9 |

Le citron (teinte ≈ 76°) et le vert « dans la cible » (≈ 141°) sont à plus de 60° l'un de l'autre, et l'état porte toujours son mot.

### Typographie
- Chiffres : **Saira Condensed** Bold (Google Fonts, SIL OFL 1.1), à embarquer dans `res/font`. Pour les chiffres géants de la séance en cours : Saira Condensed ExtraBold.
- Texte : **Inter** (OFL 1.1), ou Roboto (police système Android) si on veut limiter le poids de l'APK.
- Étiquettes en capitales espacées (« GLUCIDES », « ENSUITE », 14 sp, interlettrage 1,2).

### Formes, ombres, icônes
- Rayon 20 dp pour les cartes, 14 dp pour les lignes de liste, boutons en pilule. Aucune ombre : la profondeur vient des surfaces plus claires et des filets fins (`#2E343A`).
- **Jauges segmentées** (barres de 11 dp séparées de 2 dp, façon voyants de compteur), avec un trait de cible.
- Icônes : Material Symbols **Sharp** (Apache 2.0), trait 2 dp, en citron pour les nutriments.

### Ce qui change sur l'accueil
La carte « compteur » occupe 45 % de l'écran : « DEMAIN 08:30 » en 48 sp citron, « dans 21 h 12 », trois champs de données (75 g/h, 600 mL/h, 500 mg/h), coches « Ravito prêt » et « Horaires prêts », puis un gros bouton citron **Démarrer**. Dessous, « ENSUITE » liste les séances suivantes en lignes compactes, avec une pastille « À composer » quand le ravito manque.

### Avantages et risques
- **+** Identité la plus forte et la plus « sport ». Les écrans de préparation et la séance en cours se ressemblent, ce qui donne une appli cohérente du début à la fin.
- **+** Chiffres très lisibles. Le fond sombre économise la batterie sur les écrans OLED.
- **−** **Lisibilité en plein soleil** : un fond sombre reflète la lumière. En préparation à midi dehors, c'est moins confortable qu'un fond clair (en séance, le noir pur à 21:1 reste validé).
- **−** Remet en cause la décision du 28/11 : **l'ambre n'est plus la couleur du ravito**, c'est le citron qui porte toutes les actions. À trancher par le porteur.
- **−** Le citron est inutilisable comme texte sur fond blanc. En clair, il faut le « bouton encre » : deux logiques à maintenir.
- **Effort** : **M**. Nouveau thème, 2 polices à embarquer, composant `SegmentedGauge`, carte d'accueil. P1 à P3 de l'ADR 009 sont nécessaires avant.

---

## Direction B — « Épuré » (appli santé moderne)

**Intention.** Une appli de santé apaisante : beaucoup de blanc, de grandes cartes très arrondies avec une ombre douce, une couleur pastel par nutriment et des anneaux de progression. On prépare sa sortie comme on consulte son sommeil.

### Palette
| Rôle | Clair (mode principal) | Sombre |
|---|---|---|
| background | `#F6F7FB` | `#12141C` |
| surface | `#FFFFFF` | `#1D2030` |
| texte | `#1C2230` — 15,9 sur surface | `#EEF0F7` — 14,0 sur surface |
| texte secondaire | `#5A6275` — 6,1 sur surface, 5,7 sur fond, 5,2 sur pastille indigo | `#A9AFC2` — 7,4 |
| primary indigo | `#4C46C8` — 7,0 sur surface, 6,5 sur fond ; texte blanc dessus : 7,0 | `#AFA9FF` — 8,7 sur fond, 7,6 sur surface ; `#1E1A5C` dessus : 7,3 |
| conteneur primary | `#ECEBFF`, indigo dessus : 5,9 | `#2E2A6B`, `#AFA9FF` dessus : 6,0 |
| glucides (texte / pastille) | `#9A4A00` / `#FFEBDD` — 5,5 | `#FFB870` / `#3B2615` — 8,4 |
| eau | `#1F5F9E` / `#E3F0FF` — 5,7 | `#8CC8FF` / `#16304A` — 7,6 |
| sodium | `#7B3A6E` / `#F4E8F6` — 6,7 | `#E3A8E6` / `#3A2140` — 7,5 |
| dans la cible | `#1E6B3A` / `#DDF3E4` — 5,6 | `#7DD99A` / `#183A25` — 7,3 |
| sous la cible | `#7A5200` / `#FBEFD6` — 6,1 | `#F2C14E` / `#3A2C00` — 8,1 |
| au-dessus | `#B3261E` / `#FCE3E0` — 5,3 | `#FFB4AB` / `#4A1A16` — 8,5 |

### Typographie
- **Manrope** (Google Fonts, OFL 1.1) pour tout : ExtraBold 800 pour les chiffres et les titres, Regular et SemiBold pour le texte. Chiffres tabulaires.
- Titres un peu plus grands que M3 (28 sp pour l'accueil), interlignage aéré.

### Formes, ombres, icônes
- Rayon 24 à 28 dp pour les cartes, 18 dp pour les tuiles, pilules partout. Ombre douce en clair (décalage 4 dp, flou 16 dp, opacité 8 %). En sombre, pas d'ombre : la surface est plus claire que le fond.
- **Anneaux** de progression (épaisseur 10 dp) pour le ravito. Au-delà de 100 %, l'anneau se referme et un arc plus foncé montre l'excédent.
- Icônes : Material Symbols **Rounded** remplies (Apache 2.0), posées dans des pastilles rondes ou carrées teintées.

### Ce qui change sur l'accueil
« Bonjour ! », puis une **bande de la semaine** (L M M J V S D, aujourd'hui en indigo, un point sous les jours qui ont une séance). Ensuite, une grande carte avec un en-tête indigo pâle (icône du sport, « Demain · 08:30 », nom), trois tuiles pastel (75 g/h, 600 mL/h, 500 mg/h), des pastilles « Ravito prêt » et « Horaires prêts », et deux boutons « Voir le plan » et **Démarrer**. Dessous, « À venir » sur une carte blanche.

### Avantages et risques
- **+** Le plus accueillant et le plus « grand public ». Le code couleur par nutriment se retrouve sur l'accueil, le résultat, le ravito et l'historique, et aide à la mémorisation.
- **+** Le fond clair est le plus lisible en plein soleil pour la préparation.
- **−** Les pastels manquent de **« punch » pour un coup d'œil à l'effort**. Les contrastes sont AA mais restent proches du seuil (5,2 à 5,9 sur les pastilles). Ne convient pas à la séance en cours, qui reste noire : le saut visuel entre préparation et effort est le plus fort des quatre directions.
- **−** Les anneaux sont moins précis qu'une barre pour lire « il manque 500 mL ». D'où les pastilles chiffrées « − 500 mL » et « + 150 mg » sous les anneaux.
- **−** Plus de couleurs à gérer : 3 teintes de nutriments plus 3 états. Il faudra éviter que l'ambre des glucides soit confondu avec « sous la cible » : c'est toujours le mot qui tranche.
- **Effort** : **M à L**. Composant anneau (Canvas), bande de la semaine (données des séances par jour, déjà connues par 022), ombres, 1 police à embarquer.

---

## Direction C — « Deux temps » (proposition du designer, **recommandée**)

**Intention.** Deux moments, deux ambiances. **Préparer au calme** : écrans clairs, vert sapin, une carte « forêt » pleine pour la prochaine séance, avec la **frise des prises** comme signature. **Agir à l'effort** : écran noir, chiffres géants, ambre pour la prochaine prise. On garde la palette validée le 28/11 et on lui donne enfin un caractère.

### Palette (celle de `principes.md`, plus deux couleurs pour la carte « forêt »)
| Rôle | Clair | Sombre |
|---|---|---|
| background / surface | `#F7F8F6` / `#FFFFFF` | `#0E1110` / `#1A1E1C` |
| texte | `#1A1D1B` — 17,0 | `#ECEFED` — 14,6 |
| texte secondaire | `#4A524E` — 8,1 | `#B5BDB8` — 8,8 |
| primary sapin | `#1F5F4A` — 7,1 sur fond ; blanc dessus : 7,5 | `#7FD6B4` — 11,0 ; `#00382A` dessus : 7,6 |
| conteneur primary | `#D6EDE3`, sapin dessus : 6,1 | `#00382A`, `#7FD6B4` dessus : 7,6 |
| **carte « forêt »** (nouveau) | fond `#1F5F4A` ; blanc 7,5 ; texte secondaire `#CFE6DC` 5,7 ; bouton secondaire `#2C7A60` avec texte blanc 5,2 ; bouton principal blanc avec texte sapin 7,5 | fond `#123F32` ; blanc 11,8 ; `#CFE6DC` 9,0 ; bouton secondaire `#1F5F4A` avec texte blanc 7,5 |
| ambre « ravito » | `#9A4A00` — 6,3 ; pastille `#FFE3C7` : 5,1 | `#FFB870` — 9,9 ; pastille `#3A2410` : 8,6 |
| repères de la frise | pastilles `#FFB870` avec icône `#2B1700` (10,1) ; repère sur la carte forêt : 4,4 (graphique ≥ 3) | idem, 6,9 sur la carte forêt sombre |
| états cible | `#1E6B3A` / `#7A5200` / `#B3261E` (6,5 / 6,9 / 6,5) | `#7DD99A` / `#F2C14E` / `#FFB4AB` (9,8 / 10,0 / 9,9) |
| séance en cours | fond `#000000`, texte `#ECEFED`, carte prochaine prise `#FFB870` avec texte `#2B1700` (10,1), « Pris » `#7FD6B4` avec texte `#00382A` (7,6) | — (toujours noir) |

L'ambre ne sert jamais de texte sur la carte forêt claire (4,4 < 4,5). Il n'y apparaît que comme pastille remplie avec un pictogramme foncé.

### Typographie
- Texte : **Roboto** (police système Android, rien à embarquer).
- Chiffres : **Roboto Flex** en largeur condensée, Bold (Google Fonts, OFL 1.1), ou à défaut **Roboto Condensed** (OFL 1.1). Une seule police à embarquer, de la même famille que le texte : rendu cohérent et risque minimal.
- Échelle : chiffre géant 84 à 88 sp (chrono, compte à rebours), chiffre clé 42 à 48 sp, titre 26 sp, corps 16 sp, légendes 14 sp. Les tailles de `principes.md` sont seulement agrandies.

### Formes, ombres, icônes
- Rayon 24 dp pour la carte forêt, 20 dp pour les cartes, 12 dp pour les tuiles d'icône et de date, boutons en pilule. Pas d'ombre : la surface blanche se détache du fond grisé, et la carte forêt est pleine.
- **Frise des prises** en miniature sur la carte d'accueil : une ligne de 0:00 à 2:30, des pastilles ambre avec le pictogramme du produit. Elle réutilise le modèle de la frise (ticket 030) ; c'est la signature de l'appli. Sur la séance en cours, la même frise montre les prises faites (vert menthe) et à venir (ambre).
- Jauges en barres pleines de 12 dp avec un trait de cible, et une pastille d'état (icône et mot) à droite du nom.
- Icônes : Material Symbols **Rounded** (Apache 2.0), plus les pictogrammes produits existants (`ProductIconBadge`). Dates des séances dans une tuile calendrier (« VEN 4 »).

### Ce qui change sur l'accueil
Titre « Prochaine séance ». La **carte forêt** occupe le haut : « VÉLO · DEMAIN 08:30 », le nom, trois chiffres clés en condensé blanc, la frise des 6 prises, « Ravito et horaires prêts », puis « Voir le plan » et **Démarrer** (bouton blanc, le plus contrasté de l'écran). Dessous, « Ensuite » : lignes avec tuile date, et pastille ambre **« Ravito à composer »** quand il manque. Cet usage de l'ambre est déjà autorisé par le porteur le 29/11.

### Avantages et risques
- **+** Répond aux deux gênes : l'accueil met la prochaine séance au premier plan, et l'appli gagne une identité (carte forêt, frise, chiffres condensés) **sans renier la palette validée**.
- **+** Le fond clair sert la préparation (lisible en plein soleil). L'écran noir sert l'effort. C'est la direction qui colle le mieux aux deux usages de `besoins.md`.
- **+** **Effort le plus faible** : P1 de l'ADR 009 pose déjà cette palette dans tout le thème. Il reste la police des chiffres, la carte d'accueil, la mini-frise (modèle existant) et les pastilles d'état.
- **−** Moins spectaculaire que A au premier regard. Le vert sapin reste une couleur calme : l'énergie vient des chiffres et de la frise, pas de la couleur.
- **−** La frise miniature n'a de sens que si le plan d'horaires existe. Sinon, il faut une ligne de remplacement (« Horaires à générer », voir les critères plus bas).
- **Effort** : **S à M**, après P1 à P3.

---

## Direction D — « Topo » (proposition du designer)

**Intention.** Un carnet de route de plein air : papier sable, encre bleu nuit, lignes de niveau en filigrane, titres condensés en capitales. Le résultat se lit comme une **étiquette nutritionnelle**. L'outdoor sans le cliché « tech ».

### Palette
| Rôle | Clair (mode principal) | Sombre |
|---|---|---|
| background | `#F5F1E8` sable | `#121820` |
| surface | `#FFFDF8` | `#1C2430` |
| texte | `#1B2433` — 15,3 sur surface, 13,8 sur fond | `#F2ECE0` — 13,2 sur surface, 15,1 sur fond |
| texte secondaire | `#55606E` — 6,3 sur surface, 5,7 sur fond | `#B3AC9F` — 6,9 |
| primary bleu nuit | `#1F3A5F` — 10,2 sur fond ; blanc dessus : 11,5 | `#9CC2EE` — 9,7 sur fond, 8,5 sur surface ; `#10243D` dessus : 8,6 |
| conteneur primary | `#E3E9F2`, bleu nuit dessus : 9,4 | `#23344D`, `#9CC2EE` dessus : 6,8 |
| ravito (turquoise lac) | `#00677F` — 6,4 sur surface, 5,8 sur fond ; pastille `#D9EEF2` : 5,4 | `#6FCFEA` — 8,8 sur surface ; pastille `#12384A` : 7,1 |
| états cible | `#1E6B3A` sur `#DDF0E0` 5,5 · `#7A5200` sur `#F6E7C8` 5,7 · `#B3261E` sur `#F8DEDA` 5,2 | `#7DD99A` · `#F2C14E` · `#FFB4AB` (≥ 8 sur leurs pastilles) |
| lignes de niveau | `#E4DAC6` — **décoratives**, contraste faible voulu, ne portent jamais d'information | `#2A3442` |

Le turquoise remplace l'ambre pour le ravito, parce qu'un ocre se confondrait avec « sous la cible » sur fond sable. La couleur de ravito validée le 28/11 change donc aussi ici.

### Typographie
- **Barlow** (texte) et **Barlow Condensed** (chiffres et titres en capitales), Google Fonts, OFL 1.1. Deux fichiers à embarquer (deux graisses chacun).
- Titres d'écran en capitales condensées (« PROCHAINE SORTIE », 34 sp), étiquettes en capitales espacées.

### Formes, ombres, icônes
- **Moins arrondi** que les autres : rayon 12 dp pour les cartes, 10 dp pour les boutons (rectangles arrondis, pas de pilules), 8 dp pour les pastilles. Pas d'ombre. Filets de 1,5 dp et cadre de 2 dp pour l'étiquette du résultat.
- Listes « carnet » : lignes séparées par des filets, sans carte.
- Carte d'accueil : lignes de niveau en fond, **profil d'intensité de la séance** (blocs issus des étapes Intervals.icu, comme la vignette 022), points turquoise aux prises.
- Icônes : Material Symbols **Outlined** (Apache 2.0).

### Ce qui change sur l'accueil
« MARDI 1 DÉC. » puis « PROCHAINE SORTIE » en grand. La carte montre les lignes de niveau, le nom, le profil de la séance avec les prises, trois chiffres clés séparés par des filets, et les boutons « Voir le plan » et **Démarrer**. Dessous, « ENSUITE » en liste de carnet (« VEN 4 », pastille turquoise « Ravito à faire »).

### Avantages et risques
- **+** Le plus original, sans rien qui rappelle une appli connue. Le fond clair et l'encre très foncée donnent des contrastes élevés, donc une bonne lecture au soleil.
- **+** L'étiquette nutritionnelle rend le résultat immédiatement compréhensible.
- **−** Le fond sable peut paraître « vintage » à certains. Le turquoise de ravito et le bleu nuit des actions sont deux bleus : leur différence repose sur la clarté et sur les mots.
- **−** Le profil de séance n'existe que pour les séances Intervals.icu avec étapes. Pour une séance saisie à la main, la carte affichera une simple ligne de temps.
- **−** Le passage du sable à l'écran noir de la séance en cours est marqué.
- **Effort** : **M**. Deux polices, dessin des lignes de niveau (vectoriel décoratif), étiquette du résultat, profil.

---

# Deuxième série : directions E à H (01/12/2026)

Le porteur a vu A à D et demande d'autres propositions, sans dire ce qui lui déplaît. La deuxième série explore donc des **territoires que A à D n'ont pas couverts**. Ce ne sont pas des variantes de palette : chaque direction change la structure des écrans (tuiles, illustrations, verre, aplats), pas seulement les couleurs. Le contenu, les valeurs d'exemple et les règles communes (section plus haut) restent les mêmes.

## Direction E — « Cockpit » (tableau de bord à tuiles)

**Intention.** L'accueil devient un tableau de bord fait de **tuiles de tailles variées**, comme l'écran d'une montre GPS qu'on configure : une grande tuile pour la prochaine séance, des tuiles moyennes pour chaque nutriment, une tuile « Semaine » avec un mini-graphique. Chaque donnée a sa place fixe, et un gros bouton rond « Démarrer » complète l'ensemble.

En quoi elle diffère de A : A est un seul grand panneau, avec un seul accent et des chiffres condensés. E est une **grille modulaire**, avec une couleur par nutriment, des graphiques (profil de séance, glucides heure par heure, semaine) et des jauges **verticales**.

### Palette
| Rôle | Sombre (mode principal) | Clair |
|---|---|---|
| background / tuile | `#0B0F14` / `#161C24` | `#EEF1F5` / `#FFFFFF` |
| texte | `#F1F4F8` — 15,5 sur tuile | `#111827` — 18,7 sur tuile |
| texte secondaire | `#9BA6B4` — 6,9 | `#4B5563` — 7,6 sur tuile, 6,7 sur fond |
| primary pervenche (actions) | `#8C9EFF` — 6,9 sur tuile ; `#0B0F14` dessus : 7,8 | `#3346C7` — 7,4 sur tuile, 6,6 sur fond ; blanc dessus : 7,4 |
| glucides / eau / sodium | `#FFB25B` 9,6 · `#4FD1E8` 9,5 · `#F08CFF` 8,1 | `#9A5200` 5,9 · `#00677F` 6,5 · `#9C2C9E` 6,4 |
| dans / sous / au-dessus (texte sur pastille) | `#6EE7A0` sur `#173A28` 8,2 · `#FFE066` sur `#3A3410` 9,6 · `#FF6B81` sur `#46182A` 5,4 | `#1E6B3A` sur `#DDF3E4` 5,6 · `#7A5200` sur `#FBEFD6` 6,1 · `#B3261E` sur `#FCE3E0` 5,3 |

La pervenche reste éloignée du bleu Garmin : elle est plus violette et plus claire.

### Typographie, formes, icônes
- **Space Grotesk** (Google Fonts, OFL 1.1) pour tout, Bold pour les chiffres (38 à 72 sp). Une seule police à embarquer.
- Tuiles avec un rayon de 20 dp, un écart de 8 dp et aucune ombre. Boutons rectangulaires arrondis à 12 ou 16 dp. **Bouton Démarrer rond de 68 dp.**
- Graphiques simples dessinés en Canvas : barres du profil de séance, glucides par heure, séances de la semaine. Jauges verticales de 40 dp de large avec un trait de cible.
- Icônes : Material Symbols Rounded (Apache 2.0), dans la couleur du nutriment.

### Ce qui change sur l'accueil
« Ton tableau de bord ». Une grande tuile « PROCHAINE SÉANCE » (nom, demain 08:30, profil d'intensité, « Ravito et horaires prêts », bouton rond Démarrer). Puis 4 tuiles moyennes : Glucides, Eau, Sodium, Semaine (3 séances, 6 h 45). Enfin la tuile « Ensuite ».

### Avantages et risques
- **+** C'est la direction la plus proche de l'**esprit Garmin Connect** aimé par le porteur, sans reprendre sa mise en page. Beaucoup d'information se lit d'un coup d'œil, et les tuiles se réutilisent dans l'historique et le résultat.
- **+** La grille est extensible : on peut ajouter plus tard une tuile (météo, objectif de la semaine) sans refaire l'écran.
- **−** Le fond sombre se lit moins bien en plein soleil pendant la préparation (même remarque que A). Le mode clair est prévu.
- **−** L'écran est dense : il faut une règle stricte pour qu'une seule tuile domine, celle de la prochaine séance.
- **−** L'orange des glucides et le jaune « sous la cible » sont proches. Le mot et l'icône d'état restent obligatoires.
- **Effort** : **M**. Composants `DashboardTile`, `MiniBarChart` et `VerticalGauge`, une police, la tuile Semaine (données déjà connues).

## Direction F — « Peloton » (clair, chaleureux, illustré)

**Intention.** Une appli chaleureuse et motivante : fond crème, corail profond, une **illustration de paysage** (soleil, collines, route, cycliste) en tête de la prochaine séance, des **cartes d'activité** qui défilent pour la semaine, et des en-têtes pleins colorés sur le résultat et le ravito. L'esprit communautaire de Strava, sans fonction sociale ni ses couleurs.

### Palette
| Rôle | Clair (mode principal) | Sombre |
|---|---|---|
| background / surface | `#FFF8F3` crème / `#FFFFFF` | `#1A1412` / `#2A211D` |
| texte | `#2A1A14` — 16,7 sur surface, 15,9 sur fond | `#FBEFE8` — 14,0 |
| texte secondaire | `#6B5248` — 7,2 / 6,8 | `#CBB5AA` — 8,1 |
| corail profond (boutons, en-têtes) | `#C2412D` ; texte blanc dessus : 5,1 | `#FF8A70` — 6,9 sur surface ; `#3A0E05` dessus : 8,1 |
| texte d'accent (liens, sur pastille) | `#9E2F1E` — 7,3 sur blanc, 6,0 sur pastille `#FFE4DC` | `#FF8A70` sur `#4A2018` : 6,0 |
| illustration | `#FF7A59`, `#C2412D`, soleil `#FFC93C`, ciel `#FFD9C7` → `#FFF1E6` (**décoratif**, ne porte aucune information) | ciel `#3B2230` → `#5A2E2A` |
| dans / sous / au-dessus | `#1E6B3A` 5,6 · `#7A5200` sur `#FFF0C9` 6,1 · `#9E1B1B` sur `#FDE2E2` 6,5 | `#7DD99A` · `#F2C14E` · `#FFB4AB` (≥ 7) |

Le corail retenu est un **brique foncé** (`#C2412D`), loin de l'orange vif et saturé de Strava. L'erreur est un rouge plus sombre (`#9E1B1B`), toujours accompagné d'une icône et d'un mot.

### Typographie, formes, icônes
- **Poppins** (Google Fonts, OFL 1.1), de Regular à Bold. Une seule police.
- Cartes rayon 24 dp avec une ombre douce, boutons en pilule, cartes d'activité de 152 × 156 dp en défilement horizontal.
- **Illustrations vectorielles maison** : une par sport (vélo, course, trail, natation…), en `VectorDrawable`. Le drapeau marque la cible sur les jauges.
- Icônes : Material Symbols Rounded (Apache 2.0).

### Ce qui change sur l'accueil
« Salut ! Ta prochaine sortie : demain. » Une grande carte avec l'illustration, la pastille « DEMAIN · 08:30 », le nom, trois statistiques, « Ravito et horaires prêts » et un bouton Démarrer pleine largeur. Dessous, « Cette semaine » : des cartes d'activité qui défilent (Course à pied, Trail…) avec leur pastille « Ravito à faire » ou « Ravito prêt ».

### Avantages et risques
- **+** La plus chaleureuse et la plus « grand public » : elle donne envie d'ouvrir l'appli. Le fond clair est très lisible en plein soleil.
- **+** Rompt nettement avec le « Material par défaut » grâce aux illustrations et aux en-têtes colorés.
- **−** **Coût des illustrations** : il en faut une par sport, cohérentes entre elles, et vérifiées pour l'originalité (ENF-12).
- **−** Le corail est proche du rouge d'erreur. La règle « mot et icône » doit être stricte.
- **−** Les cartes qui défilent horizontalement cachent une partie des séances. « Tout voir » reste indispensable.
- **Effort** : **M à L**. Une police, illustrations à produire, en-têtes colorés, cartes d'activité.

## Direction G — « Aurore » (dégradés et verre dépoli)

**Intention.** Une appli très actuelle : fond en **dégradé profond** (nuit violette vers bleu), halos de couleur, cartes en **verre translucide**, boutons en dégradé rose vers bleu, et un **chiffre géant** pour l'heure de départ. L'effet « waouh », avec beaucoup de profondeur.

### Palette
| Rôle | Sombre (mode principal) | Clair |
|---|---|---|
| fond | dégradé `#1B1446` → `#3B1560` → `#0E2A5C`, halos `#FF4FB0` et `#4F8CFF` à 25 % | dégradé `#FFE3D3` → `#E9D9FF` → `#D3E8FF`, halos pêche et lilas |
| carte en verre | blanc à 8 %, bord blanc à 18 % | blanc à 72 %, bord blanc |
| texte | `#FFFFFF` — **≥ 8,0** dans le pire cas (verre sur halo rose) | `#1E1640` — ≥ 12,8 |
| texte secondaire | `#E6E0FA` — ≥ 6,3 | `#4A4466` — ≥ 6,8 |
| texte d'accent | `#FFB8EC` — ≥ 5,1 | `#5B2BB5` — ≥ 6,4 |
| bouton dégradé | `#FF7AD9` → `#7AA8FF`, texte `#1A0F3D` : ≥ 7,5 | `#7B3FE4` → `#B8336F`, texte blanc : ≥ 5,6 |
| chiffres en dégradé (≥ 40 sp seulement) | `#FFB8EC` → `#A8C8FF` : ≥ 4,7 | `#1E1640` (pas de dégradé en clair) |
| dans / sous / au-dessus | `#7CF0B0` 5,7 · `#FFD166` 5,6 · `#FFB3BE` **4,75** | `#136B3C` 5,3 · `#7A4E00` 5,9 · `#B0213A` 5,45 |

Les contrastes sont calculés sur **le point le plus clair** sous la carte (verre posé sur un halo). C'est la direction où ils sont le plus fragiles : un halo déplacé peut faire chuter un ratio. Les halos devront être fixes et testés.

### Typographie, formes, icônes
- **Sora** (Google Fonts, OFL 1.1), Bold pour les chiffres, jusqu'à 84 sp pour l'heure de départ.
- Cartes rayon 24 à 32 dp, pilules partout, aucune ombre (la profondeur vient du verre et des halos).
- Flou d'arrière-plan : `Modifier.blur` n'existe qu'à partir d'Android 12 (API 31). Avant, ou si on ne veut pas de bibliothèque, on utilise un verre simplement translucide, sans flou, comme dans la maquette. Le vrai effet de verre dépoli demanderait une bibliothèque (par exemple Haze, Apache 2.0), à valider par l'architecte.
- Icônes : Material Symbols Rounded, blanches.

### Ce qui change sur l'accueil
« Prochaine séance ». Une carte en verre avec « DEMAIN · VÉLO », une pastille « dans 21 h 12 », l'heure **08:30 en 84 sp**, le nom, trois statistiques, « Ravito et horaires prêts » et un bouton Démarrer en dégradé. Dessous, « Ensuite » en lignes de verre.

### Avantages et risques
- **+** C'est la plus « moderne » et la plus spectaculaire. Le grand chiffre de départ rend la prochaine séance impossible à manquer.
- **−** C'est la **pire en plein soleil** : fond sombre, transparence et dégradés perdent du contraste sous les reflets.
- **−** Les contrastes dépendent de ce qui passe sous le verre. Ils sont fragiles, et une capture d'écran n'en garantit pas d'autre.
- **−** Le rendu varie selon la version d'Android (flou), et les dégradés plus le flou coûtent du GPU et un peu de batterie.
- **−** C'est une mode du moment : le style risque de vieillir vite, alors que le porteur trouve justement le look actuel daté.
- **Effort** : **L**. Fond et halos, verre (avec ou sans bibliothèque), boutons et chiffres en dégradé (`Brush`), tests de contraste sur plusieurs fonds.

## Direction H — « Affiche » (aplats francs, typographie énorme)

**Intention.** L'appli comme une **affiche de course** : grands aplats de couleur franche (bleu outremer, jaune signal, noir, blanc), **aucun arrondi**, titres et chiffres géants en capitales condensées. L'heure de départ fait 128 sp. On voit l'écran à deux mètres.

### Palette
| Rôle | Clair (mode principal) | Sombre |
|---|---|---|
| fond | papier `#FAFAF7` | `#0E0E10` |
| texte | encre `#111111` — 18,1 | `#FFFFFF` — 19,2 |
| texte secondaire | `#4D4D4D` — 8,1 | `#B8B8B8` — 9,7 |
| bloc bleu outremer | `#2337C6`, blanc dessus : 8,6, jaune dessus : 6,6 | `#3D52E0`, blanc dessus : 6,0, jaune dessus : 4,6 (**gros texte seulement**) |
| bloc jaune signal | `#FFE14D`, encre dessus : 14,5 | idem |
| liens | `#2337C6` — 8,3 | `#9DA8FF` — 8,7 |
| états (boîte pleine, texte encre) | vert `#7EE2A8` 12,0 · orange `#FFA94D` 9,9 · rouge `#FF6B6B` 6,8 | idem |
| barre de navigation | noire `#111111`, onglet actif jaune avec icône encre, libellés `#C8C8C8` 11,3 | noire `#000000` |

Le jaune signal n'est pas le jaune-vert fluo des marques de course à pied : c'est un jaune franc, associé à l'outremer. Ce couple n'appartient à aucune des inspirations.

### Typographie, formes, icônes
- **Anton** (titres et chiffres, Google Fonts, OFL 1.1) et **Archivo** (texte, OFL 1.1). Deux polices à embarquer.
- **Angles droits partout** (rayon 0), filets épais de 2 à 3 dp, bandes pleine largeur. Boutons = bandes jaunes de 60 à 68 dp de haut.
- Jauges : barre noire dans un cadre, trait et triangle bleus pour la cible, état dans une boîte de couleur pleine avec un mot en capitales (« DANS LA CIBLE », « MANQUE 500 ML », « TROP : +150 MG »).
- Icônes : Material Symbols Sharp (Apache 2.0), traits épais.

### Ce qui change sur l'accueil
« MAR 1 DÉC ». Un bloc bleu pleine largeur : « DEMAIN » en jaune, **08:30 en 128 sp**, « SORTIE LONGUE DES COLS ». Sous le bloc, une bande jaune « DÉMARRER ▶ » de 64 dp. Puis trois chiffres géants séparés par des filets, une bande noire « RAVITO ET HORAIRES PRÊTS », et la liste « ENSUITE ».

### Avantages et risques
- **+** C'est la **meilleure lisibilité d'un coup d'œil et en plein soleil**, avec des contrastes très élevés (≥ 6,0 partout pour le texte normal). Les cibles sont énormes, idéales avec des gants.
- **+** L'identité est la plus mémorable, à l'opposé du « Material par défaut ».
- **−** Le style est clivant : on l'aime ou on le trouve agressif. Les capitales partout se lisent moins bien dans les textes longs (« À savoir » reste en casse normale).
- **−** Les capitales doivent être appliquées à l'affichage (`uppercase()`), et non écrites en dur dans `strings.xml`. Les tests d'interface qui cherchent un texte devront chercher sa version en capitales (R5), ou on gardera la casse normale dans les zones testées.
- **−** L'orange « sous la cible » sert aussi pour « À composer » : à séparer dans les spécifications détaillées.
- **Effort** : **M**. Deux polices, formes à angle droit (simples), bandes pleine largeur, gestion des capitales.

---

# Mélange A + B (01/12/2026)

**Retour du porteur sur les 8 directions** : « j'adore les couleurs de A et le design de B ». On reprend donc :
- **les couleurs de A « Compteur »** : fond sombre, accent citron électrique, chiffres condensés très lisibles ;
- **la structure de B « Épuré »** : accueil « Bonjour ! » avec la bande de la semaine, grande carte très arrondie pour la prochaine séance, tuiles douces par nutriment, pastilles « Ravito prêt » et « Horaires prêts », boutons « Voir le plan » et « Démarrer », anneaux au ravito, résultat en trois grandes cartes par nutriment.

Deux variantes sont proposées. Chacune montre l'accueil, le résultat et le ravito en sombre, l'accueil en clair et la séance en cours. Mode sombre par défaut ; le mode clair suit le réglage du téléphone, comme aujourd'hui.

| Variante | Fichier | En une phrase |
|---|---|---|
| **AB1 « Citron nuit »** (fidèle) | `024-direction-ab1-citron-nuit.svg` | Le citron est le seul accent. Les nutriments sont en teintes sombres discrètes (olive, pétrole, prune) et l'en-tête de la carte est olive foncé. Les anneaux prennent la couleur de l'état. |
| **AB2 « Citron vif »** (interprétation) | `024-direction-ab2-citron-vif.svg` | L'en-tête de la prochaine séance est en citron plein. Chaque nutriment a une couleur vive (glucides citron, eau cyan, sodium magenta) et les anneaux prennent la couleur du nutriment. L'état est porté par une pastille sous l'anneau, et un repère blanc marque la cible. |

## Décisions de couleur (valables pour AB1 et AB2)
- **Citron `#C8F03C` = les actions** : Démarrer, Enregistrer, +, onglet actif, liens. En AB2 il sert aussi pour les glucides (le carburant).
- **Ravito et prochaine prise = ambre**, comme décidé le 28/11 : `#FFB870` en sombre, `#9A4A00` en clair. Raisons :
  1. la séance en cours validée (carte ambre « Prochaine prise dans ») reste inchangée ;
  2. le citron est déjà pris par les actions : si le ravito était citron aussi, « Composer le ravito » ressemblerait à « Démarrer » ;
  3. l'ambre et le citron sont bien distincts (teintes d'environ 30° et 76°).

  Cela règle le point de A, qui faisait du citron la couleur du ravito.
- **« À composer » ≠ « sous la cible »** :
  - « À composer » est une invitation au ravito : pastille **ambre** avec l'icône « carré + » (`#FFB870` sur `#3A2410` en sombre, `#9A4A00` sur `#FFE3C7` en clair). Elle n'apparaît que dans les listes de séances.
  - « Sous la cible » est un état de jauge : pastille **jaune** avec la flèche vers le bas (`#FFE066` sur `#3A3410` en sombre, `#6B5A00` sur `#FFF4B8` en clair). Elle n'apparaît que sur le ravito et la séance en cours.
  - Les deux se distinguent par la teinte (environ 30° contre 50°), par l'icône, par le mot et par l'écran où elles apparaissent.
- **Dans la cible** = vert `#5BE38A` en sombre et `#1E6B3A` en clair (environ 140°, loin du citron à 76°). **Au-dessus** = corail `#FF7A6E` en sombre et `#B3261E` en clair. Chaque état est toujours doublé d'une icône et d'un mot.
- **Mode clair** : le citron sur blanc ne passe pas (**1,3:1**). En clair, on utilise donc :
  - pour les actions, un bouton **encre `#14171A` avec un libellé citron** (13,7:1) ;
  - pour les liens et le texte d'accent, un **vert olive `#4A6B00`** (6,2:1 sur blanc) ;
  - pour l'en-tête de la carte, **olive pâle `#EEF7CF`** en AB1, ou **encre** avec un texte citron en AB2.

## Palette et contrastes

**Commun AB1 / AB2, sombre** : fond `#0A0C0F`, surface `#181C20`, surface 2 `#1E2329`.
- texte `#F5F7F5` : 15,8 sur surface, 14,6 sur surface 2 ;
- texte secondaire `#A0A8B0` : 7,1 et 6,6 ;
- citron `#C8F03C` : 13,0 et 12,0 ; encre `#0A0C0F` sur citron : 14,8 ;
- ambre sur surface : 10,1.

**Commun AB1 / AB2, clair** : fond `#F4F5F0`, surface `#FFFFFF`, surface 2 `#F1F2EE`.
- texte `#0E1113` : 18,9 sur surface, 17,3 sur fond ;
- texte secondaire `#4A5058` : 8,1, 7,4 et 7,2 ;
- encre `#14171A` avec citron : 13,7 ;
- olive `#4A6B00` : 6,2 sur surface, 5,6 sur fond.

| Élément | AB1 sombre | AB1 clair | AB2 sombre | AB2 clair |
|---|---|---|---|---|
| En-tête de la carte « prochaine séance » | `#2A3311`, titre citron 10,1, secondaire 5,5 | `#EEF7CF`, titre `#3D5800` 7,3, secondaire 7,3 | **citron plein**, texte encre 14,8, secondaire `#2A3311` 10,1 | **encre `#14171A`**, « Demain » citron 13,7, titre 16,6, secondaire `#A0A8B0` 7,5 |
| Glucides (libellé / tuile) | `#E3F59A` sur `#262A12` : 12,5 | `#4A6B00` sur `#F1F6DA` : 5,6 | `#C8F03C` sur `#1E2329` : 12,0 | `#4A6B00` sur `#F1F2EE` : 5,5 |
| Eau | `#9FE3EE` sur `#12262A` : 11,0 | `#00677F` sur `#E2F3F5` : 5,7 | `#4FD1E8` : 8,7 | `#00677F` : 5,8 |
| Sodium | `#E2B8F0` sur `#241A2A` : 9,8 | `#7B3A6E` sur `#F4E8F6` : 6,7 | `#F08CFF` : 7,5 | `#9C2C9E` : 5,7 |
| Pictogramme sur pastille du nutriment | — | — | encre sur citron 14,8, sur cyan 10,7, sur magenta 9,2 | blanc sur olive 6,2, sur pétrole 6,5, sur magenta 6,4 |
| Couleur des anneaux | **état** (vert, jaune, corail) | — | **nutriment**, plus un repère blanc pour la cible | — |

| États (texte sur pastille) | Sombre | Clair |
|---|---|---|
| Dans la cible | `#5BE38A` sur `#173A28` : 7,7 | `#1E6B3A` sur `#DDF3E4` : 5,6 |
| Sous la cible | `#FFE066` sur `#3A3410` : 9,6 | `#6B5A00` sur `#FFF4B8` : 6,1 |
| Au-dessus | `#FF7A6E` sur `#46182A` : 5,8 | `#B3261E` sur `#FCE3E0` : 5,3 |
| Ravito / À composer | `#FFB870` sur `#3A2410` : 8,6 | `#9A4A00` sur `#FFE3C7` : 5,1 |

**Séance en cours** (AB1 et AB2), toujours sur noir `#000000` :
- texte `#F5F7F5` : 19,4 ; chronomètre blanc en AB1, citron en AB2 (16,0) ;
- carte « Prochaine prise » ambre `#FFB870` avec le texte `#2B1700` : 10,1 ;
- bouton **Pris citron** avec le texte encre : 14,8 ; « En retard » en jaune `#FFE066` avec flèche : 16,1.

Pire contraste de texte normal : **5,1** (ambre sur sa pastille en clair). Tout le reste est ≥ 5,3.

## Typographie (licences)
- Texte : **Manrope** (Google Fonts, SIL OFL 1.1), Regular, SemiBold et ExtraBold. Elle vient de B.
- Chiffres : **Saira Condensed** Bold (Google Fonts, SIL OFL 1.1), chiffres tabulaires. Elle vient de A.
- Les deux polices sont à embarquer dans `res/font`. Les replis sont Roboto et Roboto Condensed.
- Échelle :
  - chiffre géant 88 à 92 sp (chrono, compte à rebours) ;
  - chiffre clé 46 sp (résultat) et 32 à 34 sp (tuiles) ;
  - titre 28 sp (« Bonjour ! ») et 24 sp ;
  - corps 16 sp ;
  - légendes 14 sp minimum ; seuls les libellés de la barre de navigation sont à 12 sp (norme M3).

## Formes et composants maison (pour P3 de l'ADR 009)
- Rayons : carte 24 à 28 dp, tuile 18 dp, pilule pour les boutons et les pastilles. Pas d'ombre en sombre. Ombre douce en clair (4 dp, flou 16 dp, opacité 8 %).
- `WeekStrip` : 7 jours de 40 × 60 dp. Aujourd'hui est en citron (encre en clair), un point marque les jours qui ont une séance. La bande est **seulement informative**, les jours ne sont pas cliquables : 7 jours dans 320 dp ne laissent pas 48 dp de large par jour. Pour voir les séances, on passe par « Tout voir ». Si on rend un jour cliquable plus tard, il faudra une bande qui défile.
- `NextSessionCard` : en-tête de 96 dp (pastille du sport, jour et heure, nom, sport, durée et source), 3 `NutrientTile`, 2 `StatusPill`, puis les boutons « Voir le plan » (tonal en AB1, contour en AB2) et « Démarrer » (citron, 52 dp).
- `NutrientTile` (96 × 88 dp) et `NutrientResultCard` (328 × 104 dp), paramétrés par le nutriment et non par une couleur (règle R2).
- `ProgressRing` : rayon 38, trait de 10 dp, arc plus clair au-delà de 100 %. En AB2, avec un repère de cible. Toujours accompagné de son `StatusChip` (icône et mot, ou écart chiffré « − 500 mL » ou « + 150 mg »).
- `Stepper` en pilule de 136 × 48 dp (−, quantité, + citron).
- `StatusPill`, `PrimaryButton` (citron, ou encre en clair), `TonalButton`, `OutlineButton`. Barre de navigation avec un indicateur citron.
- Icônes : Material Symbols Rounded (Apache 2.0), plus les pictogrammes produits existants. Nouvelle icône « carré + » pour « À composer ».

## AB1 ou AB2 ?
| | AB1 « Citron nuit » | AB2 « Citron vif » |
|---|---|---|
| Fidélité à « les couleurs de A » | **forte** (un seul accent) | moyenne (cyan et magenta en plus) |
| Repérer un nutriment d'un coup d'œil | par le mot et une teinte discrète | **par une couleur vive** (citron, cyan, magenta) |
| Prochaine séance | carte sombre avec en-tête olive | **en-tête citron plein, très visible** |
| Risque | un peu sage | le citron sert à la fois aux actions et aux glucides ; plus de couleurs à tenir |
| Effort | M | M (identique, seules les valeurs changent) |

**Recommandation du designer** : partir d'**AB1**, qui reste la plus fidèle au retour du porteur, et lui ajouter **l'en-tête citron plein d'AB2** pour la prochaine séance, qui répond directement à la gêne « l'accueil ne met pas assez en avant la prochaine séance ». Si le porteur préfère reconnaître les nutriments par leur couleur, AB2 complète est tout à fait viable.

---

## Icône d'appli (en attendant le nom, D4)
Le nom n'est pas tranché, donc chaque proposition est **sans lettre ni mot**. Chaque icône apparaît en haut à droite de son SVG.

| Direction | Proposition |
|---|---|
| A | Carré encre, arc de compteur citron (3/4 de cercle), goutte blanche au centre. |
| B | Fond indigo pâle, disque indigo, goutte blanche, petit point pêche. |
| C | Fond sapin, goutte ambre, frise de trois points blancs sur une ligne menthe. |
| D | Fond sable, trois lignes de niveau, goutte bleu nuit, point turquoise. |
| E | Fond nuit, quatre tuiles (orange, cyan, rose, et une tuile ronde pervenche avec un triangle « démarrer »). |
| F | Fond corail, colline corail clair, soleil jaune, goutte blanche. |
| G | Fond en dégradé nuit avec halos rose et bleu, goutte en dégradé rose vers bleu. |
| H | Carré outremer, bande jaune en bas, goutte blanche, trait noir (aplats, angles droits). |
| AB1 | Fond nuit, disque citron, goutte encre, point ambre (le ravito). |
| AB2 | Fond citron, disque encre, goutte citron, deux points cyan et magenta (eau, sodium). |

À faire une fois D4 tranché : vérifier l'icône adaptative Android (avant-plan dans la zone sûre de 66 dp, version monochrome pour Android 13 et plus), puis faire la revue d'originalité (ENF-12) avant publication. La goutte est un symbole courant : on vérifiera qu'aucune marque proche du domaine sportif n'utilise une composition voisine.

---

## Tableau comparatif

Notation de ★ (faible) à ★★★ (fort). Pour l'effort, S < M < L, toujours après la préparation P1 à P3 de l'ADR 009.

| Critère | A Compteur | B Épuré | C Deux temps | D Topo | E Cockpit | F Peloton | G Aurore | H Affiche |
|---|---|---|---|---|---|---|---|---|
| Rompt avec « daté, sans identité » | ★★★ | ★★ | ★★ | ★★★ | ★★★ | ★★★ | ★★★ | ★★★ |
| Prochaine séance mise en avant | ★★★ | ★★★ | ★★★ | ★★★ | ★★★ | ★★★ | ★★★ | ★★★ (128 sp) |
| Esprit des inspirations aimées | Garmin (compteur) | — | — | — | **Garmin** (tuiles, données) | **Strava** (chaleur, cartes d'activité) | — | affiche sportive |
| Lecture d'un coup d'œil | ★★★ | ★★ | ★★★ | ★★ | ★★★ | ★★ | ★★ | ★★★ |
| Préparation en plein soleil | ★ | ★★★ | ★★★ | ★★★ | ★ (sombre) / ★★★ (clair) | ★★★ | ★ | ★★★ |
| Pire contraste de texte normal | 5,3 | 5,2 | 5,1 | 5,2 | 5,3 | 5,1 | **4,75** (fragile) | 6,0 |
| Garde la palette du 28/11 | non | partiel | **oui** | non | non | non | non | non |
| Polices à embarquer | 2 | 1 | 1 (ou 0) | 2 | 1 | 1 | 1 | 2 |
| Éléments spéciaux à produire | jauges segmentées | anneaux, ombres | frise mini | lignes de niveau, profil | tuiles, mini-graphiques | **illustrations par sport** | **verre, halos, dégradés** | capitales, aplats |
| Effort | M | M à L | **S à M** | M | M | M à L | **L** | M |
| Risque que le style vieillisse vite | moyen | moyen | faible | faible | faible | moyen | **fort** | moyen |
| Risque de ressemblance (Strava, Garmin, Bike Fuel) | faible | faible | faible | très faible | faible (pas leur bleu ni leur grille) | faible à moyen (corail, à surveiller) | faible | faible |

## Ma recommandation (mise à jour après la 2e série) : **E « Cockpit »**, avec l'accueil clair possible
1. **E correspond à ce que le porteur aime** : l'esprit tableau de bord de Garmin Connect, avec des données, des graphiques et des tuiles. Il ne reprend pourtant ni la grille, ni les couleurs, ni les composants de Garmin.
2. **Elle traite les deux gênes.** L'identité est forte (grille de tuiles, couleur par nutriment, bouton rond Démarrer). La tuile de la prochaine séance domine l'accueil.
3. **Elle reste raisonnable à construire (M).** Les tuiles sont un composant simple, réutilisable dans l'historique et le résultat. Les mini-graphiques sont du Canvas élémentaire. Il n'y a qu'une police à embarquer.
4. **Elle s'accorde avec la séance en cours (noire)** en mode sombre, et son mode clair existe pour préparer au soleil.

**Alternatives** :
- **F « Peloton »**, si le porteur préfère la chaleur et l'énergie « Strava » : fond clair très lisible, mais il faut produire des illustrations.
- **H « Affiche »**, s'il veut la lisibilité maximale et un style très marqué.
- **C « Deux temps »** reste l'option la moins chère et la plus fidèle aux décisions du 28/11.
- Je **déconseille G** pour une appli d'effort en extérieur : contrastes fragiles, lecture au soleil difficile, coût élevé, style vite démodé.

**Pour converger plus vite** : le plus utile serait que le porteur nomme ses **deux préférées parmi A à H**, avec pour chacune une chose qu'il aime et une chose qu'il n'aime pas. On peut ensuite combiner des éléments, par exemple les tuiles de E avec l'heure géante de H, ou les illustrations de F sur la carte de E.

---

## Écrans modifiés : problème, proposition, critères (valables quelle que soit la direction)

Les critères ci-dessous sont **testables par le développeur et la QA**. Ils seront précisés (tailles, couleurs exactes) pour la direction choisie, dans `024-<direction>-specs.md` après validation.

### Accueil
- **Problème constaté** (captures 031 et 047) : toutes les séances ont le même poids visuel. La prochaine n'est pas distinguée, et chaque carte empile 4 boutons de même niveau. Le titre « Bienvenue ! Prépare ta prochaine séance. » occupe de la place sans informer.
- **Proposition** : une carte « prochaine séance » en tête, puis une liste « Ensuite » compacte. Les actions secondaires (modifier, supprimer) passent sur l'écran de détail ou dans un menu de la ligne.
- **Justification** : une seule information principale par écran (principes, règle 1). C'est la gêne n° 2 du porteur.
- **Critères d'acceptation** :
  - [ ] La carte de tête affiche **la séance prévue la plus proche dans le temps** (enregistrée ou Intervals.icu, 7 jours). Une séance **en cours ou en pause** la remplace et ouvre l'écran 015.
  - [ ] La carte affiche le sport (icône et mot), le jour relatif (« Aujourd'hui », « Demain », sinon « ven. 4 déc. »), l'heure, la durée et le nom.
  - [ ] Séance déjà calculée : les trois besoins par heure (g/h, mL/h, mg/h). Séance Intervals.icu non calculée : **aucun chiffre** (CA2 du ticket 022), à la place un bouton « Calculer mes besoins ».
  - [ ] L'état du ravito et des horaires est affiché par une icône et un mot (« Ravito prêt », « Ravito à composer », « Horaires prêts », « Horaires à générer »).
  - [ ] Bouton principal : **Démarrer** si un plan de ravito existe, sinon **Composer le ravito** (ambre). Hauteur ≥ 48 dp, `contentDescription` explicite.
  - [ ] La liste « Ensuite » montre au plus 3 séances, puis « Tout voir ». Chaque ligne entière est cliquable (≥ 64 dp de haut).
  - [ ] « Nouvelle séance » reste accessible depuis l'accueil (bouton « + » de 48 dp, `contentDescription` « Nouvelle séance »).
  - [ ] États : aucune séance → message « Aucune séance prévue ces 7 prochains jours. » et bouton « Nouvelle séance ». Chargement → squelette de la carte. Hors ligne → bandeau non bloquant (textes de 022 inchangés).
  - [ ] Police à 200 % : rien n'est tronqué sur un nombre, la carte passe sur plusieurs lignes.

### Résultat
- **Problème constaté** (capture qa-010) : trois cartes grises identiques, sans icône, et les avertissements au même niveau que l'information.
- **Proposition** : trois chiffres clés identifiés par une icône et un mot, en chiffres condensés de 40 à 48 sp, avec le total à côté. Ensuite, dans cet ordre : sécurité (s'il y en a), « À savoir », puis « Après l'effort et hypothèses » repliés.
- **Critères d'acceptation** :
  - [ ] Glucides, eau et sodium affichent chacun : icône, libellé, valeur par heure (style « chiffre clé ») et total.
  - [ ] Un avertissement de sécurité éventuel apparaît **avant** « À savoir », avec une icône d'alerte et le mot « Attention ».
  - [ ] « Après l'effort et hypothèses » est replié par défaut et se déplie d'un appui (cible ≥ 48 dp).
  - [ ] Le bouton principal (« Enregistrer la séance ») est visible sans défiler sur un écran de 360 × 780 dp à 100 % de police.

### Ravito (jauges)
- **Problème constaté** (capture 013) : la jauge « au-dessus » est rouge pleine sans repère de cible, « sous la cible » est en prune peu lisible en sombre (constat QA 013), et l'état est un texte discret sous la barre.
- **Proposition** : jauge avec un **trait de cible**, une pastille d'état (icône et mot) alignée avec le nom, et la valeur réalisée / cible en chiffres condensés.
- **Critères d'acceptation** :
  - [ ] Chaque jauge montre : nom, « réalisé / cible » avec l'unité, une barre et un trait de cible, et une pastille d'état avec icône (coche, flèche bas, flèche haut) et mot.
  - [ ] Au-delà de 100 %, la barre continue après le trait de cible (échelle jusqu'à 130 %) au lieu de saturer.
  - [ ] Les trois couleurs d'état sont distinctes en clair et en sombre, et chaque texte d'état atteint ≥ 4,5:1 sur sa pastille (test JVM).
  - [ ] Les boutons − et + des produits font ≥ 48 × 48 dp et sont espacés d'au moins 8 dp.

### Séance en cours
- Inchangée dans son principe (fond noir, Pris et Sauté de 72 dp, Terminer par appui long). Seules la police des chiffres et, en C, la frise de progression changent. Critères repris du ticket 015 ; rien de nouveau à tester hors captures.

## Suite proposée
1. Le porteur choisit une direction, éventuellement avec des emprunts.
2. Le designer rédige `024-<direction>-specs.md` : jetons exacts (couleurs, typographie, formes, dimensions), composants maison (carte de tête, chiffre clé, jauge, pastille d'état, frise miniature), et maquettes des autres écrans (Horaires, Produits, Historique, Réglages, Nouvelle séance, états vides).
3. L'architecte et le développeur réalisent P1 à P3 de l'ADR 009, puis appliquent les jetons. Les captures avant/après (`docs/captures/024-*.png`) sont validées par le porteur.
4. Textes nouveaux à créer dans `strings.xml` (tutoiement) : « Prochaine séance », « Ensuite », « Tout voir », « Démarrer », « Voir le plan », « Ravito prêt », « Horaires prêts », « Ravito à composer », « Horaires à générer », « Calculer mes besoins », « Après l'effort et hypothèses ». Les tests d'interface qui cherchent les anciens libellés de l'accueil seront à mettre à jour (R5).

## Troisième série — J, K, L, M (01/12/2026, soir)

Après AB1 et AB2, le porteur a demandé « d'autres exemples ». Quatre designers ont travaillé chacun sur un territoire (brief : `024-serie3-brief.md`). Les quatre maquettes gardent les couleurs de A et la douceur de B, et montrent cinq écrans : accueil, résultat, ravito, accueil dans l'autre mode, séance en cours. Leurs polices sont chargées par `@import` : le rendu fidèle est le PNG de `rendus/`.

| Direction | Maquette et rendu | Idée | Fiche |
|---|---|---|---|
| J « Expressif » | `024-direction-j-expressif.svg`, `rendus/024-j-expressif.png` | Material 3 Expressive poussé : titre en phrase (« Demain à 08:30, tu roules 2 h 30. »), une forme par nutriment (fleur, arche, gemme), paires de boutons géantes, barre flottante, progression ondulée. | à écrire si la direction est retenue |
| K « Cadran » | `024-direction-k-cadran.svg`, `rendus/024-k-cadran.png` | Un arc de 210° gradué porte la prochaine séance (départ au centre, prises en graduations ambre), se remplit pendant la séance et devient « cadran d'équilibre » au ravito. | `024-direction-k-cadran.md` |
| L « Immersif » | `024-direction-l-immersif.svg`, `rendus/024-l-immersif.png` | La prochaine séance prend tout l'écran : heure de départ géante, profil d'intensité en ligne lumineuse, prises en points ambre. Le reste vit dans une feuille qui se tire ; navigation en pilule flottante. | à écrire si la direction est retenue |
| M « Plein jour » | `024-direction-m-plein-jour.svg`, `rendus/024-m-plein-jour.png` | Clair d'abord : un bloc encre à chiffres citron porte la prochaine séance, le résultat et le ravito (jauges « niveau à bulle »), puis devient tout l'écran pendant l'effort. | `024-direction-m-plein-jour.md` |

Points à régler dans les spécifications de la direction retenue :
- **Nombre de prises** : l'accueil annonce 6 prises et la frise de la séance en cours en montre 7 (3 faites, 1 en cours, 3 à venir). L'écart vient du brief ; à harmoniser.
- **J et L** : les designers ont été interrompus avant d'écrire leur fiche. Sur J, le chef de projet a corrigé à l'écran 5 la largeur du chrono et le chevauchement du compte à rebours avec deux pictogrammes.
- **L** : prévoir le repli du héros pour une séance sans profil d'intensité (saisie à la main).
- **K** : échelles des jauges du résultat et libellés reformulés (« OK », « Pas assez », « Trop ») à valider par le PO ; repli à prévoir pour la police à 200 %.
- **Outil de rendu** : `scripts/render-maquettes.sh` produit la vue d'ensemble et un zoom par écran dans `rendus/`.
