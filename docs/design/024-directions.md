# Ticket 024 — Directions visuelles proposées

> designer-ux, 01/12/2026. **À choisir par le porteur avant tout code.** Aucune ligne de Kotlin n'est écrite à ce stade.
> Base : `principes.md` (règles d'effort, tutoiement, cibles, « couleur jamais seule »), ADR 009 (R1 à R5, préparation P1 à P3), captures actuelles `docs/captures/031-*`, `047-*`, `013-*`, `qa-010-*`, `015-*`.

## Ce que le porteur a demandé (01/12/2026)
- Voir une direction **« Sport énergique »** (fond sombre, accent vif, gros chiffres, look compteur ou montre GPS), une direction **« Épuré clair »** (blanc, cartes arrondies, couleurs douces, look appli santé), et 1 ou 2 propositions du designer.
- Ce qui gêne aujourd'hui : un look **daté, « Material par défaut », sans identité**, et un **accueil qui ne met pas assez en avant la prochaine séance**.
- Inspirations aimées : Strava et Garmin Connect, **dans l'esprit seulement**. Aucune reprise de leurs couleurs exactes (l'orange vif de l'un, le bleu de l'autre ne sont utilisés dans aucune direction), de leurs logos ou de leurs mises en page. Rien de Bike Fuel (ENF-12).

## Les maquettes

| Direction | Fichier | Écrans montrés |
|---|---|---|
| A « Compteur » (sport énergique) | `024-direction-a-compteur.svg` | Accueil, Résultat, Ravito (sombre) + Accueil (clair) |
| B « Épuré » (appli santé) | `024-direction-b-epure.svg` | Accueil, Résultat, Ravito (clair) + Accueil (sombre) |
| C « Deux temps » (designer, **recommandée**) | `024-direction-c-deux-temps.svg` | Accueil, Résultat, Ravito (clair) + Accueil (sombre) + Séance en cours |
| D « Topo » (designer) | `024-direction-d-topo.svg` | Accueil, Résultat, Ravito (clair) + Accueil (sombre) |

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

## Icône d'appli (en attendant le nom, D4)
Le nom n'est pas tranché, donc chaque proposition est **sans lettre ni mot**. Chaque icône apparaît en haut à droite de son SVG.

| Direction | Proposition |
|---|---|
| A | Carré encre, arc de compteur citron (3/4 de cercle), goutte blanche au centre. |
| B | Fond indigo pâle, disque indigo, goutte blanche, petit point pêche. |
| C | Fond sapin, goutte ambre, frise de trois points blancs sur une ligne menthe. |
| D | Fond sable, trois lignes de niveau, goutte bleu nuit, point turquoise. |

À faire une fois D4 tranché : vérifier l'icône adaptative Android (avant-plan dans la zone sûre de 66 dp, version monochrome pour Android 13 et plus), puis faire la revue d'originalité (ENF-12) avant publication. La goutte est un symbole courant : on vérifiera qu'aucune marque proche du domaine sportif n'utilise une composition voisine.

---

## Tableau comparatif

| Critère | A Compteur | B Épuré | C Deux temps | D Topo |
|---|---|---|---|---|
| Répond à « look daté, sans identité » | ★★★ | ★★ | ★★ à ★★★ | ★★★ |
| Prochaine séance mise en avant | ★★★ | ★★★ | ★★★ (+ frise) | ★★★ (+ profil) |
| Lecture d'un coup d'œil (gros chiffres) | ★★★ | ★★ | ★★★ | ★★ à ★★★ |
| Préparation en plein soleil | ★ (fond sombre) | ★★★ | ★★★ | ★★★ |
| Cohérence préparation ↔ séance en cours (noire) | ★★★ | ★ | ★★ | ★ à ★★ |
| Respect de la palette validée le 28/11 | Non (ravito citron) | Partiel (ambre = glucides) | **Oui** | Non (ravito turquoise) |
| Marge de contraste (pire paire de texte) | 5,3 | 5,2 | 5,1 | 5,2 |
| Polices à embarquer | 2 | 1 | 1 (ou 0) | 2 |
| Effort de développement (après P1 à P3) | M | M à L | **S à M** | M |
| Risque de ressemblance (Strava, Garmin, Bike Fuel) | faible (le citron n'est pas leur couleur) | faible | faible | très faible |

## Ma recommandation : **C « Deux temps »**, en lui empruntant un peu de A
1. C traite les deux gênes du porteur. L'accueil donne la vedette à la prochaine séance, et l'appli gagne une identité qui lui est propre : carte forêt, frise des prises, chiffres condensés.
2. C respecte les usages réels. On prépare au calme, souvent dehors ou en pleine lumière : il faut un fond clair. On agit à l'effort : écran noir et chiffres géants, déjà validés.
3. C garde les décisions du 28/11 (vert sapin, ambre réservé au ravito). C'est la direction la moins chère et la moins risquée, puisque P1 de l'ADR 009 pose déjà sa palette.
4. **Emprunts possibles à A**, si le porteur veut plus d'énergie : les étiquettes en capitales espacées, les champs de données séparés par des filets sur le résultat, et les jauges segmentées en séance en cours seulement. Ils se combinent avec C sans changer la palette.

Si le porteur préfère clairement une ambiance sombre et « sport » partout, **A** est la meilleure alternative. Il faudra alors décider à nouveau de la couleur du ravito.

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
