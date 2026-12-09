# Fiche Play Store — captures d'écran

> designer-ux, 08/12/2026, ticket 021. **À valider par le porteur.** Aucune fausse maquette : chaque capture est un vrai écran de l'appli (téléphone du porteur ou tests de captures), posé dans le gabarit `store-cadre-capture.svg`.
>
> **Mise à jour du 09/12/2026 (natation, PR #161)** : capture 8 périmée (l'écran du choix du sport a 4 tuiles) → nouvelle accroche ; capture 7 « Produits » remplacée par une capture de la natation (carte accompagnateur). Captures 1 à 6 inchangées. **À valider par le porteur.**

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
- Profil : « Intestin entraîné » **non coché** (valeur par défaut ; il change le plafond de la natation en eau libre).
- **Séance de natation d'exemple** (capture 7 seulement) : saisie à la main, Natation, **Eau libre**, **Ravitaillement prévu** activé, nom « Tour du lac », demain, départ 08:00, durée 3 h, intensité « Type de séance · Tempo », Conditions de l'eau **laissées par défaut** (« Eau de 18 à 24 °C, sans combinaison »). Puis « Composer le ravito » → « Proposer un plan » ; garder **seulement Gel citron et Boisson iso 500 mL** (retirer à la main la Barre amande et la Pastille de sel si le plan les propose : l'appli elle-même conseille « évite ce qui se mâche »). Puis « Horaires », intervalle laissé à **30 min** (défaut), sans déplacer de prise ; aucune ligne d'avertissement (« Grosse prise d'un coup », « hors de la fenêtre des arrêts ») ne doit être visible. Ouvrir « Carte accompagnateur » depuis cet écran, séance **non démarrée**. Les chiffres et le nombre d'arrêts sont ceux de l'appli (l'exemple de la maquette, 4 arrêts de 09:00 à 10:30, n'est qu'indicatif).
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
| 7 *(facultatif)* — **nouvelle, 09/12** | **Natation : carte accompagnateur** | Séance de natation d'exemple (voir « Préparation commune ») : titre « Tour du lac », sous-titre « Départ 08:00 · n arrêts · fin vers 11:00 », légende « Boisson tendue par l'accompagnateur » / « Gel dans la combinaison », une ligne par arrêt (heure d'horloge, « après … », mL de boisson, gels, g de glucides), toutes les lignes visibles sans défiler, pied « Total : … », « Heures calculées depuis le départ prévu. », « Fais une capture d'écran pour l'envoyer. ». Aucun nom de produit affiché en clair (seulement « mL » et « gel ») : si une ligne affiche « Barre amande » ou « Pastille de sel », refaire la composition. | Ton accompagnateur / sait quoi te tendre. | **clair (fixe)** : la carte est toujours claire, quel que soit le thème ; le cadre reste sombre |
| 8 *(facultatif)* — **à refaire, 09/12** | **Premier lancement, étape « Ton sport »** | Écran du choix du sport avec ses **4 tuiles sur une rangée** (Vélo, Course à pied sur 2 lignes, Trail, Natation), police à 100 % (à 200 % elles passent en 2 × 2 : à éviter ici). « Vélo » sélectionné (cohérent avec le profil d'exemple ; la tuile choisie n'a que la couleur, pas de coche), « Natation » visible avec son icône. Progression « Étape n sur m » visible. | Ton sport, à terre / comme dans l’eau. | sombre |

Ancienne capture 7 (« Produits », accroche « Tes produits, / ton stock. ») : **retirée** au profit de la natation. Raisons : les produits et leurs compteurs sont déjà visibles sur la capture 3 ; la carte accompagnateur est l'écran le plus propre à la natation (rien d'équivalent dans les autres sports), lisible même en vignette (grandes heures, fond clair) ; elle montre la natation **avec** ravitaillement, le cas où l'appli a le plus à dire. Les autres écrans de la natation ont été écartés : le résultat « Rien à prendre » (piscine) dit surtout ce que l'appli ne fait pas ; le résultat d'eau libre ressemble à la capture 2 ; la séance en cours ressemble à la capture 5. Si le porteur préfère garder « Produits », la natation passe en 8 et le choix du sport sort de la liste (la tuile « Natation » est alors la seule perte).

Place : la natation n'est pas dans les 3 premières (les plus vues) : le cœur de l'appli reste le ravito des sorties à terre, et l'ordre 1 à 6 validé le 08/12 ne bouge pas.

Facultatif, si la capture 1 est refaite pour une autre raison : une des séances « à venir » de la semaine peut être une natation en piscine d'1 h (ligne « Natation · Piscine », pastille « Rien pendant »). Ne pas refaire la capture 1 pour ça seulement.

Contrôle des accroches (caractères, espaces compris) : « Ton accompagnateur » 18, « sait quoi te tendre. » 20, « Ton sport, à terre » 18, « comme dans l’eau. » 17 ; la plus longue ligne de toutes les captures fait désormais 21 caractères (« même en plein effort. »), sous la limite de 26. Elles tutoient, ne promettent aucun résultat de santé, ne citent aucune marque ni le triathlon. Accroche de remplacement pour la 7, si le porteur veut le mot « eau libre » : « En eau libre, / chaque arrêt à l’heure. » (13 et 23).

## Critères d'acceptation (pour la personne qui assemble les captures)
1. Chaque fichier déposé fait 1080 × 1920, en PNG 24 bits sans transparence (ou JPEG).
2. La capture est entière dans son emplacement : barre d'état et bas de l'écran visibles, aucune déformation (rapport largeur / hauteur conservé).
3. Le bandeau a 2 lignes au plus, aucune ligne ne touche les bords (marge ≥ 90 px), 1re ligne citron, 2e blanche.
4. Aucune marque tierce, aucun logo (Intervals.icu compris), aucune donnée personnelle sur aucune capture.
5. Les chiffres visibles sont ceux de l'appli, non retouchés, et cohérents d'une capture à l'autre (même séance d'exemple sur les captures 1 à 5).
6. L'ordre de dépôt est celui du tableau.
7. Capture 7 (natation) : fond clair de la carte, toutes les lignes d'arrêt visibles, aucun nom de produit en clair, aucune ligne d'avertissement sur l'écran Horaires d'où elle est ouverte, mention « Heures calculées depuis le départ prévu. » (séance non démarrée) ; le nombre d'arrêts du sous-titre égale le nombre de lignes.
8. Capture 8 : 4 tuiles sur une rangée, dont « Natation » avec son icône ; aucune tuile coupée ni libellé avec ellipse.
