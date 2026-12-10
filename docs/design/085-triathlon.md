# Ticket 085-d — Triathlon : maquettes (saisie, résultat, ravito, horaires, historique)

> designer-ux, 10/12/2026. **À valider par le porteur avant tout code.** Jetons, composants et règles communes : `024-j-specs.md` (fait foi). **Aucun nouveau rôle de couleur.** Écrans natation de référence : `084-natation.md`. Choix de l'écran Horaires commun : `docs/revues/2026-12-09-ecran-plan-triathlon-designer.md` (option A, décision du porteur du 09/12/2026).
>
> Planches (360 × 780 dp, thème sombre, police 100 %) :
> - `085-triathlon-saisie.svg` — § 1 (4 écrans)
> - `085-triathlon-resultat.svg` — § 2 (4 écrans)
> - `085-triathlon-ravito-horaires.svg` — § 3, § 4, § 5 et l'icône (4 écrans + planche d'icône)
>
> Les chiffres sont des **exemples** (le moteur fait foi). Exemple suivi : « Triathlon M », demain 08:00, FTP 230 W, 70 kg, intestin non entraîné, natation 32 min · T1 4 · vélo 1 h 15 (IF 0,85) · T2 2 · course 52 min (Compétition) = 2 h 45 → vélo 51,9 g/h (dont 1,4 g de rattrapage), course 24,7 g/h, 86 g au total (valeurs du 085-c). Eau et sodium : valeurs d'illustration.

## En bref (pour le porteur)
- **Choisir** : sous les 4 sports, une **grande tuile « Triathlon »** (même groupe, choix unique). Puis le **format** : S, M, L, XL ou Libre ; il préremplit durées, distances et transitions, et tout reste modifiable.
- **Saisir sans se perdre** : les 5 segments s'affichent en **liste « Enchaînement »**, dans l'ordre fixe. Chaque segment sportif est **replié** sur une ligne qui résume sa saisie (« 1 h 15 · 40 km · IF 0,85 ») ; un appui l'ouvre (un seul ouvert à la fois). T1 et T2 se règlent **sur leur ligne** avec « − » / « + ». La météo est saisie **une fois** ; poids, sudation et intestin entraîné viennent du profil (une ligne les rappelle).
- **Résultat** : en tête, les **totaux de tout le triathlon** ; dessous, une **carte par segment** : « Rien pendant » pour la natation, T1 et T2 ; glucides, eau et sodium par heure pour le vélo et la course. Le rattrapage de la natation se lit sur la carte du vélo (« dont 1,4 g pour la natation »), le plafond de la course sur sa carte. Une course sans prise dit « Bois selon ta soif ». Les conseils **Avant / Après** n'apparaissent qu'une fois. Pas de carte accompagnateur.
- **Ravito** : un seul écran « Composer le ravito » avec un sélecteur **Vélo · bidon / Course · flasque** ; chaque segment a ses jauges et son plan.
- **Horaires** : l'écran commun, découpé en sections **Natation · rien pendant**, **T1**, **Vélo · toutes les 20 min**, **T2**, **Course · toutes les 25 min**, chacune avec ses heures et ses bornes ; la frise montre les 5 bandes.
- **Historique** : une icône « triathlon » originale (vague, roue, flèche), le titre « Triathlon M », la ligne « Triathlon · M · 2 h 45 ».

