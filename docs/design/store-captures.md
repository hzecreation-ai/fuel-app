# Fiche Play Store — captures d'écran

> designer-ux, 08/12/2026, ticket 021. **À valider par le porteur.** Aucune fausse maquette : chaque capture est un vrai écran de l'appli (téléphone du porteur ou tests de captures), posé dans le gabarit `store-cadre-capture.svg`.

## Format (à lire avant de capturer)
- **Google Play refuse une capture dont le grand côté dépasse le double du petit.** Une capture brute 1080 × 2400 (9:20, ratio 2,22) ou 1080 × 2340 est donc **refusée telle quelle**.
- Livrable : **1080 × 1920 (9:16)**, PNG 24 bits **sans transparence** (ou JPEG), côtés entre 320 et 3 840 px. C'est le format recommandé par Google pour les téléphones.
- Gabarit : `docs/design/store-cadre-capture.svg` (rendu : `docs/design/rendus/store-cadre-capture.png`). La capture brute y est réduite à 60 % (648 × 1440), **entière** : rien n'est coupé (barre flottante, « Pris » / « Sauté » et boutons du bas restent visibles). Coins 40 px, liseré `#2A3037` de 8 px.
- Si la capture fait 1080 × 2340 (19,5:9) : garder la largeur 648, hauteur 1404, et la centrer dans l'emplacement (y = 458).
- Bandeau : 2 lignes, **26 caractères au plus par ligne**, 1re ligne citron `#C8F03C` (14,9:1 sur `#0A0C0F`), 2e ligne `#F5F7F5` (18,2:1). Google Sans Flex 800, arrondi 100, 68 px, centré.
- Le cadre reste **sombre pour toutes les captures** (identité Kerozen), y compris quand la capture est en thème clair : le contraste du texte du bandeau ne dépend pas de la capture. Variante claire du cadre décrite dans l'en-tête du SVG si le porteur la préfère.
- Entre 2 et 8 captures ; les 3 premières sont les plus vues (vignettes de la recherche). Ordre ci-dessous = ordre de dépôt.

