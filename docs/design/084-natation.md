# Ticket 084-a — Natation : maquettes

> designer-ux, 08/12/2026. **Validé par le porteur le 08/12/2026 (points 1 à 10).** Jetons, composants et règles communes : `024-j-specs.md` (fait foi). Aucun nouveau rôle de couleur.
>
> Maquettes (360 × 780 dp, sombre sauf mention, police 100 %) :
> - `084-natation-saisie.svg` — livrable 1 (4 écrans)
> - `084-natation-resultat.svg` — livrables 2 et 3 (5 écrans)
> - `084-natation-seance.svg` — livrables 4 et 5 (4 écrans)
> - `084-natation-icone.svg` — livrable 6 (planche de l'icône)
>
> Les chiffres sont des **exemples** (le moteur fait foi). Exemple suivi partout : « Tour du lac », eau libre 3 h, départ demain 08:00, Tempo, eau 22 °C sans combinaison, ravitaillement prévu → 60 g/h, 240 mL/h, 160 mg/h, 4 arrêts à 09:00, 09:30, 10:00, 10:30.

## En bref (pour le porteur)
- **Saisir** : tu choisis « Natation », puis **Piscine** ou **Eau libre**. En eau libre seulement, un interrupteur « Ravitaillement prévu ». La température de l'eau et la combinaison sont **facultatives**, rangées dans un bloc fermé qui affiche la valeur utilisée sans saisie (eau de 18 à 24 °C, sans combinaison). Pas de météo : seule l'eau compte. L'intensité se choisit comme en course à pied.
- **Quand il n'y a rien à prendre** (piscine, ou eau libre sans ravitaillement, ou séance courte) : l'écran le dit en gros, « Rien à prendre », avec la raison, puis la liste de ce qu'il faut faire **avant** (repas, verre d'eau, collation si la séance est longue) et **après** (boire selon sa soif, 24 à 30 g de glucides, puis son repas). Ni jauges, ni bouton « Composer le ravito ». Les messages « eau chaude » et « prévois un accompagnateur » s'affichent quand ils s'appliquent.
- **Eau libre avec ravitaillement** : même résultat que pour les autres sports (glucides, eau, sel par heure), avec le plafond de 60 g/h expliqué dans « Comment c'est calculé », et la perte de sueur estimée d'après l'eau.
- **Pour l'accompagnateur** : une **carte** très lisible, sur fond clair même la nuit, qui donne l'heure de chaque arrêt et quoi tendre (« boisson tendue par l'accompagnateur », « gel dans la combinaison »). Une capture d'écran suffit pour l'envoyer.
- **Pendant la séance** : « Démarrer » existe **seulement** en eau libre avec ravitaillement. L'écran montre le chrono, l'heure réelle de la prochaine prise et la liste des prises. **Aucune sonnerie, aucune notification, rien à cocher** : l'appli dit quoi prendre, elle ne vérifie pas.
- **Icône** : un nageur dessiné pour l'appli (une tête, un bras qui sort de l'eau, deux vagues), de la même famille que vélo, course et trail.

## Ce que tu dois valider
Réponds point par point (oui / non / à revoir). Rien n'est codé avant ta réponse.

