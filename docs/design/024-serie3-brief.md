# Ticket 024 — brief de la 3e série de maquettes (01/12/2026)

Rédigé par le chef de projet pour les quatre designers de la 3e série. À lire en entier avant de dessiner.

## Où on en est
- Le porteur veut **moderniser toute l'appli** (ticket 024). Ce qui le gêne : un look daté (« Material par défaut », sans identité) et un accueil qui ne met pas assez en avant la prochaine séance. Il aime l'esprit de Strava et de Garmin Connect.
- Il a déjà vu dix maquettes : A à D, E à H, puis AB1 et AB2 (rendus dans `docs/design/rendus/`, détail dans `024-directions.md`).
- Son retour : **« j'adore les couleurs de A et le design de B »**.
  - A « Compteur » : fond très sombre, accent citron électrique, gros chiffres condensés.
  - B « Épuré » : grandes cartes très arrondies, tuiles douces par nutriment, pastilles, boutons en pilule, bande de la semaine, « Bonjour ! », anneaux de progression.
  - AB1 et AB2 : le mélange littéral, c'est-à-dire la structure de B recolorée avec la palette de A.
- Après AB1 et AB2, il demande **« d'autres exemples »**. Ce sont des illustrations de thème, pas l'appli finale.

## Ce qu'on attend de chaque proposition
- **Garder l'ADN qu'il aime** : les couleurs de A (noir charbon, citron électrique, chiffres très lisibles) et la douceur de B (arrondis généreux, pastilles, ton amical).
- **Apporter une vraie idée neuve** de mise en page et de hiérarchie. Une recoloration d'AB1 ne sert à rien.
- **Mettre la prochaine séance au premier plan** sur l'accueil.
- **Avoir l'air d'une vraie appli soignée de 2026**, pas d'un fil de fer : grille de 8 dp, marges régulières, un élément dominant par écran, profondeur (surfaces tonales, dégradés, ombres douces en clair), pictogrammes dessinés proprement avec la même épaisseur de trait, chiffres alignés, unités plus petites que les chiffres.

## Les quatre territoires (un par designer)
| Lettre | Fichiers `docs/design/024-direction-…` | Territoire |
|---|---|---|
| J | `j-expressif.svg` et `.md` | **Material 3 Expressive poussé.** Le langage Android le plus récent : contrastes de formes (pilules, squircles, formes festonnées, coins asymétriques), très grands boutons et groupes de boutons, typographie emphatique, surfaces tonales, barre flottante, progression ondulée. Vérifie par une recherche web ce que Compose Material 3 propose vraiment (composants, versions, stable ou non) et note-le. Atout attendu : la piste la plus « Android 2026 » et la moins chère à coder. |
| K | `k-cadran.svg` et `.md` | **La donnée comme héros.** Sur l'accueil, un grand cadran ou un arc (pas une simple carte) porte la prochaine séance : départ ou compte à rebours au centre, durée sur l'arc, prises du ravito posées comme des graduations. Au résultat et au ravito, des jauges en arc d'instrument de bord, adoucies (bouts ronds, traits épais). C'est l'esprit « compteur » de A avec les rondeurs de B. Ne refais ni les anneaux de B et d'AB, ni trois anneaux concentriques. |
| L | `l-immersif.svg` et `.md` | **Héros plein écran et feuille.** L'accueil est presque tout entier la prochaine séance : départ en très grand (« Demain 08:30 » ou « dans 21 h 12 »), fond travaillé (dégradé sombre, halo citron, ou motif lié à la séance comme son profil d'intensité), les trois besoins, « Démarrer ». Le reste (« À venir », semaine) vit dans une feuille arrondie qui dépasse en bas et se tire vers le haut. Navigation en pilule flottante. Résultat et ravito reprennent la logique grand chiffre en haut, détail dans la feuille. |
| M | `m-plein-jour.svg` et `.md` | **Clair d'abord, pour le plein soleil.** Mode principal clair. L'identité de A est portée par des blocs encre (noir charbon) à chiffres citron, posés sur un fond clair : la prochaine séance est un grand bloc noir arrondi, comme un écran de compteur posé sur une feuille blanche, entouré de tuiles claires et douces à la B. Le citron n'apparaît que sur l'encre, jamais sur le blanc. Idée à creuser : ce bloc noir devient la signature (résultat, ravito), puis tout l'écran pendant la séance en cours. |

Reste sur ton territoire. Tu peux t'écarter du détail si ton idée est meilleure, tant que tu ne marches pas sur un autre territoire.