## Préparation commune (toutes les captures)
- Version release (« Kerozen », pas « Kerozen dev »), police du système à 100 %, langue française.
- Barre d'état propre : mode démo Android (`adb shell settings put global sysui_demo_allowed 1`, puis `am broadcast -a com.android.systemui.demo -e command clock -e hhmm 0830`, batterie pleine, réseau plein, aucune notification). Sinon, capture prise sans notification en attente.
- **Aucune donnée personnelle** : pas de vrai nom, pas de lieu, pas de compte.
- **Aucune marque tierce visible** : produits créés avec des noms génériques (« Gel citron », « Barre amande », « Boisson iso », « Pastille de sel »), aucun nom de marque de nutrition. Séances **saisies à la main** (pas importées d'Intervals.icu), pour que le logo d'Intervals.icu n'apparaisse sur aucune capture.
- Profil d'exemple : sport principal vélo, FTP 250 W, poids 70 kg, transpiration moyenne.
- Produits favoris d'exemple, avec un stock renseigné : Gel citron (gel), Barre amande (barre), Boisson iso 500 mL (boisson), Pastille de sel (sodium).
- Séance d'exemple commune : vélo, « Sortie longue des cols », demain à 08:30, 2 h 30, intensité modérée, météo saisie 24 °C. Les chiffres affichés sont **ceux que calcule l'appli** (ne rien retoucher).
- Tests de captures possibles (Robolectric, 360 × 780 dp) : `HomeHeroCaptureTest`, `ResultCaptureTest`, `FuelingJCaptureTest`, `ScheduleTimelineJCaptureTest`, `LiveSessionJCaptureTest`, `HistoryJCaptureTest`, `ProductListCaptureTest`, `OnboardingJCaptureTest`. À vérifier : la résolution de sortie (il faut au moins 1080 px de large, densité xxhdpi) et l'absence de libellé de test. Le téléphone du porteur reste la source préférée (rendu réel de la police et des ombres).

## Les captures, dans l'ordre

| # | Écran | État des données à préparer | Accroche (ligne 1 / ligne 2) | Thème |
|---|---|---|---|---|
| 1 | **Accueil** | Séance d'exemple de demain, ravito composé et horaires calés : titre « Demain à 08:30, tu roules 2 h 30. », bloc héros avec les trois formes (glucides, eau, sodium), pastilles « prêt », paire « Voir le plan · n prises » / « Démarrer ». Semaine avec 2 ou 3 autres séances saisies à la main (une course à pied, un trail) pour remplir la liste « à venir ». | Ta prochaine sortie, / déjà préparée. | sombre |
| 2 | **Résultat du calcul** | Juste après « Calculer » sur la séance d'exemple : besoins par heure dans la fleur, l'arche et la gemme, totaux à droite, conseil dessous. Aucun avertissement de plafond (sinon il prend la place). | Ce qu’il te faut, / heure par heure. | sombre |
| 3 | **Composer le ravito** | Plan proposé par « Proposer un plan » à partir des 4 favoris, les trois jauges **dans la cible** (vert, coche), 3 ou 4 lignes de produits avec leurs compteurs. Défiler pour que jauges et liste soient visibles ensemble. | Ton ravito, / avec tes produits. | sombre |
| 4 | **Horaires des prises** | Horaires calés pour la séance d'exemple, vue « Frise », une prise sélectionnée (bloc avec heure de course et heure d'horloge), ligne de boisson visible. Titre « n prises sur 2 h 30 ». | Chaque prise / à la bonne heure. | clair |
| 5 | **Séance en cours** | Séance lancée et avancée (environ 1:12 écoulée, 3 prises faites) : chrono, onde et perles, carte ambre « Prochaine prise dans » avec un compte à rebours de 2 à 5 min, « Pris » / « Sauté », cumuls réalisé / cible. Pas l'état « En pause ». Fond noir (fixe, quel que soit le thème). | Un coup d’œil, / même en plein effort. | noir (fixe) |
| 6 | **Historique, fiche d'une séance** | Une séance terminée la veille : trois jauges « réalisé sur prévu » (au moins deux « Comme prévu »), phrase de bilan, ressenti rempli (effort, forme, digestion), liste des prises avec « Pris ». | Prévu, réalisé, / et ton ressenti. | clair |
| 7 *(facultatif)* | **Produits** | Liste avec la section « Favoris » (les 4 produits d'exemple, étoile pleine), stock affiché, une ligne « Stock bas ». Noms génériques uniquement. | Tes produits, / ton stock. | sombre |
| 8 *(facultatif)* | **Premier lancement, étape « Ton sport »** | Écran du choix du sport, « Vélo » sélectionné, progression « Étape n sur m » visible. | Vélo, course ou trail : / à toi de jouer. | sombre |

Contrôle des accroches : la plus longue ligne fait 23 caractères (« Vélo, course ou trail : »), sous la limite de 26. Elles tutoient, ne promettent aucun résultat de santé et ne citent aucune marque.

## Critères d'acceptation (pour la personne qui assemble les captures)
1. Chaque fichier déposé fait 1080 × 1920, en PNG 24 bits sans transparence (ou JPEG).
2. La capture est entière dans son emplacement : barre d'état et bas de l'écran visibles, aucune déformation (rapport largeur / hauteur conservé).
3. Le bandeau a 2 lignes au plus, aucune ligne ne touche les bords (marge ≥ 90 px), 1re ligne citron, 2e blanche.
4. Aucune marque tierce, aucun logo (Intervals.icu compris), aucune donnée personnelle sur aucune capture.
5. Les chiffres visibles sont ceux de l'appli, non retouchés, et cohérents d'une capture à l'autre (même séance d'exemple sur les captures 1 à 5).
6. L'ordre de dépôt est celui du tableau.