## Ce que tu dois valider
Réponds point par point (oui / non / à revoir). Les 4 questions de la fin demandent un vrai choix.
1. Saisie (planche `085-triathlon-saisie.svg`) : tuile, format, liste « Enchaînement » repliable, transitions sur leur ligne, météo une fois, ligne « profil ».
2. Résultat (planche `085-triathlon-resultat.svg`) : totaux en tête, carte par segment, textes du rattrapage, du plafond de la course, du format court et de la course sans prise.
3. Ravito à sélecteur Vélo / Course (planche 3, écran 1).
4. Horaires à sections par segment (planche 3, écrans 2 et 3).
5. Historique et icône (planche 3, écran 4 et planche d'icône).

---

## Parcours
1. **Au calme, la veille (sportif)** : `+` → Nouvelle séance → **Triathlon** → format (ex. M) → départ → vérifie les 5 lignes de l'enchaînement, ouvre le vélo pour mettre son IF → météo → Calculer → Résultat → Enregistrer → Composer le ravito (vélo, puis course) → Horaires (vélo, puis course) → Enregistrer les horaires.
2. **Le matin, au parc à vélo (coup d'œil)** : Accueil → la séance → Horaires : les sections disent ce qui part dans le bidon et dans la flasque, et à quelles heures.
3. **Pendant l'effort** : ticket 085-e (séance en cours à segments), hors de cette maquette. **Tant que le 085-e n'est pas livré, « Démarrer » n'est pas proposé pour un triathlon** (accueil, horaires, liste) : la séance se prépare et se consulte seulement.
4. **Après** : la séance passe dans l'historique avec son icône et son total.

---

## 1. Création de séance — `085-triathlon-saisie.svg`

**Problème constaté** : le formulaire actuel décrit **un** sport, **une** durée, **une** intensité. Un triathlon en demande trois, plus deux transitions, sans répéter la météo ni le profil. Mis bout à bout, cela ferait plus de 20 champs sur 4 écrans de défilement, sans vue d'ensemble.

### 1.1 Où apparaît « Triathlon » (écran 1)
**Proposition** : le `ChoiceGroup` « Sport » garde sa rangée de 4 tuiles (79 × 76 dp, inchangées) et reçoit **une 2e rangée pleine largeur** (328 × 64 dp) : « Triathlon » à gauche avec l'icône triathlon (§ 5), et à droite, en `bodySmall` secondaire, « Natation, vélo, course ». Même groupe connecté (écart 4 dp ; coins extérieurs 28 : la rangée du haut perd ses coins bas extérieurs, la tuile Triathlon prend les coins bas). Sélectionnée : citron plein, icône et texte encre, comme les autres tuiles.
- À 200 % : 3 rangées (2 + 2 + Triathlon), le sous-titre passe sous « Triathlon ».
- **Profil** (CA) : le choix du sport principal (premier lancement, Réglages › Profil) **n'a pas** cette tuile.
- **Modification** d'une séance enregistrée : on ne passe pas d'une séance simple à un triathlon ni l'inverse (segments, ravito et horaires n'ont pas la même forme). Les tuiles de l'autre forme sont désactivées (38 %), aide sous le groupe : « Pour passer d'un triathlon à une séance simple, crée une nouvelle séance. » / « Pour faire un triathlon, crée une nouvelle séance. »

**Justification** : un seul endroit pour choisir ce qu'on fait ; le triathlon est un **enchaînement** des sports, pas un 5e sport (ADR 014, option 1 écartée) : la tuile pleine largeur sous les 4 sports le montre visuellement, sans rétrécir les tuiles existantes (« Course à pied » est déjà sur 2 lignes).

### 1.2 Format (écran 1)
- Section « Format », `ChoiceGroup` 5 options de 48 dp, une rangée : **S**, **M**, **L**, **XL**, **Libre** (voir question 2 sur les noms ; enum `SPRINT`, `STANDARD`, `HALF`, `FULL`, `null`).
- **Aucun format choisi** à l'ouverture : sous le groupe, aide « Choisis un format pour préremplir les segments, ou « Libre » pour tout saisir. » La section « Enchaînement » n'apparaît qu'une fois un format (ou Libre) choisi.
- Format choisi : ligne de résumé sous le groupe (`bodyMedium`), puis l'aide :
  - S : « Sprint · 750 m · 20 km · 5 km · environ 1 h 30 »
  - M : « Olympique · 1,5 km · 40 km · 10 km · environ 2 h 45 »
  - L : « Half · 1,9 km · 90 km · 21,1 km · environ 5 h 50 »
  - XL : « Longue distance · 3,8 km · 180 km · 42,2 km · environ 12 h 30 »
  - aide (S à XL) : « Durées types d'un amateur : ajuste-les à ton allure. »
  - Libre : « Saisis la durée de chaque segment. Transitions préremplies : 4 et 2 min. »
- **Préremplissage** (fiche 085-a, valeurs du PO) : durées natation / T1 / vélo / T2 / course et distances. Intensité préremplie : voir § 1.4.
- **Changer de format** après avoir modifié une durée, une distance ou une transition : dialogue « Remplacer par le format L ? » / « Tes durées, distances et transitions seront remplacées par celles du format L. L'intensité et la météo ne changent pas. » / boutons « Remplacer » et « Annuler » (même poids, boutons texte). Sans modification : remplacement direct. Passer à **Libre** ne remplace rien (on garde les valeurs, seul le libellé change).

### 1.3 Départ
Inchangé (jour + heure), une seule fois pour la séance : c'est l'heure du départ de la natation.

### 1.4 Enchaînement (écrans 2 et 3)
Section « Enchaînement », avec à droite du titre le total « 2 h 45 au total » (`labelLarge`, secondaire ; mis à jour à chaque saisie). `SegmentedGroup` de 5 lignes, **ordre fixe**, aucune poignée de déplacement.

**Ligne de segment sportif repliée** (≥ 64 dp, ligne entière cliquable) : pastille tonale 40 dp avec l'icône du sport ; titre `titleSmall` (« Natation », « Vélo », « Course à pied ») ; résumé dessous (`bodyMedium`, secondaire) ; chevron bas à droite.
- Résumé : durée · distance (si saisie) · intensité. Ex. « 32 min · 1,5 km · Compétition », « 1 h 15 · 40 km · IF 0,85 », « 52 min · 10 km · Effort 8/10 ». Durée vide : « Durée à saisir » (en `below` jaune + icône sablier, pas d'erreur tant qu'on n'a pas appuyé sur Calculer).
- Description : « Natation, 32 min, 1,5 km, Compétition, replié ».

**Ligne de segment ouverte** (accordéon, **un seul segment ouvert à la fois** ; ouvrir un segment referme l'autre sans rien effacer) : l'en-tête garde le titre, le chevron passe en haut ; dessous, sur fond `surfaceContainer` de la même ligne, les champs du segment :
- **Natation** : Durée (Heures, Minutes) ; Distance (km), facultatif ; Intensité : « Effort ressenti (1 à 10) » / « Type de séance » (composant de la course à pied). Aide en tête du bloc : « Eau libre, sans ravitaillement : rien n'est prévu pendant la nage. » **Ni** lieu, **ni** température de l'eau, **ni** combinaison, **ni** ravitaillement.
- **Vélo** : Durée ; Distance (km), facultatif ; Intensité : les modes actuels du vélo (`SessionForm.availableModes(CYCLING, hasFtp)` : IF, Puissance moyenne et VI, Effort ressenti, Type de séance), mêmes champs, même aide « FTP du profil : 230 W », même message sans FTP.
- **Course à pied** : Durée ; Distance (km), facultatif ; Intensité : « Effort ressenti » / « Type de séance ».
- Aide sous chaque champ Distance : « Pour t'y retrouver : le calcul se fait sur la durée. » (la distance n'est pas envoyée au moteur, qui la refuse hors trail ; elle est enregistrée dans `session_segment.distanceKm`). Dénivelé : voir question 3.

**Intensité préremplie** par le format (S à XL) — proposition, **à confirmer par le PO** : natation et course « Type de séance · Compétition » ; vélo « IF » à 0,90 (S), 0,85 (M), 0,78 (L), 0,70 (XL) si la FTP est connue, sinon « Type de séance · Compétition ». Libre : modes par défaut actuels du formulaire.

**Ligne de transition** (64 dp, jamais dépliée) : pastille tonale 40 dp avec l'icône « transition » (deux flèches opposées, Material « sync_alt ») ; titre « T1 » + sous-titre « Natation → vélo » (T2 : « Vélo → course ») ; à droite un `QuantityStepper` compact « − 4 min + » (boutons 48 × 48, pas de 1 min, **de 1 à 30 min**, « − » désactivé à 1, « + » à 30). Aide sur la ligne, sous le sous-titre, seulement si une borne est atteinte : « De 1 à 30 min. »
- Descriptions : « Raccourcir T1 d'une minute », « Allonger T1 d'une minute » ; compteur « T1, 4 minutes ».

### 1.5 Conditions communes (écran 3)
- Section « Météo » **une seule fois**, titre complété : « Météo · pour toute la séance ». Bloc et comportement actuels (récupération, saisie manuelle, attribution) ; la prévision couvre la fenêtre de toute la séance (départ → fin du dernier segment).
- Ligne d'information (non cliquable, 56 dp, `SegmentedItem` sans chevron) « Ton profil » / « 70 kg · sudation moyenne · intestin non entraîné », avec l'aide « Pris dans Réglages › Profil sportif, pour tous les segments. » (valeurs absentes : « poids non renseigné »).

### 1.6 Action
« Calculer » en bouton géant flottant, inchangé. Modification : paire « Supprimer la séance » + « Recalculer », inchangée.

### 1.7 Erreurs de saisie (écran 4)
- **Format non choisi** et « Calculer » : sous le groupe Format, contour corail + icône + « Choisis un format, ou « Libre ». » ; défilement jusqu'au groupe.
- **Segment en erreur** : la ligne du segment prend un contour corail 2 dp, son résumé est remplacé par l'icône d'alerte + « À corriger » (corail) ; au « Calculer », le **premier** segment en erreur s'ouvre, défile et reçoit le focus sur son premier champ en erreur ; l'erreur s'affiche sous le champ (contour + icône + phrase, composant existant).
- Textes sous le champ (existants, réutilisés tels quels) : « Champ obligatoire. », « Valeur illisible. », « La durée doit être supérieure à zéro. », « Durée trop longue pour le calcul (au plus N h). », « L'IF doit être supérieur à 0 et au plus N. », etc. (bornes lues dans le moteur, comme aujourd'hui).
- Distance (contrôlée par l'appli, pas par le moteur) : « Distance non plausible (au plus 10 km). » — bornes proposées : natation 10 km, vélo 300 km, course 100 km (à confirmer par le PO).
- **Erreurs du moteur sans champ** (le moteur multisport les agrège sans dire le segment, fiche 085-c) : bloc « À corriger » existant, au-dessus de « Calculer », chaque ligne **préfixée du segment** quand l'appli peut le savoir : « Vélo : La puissance moyenne doit être supérieure à zéro. ». Sinon, texte seul. Incohérence : « Ce triathlon ne peut pas être calculé : vérifie ses segments. » (existant). Point technique pour l'architecte : valider chaque segment pour situer l'erreur (voir « Points pour l'équipe »).

### Critères d'acceptation (§ 1)
- [ ] Le groupe Sport montre les 4 tuiles actuelles inchangées (libellés, tailles, ordre) et une tuile pleine largeur « Triathlon » dessous ; choisir « Triathlon » désélectionne le sport simple et inversement. Le parcours d'une séance simple est inchangé (tests UI existants verts).
- [ ] Le choix du sport principal (premier lancement, profil) ne propose pas « Triathlon ».
- [ ] Aucun format choisi à l'ouverture ; la section « Enchaînement » apparaît après le choix d'un format ou de « Libre ».
- [ ] Chaque format S, M, L, XL préremplit exactement les durées, distances et transitions de la fiche 085-a (ex. M : 32 / 4 / 75 / 2 / 52 min ; 1,5 / 40 / 10 km) ; Libre : T1 4 min, T2 2 min, durées sportives vides.
- [ ] Toute valeur préremplie se modifie ; changer de format après une modification demande confirmation ; « Libre » ne remplace rien.
- [ ] Segments dans l'ordre Natation, T1, Vélo, T2, Course à pied, sans aucun moyen de les déplacer.
- [ ] Un seul segment sportif ouvert à la fois ; replier ne perd aucune saisie ; le résumé replié reflète la saisie (durée · distance · intensité).
- [ ] Natation : seulement Durée, Distance, Intensité (Effort ressenti / Type de séance) ; aucun champ de lieu, d'eau, de combinaison ni de ravitaillement.
- [ ] Vélo : modes d'intensité identiques à ceux d'une séance vélo pour le même profil (avec / sans FTP). Course : Effort ressenti / Type de séance.
- [ ] T1 / T2 : compteur de 1 à 30 min, pas de 1, boutons désactivés aux bornes ; aucune autre saisie.
- [ ] Le total affiché égale la somme des 5 durées et se met à jour à chaque saisie.
- [ ] Météo saisie une seule fois ; la ligne « Ton profil » affiche poids, sudation et intestin entraîné du profil.
- [ ] « Calculer » avec un segment en erreur : ce segment s'ouvre, le champ fautif a contour corail + icône + phrase, la ligne repliée d'un autre segment en erreur affiche « À corriger » ; la saisie n'est pas effacée.
- [ ] La distance n'est jamais transmise au moteur (aucune erreur « La distance et le dénivelé ne servent qu'en trail ») et est restituée à la réouverture.
- [ ] Cibles : tuiles ≥ 76 dp de haut, tuile Triathlon 64, options de format 48, lignes de segment ≥ 64, boutons du compteur 48 × 48.
- [ ] Libellés : tuile « Triathlon » ; lignes de segment avec titre, résumé et état replié / déplié ; boutons « Raccourcir T1 d'une minute » / « Allonger T1 d'une minute » (idem T2).
- [ ] À 200 % sur 360 dp : sport en 3 rangées, options de format sur 2 rangées, compteur de transition sous le titre de la ligne ; aucun mot coupé.