1. **Saisie** (écrans 1 à 4 de `084-natation-saisie.svg`) : le choix Piscine / Eau libre, l'interrupteur « Ravitaillement prévu » en eau libre seulement, le bloc « Conditions de l'eau » fermé par défaut, et la ligne de 4 sports (« Course à pied » passe sur 2 lignes).
2. **« Rien à prendre »** (écrans 1 à 3 de `084-natation-resultat.svg`) : la forme du bloc, les trois raisons (texte § 2) et les deux listes « Avant » / « Après ».
3. **Eau libre avec ravitaillement** (écrans 4 et 5) : la mention « plafonné à 60 g/h » sur le résultat et le détail « Plafond retenu » avec son origine.
4. **Carte accompagnateur sur fond clair, toujours**, même quand l'appli est en sombre (lisibilité au soleil et sur une capture), alors que la séance en cours reste noire.
5. **Séance en cours sans « Pris » ni « Sauté »** : l'arrêt passe tout seul au suivant 5 min après son heure ; arrêts passés en gris marqués « heure passée », jamais « pris ».
6. **Écran allumé par défaut** pendant une séance de natation démarrée et sur la carte accompagnateur (le téléphone est tenu par l'accompagnateur, il ne doit pas se verrouiller entre deux arrêts). Ailleurs, l'option reste désactivée par défaut.
7. **Pas de case « pris » non plus après coup** : pour une séance de natation, la fiche de l'historique montre le plan prévu, sans « Marquer pris », et la fin de séance passe directement au ressenti, sans jauges « réalisé / prévu ».
8. **Pas de « Démarrer »** pour une séance d'eau libre avec ravitaillement de 1 h 30 ou moins (aucun arrêt n'est prévu, il n'y a rien à suivre).
9. **Accueil d'une séance sans prise** : pastille « Rien à prendre pendant », heures réelles des conseils (« 04:00 – 05:00 : repas… ») et bouton « Voir les conseils » à la place de « Démarrer ».
10. **Icône natation** (planche `084-natation-icone.svg`), et les deux petites **marques** piscine (bassin) / eau libre (bouée), facultatives, toujours suivies du mot.

**Alternative de Q14** (non retenue, pour mémoire) : jamais de « Démarrer » en natation ; la carte accompagnateur affiche les heures prévues à partir de l'heure de départ saisie, et l'écran « Séance en cours » n'existe pas pour ce sport.

| Décision du porteur | Date | Points |
|---|---|---|
| Maquettes validées en bloc (« Oui, je valide »), ajouts du designer compris | 08/12/2026 | 1 à 10 |

## Parcours
1. **Au calme, la veille** (sportif) : `+` → Nouvelle séance → Natation → Piscine ou Eau libre → (Ravitaillement prévu) → départ, durée, intensité → (réglage de l'eau) → Calculer → Résultat → Enregistrer.
   - Sans prise : rien d'autre à préparer ; l'accueil rappelle les conseils avec leurs heures.
   - Eau libre avec ravitaillement : Composer le ravito (comme aujourd'hui, avec l'aide « Au ravitaillement… ») → Horaires (intervalle 20 à 45 min, 30 par défaut) → Plan → « Carte accompagnateur » → capture envoyée à l'accompagnateur.
2. **Au bord ou sur le bateau** (accompagnateur, téléphone en main, soleil, mains mouillées) : Accueil → triangle « Démarrer » (ou « Démarrer » du plan) → séance en cours : un coup d'œil donne l'heure du prochain arrêt et quoi tendre. Aucun son.
3. **Après** : « Terminer » (maintenir 1 s) → ressenti → historique (plan prévu et conseils « Après »).

## 1. Saisie (084-e) — `084-natation-saisie.svg`
**Problème constaté** : le formulaire suppose un sport à terre : météo de l'air, recherche de position, champs de puissance, et rien pour dire où l'on nage ni si quelqu'un ravitaille.

**Proposition**
- **Sport** : `ChoiceGroup` à 4 tuiles connectées (79 × 76 dp, écart 4) : Vélo, Course à pied (libellé sur 2 lignes), Trail, Natation. Tuile choisie : citron plein, coins 28, icône et libellé encre. (Visible au 084-j ; avant, le formulaire s'ouvre avec le sport fixé, D6.)
- **Lieu** (si `Sport.waterVenues` n'est pas vide) : `ChoiceGroup` 2 options de 56 dp, « Piscine » (marque bassin) et « Eau libre » (marque bouée) ; l'option choisie est tonale avec une coche à la place de la marque. **Piscine par défaut** (cas le plus fréquent).
- Sous le choix, une aide `bodySmall` :
  - Piscine : « En piscine, rien n'est prévu pendant la séance : tout se joue avant et après. »
- **Ravitaillement prévu** (eau libre seulement) : ligne entière cliquable de 64 dp (titre « Ravitaillement prévu », sous-titre « Accompagnateur, bateau, ponton »), interrupteur Material 3 à droite (coche dans le curseur quand il est actif). **Désactivé par défaut.** Aide dessous :
  - activé : « Prises à l'arrêt, seulement si la séance dépasse 1 h 30. »
  - désactivé : « Sans ravitaillement, rien n'est prévu pendant la séance, quelle que soit sa durée. »
- **Départ, Durée** : inchangés.
- **Intensité** : exactement le composant de la course à pied : modes « Effort ressenti » (1 à 10) / « Type de séance » (5 niveaux : Très facile, Facile, Tempo, Seuil, Compétition, avec leurs aides actuelles). Ni puissance, ni FC, ni allure.
- **Conditions de l'eau** (à la place du bloc Météo, qui disparaît avec le bouton « Récupérer la météo ») : titre de section + « Facultatif » à droite.
  - **Replié par défaut** : une ligne de 72 dp, coins 24 : « Eau de 18 à 24 °C, sans combinaison » / « Valeur par défaut · appuie pour régler », chevron bas. Toute la ligne déplie.
  - Replié après réglage : la 1re ligne reprend la saisie (« Eau de 26 °C, avec combinaison », « Eau non précisée, avec combinaison ») et la 2e devient « Ton réglage · appuie pour modifier ».
  - **Déplié** (groupe connecté) : en-tête « Réglage de l'eau » / « Vide = 18 à 24 °C, sans combinaison » + chevron haut (replie sans effacer) ; champ numérique « Température de l'eau » (unité °C, clavier numérique, aide « De 0 à 40 °C. ») ; ligne « Combinaison » / « Isothermique (néoprène) » avec interrupteur (désactivé par défaut) ; bouton texte « Revenir à la valeur par défaut » (vide le champ et coupe la combinaison).
  - Erreur (écran 4) : contour corail 2 dp, icône d'alerte et le **texte de l'erreur du moteur** sous le champ ; « Calculer » montre l'erreur sans effacer la saisie ; le bloc reste déplié tant qu'une erreur existe.
  - Phrase de fin de section : « Pas de météo de l'air en natation : seule l'eau compte dans le calcul. »
- « Calculer » : bouton géant flottant, inchangé.

**Justification** : un seul sport, deux variantes (D1) ; le ravitaillement n'a de sens qu'en eau libre (en piscine, on sort de l'eau quand on veut) ; la valeur par défaut visible évite de croire qu'un champ vide est une erreur (CA12) ; reprendre le composant d'intensité de la course évite un deuxième modèle mental (Q10).

**Critères d'acceptation**
- [ ] Natation choisie : la section « Lieu » apparaît avec Piscine sélectionnée ; aucun champ de météo, de position, de puissance, de FC ou d'allure n'est affiché.
- [ ] L'interrupteur « Ravitaillement prévu » n'existe qu'en Eau libre ; repasser en Piscine le masque et remet sa valeur à faux.
- [ ] Le bloc « Conditions de l'eau » est replié à l'ouverture d'une nouvelle séance et affiche « Eau de 18 à 24 °C, sans combinaison » ; en modification, il est replié et résume la saisie enregistrée.
- [ ] Une température hors de 0 à 40 °C affiche sous le champ le texte de l'erreur du moteur, avec contour corail et icône ; la séance n'est pas calculée.
- [ ] « Revenir à la valeur par défaut » vide la température et coupe la combinaison.
- [ ] Les 5 niveaux et l'échelle 1 à 10 sont identiques (libellés et aides) à ceux de la course à pied.
- [ ] Cibles ≥ 48 dp : tuiles 79 × 76, options 56, ligne du ravitaillement 64, ligne repliée 72, interrupteurs dans une ligne entière cliquable, bouton texte 48 de haut.
- [ ] Libellés : icône de tuile « Natation » ; marques « Piscine » / « Eau libre » ; interrupteurs « Ravitaillement prévu » / « Combinaison » avec leur état ; ligne repliée « Conditions de l'eau, replié » / « déplié ».
- [ ] À 200 % sur 360 dp : les tuiles de sport passent sur 2 rangées de 2 ; le libellé de la ligne repliée passe à la ligne, sans ellipse.

## 2. Résultat « rien pendant » (084-f) — `084-natation-resultat.svg`, écrans 1 à 3
**Problème constaté** : l'écran de résultat ne sait montrer que trois besoins par heure. Avec 0 partout, il afficherait trois zéros, un plafond ou un plancher sans objet, et un bouton « Composer le ravito » inutile.

**Proposition** (quand `intakesDuring` est `None`)
- En-tête : nom de la séance, puis « Natation · Piscine | Eau libre · durée · intensité » ; en eau libre, 2e ligne « Eau 27 °C, combinaison · sans ravitaillement » (ou « Eau par défaut · … »).
- **Bloc « Pendant »** (à la place du totem) : surface héros, coins 36 ; pastille tonale 56 dp avec l'icône natation citron ; « Pendant la séance » (`bodyMedium`, secondaire) puis **« Rien à prendre »** (`headlineSmall`) ; la raison en clair (`bodyLarge` 15 sp), choisie d'après le code du moteur :
  - piscine : « En piscine, rien n'est prévu dans l'eau : tout se joue avant et après la séance. »
  - eau libre sans ravitaillement : « Pas de ravitaillement prévu : en eau libre, tu ne manges ni ne bois en nageant. »
  - eau libre avec ravitaillement, 1 h 30 ou moins : « Séance de 1 h 30 ou moins : pas d'arrêt ravitaillement, tout se joue avant et après. »
  - en piscine seulement, ligne secondaire : « 0 g glucides · 0 mL eau · 0 mg sodium » (preuve visible de CA3).
- **Avertissements** (`InfoBlock` `Warning`, jaune + triangle, groupe connecté sous le bloc), dans cet ordre, seulement s'ils sont émis :
  1. **Eau chaude** — titre « Eau chaude », texte « Ton corps évacue mal la chaleur, même en nageant. Ralentis et écoute les signes de surchauffe ; boire davantage ne t'en protège pas. » (texte du PO, Q11, coupé en titre + corps ; peut rester une seule chaîne).
  2. **Accompagnateur** — « Au-delà de 2 h sans ravitaillement, prévois un accompagnateur. »
- **Avant** (titre de section, liste segmentée, ligne 56 dp : pastille tonale 36 + icône, moment en gras, action dessous) :
  - « 2 à 3 h avant » — « Repas ou collation riche en glucides » (toujours)
  - « Au moins 2 h avant » — « Un grand verre d'eau » (toujours)
  - « Dans l'heure avant » — « Collation de 30 à 60 g de glucides » (à partir de 1 h 15)
- **Après** : « Dès la fin » — « Bois selon ta soif » ; « Dans les 15 min » — « 24 à 30 g de glucides » (valeurs CAL-3 lues dans le moteur) ; « Ensuite » — « Ton repas habituel ».
- Ligne « Comment c'est calculé » (chevron), puis la phrase existante « Ce sont des estimations, à ajuster selon tes sensations. »
- Paire flottante : « Modifier » + « Enregistrer la séance ». Séance déjà enregistrée : « Modifier » seul (pilule tonale pleine largeur) ; **jamais** « Composer le ravito » ni « Horaires ».
- **Détail du calcul** d'une séance sans prise : seulement Durée, « Perte de sueur estimée » (avec « Estimation moyenne d'après l'eau : … ») et la perte de poids attendue (note technique (b)).

**Justification** : la bonne nouvelle (« rien à prendre ») est l'information principale et se lit en un coup d'œil ; la raison évite de croire à une panne ; les conseils prennent la place des jauges parce que c'est là que se joue la séance. Les icônes « avant / après » sont neutres (citron tonal), l'ambre restant réservé aux prises.

**Critères d'acceptation**
- [ ] Piscine 60 min : « Rien à prendre », raison « piscine », ligne « 0 g glucides · 0 mL eau · 0 mg sodium », Avant (2 lignes), Après (3 lignes) ; ni jauge, ni totem, ni « Composer le ravito ».
- [ ] Piscine 2 h : idem + « Dans l'heure avant — Collation de 30 à 60 g de glucides » ; aucun message « accompagnateur ».
- [ ] Eau libre 2 h 30 sans ravitaillement : raison « sans ravitaillement » et message « accompagnateur » ; à 2 h pile, pas de message.
- [ ] Eau 27 °C avec combinaison (ou eau > 28 °C) : bloc « Eau chaude » affiché, aussi sur une séance sans prise.
- [ ] Aucun texte de l'écran ne mentionne un volume d'eau à boire après la séance, ni « bois beaucoup », ni le froid, l'hypothermie ou la désorientation.
- [ ] Le moment (« 2 à 3 h avant ») précède toujours l'action ; chaque ligne a son icône et son texte (la couleur ne porte rien seule).
- [ ] La dernière ligne de la page n'est jamais cachée par la paire flottante en fin de défilement.
- [ ] À 200 % : le titre « Rien à prendre » passe sur 2 lignes, la pastille reste à gauche ; aucun mot coupé.

## 3. Résultat eau libre avec ravitaillement (084-f) — écrans 4 et 5
**Problème constaté** : le plafond de 60 g/h propre à la natation s'ajoute à celui de la méthode (« double plafond », ADR 013) ; sans explication, le sportif croit à une erreur. La sudation ne vient plus de l'air.

**Proposition**
- Résultat : totem habituel (fleur 60 g/h citron, arche 240 mL/h, gemme 160 mg/h, totaux à droite). Sous le total des glucides, quand le plafond s'applique : « plafonné à 60 g/h » (secondaire). 2e ligne d'en-tête : « Eau 22 °C · ravitaillement prévu ».
- Bloc d'info (citron, « À savoir » remplacé par) **« À l'arrêt, toutes les 30 min »** : « 4 prises, de 1 h à 2 h 30 de nage ; rien dans les 15 dernières minutes. » (chiffres lus dans l'échéancier).
- Les blocs « Avant » / « Après » du § 2 suivent (lien « Avant, après et calcul », puis la page), avec la collation dès 1 h 15.
- **Détail du calcul** (lignes « libellé — valeur ») :
  - Glucides : « Repère du ressenti » (Tempo, 3 h) ; **« Plafond retenu »** avec son origine sur une ou deux lignes : « Plafond de la natation en eau libre » + « « Intestin entraîné » non coché au profil », ou « « Intestin entraîné » coché au profil (au-delà de 2 h 30) », ou « Plafond de la méthode » quand c'est lui qui l'emporte ; « Cible » ; « Total sur 3 h ».
  - Eau : **« Perte de sueur estimée »** — « Estimation moyenne d'après l'eau : 22 °C, sans combinaison » (ou « température par défaut (18 à 24 °C) ») ; « Eau conseillée » — « Au plus 80 % de la perte estimée » ; **« Plafond de la natation » 400 mL/h** — « Non atteint ici » / « Appliqué » ; « Total ».
  - Sodium : règle existante, inchangée.
  - Jamais : profil de sudation, humidité, température de l'air, poids.

**Critères d'acceptation**
- [ ] Eau libre 3 h, Tempo, intestin non entraîné : « plafonné à 60 g/h » sous le total ; la ligne « Plafond retenu » nomme le plafond de la natation et l'état de « intestin entraîné ».
- [ ] Même séance, intestin entraîné : plafond retenu 90 g/h avec l'origine « intestin entraîné » ; 2 h 30 pile : 60 g/h.
- [ ] La ligne de perte de sueur cite la température de l'eau (ou la valeur par défaut) et la combinaison, et jamais l'air.
- [ ] Le plafond de 400 mL/h est nommé, « Appliqué » quand il réduit l'eau.
- [ ] Le nombre de prises et leurs bornes dans « À l'arrêt » égalent ceux du plan et de la carte accompagnateur.

## 4. Carte accompagnateur (084-g) — `084-natation-seance.svg`, écran 2
**Problème constaté** : la personne qui tend la boisson ne connaît pas l'appli ; elle lit l'écran en plein soleil, sur un bateau qui bouge, ou sur une capture reçue par message.

**Proposition**
- Ouverte depuis le plan (« Carte accompagnateur ») et depuis la séance en cours (menu). **Toujours sur fond clair** (`#F4F5F0`, cartes blanches, encre `#0E1113`), quel que soit le thème : l'écran noir reflète davantage au soleil, et une capture claire se lit sur tous les téléphones. Pas de barre d'onglets. Écran maintenu allumé tant qu'elle est affichée.
- Titre : nom de la séance (30 sp), puis « Départ 08:00 · 4 arrêts · fin vers 11:00 ».
- **Légende** (une fois, en haut) avec les mots imposés : icône boisson + « Boisson tendue par l'accompagnateur » ; icône gel + « Gel dans la combinaison ». Icônes ambre foncé `#9A4A00`.
- **Une ligne par arrêt** (76 dp, groupe connecté) : heure d'horloge en 36 sp (« 09:00 »), « après 1 h 00 » dessous ; au centre, icône boisson + « 180 mL », icône gel + « 1 gel » (22 sp) ; à droite « 45 g » + « glucides ». Un produit sans gel ni boisson (barre, compote…) s'écrit par son nom (« 1 compote »), sans icône de mode.
- Pied : « Total : 180 g de glucides · 720 mL » ; « Heures calculées depuis le départ prévu. » (séance démarrée : « Heures réelles depuis le départ à 08:04. ») ; « Fais une capture d'écran pour l'envoyer. »
- Aucune case, aucun bouton « pris ». Au-delà de 5 arrêts, la liste défile ; une capture longue n'est pas exigée.

**Justification** : l'heure est l'information que l'accompagnateur cherche en premier, puis « quoi tendre » ; les mots longs sont dits une fois dans la légende pour garder des chiffres très grands dans chaque ligne.

**Critères d'acceptation**
- [ ] Fond clair et contrastes : encre sur blanc 19,0 ; secondaire `#4A5058` sur blanc 8,1 et sur le fond 7,4 ; icônes `#9A4A00` sur blanc 6,3. Identique en thème sombre.
- [ ] Les mots « Boisson tendue par l'accompagnateur » et « Gel dans la combinaison » apparaissent selon le type des produits du plan ; aucune ligne n'utilise « bidon » ni « flasque ».
- [ ] Chaque arrêt affiche heure d'horloge, temps de nage, quantités et glucides ; les heures égalent celles du plan.
- [ ] Heure 36 sp et quantités 22 sp au minimum ; 4 arrêts tiennent sur 360 × 780 sans défiler.
- [ ] L'écran reste allumé tant que la carte est affichée.
- [ ] Libellés : icônes « Boisson tendue par l'accompagnateur », « Gel dans la combinaison » ; bouton retour.

## 5. Séance en cours et séances sans prise (084-g) — `084-natation-seance.svg`, écrans 1, 3 et 4
**Problème constaté** : le téléphone n'est pas sur le nageur. Les rappels sonores, « Pris » / « Sauté » et les jauges « réalisé / cible » n'ont pas de sens ; en piscine il n'y a rien à suivre.

**Proposition**
- **Plan d'eau libre** (écran 1) : en tête, `InfoBlock` « À savoir » avec le texte exact « Au ravitaillement, privilégie une boisson glucidique et des gels ; évite ce qui se mâche. » ; section « 4 arrêts · toutes les 30 min » + lien « Régler » (vers les horaires) ; une ligne par arrêt : heure (ambre), temps de nage, contenu (« 180 mL de boisson + 1 gel »), apports ; ligne « Conseils avant et après » ; paire flottante **« Carte accompagnateur »** (tonal, 2 lignes) + **« Démarrer »** (citron). Modifier / Supprimer : menu « ⋮ ».
- **Horaires** (écran existant, pas de nouvelle maquette) : compteur d'intervalle borné **20 à 45 min**, pas de 5, 30 par défaut ; « − » désactivé à 20, « + » à 45 ; aide sous le compteur « De 20 à 45 min en natation. » ; pas de choix « Boire toutes les… » ni de ligne de boisson continue (les boissons sont des prises).
- **Séance en cours** (écran 3), fond noir fixe comme les autres sports :
  - pastille « En cours » + nom ; chrono géant ; « sur 3 h · départ 08:00 · fin vers 11:00 » ;
  - frise : onde citron = temps écoulé ; perles = arrêts : **gris plein = heure passée (sans coche)**, ambre 20 dp = prochain, anneau ambre = à venir ;
  - **carte ambre « Prochaine prise à »** : **heure réelle** en 70 sp (« 09:30 », calculée depuis le vrai départ, hors pauses) et « dans 17 min » à droite ; puis « 180 mL de boisson » / « tendue par l'accompagnateur », « 1 gel » / « dans la combinaison », apports ;
  - état **« Maintenant »** : de l'heure de l'arrêt à 5 min après, la carte titre « Maintenant » avec contour clair 4 dp et « depuis 2 min » ; puis elle passe seule à l'arrêt suivant ; après le dernier : « Plus de prise prévue » + « Fin prévue dans … » ;
  - **« Toutes les prises »** (lecture seule) avec, à droite, icône cloche barrée + « Aucun rappel » ; lignes : heure, contenu, « heure passée » (gris) / « prochaine » (ambre) ;
  - pas de « Pris », « Sauté », « Prises », ni lignes « réalisé / cible » ; en bas « Pause » + « Terminer » (maintenir 1 s), 56 dp, écart 8 ; menu « ⋮ » : « Carte accompagnateur » ;
  - aucun son, aucune vibration, aucune notification de prise ; écran maintenu allumé par défaut (point 6).
- **Séance sans prise** (piscine, eau libre sans ravitaillement ou ≤ 1 h 30) — accueil (écran 4) et fiche :
  - titre en phrase « Demain 07:00, tu nages 1 h » ;
  - bloc héros : nom, « Natation · Piscine · 1 h 00 », pastille neutre « Rien à prendre pendant » (icône natation + mot), puis les conseils « avant » **à l'heure d'horloge** : « 04:00 – 05:00 — Repas ou collation riche en glucides », « Avant 05:00 — Un grand verre d'eau », et si prescrite « 06:00 – 07:00 — Collation de 30 à 60 g de glucides » ;
  - paire « Modifier » + **« Voir les conseils »** (ouvre le résultat § 2) ; **pas de « Démarrer »**, pas de « Composer le ravito » ;
  - ligne de « Mes séances » : pastille « Rien pendant », pas de triangle de démarrage ; la séance d'eau libre prête garde « Prête » et son triangle ;
  - après l'heure de fin, la séance passe en historique comme les autres (sans statut « Pas démarrée » : rien n'était à démarrer).
- **Fin et historique** (point 7, sans nouvelle maquette) : « Terminer » mène au ressenti sans jauges ; la fiche montre le plan prévu (ou « Rien à prendre pendant ») et les conseils « Après », sans « Marquer pris » ; la ligne de l'historique montre « Prévu : 180 g » (ou « Rien pendant ») à la place de la mini-jauge « réalisé / prévu ».

**Justification** : l'accompagnateur a besoin de l'heure d'horloge, pas d'un compte à rebours seul ; sans action à faire, l'arrêt doit avancer tout seul ; tout ce qui ressemble à un contrôle est retiré (l'appli prescrit). Le noir de la séance en cours reste un repère commun à tous les sports ; la carte, elle, est faite pour être montrée.

**Critères d'acceptation**
- [ ] « Démarrer » (plan, accueil, liste) n'existe que si la séance est en eau libre **et** a au moins une prise prévue.
- [ ] En séance démarrée : aucune notification, aucun son ni vibration, aucune demande d'autorisation d'alarme ou de notification (CA5 du 084-g) ; écran maintenu allumé.
- [ ] La carte « Prochaine prise à » affiche l'heure d'horloge réelle (départ réel + temps de l'arrêt, décalée par les pauses) et le temps restant ; l'état « Maintenant » dure 5 min puis passe à l'arrêt suivant sans action.
- [ ] Aucun bouton « Pris » / « Sauté », aucune case, aucune coche sur les arrêts passés, ni pendant ni dans l'historique.
- [ ] Nombre de perles = nombre de lignes de « Toutes les prises » = nombre d'arrêts du plan et de la carte.
- [ ] Le plan d'eau libre affiche mot pour mot « Au ravitaillement, privilégie une boisson glucidique et des gels ; évite ce qui se mâche. »
- [ ] Compteur d'intervalle : 30 par défaut, bornes 20 et 45 respectées (boutons désactivés aux bornes).
- [ ] Séance sans prise : accueil avec pastille « Rien à prendre pendant », conseils à l'heure d'horloge, « Voir les conseils » ; ni triangle, ni « Démarrer », ni « Composer le ravito », ni « Horaires ».
- [ ] Contrastes (séance en cours) : texte `#F5F7F5` sur noir 19,5 ; gris `#A0A8B0` 8,7 ; ambre `#FFB870` sur noir 12,3 ; `#2B1700` sur ambre 10,1 ; pastille neutre `#F5F7F5` sur `#2A3037` 12,3.
- [ ] Cibles : « Démarrer », « Carte accompagnateur », « Pause », « Terminer » ≥ 56 dp ; « Régler » et « ⋮ » ≥ 48 dp. Libellés : « Démarrer la séance », « Carte accompagnateur », « Pause », « Terminer la séance (maintenir) », cloche « Aucun rappel pendant la natation ».

## 6. Icône « natation » (CA2) — `084-natation-icone.svg`
**Proposition** : icône **originale** pleine (même famille que les trois pictogrammes Material des autres sports) : tête (disque), bras de crawl en arc qui sort de la première vague, deux vagues en phase. Couleur appliquée par teinte, comme les autres (`@android:color/white` dans le fichier).

Fichier `app/src/main/res/drawable/ic_sport_swimming.xml` (tracés à recopier tels quels) :
```xml
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp" android:height="24dp"
    android:viewportWidth="24" android:viewportHeight="24">
    <!-- Natation : icône originale du projet (ticket 084-a). -->
    <path android:fillColor="@android:color/white"
        android:pathData="M18,8.8a2.4,2.4 0,1 1,0 4.8a2.4,2.4 0,1 1,0 -4.8z" />
    <path android:fillColor="@android:color/white"
        android:pathData="M2,15Q4,13.4 6,15T10,15T14,15T18,15T22,15V17Q20,15.4 18,17T14,17T10,17T6,17T2,17Z" />
    <path android:fillColor="@android:color/white"
        android:pathData="M2,19.5Q4,17.9 6,19.5T10,19.5T14,19.5T18,19.5T22,19.5V21.5Q20,19.9 18,21.5T14,21.5T10,21.5T6,21.5T2,21.5Z" />
    <path android:strokeColor="@android:color/white" android:strokeWidth="2.2"
        android:strokeLineCap="round"
        android:pathData="M4.6,13.4C5.8,8 9.4,5.2 12.8,5.6C13.9,5.8 14.9,6.4 15.6,7.4" />
</vector>
```
**Marques de variante** (facultatives, point 10) : piscine = bassin et ligne d'eau, eau libre = bouée sur une vague ; trait 2 dp, 16 à 24 dp. Utilisées dans le choix du formulaire et, si validées, dans l'historique **toujours suivies du mot** (« Piscine », « Eau libre »). Tracés dans les symboles `m-pool` et `m-open` de `084-natation-saisie.svg`.

**Critères d'acceptation**
- [ ] `ic_sport_swimming` rendu à 16, 20, 24 et 48 dp sans perte de la tête ni fusion des vagues (capture de contrôle).
- [ ] Même teinte et même taille que les autres icônes partout où un sport est affiché (onboarding, profil, formulaire, historique, accueil, calendrier).
- [ ] Libellé « Natation » ; marques « Piscine » / « Eau libre ».
- [ ] Le fichier porte le commentaire « icône originale du projet », pas de mention Material.

## Jetons et contrastes
Aucun nouveau rôle. Utilisés : `surface`, `surfaceContainer`, héros (dégradé), `primary` citron, `primaryContainer` tonal + `onContainerAccent` (7,9) et `onContainerVariant` (7,1), `below` jaune pour « Warning » (`#FFE066` sur carte 13,1), `error` corail pour l'erreur de saisie (6,7 sur carte), `tertiary` ambre pour les prises (`#FFB870` sur carte 10,1), `inTarget` pour « Prête », séance en cours fixe noire. Carte accompagnateur : rôles **clairs** forcés (`background` `#F4F5F0`, `surfaceContainer` `#FFFFFF`, `onSurface`, `onSurfaceVariant`, `tertiary` `#9A4A00`) — à obtenir en enveloppant l'écran dans le thème clair, sans couleur en dur (R1).

## États
- **Chargement** du résultat : blocs fantômes aux dimensions du bloc « Pendant » et de 3 lignes de conseils.
- **Erreur** de saisie : voir § 1 ; erreur de calcul : `ErrorBanner` existant.
- **Vide** : plan d'eau libre sans produit → `EmptyState` existant (« Ajoute un produit ou laisse-toi proposer un plan ») ; carte accompagnateur d'un plan vide : non proposée (« Carte accompagnateur » désactivé avec l'aide « Compose d'abord le ravito »).
- **Pause** : pastille « En pause · 3:10 », chrono à 60 %, heures des arrêts recalculées à la reprise.

## Textes nouveaux (tous tutoyés)
Saisie : « Natation », « Lieu », « Piscine », « Eau libre », « Ravitaillement prévu », « Accompagnateur, bateau, ponton », les aides du § 1, « Conditions de l'eau », « Facultatif », « Eau de 18 à 24 °C, sans combinaison », « Valeur par défaut · appuie pour régler », « Ton réglage · appuie pour modifier », « Réglage de l'eau », « Vide = 18 à 24 °C, sans combinaison », « Température de l'eau », « De 0 à 40 °C. », « Combinaison », « Isothermique (néoprène) », « Revenir à la valeur par défaut », « Pas de météo de l'air en natation : seule l'eau compte dans le calcul. »
Résultat : « Pendant la séance », « Rien à prendre », les 3 raisons, « 0 g glucides · 0 mL eau · 0 mg sodium », « Eau chaude » + texte Q11, message accompagnateur, « Avant », « Après », « 2 à 3 h avant », « Repas ou collation riche en glucides », « Au moins 2 h avant », « Un grand verre d'eau », « Dans l'heure avant », « Collation de 30 à 60 g de glucides », « Dès la fin », « Bois selon ta soif », « Dans les 15 min », « 24 à 30 g de glucides », « Ensuite », « Ton repas habituel », « plafonné à 60 g/h », « À l'arrêt, toutes les 30 min », lignes du détail (§ 3).
Séance : texte CA22, « 4 arrêts · toutes les 30 min », « Régler », « Carte accompagnateur », « Démarrer », « Conseils avant et après », « Boisson tendue par l'accompagnateur », « Gel dans la combinaison », « après 1 h 00 », « Total : … », « Heures calculées depuis le départ prévu. », « Heures réelles depuis le départ à … », « Fais une capture d'écran pour l'envoyer. », « Prochaine prise à », « Maintenant », « depuis 2 min », « Toutes les prises », « Aucun rappel », « heure passée », « prochaine », « Rien à prendre pendant », « Rien pendant », « Voir les conseils », « tu nages », « De 20 à 45 min en natation. », « Compose d'abord le ravito ».
Contrôle CA10 : aucun de ces textes ne parle de froid, d'hypothermie ni de désorientation ; le seul texte « santé » propre à la natation est celui de l'eau chaude, qui dit explicitement que boire n'en protège pas.

## Questions ouvertes
| # | Question | Pour |
|---|---|---|
| 1 | Durée de l'état « Maintenant » (5 min proposées) avant de passer à l'arrêt suivant. | PO |
| 2 | Écran maintenu allumé par défaut en natation : coût batterie acceptable sur 3 h, écran au minimum de luminosité imposé par le soleil ? | porteur, architecte |
| 3 | Thème clair forcé pour un seul écran : enveloppe `MaterialTheme` locale, à confirmer. | architecte |
| 4 | Historique d'une séance de natation sans « Marquer pris » ni jauges (point 7) : à reporter dans un CA du 084-g ou du 084-j. | chef de projet, PO |

> **Note (09/12/2026, décision du porteur)** : l'écran « Plan de la séance » / « Plan d'eau libre » du § 5 est réalisé par l'écran **Horaires commun** à tous les sports (bloc « À l'arrêt, toutes les N min »), en prévision du triathlon (085). La ligne « Conseils avant et après » en bas de cet écran est reportée.