## À lire avant de commencer
- `docs/design/principes.md` : principes validés le 28/11.
- Les images `docs/design/rendus/024-a-compteur.png`, `024-b-epure.png` et `024-ab1-citron-nuit.png` : ce qu'il a aimé et ce qu'il a déjà vu. `024-ab1-citron-nuit-ecran1.png` montre ce qu'est un zoom.
- `docs/design/024-direction-ab1-citron-nuit.svg` : la technique à réutiliser (cadres de téléphone, barre d'état, barre de navigation, pictogrammes, classes de couleur). Reprends la technique, pas la mise en page.
- Facultatif : `docs/captures/031-accueil-sombre.png` (l'appli actuelle), `docs/design/015-seance-en-cours.md` (séance en cours validée).
- Inutile de lire `024-directions.md` en entier : l'essentiel est repris ici.

## Gabarit de la maquette (obligatoire, le rendu automatique en dépend)
- Canevas `width="1980" height="940" viewBox="0 0 1980 940"`, fond gris clair `#E7E8EC`.
- En haut à gauche : le titre « Direction J — « Nom » (sous-titre) » vers y = 42 (28 px, gras) et une phrase d'intention vers y = 70 (15 px). En haut à droite : « Icône proposée » et une icône d'appli de 64 px, sans texte (le nom de l'appli n'est pas choisi).
- Cinq écrans de **360 × 780** (1 px = 1 dp), coins arrondis de 30, placés à `translate(30 + 390 × (N − 1), 96)`, soit x = 30, 420, 810, 1200 et 1590.
- Sous chaque écran, une légende centrée vers y = 904 (« 1 · Accueil — sombre »). En bas à gauche, vers y = 928, une ligne de notes (polices, valeurs d'exemple).
- Les cinq écrans, dans cet ordre :
  1. Accueil, dans le mode principal de ta direction ;
  2. Résultat d'une séance, mode principal ;
  3. Composer le ravito, mode principal ;
  4. Accueil dans l'autre mode (clair si ton mode principal est sombre, et inversement) ;
  5. Séance en cours, toujours sur fond noir.

## Voir ce que tu dessines
Un script tourne sur le poste. De 10 à 30 secondes après chaque enregistrement de ton SVG, il produit dans `docs/design/rendus/` :
- `024-<lettre>-<nom>.png` : la vue d'ensemble ;
- `024-<lettre>-<nom>-ecran1.png` à `-ecran5.png` : un zoom ×2 sur chaque écran.

Lis ces images avec l'outil de lecture de fichiers. Méthode :
1. Écris une première version complète, enregistre, puis lis la vue d'ensemble et les cinq zooms.
2. Note honnêtement les défauts : textes qui se chevauchent ou sortent de leur carte, unités coupées, alignements approximatifs, hiérarchie faible, zones vides, contrastes faibles, pictogrammes maladroits.
3. Corrige, enregistre, relis les zooms concernés. Fais **au moins deux passes** de correction et continue tant qu'il reste un défaut visible.

À savoir :
- **Témoin de fraîcheur.** Mets un petit texte gris « v1 » en bas à droite du canevas (x = 1950, y = 928, aligné à droite) et augmente-le à chaque enregistrement. Si la vue d'ensemble ne montre pas le bon numéro, le rendu n'est pas encore à jour : relis-la un peu plus tard. Les zooms sont produits juste avant elle. Laisse le témoin dans la version finale.
- Si l'image montre une page d'erreur XML, ton SVG est mal formé. La cause la plus fréquente est un `&` non échappé : écris `&amp;`.
- Le SVG ne fait pas de retour à la ligne automatique : coupe les textes longs toi-même.

## Polices
- Tu peux charger des polices **Google Fonts sous licence OFL** avec `@import url('https://fonts.googleapis.com/css2?family=…&amp;display=swap');` en première ligne de la balise `<style>`. Le rendu les affiche (vérifié avec Manrope et Saira Condensed, les polices d'AB1). Dans l'URL, chaque `&` s'écrit `&amp;`.
- Donne toujours une pile de repli (`'Segoe UI', Roboto, Arial, sans-serif`) et indique la licence dans ta fiche.
- Tailles minimales : 14 sp pour tout texte utile, 12 sp seulement pour les libellés de la barre de navigation.

## Contenu des écrans (mêmes valeurs pour tous)
Textes en français, au tutoiement. Tu peux reformuler les libellés, pas changer les valeurs.
- **Accueil** (barre d'état 11:18, batterie 82 %) : mardi 1 décembre. Prochaine séance : « Sortie longue des cols », vélo, demain 08:30 (dans 21 h 12), durée 2 h 30, venue d'Intervals.icu. Besoins : 75 g/h de glucides, 600 mL/h d'eau, 500 mg/h de sodium. États : « Ravito prêt », « Horaires prêts » (6 prises prévues). Actions : « Démarrer », « Voir le plan », « Nouvelle séance » (+). À venir : « Course à pied », ven. 4 déc. 12:15, 1 h 15, ravito à composer ; « Trail des crêtes », dim. 6 déc. 09:00, 3 h 00, Intervals.icu. Séances de la semaine : mercredi 2, vendredi 4, dimanche 6. Navigation : Accueil, Historique, Produits, Réglages.
- **Résultat** (11:20) : « Sortie longue des cols », vélo · 2 h 30 · 20 °C · 50 % d'humidité. Glucides 75 g/h, 188 g au total. Eau 600 mL/h, 1 500 mL au total. Sodium 500 mg/h, 1 250 mg au total. Conseil « À savoir » : « Au-delà de 60 g/h, associe glucose et fructose : ton intestin en absorbe davantage. » Lien « Après l'effort et hypothèses ». Actions « Modifier » et « Enregistrer la séance ».
- **Composer le ravito** (11:24, batterie 81 %) : cible sur 2 h 30. Glucides 180 sur 188 g : dans la cible. Eau 1 000 sur 1 500 mL : sous la cible, il manque 500 mL. Sodium 1 400 sur 1 250 mg : au-dessus, 150 mg de trop. « Ton plan » : Gel 25 g × 4 (100 g de glucides), Barre 40 g × 2 (80 g de glucides), Bidon 500 mL × 2 (1 000 mL d'eau), chacun avec − et +. Actions « Proposer un plan » et « Enregistrer le plan ».
- **Séance en cours** (09:42, batterie 64 %) : « En cours », « Sortie longue des cols ». Chrono 1:12:45, sur 2 h 30, fin prévue 11:00. Frise des prises : 3 faites, 1 en cours, 3 à venir. Carte « Prochaine prise dans 7:15 » : Gel + 150 mL d'eau, 25 g de glucides · 100 mg de sodium. Boutons « Pris » et « Sauté ». Réalisé sur cible à 1:12 : glucides 75 / 91 g, OK ; sodium 350 / 606 mg, en retard. « Pause » et « Terminer » (maintenir 1 s).

## Couleurs déjà décidées
Tu peux en ajouter ou en ajuster si ton idée l'exige : justifie-le et calcule le contraste.
- **Sombre** : fond `#0A0C0F`, surface `#181C20`, surface 2 `#1E2329`, texte `#F5F7F5`, texte secondaire `#A0A8B0`.
- **Clair** : fond `#F4F5F0`, surface `#FFFFFF`, surface 2 `#F1F2EE`, texte `#0E1113`, texte secondaire `#4A5058`.
- **Citron `#C8F03C` = les actions** (Démarrer, Enregistrer, +, onglet actif, liens). Texte sur citron : encre `#0A0C0F`.
- **Le citron est illisible sur blanc (1,3:1).** En clair : boutons encre `#14171A` à libellé citron (13,7:1), liens et texte d'accent en vert olive `#4A6B00`.
- **Ravito et prochaine prise = ambre** (décision du 28/11) : `#FFB870` en sombre, `#9A4A00` en clair. « À composer » est une pastille ambre.
- **États des jauges**, toujours une couleur, une icône et un mot :
  - dans la cible : vert `#5BE38A` en sombre, `#1E6B3A` en clair ;
  - sous la cible : jaune `#FFE066` en sombre, `#6B5A00` en clair, flèche vers le bas ;
  - au-dessus : corail `#FF7A6E` en sombre, `#B3261E` en clair, flèche vers le haut.
- **Séance en cours** : fond noir `#000000`, chiffres géants, carte ambre `#FFB870` à texte `#2B1700` pour la prochaine prise, bouton « Pris » citron. Tu peux l'habiller dans ton style sans casser ces repères.

## Contraintes
- Cibles tactiles d'au moins 48 dp. Contrastes AA : 4,5:1 pour le texte, 3:1 pour les grands chiffres et les éléments graphiques. Note les contrastes des paires nouvelles dans ta fiche.
- Lisible en plein soleil et en mouvement. Accessibilité minimale seulement (pas de travail sur la lecture vocale).
- Réalisable en Jetpack Compose Material 3 avec un thème maison (ADR 009, `docs/decisions/009-interface-remplacable.md`). Dis ce qui est standard, ce qui demande un composant maison et ce qui demande du dessin.
- Rien de copié : ni Strava, ni Garmin, ni Bike Fuel (nom, logos, couleurs exactes, mises en page reconnaissables).
- Pas de nom d'appli dans les maquettes. Aucune mention d'outil ou d'assistant dans les fichiers.

## Livrables (deux fichiers, rien d'autre)
1. Le SVG de ta direction, vérifié sur les rendus.
2. Une fiche `docs/design/024-direction-<lettre>-<nom>.md` de 80 lignes au plus : l'intention en deux lignes, l'idée neuve par rapport à AB1 et AB2, les couleurs ajoutées ou modifiées avec leurs contrastes, les polices et leur licence, les formes et composants (noms utilisables pour le kit P3 de l'ADR 009), ce qui change sur l'accueil, les avantages et les risques, la faisabilité en Compose, l'effort (S, M ou L).

Ne modifie ni `024-directions.md`, ni la fiche du ticket, ni les fichiers des autres : le chef de projet regroupera. Ne commite rien.