---

## 2. Résultat — `085-triathlon-resultat.svg`

**Problème constaté** : l'écran actuel montre **un** besoin par heure (totem fleur / arche / gemme). Un triathlon a des besoins horaires différents par segment, des segments sans aucune prise et des règles propres (rattrapage, plafond de la course, format court) qu'il faut voir sans ouvrir le détail.

**Proposition** (écrans 1 et 2 : M ; écran 3 : XL avec natation lente ; écran 4 : S)

### 2.1 En-tête
Nom (« Triathlon M »), puis « Triathlon · M · 2 h 45 » ; 2e ligne « Départ demain 08:00 · fin vers 10:45 ». Bandeau météo existant.

### 2.2 Bloc « Sur tout le triathlon » (héros, coins 36)
- Titre « Sur tout le triathlon » (`bodyMedium` secondaire).
- Trois totaux côte à côte, chacun dans sa forme (badge 56) + chiffre `figureMedium` + unité + mot : fleur « 86 g » glucides, arche « 970 mL » eau, gemme « 800 mg » sodium. **Pas de valeur par heure ici** (elle diffère par segment).
- Ligne sous les totaux, centrée : « Rien pendant la natation, T1 et T2. »

### 2.3 « Segment par segment » (liste segmentée, une carte par segment, ordre fixe)
Chaque carte : pastille tonale 40 avec l'icône du segment ; titre (« Natation », « T1 », « Vélo », « T2 », « Course à pied ») ; à droite la durée et les heures (« 32 min · 08:00 – 08:32 »).
- **Natation** : pastille neutre « Rien pendant » ; texte « Eau libre : tu ne manges ni ne bois en nageant. »
- **T1 / T2** : une ligne compacte 56 dp : titre, « 4 min · 08:32 – 08:36 », pastille neutre « Rien pendant ».
- **Vélo** (segment avec prises) : trois badges 44 (fleur citron `Hero`, arche et gemme `Tonal`) avec le **besoin par heure** (« 52 g/h », « 500 mL/h », « 400 mg/h ») et, dessous, le total du segment (« 65 g », « 625 mL », « 500 mg »). Puis des lignes d'explication, icône + texte `bodyMedium`, seulement si elles s'appliquent :
  - **Rattrapage** (si `catchUp.added > 0`) : icône « flèche qui revient » + « Dont 1,4 g pour rattraper la natation, répartis sur tout le vélo. »
  - Fenêtre : icône horloge + « Premiers glucides 15 min après le départ du vélo ; l'eau, dès le départ. » (15 lu dans les réglages d'échéancier du segment).
  - Plafond : « plafonné à 90 g/h » sous le chiffre (légende existante `result_capped_caption`) quand `capped`.
- **Course à pied** : mêmes badges ; lignes possibles :
  - plafond de la course (`RUN_CAP`, `capped`) : « plafonné à 60 g/h » sous le chiffre + ligne « En triathlon, la course est plafonnée à 60 g/h : après le vélo, ton intestin tolère moins bien de forts apports en courant. » (intestin entraîné : « … plafonnée à 90 g/h, même avec un intestin entraîné. »)
  - fenêtre : « Rien les 10 premières ni les 15 dernières minutes. »
- **Segment sans glucides** (format court, ou cible à 0) :
  - glucides, eau et sodium à 0 : pastille neutre « Rien à prendre », texte **« Bois selon ta soif. »** précédé de la raison :
    - segment ≤ 30 min en format court : « Course de 30 min ou moins dans un triathlon court : rien à prendre. Bois selon ta soif. » (vélo : « Vélo de 30 min ou moins… »)
  - glucides à 0 mais eau / sodium > 0 : badges eau et sodium seuls, la fleur remplacée par la ligne « Pas de glucides sur ce segment. »
- **Format court** (total ≤ 2 h 30, vélo ou course avec prises) : ligne « Triathlon court (2 h 30 ou moins) : entre 30 et 60 g/h. » sur la carte concernée.

### 2.4 Triathlon de 1 h 15 ou moins
Le bloc héros devient le bloc « Pendant » de la natation (084, § 2) : pastille avec l'icône triathlon, « Pendant la séance », **« Rien à prendre »**, raison « Triathlon de 1 h 15 ou moins : pas besoin de glucides pendant l'effort, tout se joue avant et après. Bois selon ta soif. » Les cartes de segment restent, toutes en « Rien pendant ». Pas de « Composer le ravito » ni « Horaires ».

### 2.5 Avertissements (`InfoBlock` `Warning`, sous le bloc héros, avant les cartes)
- **Rattrapage incomplet** (`CATCH_UP_SURPLUS_DROPPED`, plus de 10 g abandonnés) — titre « Natation pas entièrement rattrapée », texte : « Le vélo reprend 46 g des 73 g de glucides que tu n'as pas pris en nageant, sans dépasser son plafond de 90 g/h. Les 27 g restants ne sont pas reportés : n'essaie pas de les compenser en course. » (chiffres lus dans `catchUp` et l'étape `SOFT_CAP` du vélo).
- Avertissements de chaleur de l'air (vélo, course) : textes existants, **une seule fois** même s'ils sont émis par les deux segments.
- Avertissements du segment natation : aucun (retirés par le moteur). Aucun message « accompagnateur ».
- Plafond total : **aucun texte** (décision du PO, recette 085-c point 1) ; visible seulement dans le détail.

### 2.6 Avant / Après (une seule fois, en bas)
Listes de la natation (084 § 2), durée totale :
- Avant : « 2 à 3 h avant » — « Repas ou collation riche en glucides » ; « Au moins 2 h avant » — « Un grand verre d'eau » ; si total ≥ 1 h 15 : **« Entre 1 h et 15 min avant le départ »** — « Collation de 30 à 60 g de glucides » (15 = `latestMinutesBefore`).
- Après : « Dès la fin » — « Bois selon ta soif » ; « Dans les 15 min » — « 24 à 30 g de glucides » (valeurs CAL-3 du moteur) ; « Ensuite » — « Ton repas habituel ».
- Puis la ligne « Comment c'est calculé » (chevron) et « Ce sont des estimations, à ajuster selon tes sensations. »

### 2.7 Actions
Paire flottante « Modifier » + « Enregistrer la séance » ; séance enregistrée : « Modifier » + « Composer le ravito » (ambre) ; triathlon sans aucune prise : « Modifier » seul. **Jamais** « Carte accompagnateur ».

### 2.8 Détail du calcul (« Comment c'est calculé »)
Une section par segment sportif (badge du sport, titre « Vélo : étapes ») avec les étapes existantes du segment, puis une section « Tout le triathlon » :
- « Rattrapage de la natation » — « + 1,4 g » / note « Besoin de la nage : 1,4 g · reporté sur le vélo : 1,4 g · non reporté : 0 g ». Eau et sodium : « Jamais reportés ».
- « Plafond sur tout le triathlon » — « 247 g » / note « 90 g/h × 2 h 45 · non atteint ici » (ou « Appliqué : vélo et course réduits »).
- Natation : « Besoin de la nage (non pris) » — « 1,4 g » / note « Rien n'est pris dans l'eau : ce besoin est reporté sur le vélo. »
- **Origine du plafond de la course** (BUG-211, `carbCapOrigin`) : l'écran compare l'étape `SOFT_CAP` de la course au **plafond de la course du triathlon** (60 ou 90 g/h, `MultisportParameters`), pas à celui du sport. Textes :
  - non entraîné : « Plafond de la course dans un triathlon (60 g/h) ; relevé à 90 g/h si « intestin entraîné » est coché au profil »
  - entraîné : « Plafond de la course dans un triathlon, relevé à 90 g/h par « intestin entraîné » coché au profil »
  - format court : « Plafond du triathlon court (60 g/h) »
- Plafond du vélo en format court : « Plafond du triathlon court (60 g/h) ».

**Justification** : le total est ce que le sportif emporte ; les cartes répondent à « quoi, sur quel segment ». Les segments « Rien pendant » sont montrés, pas cachés, pour que l'enchaînement reste lisible et qu'on ne croie pas à un oubli (même raison que « Bois selon ta soif », demandée par le PO). Les règles propres au triathlon sont dites **sur la carte qu'elles changent**, en une phrase.

### Critères d'acceptation (§ 2)
- [ ] M (exemple 085-c) : bloc « Sur tout le triathlon » avec 86 g ; cartes dans l'ordre Natation, T1, Vélo, T2, Course ; vélo 52 g/h (51,9 arrondi selon `SessionFormat`) et « Dont 1,4 g pour rattraper la natation… » ; course 25 g/h sans mention de plafond.
- [ ] Natation, T1, T2 : pastille « Rien pendant », aucun badge de nutriment, aucune valeur.
- [ ] L ou XL non entraîné : course « plafonné à 60 g/h » + la phrase du plafond de la course ; le détail nomme « Plafond de la course dans un triathlon (60 g/h) » (jamais une origine vide ou « méthode »).
- [ ] Plus de 10 g non rattrapés : bloc « Natation pas entièrement rattrapée » avec les trois chiffres du moteur ; 10 g pile ou moins : pas de bloc.
- [ ] S (exemple 085-c) : vélo 30 g/h avec « Triathlon court (2 h 30 ou moins) : entre 30 et 60 g/h. » ; course « Rien à prendre » et « Bois selon ta soif. ».
- [ ] Triathlon ≤ 1 h 15 : « Rien à prendre » en tête avec sa raison ; ni « Composer le ravito » ni « Horaires ».
- [ ] Les listes Avant / Après n'apparaissent qu'une fois ; la collation dit « Entre 1 h et 15 min avant le départ ».
- [ ] Aucun texte « accompagnateur », aucune carte accompagnateur, aucun avertissement d'eau chaude.
- [ ] Les heures des cartes (« 08:36 – 09:51 ») se suivent sans trou, de l'heure de départ à la fin.
- [ ] Un avertissement de chaleur émis par vélo et course s'affiche une seule fois.
- [ ] Réouverture depuis l'historique : même résultat, mêmes textes (CA « restitue la même saisie et le même résultat »).
- [ ] À 200 % : les badges des cartes passent en lignes (« Glucides — 52 g/h · 65 g ») ; la dernière ligne n'est jamais cachée par la paire flottante.

---

## 3. Composer le ravito par segment — planche 3, écran 1

**Problème constaté** : le plan actuel vise une seule cible et un seul contenant ; au triathlon, le bidon reste sur le vélo et la course part avec une flasque ou des poches, avec des cibles différentes.

**Proposition**
- Titre « Composer le ravito » ; sous la barre, `ChoiceGroup` 2 options de 64 dp : **« Vélo »** / « bidon » (2e ligne) et **« Course »** / « flasque » (contenant lu dans `sport.ui.container`), icône du sport à gauche ; sous chaque libellé une `StatusPill` compacte de l'état du plan de ce segment : « Dans la cible » (vert, coche), « À composer » (ambre), « Rien à prendre » (neutre). La natation n'apparaît pas (aucune prise, aucun contenant).
- Sous le sélecteur, phrase : « Ce que tu emportes sur le vélo · 1 h 15 » (course : « Ce que tu emportes pour la course · 52 min »).
- Le reste est l'écran actuel **pour le segment choisi** : 3 jauges sur ses cibles (`compositionTargets()` du segment), plan, « Proposer un plan » (propose pour ce segment seulement), ligne de boisson avec son contenant. Produits enregistrés avec `segmentPosition`.
- Segment sans prise (course d'un S) : option « Course » avec pastille « Rien à prendre » ; contenu = `EmptyState` « Rien à emporter pour la course : bois selon ta soif. » sans action.
- « Enregistrer le plan » (bouton géant) enregistre **les deux** segments ; il reste actif si un seul est composé. Quitter avec des changements non enregistrés sur l'un ou l'autre : dialogue existant « Quitter sans enregistrer le plan ? ».
- Ouverture : sur le premier segment « À composer » (sinon Vélo).

**Justification** : un seul écran, un seul bouton d'enregistrement, mais jamais les jauges de deux segments mélangées ; le sélecteur dit en un coup d'œil ce qui reste à faire.

**Critères d'acceptation (§ 3)**
- [ ] Le sélecteur propose Vélo et Course seulement, avec « bidon » / « flasque » lus dans le catalogue des sports (aucun texte en dur selon le nom du sport).
- [ ] Les jauges du segment choisi utilisent ses cibles ; changer de segment change les jauges et le plan sans perdre la saisie de l'autre.
- [ ] Chaque produit enregistré porte le `segmentPosition` du segment choisi ; rouvert, il revient dans le bon segment.
- [ ] « Proposer un plan » ne touche que le segment affiché.
- [ ] Segment sans prise : `EmptyState` « Rien à emporter pour la course : bois selon ta soif. » et pastille « Rien à prendre ».
- [ ] Options du sélecteur ≥ 64 dp ; état = couleur + icône + mot.

---

## 4. Écran Horaires à segments — planche 3, écrans 2 et 3

**Problème constaté** : l'écran Horaires lit l'intervalle et les bornes de **la séance** (`scheduleFor(session.sport)`). Au triathlon, chaque segment a ses règles (vélo : premiers glucides à 15 min, rien de bloqué en fin ; course : 10 / 15), ses prises et son contenant.

**Proposition**
- Titre inchangé dans sa forme : « 4 prises sur 2 h 45 », sous-titre « Départ prévu à 08:00 · fin vers 10:45 ».
- **Frise** (`IntakeTimeline`) découpée en **5 bandes** sous l'axe : chaque bande porte le nom court (« Nat. », « T1 », « Vélo », « T2 », « Course ») **seulement si elle fait au moins 40 dp de large** ; sinon (T1, T2 presque toujours) elle n'a pas d'étiquette, les sections dessous la nomment ; à 130 % et plus : vue Liste ; bandes « rien pendant » en `surfaceContainerHighest` hachuré (décoratif, le mot porte le sens), bandes avec prises en `surfaceContainer`. Badges ambre des prises au-dessus de l'axe, comme aujourd'hui.
- Puis **une section par segment**, dans l'ordre. En-tête (`SectionHeader` 48 dp) : icône du segment + titre composé de son nom et de sa règle, à droite les heures.
  - « Natation · rien pendant » — « 08:00 – 08:32 » ; texte « Rien à prendre ni à boire en nageant. »
  - « T1 · rien pendant » — « 08:32 – 08:36 » (ligne seule, pas de texte).
  - « Vélo · toutes les 20 min » — « 08:36 – 09:51 » ; ligne de bornes (icône horloge, `bodyMedium`) : « Premiers glucides à 08:51, 15 min après le départ du vélo. Rien de bloqué en fin de vélo. » ; compteur d'intervalle du segment (« 20 min entre deux prises », bornes de **ses** réglages) avec « Recalculer » en pied ; liste ou frise des prises du segment (heure d'horloge en `figureSmall`, puis « après 15 min de vélo », contenu, « Déplacer » / « Supprimer ») ; « Ajouter une prise » du segment ; ligne de boisson avec le **bidon** (rythme « Boire toutes les 10 / 15 / 20 min » du segment).
  - « T2 · rien pendant » — « 09:51 – 09:53 ».
  - « Course · toutes les 25 min » — « 09:53 – 10:45 » ; bornes : « Rien les 10 premières ni les 15 dernières minutes. » ; compteur, prises (« après 20 min de course »), boisson avec la **flasque**.
- Segment sans prise : « Course · rien pendant » + « Rien à prendre : bois selon ta soif. »
- Les règles, bornes, fenêtres, contenant et « rappels pendant l'effort » de chaque section sont lus dans **les propriétés du sport du segment** et dans **les réglages d'échéancier du segment rendus par le moteur**, jamais dans `scheduleFor(session.sport)` ni dans le nom du sport (CA du ticket).
- « Ajouter » ou « Déplacer » une prise : l'heure proposée et acceptée reste **dans les bornes du segment** ; hors bornes, erreur sous le champ : « Dans ce segment, choisis une heure entre 08:51 et 09:51. »
- Bouton géant : « Enregistrer les horaires ». « Démarrer la séance » : absent tant que le 085-e n'est pas livré.
- Pas de « Carte accompagnateur », pas de conseil « Au ravitaillement… » (propres à la natation seule).

**Justification** : un seul écran pour tous les sports (décision du 09/12) ; la séance se lit de haut en bas dans l'ordre où on la vit ; chaque section dit sa règle dans son titre, ce qui répond d'un coup d'œil à « quand je mange, sur quel segment ».

**Critères d'acceptation (§ 4)**
- [ ] 5 sections dans l'ordre, titres exacts « Natation · rien pendant », « T1 · rien pendant », « Vélo · toutes les N min », « T2 · rien pendant », « Course · toutes les N min » (N = intervalle du segment), avec leurs heures d'horloge.
- [ ] Vélo : aucune prise de glucides avant 15 min de vélo ; une prise peut tomber dans les dernières minutes du vélo. Course : aucune prise dans les 10 premières ni les 15 dernières minutes (tests sur réglages du segment, et test qui échoue si l'écran lit `scheduleFor(CYCLING)` pour le vélo).
- [ ] Compteur d'intervalle par segment, bornes lues dans les réglages du segment ; « Recalculer » d'une section ne change que ses prises.
- [ ] Bidon sur le vélo, flasque sur la course (catalogue des sports) ; aucune ligne de boisson en natation, T1, T2.
- [ ] Le nombre du titre = somme des prises des sections = nombre de badges de la frise.
- [ ] Ajout / déplacement hors des bornes du segment : refusé avec le message, contour corail et icône.
- [ ] Vue Liste au-delà de 130 % : mêmes sections et mêmes actions.
- [ ] Ni « Carte accompagnateur », ni « Démarrer » (jusqu'au 085-e).

---

## 5. Historique et icône — planche 3, écran 4 et planche d'icône

**Proposition**
- **Icône triathlon** `ic_sport_triathlon` (originale, au trait 2 dp, même gabarit 24 dp que les autres) : une vague en bas à gauche, une roue (cercle + moyeu) au centre, une flèche montante en haut à droite, sur une même diagonale : l'enchaînement eau → vélo → course. Toujours accompagnée du mot « Triathlon ». Tracés :
  ```xml
  <vector xmlns:android="http://schemas.android.com/apk/res/android"
      android:width="24dp" android:height="24dp"
      android:viewportWidth="24" android:viewportHeight="24">
      <!-- Triathlon : icône originale du projet (ticket 085-d). -->
      <path android:strokeColor="@android:color/white" android:strokeWidth="2"
          android:strokeLineCap="round" android:strokeLineJoin="round"
          android:pathData="M2,19.5Q3.75,17.7 5.5,19.5T9,19.5" />
      <path android:strokeColor="@android:color/white" android:strokeWidth="2"
          android:pathData="M8.4,12.5a3.6,3.6 0,1 1,7.2 0a3.6,3.6 0,1 1,-7.2 0z" />
      <path android:fillColor="@android:color/white"
          android:pathData="M10.9,12.5a1.1,1.1 0,1 1,2.2 0a1.1,1.1 0,1 1,-2.2 0z" />
      <path android:strokeColor="@android:color/white" android:strokeWidth="2"
          android:strokeLineCap="round" android:strokeLineJoin="round"
          android:pathData="M16.5,7.5L21,3M16.8,3H21V7.2" />
  </vector>
  ```
- **Nom par défaut** d'une séance triathlon saisie à la main : « Triathlon S », « Triathlon M », « Triathlon L », « Triathlon XXL », « Triathlon » (Libre).
- **Liste de l'historique** (et « à venir » de l'accueil) : badge avec l'icône triathlon ; titre = nom ; 2e ligne « Triathlon · M · 2 h 45 » (Libre : « Triathlon · 2 h 45 ») ; mini-jauge fleur sur le **total** prévu (« Prévu : 86 g » tant que le suivi du 085-e n'existe pas).
- **Filtre** par sport de l'historique : une option « Triathlon » apparaît dès qu'une séance triathlon existe ; un triathlon n'apparaît **pas** sous « Vélo » (même si `session.sport` = vélo) (ticket 085-f).
- **Fiche** : en-tête avec l'icône, « Triathlon · M · 2 h 45 », puis le résultat du § 2 (lecture seule).
- **Accueil** (titre en phrase) : « Demain à 08:00, tu fais un triathlon de 2 h 45. » (en cours, 085-e : « tu fais ton triathlon depuis 1 h 12. »).

**Critères d'acceptation (§ 5)**
- [ ] `ic_sport_triathlon` rendu à 16, 20, 24 et 48 dp sans fusion de la roue et de la flèche ; commentaire « icône originale du projet ».
- [ ] Une séance `MULTISPORT` s'affiche partout avec l'icône triathlon et « Triathlon · <format> · <durée totale> », jamais avec l'icône ni le mot « Vélo ».
- [ ] Libellé de l'icône : « Triathlon ».

---

## 6. Tous les textes (tutoiement)

### Saisie
| Clé proposée | Texte |
|---|---|
| `sport_triathlon` | Triathlon |
| `session_triathlon_subtitle` | Natation, vélo, course |
| `session_triathlon_locked_to_single` | Pour passer d'un triathlon à une séance simple, crée une nouvelle séance. |
| `session_triathlon_locked_to_multi` | Pour faire un triathlon, crée une nouvelle séance. |
| `session_tri_format` | Format |
| `session_tri_format_s` / `_m` / `_l` / `_xl` / `_free` | S / M / L / XL / Libre |
| `session_tri_format_none_help` | Choisis un format pour préremplir les segments, ou « Libre » pour tout saisir. |
| `session_tri_format_s_summary` | Sprint · 750 m · 20 km · 5 km · environ 1 h 30 |
| `session_tri_format_m_summary` | Olympique · 1,5 km · 40 km · 10 km · environ 2 h 45 |
| `session_tri_format_l_summary` | Half · 1,9 km · 90 km · 21,1 km · environ 5 h 50 |
| `session_tri_format_xl_summary` | Longue distance · 3,8 km · 180 km · 42,2 km · environ 12 h 30 |
| `session_tri_format_preset_help` | Durées types d'un amateur : ajuste-les à ton allure. |
| `session_tri_format_free_help` | Saisis la durée de chaque segment. Transitions préremplies : %1$s et %2$s min. |
| `session_tri_format_required` | Choisis un format, ou « Libre ». |
| `session_tri_replace_title` | Remplacer par le format %1$s ? |
| `session_tri_replace_text` | Tes durées, distances et transitions seront remplacées par celles du format %1$s. L'intensité et la météo ne changent pas. |
| `session_tri_replace_confirm` / `_cancel` | Remplacer / Annuler |
| `session_tri_chain` | Enchaînement |
| `session_tri_total` | %1$s au total |
| `session_tri_swim` / `_bike` / `_run` | Natation / Vélo / Course à pied |
| `session_tri_t1` / `_t2` | T1 / T2 |
| `session_tri_t1_subtitle` / `_t2_subtitle` | Natation → vélo / Vélo → course |
| `session_tri_transition_count` | %1$d min |
| `session_tri_transition_bounds` | De %1$d à %2$d min. |
| `session_tri_transition_decrease` / `_increase` | Raccourcir %1$s d'une minute / Allonger %1$s d'une minute |
| `session_tri_segment_summary` | %1$s · %2$s · %3$s (durée · distance · intensité ; sans distance : %1$s · %3$s) |
| `session_tri_intensity_level` / `_rpe` / `_if` / `_power` | %1$s / Effort %1$d/10 / IF %1$s / %1$d W |
| `session_tri_duration_missing` | Durée à saisir |
| `session_tri_segment_error` | À corriger |
| `session_tri_collapsed` / `_expanded` | replié / déplié |
| `session_tri_swim_help` | Eau libre, sans ravitaillement : rien n'est prévu pendant la nage. |
| `session_tri_distance_help` | Pour t'y retrouver : le calcul se fait sur la durée. |
| `session_tri_distance_out_of_range` | Distance non plausible (au plus %1$s km). |
| `session_tri_weather` | Météo · pour toute la séance |
| `session_tri_profile_title` | Ton profil |
| `session_tri_profile_values` | %1$s · %2$s · %3$s (ex. « 70 kg · sudation moyenne · intestin non entraîné ») |
| `session_tri_profile_no_weight` | poids non renseigné |
| `session_tri_gut_trained` / `_untrained` | intestin entraîné / intestin non entraîné |
| `session_tri_profile_help` | Pris dans Réglages › Profil sportif, pour tous les segments. |
| `session_tri_error_prefix` | %1$s : %2$s (segment : texte de l'erreur) |

Réutilisés tels quels : « Sport », « Départ », « Heures », « Minutes », « Distance (km) », « Intensité », modes et niveaux, « FTP du profil : %1$d W », message sans FTP, « Calculer », « Recalculer », « Supprimer la séance », « À corriger », « Champ obligatoire. », « Valeur illisible. », textes d'erreur du moteur, « Ce triathlon ne peut pas être calculé : vérifie ses segments. ».

### Résultat
| Clé proposée | Texte |
|---|---|
| `result_tri_subtitle` | Triathlon · %1$s · %2$s (Libre : Triathlon · %2$s) |
| `result_tri_times` | Départ %1$s · fin vers %2$s |
| `result_tri_totals_title` | Sur tout le triathlon |
| `result_tri_nothing_in_swim` | Rien pendant la natation, T1 et T2. |
| `result_tri_segments_title` | Segment par segment |
| `result_tri_segment_times` | %1$s · %2$s – %3$s |
| `result_tri_nothing_during` | Rien pendant |
| `result_tri_swim_text` | Eau libre : tu ne manges ni ne bois en nageant. |
| `result_tri_catch_up` | Dont %1$s g pour rattraper la natation, répartis sur tout le vélo. |
| `result_tri_bike_window` | Premiers glucides %1$s min après le départ du vélo ; l'eau, dès le départ. |
| `result_tri_run_window` | Rien les %1$s premières ni les %2$s dernières minutes. |
| `result_tri_run_cap` | En triathlon, la course est plafonnée à %1$s g/h : après le vélo, ton intestin tolère moins bien de forts apports en courant. |
| `result_tri_run_cap_trained` | En triathlon, la course est plafonnée à %1$s g/h, même avec un intestin entraîné. |
| `result_tri_short_format` | Triathlon court (%1$s ou moins) : entre %2$s et %3$s g/h. |
| `result_tri_nothing_to_take` | Rien à prendre |
| `result_tri_drink_to_thirst` | Bois selon ta soif. |
| `result_tri_short_segment_run` | Course de %1$s min ou moins dans un triathlon court : rien à prendre. Bois selon ta soif. |
| `result_tri_short_segment_bike` | Vélo de %1$s min ou moins dans un triathlon court : rien à prendre. Bois selon ta soif. |
| `result_tri_no_carbs_segment` | Pas de glucides sur ce segment. |
| `result_tri_short_total` | Triathlon de %1$s ou moins : pas besoin de glucides pendant l'effort, tout se joue avant et après. Bois selon ta soif. |
| `result_tri_surplus_title` | Natation pas entièrement rattrapée |
| `result_tri_surplus_text` | Le vélo reprend %1$s g des %2$s g de glucides que tu n'as pas pris en nageant, sans dépasser son plafond de %3$s g/h. Les %4$s g restants ne sont pas reportés : n'essaie pas de les compenser en course. |
| `result_advice_carb_snack_before_start` | Entre 1 h et %1$s min avant le départ |

Réutilisés : « plafonné à %1$s g/h », listes Avant / Après de la natation, « Comment c'est calculé », « Modifier », « Enregistrer la séance », « Composer le ravito », avertissements de chaleur.

### Détail
| Clé proposée | Texte |
|---|---|
| `detail_tri_section_total` | Tout le triathlon |
| `detail_tri_catch_up` | Rattrapage de la natation |
| `detail_tri_catch_up_note` | Besoin de la nage : %1$s g · reporté sur le vélo : %2$s g · non reporté : %3$s g |
| `detail_tri_catch_up_water` | Eau et sodium : jamais reportés |
| `detail_tri_total_cap` | Plafond sur tout le triathlon |
| `detail_tri_total_cap_note` | %1$s g/h × %2$s · non atteint ici |
| `detail_tri_total_cap_applied` | Appliqué : vélo et course réduits |
| `detail_tri_swim_need` | Besoin de la nage (non pris) |
| `detail_tri_swim_need_note` | Rien n'est pris dans l'eau : ce besoin est reporté sur le vélo. |
| `detail_cap_origin_tri_run` | Plafond de la course dans un triathlon (%1$s g/h) ; relevé à %2$s g/h si « intestin entraîné » est coché au profil |
| `detail_cap_origin_tri_run_trained` | Plafond de la course dans un triathlon, relevé à %1$s g/h par « intestin entraîné » coché au profil |
| `detail_cap_origin_tri_short` | Plafond du triathlon court (%1$s g/h) |

### Ravito, horaires, historique
| Clé proposée | Texte |
|---|---|
| `fueling_tri_segment_bike` / `_run` | Vélo / Course |
| `fueling_tri_carry_bike` | Ce que tu emportes sur le vélo · %1$s |
| `fueling_tri_carry_run` | Ce que tu emportes pour la course · %1$s |
| `fueling_tri_run_nothing` | Pas de glucides pour la course. Eau : environ %1$s mL, selon ta soif. (revue PO des points du 085-d1, point 1 ; « Rien à emporter pour la course : bois selon ta soif. » seulement si eau et sodium valent 0) |
| `fueling_tri_nothing_pill` | Rien à prendre |
| `schedule_tri_section_nothing` | %1$s · rien pendant |
| `schedule_tri_section_every` | %1$s · toutes les %2$d min |
| `schedule_tri_section_times` | %1$s – %2$s |
| `schedule_tri_swim_text` | Rien à prendre ni à boire en nageant. |
| `schedule_tri_bike_bounds` | Premiers glucides à %1$s, %2$d min après le départ du vélo. Rien de bloqué en fin de vélo. |
| `schedule_tri_run_bounds` | Rien les %1$d premières ni les %2$d dernières minutes. |
| `schedule_tri_after_segment` | après %1$s de %2$s (ex. « après 15 min de vélo », « après 20 min de course ») |
| `schedule_tri_out_of_segment` | Dans ce segment, choisis une heure entre %1$s et %2$s. |
| `schedule_tri_nothing_drink` | Pas de glucides : bois selon ta soif (repère : %1$s mL). (revue PO des points du 085-d1, point 1 ; « Rien à prendre : bois selon ta soif. » seulement si eau et sodium valent 0) |
| `schedule_tri_band_swim` / `_t1` / `_bike` / `_t2` / `_run` | Nat. / T1 / Vélo / T2 / Course |
| `session_tri_default_name` | Triathlon %1$s (Libre : Triathlon) |
| `history_tri_line` | Triathlon · %1$s · %2$s |
| `history_filter_triathlon` | Triathlon |
| `home_headline_triathlon` | tu fais un triathlon de %1$s. |
| `home_headline_triathlon_since` | tu fais ton triathlon depuis %1$s. |

Contrôle : aucun texte ne parle de froid, d'hypothermie, d'accompagnateur ; aucun volume d'eau chiffré après la séance ; aucun « bois beaucoup ».

---

## Jetons, contrastes, états
- **Aucun nouveau rôle.** Utilisés : `surface`, `surfaceContainer`, `surfaceContainerHighest` (bandes « rien pendant », décoratif), héros, `primary` citron (tuile choisie, fleur `Hero`), tonal + `onContainerAccent` (7,9) / `onContainerVariant` (7,1), `below` jaune pour « Durée à saisir » (`#FFE066` sur carte 13,1) et le bloc `Warning`, `error` corail pour « À corriger » (6,7 sur carte), `tertiary` ambre pour prises et « Composer le ravito » (10,1 sur carte), `inTarget` vert (7,7 sur pastille). Clair : mêmes rôles (024-j § 1.1, tous ≥ 4,5).
- Pastille neutre « Rien pendant » : `#F5F7F5` sur `#2A3037` = 12,3 (sombre) ; `#0E1113` sur `#E3E6E0` = 15,0 (clair).
- **Chargement** du résultat : bloc fantôme héros + 5 lignes fantômes de 56 dp. **Erreur de calcul** : `ErrorBanner` existant. **Vide** : ravito d'un segment sans produit → `EmptyState` existant (« Ajoute un produit ou laisse-toi proposer un plan »).

---

## Questions au porteur (vrais choix)
| # | Question | Ma recommandation |
|---|---|---|
| 1 | **Où choisir « Triathlon »** : (a) grande tuile sous les 4 sports, dans le même groupe ; (b) 5e tuile sur la même rangée (tuiles plus étroites, libellés sur 2 lignes) ; (c) entrée séparée (« Nouveau triathlon » depuis le « + »). | **(a)** : un seul geste « je choisis ce que je fais », aucune tuile existante rétrécie, et le format « une rangée de sports + l'enchaînement » montre que le triathlon n'est pas un 5e sport. |
| 2 | **Noms des formats** : (a) « Sprint, M, 70.3, Ironman » (ta décision du 09/12) ; (b) « S, M, L, XL » + nom courant dans la ligne de résumé (« Half », « Longue distance »). « Ironman » et « 70.3 » sont des **marques déposées** : les afficher dans une appli publiée sur le Play Store est un risque. | **(b)** : vocabulaire de la fédération française, aucun nom de marque, et la ligne de résumé (distances + durée) dit tout de suite de quoi il s'agit. |
| 3 | **Distance et dénivelé par segment** : ils ne changent **pas** le calcul (le moteur se fonde sur la durée ; la distance n'est utilisée qu'en trail). (a) distance seule, facultative, préremplie par le format ; (b) distance + dénivelé (vélo, course) ; (c) ni l'une ni l'autre. | **(a)** : la distance aide à reconnaître sa course et vérifier ses durées ; le dénivelé allongerait le formulaire sans rien changer au plan. |
| 4 | **Composer le ravito** : (a) un écran avec sélecteur Vélo / Course et un seul « Enregistrer » ; (b) deux écrans successifs (vélo, puis course) ; (c) une seule liste avec deux sections et six jauges. | **(a)** : jamais deux jeux de jauges mélangés, l'état de chaque segment visible dans le sélecteur, un seul enregistrement. |

## Points pour l'équipe (pas pour le porteur)
- **PO** : intensité préremplie par format (§ 1.4 : Compétition, IF 0,90 / 0,85 / 0,78 / 0,70) ; bornes de distance (10 / 300 / 100 km) ; bornes des transitions (1 à 30 min) ; textes du § 6 (rattrapage, plafond de la course, format court, « Bois selon ta soif »).
- **Architecte** : situer une erreur du moteur sur son segment (valider chaque `SessionRequest` de segment avant `MultisportEngine`, ou erreurs indexées) ; `carbCapOrigin` à comparer au plafond de la course du triathlon (BUG-211, reste) ; filtre « Triathlon » de l'historique par `session.format` (085-f).
- **Chef de projet** : « Démarrer » masqué pour un triathlon jusqu'au 085-e ; mettre à jour `084-natation.md` § 5 si besoin.

## Décisions du porteur (10/12/2026)
1. « Triathlon » se choisit par une **grande tuile sous les 4 sports** (proposition a).
2. Formats nommés **S, M, L, XL** (et Libre), le nom courant (Sprint, Olympique, mi-distance, longue distance) dans la ligne de résumé ; « Ironman » et « 70.3 » ne s'affichent nulle part dans l'appli (marques déposées). Remplace les noms de la décision du 09/12.
3. Par segment : **distance seule, facultative**, préremplie par le format ; pas de dénivelé ; elle n'est jamais envoyée au moteur.
4. Composer le ravito : **un écran avec sélecteur Vélo · bidon / Course · flasque** (proposition a).
5. (10/12, sur question du PO) Le 4e format s'appelle **XXL** (nomenclature de la Fédération française de triathlon), pas XL : boutons **S, M, L, XXL, Libre** ; résumé XXL « Distance complète · 3,8 km · 180 km · 42,2 km · environ 12 h 30 ». Les corrections de textes et d'intensités préremplies du PO (`docs/revues/2026-12-10-085d-po.md`) et les décisions techniques de l'architecte (`docs/revues/2026-12-10-085d-architecte.md`) s'appliquent à cette maquette et priment sur elle en cas d'écart.
