# Site vitrine de Kerozen — conception

> designer-ux, 08/12/2026. **À valider par le porteur avant toute construction.** Ce document ne contient pas de code de production : il prépare le travail de la personne qui construira le site.
>
> Maquettes : `site-kerozen-mobile.svg` (page d'accueil entière, 390 px de large) et `site-kerozen-bureau.svg` (1440 px de large). En cas d'écart entre une maquette et ce document, **ce document fait foi**.
>
> Charte utilisée (elle fait foi) : `024-j-specs.md` (direction J : couleurs, police, formes des nutriments), `principes.md` (ton, tutoiement), `nom-de-l-appli.md`, `store-icone.svg`. Textes et visuels repris de la fiche Play Store validée le 08/12/2026 : `store-fiche.md`, `store-captures.md`, `store-banniere.svg`, `store-cadre-capture.svg` (dossier `fuel-v18-store/docs/design/`).

## En bref (pour le porteur)

- Le site tient en **une page d'accueil**, qui raconte l'appli dans l'ordre où tu t'en sers : **avant** la sortie (tu prépares au calme), **pendant** (un coup d'œil en plein effort), **après** (tu compares et tu notes ton ressenti). Trois petites pages la complètent : confidentialité, mentions légales, aide et contact.
> **Mise à jour du 10/12/2026 (ticket 121, natation)** : la consigne « natation jamais mentionnée » (porteur, 08/12/2026, point 7) est **levée** : la natation est livrée dans l'appli 1.0.0 (PR #161, 09/12/2026) et le porteur a demandé le 09/12/2026 que le site la présente comme la fiche Play Store (le 10/12/2026 : « tout doit concorder », site, fiche et appli). Le triathlon n'est pas livré : il n'est toujours cité nulle part. Changements : puce « Natation » dans le héros (icône `i-swim`, reprise de l'icône de l'appli 084-j en trait de 2 px comme les trois autres), bloc « 5 bis. Natation » après « Après » (accroche de la capture 7 de la fiche, texte du paragraphe NATATION de `store-fiche.md`, **aucun chiffre de dose**), carte B retitrée « Vélo, course, trail ou natation : à toi de jouer. », capture 8 refaite (4 tuiles), descriptions `meta` / `og:description` alignées sur la description courte de la fiche, une phrase sur la natation dans l'aide (rappels). La carte A garde la capture « Produits » (ancienne capture 7 de la fiche, retirée de la fiche mais toujours vraie dans l'appli) : la capture natation du site s'appelle `capture-natation-*`, pour ne pas confondre les numéros.
> **Note du 11/12/2026 (ticket 125, triathlon, designer-ux)** : le triathlon est livré dans `develop` (085-d4, 123, 124) ; la règle « le triathlon n'est cité nulle part » est **levée**. Le site le présente comme la fiche Play Store : puce « Triathlon » (icône reprise de `ic_sport_triathlon.xml`), bloc « 5 ter. Triathlon » après le bloc Natation (titre = accroche de la nouvelle capture 8 de la fiche, « Ton triathlon, segment par segment. », texte = paragraphe TRIATHLON de `store-fiche.md`, aucun chiffre de dose), carte B retitrée et illustrée par l'écran « Nouvelle séance » à cinq choix (`capture-sports-*`, remplace `capture-8-*`). ~~Tant que le 085-e n'est pas livré, le site dit qu'un triathlon se prépare mais ne se démarre pas (pas de rappels).~~ Le 085-e (séance en cours du triathlon) est livré (décision du porteur du 11/12/2026) : la 4e puce du bloc dit qu'on suit son triathlon en séance (un appui par sport, « Je pars à vélo », « Je pars courir », aucun rappel pendant la natation ni les transitions) et l'aide n'a pas de phrase sur le triathlon. Textes exacts et recadrages : `docs/tickets/125-site-et-fiche-triathlon.md`.

- Il a **le visage de l'appli** : fond sombre, citron pour le bouton, ambre pour les prises, la fleur, l'arche et la gemme, la police Google Sans Flex, le tutoiement.
- Les titres sont **les accroches que tu as déjà validées** pour la fiche Play Store. Le titre principal est celui de la bannière : « Ton ravito d'endurance, calculé et rappelé. »
- Il montre de **vraies captures** de ton téléphone, dans un cadre simple. Aucune fausse maquette. Il manque encore deux captures (la séance en cours et l'historique) : leur place est réservée.
- **Un seul bouton** revient dans la barre du haut, sous le titre et en bas de page : « Télécharger sur Google Play ». Tant que la fiche n'est pas publique, il affiche « Bientôt sur Google Play » et ne mène nulle part.
- Le site est **léger et discret** : pas de cookie, pas de traceur, pas de mesure d'audience, pas de formulaire, pas de compte. Il est pensé d'abord pour le téléphone, puis pour l'ordinateur.
- Il ne promet **rien sur la santé**. Un bloc « À savoir » reprend l'avertissement de la fiche Play Store, et une question dit clairement que Kerozen ne remplace ni un médecin ni un diététicien.
- **Intervals.icu** est cité par son nom, **sans logo**, avec la mention « appli indépendante ».
- De kuko.coach, je n'ai gardé que **le rythme** de la page (détail en partie 1). Aucun texte, aucune couleur, aucune image, aucune mise en page n'en est repris. Rien ne vient de Bike Fuel non plus.

## Ce que tu dois valider

Réponds point par point (oui / non / à revoir). Rien n'est construit avant ta réponse.

1. **Le plan de la page d'accueil** : 12 blocs, dans l'ordre de la partie 3 (héros, trois repères, avant, pendant, après, produits et sports, Intervals.icu, tes données, à savoir, questions, appel final, pied de page).
2. **Les titres** : le titre principal reprend l'accroche de la bannière ; les titres des blocs reprennent les accroches des captures 1 à 8. Rien de nouveau n'est promis.
3. **Un site sombre uniquement**, comme la bannière et les cadres de captures que tu as validés. Pas de version claire au lancement.
4. **Le bouton** : un bouton citron à nous, « Télécharger sur Google Play » (ma recommandation), plutôt que le badge officiel de Google. Le badge reste possible ; il impose ses propres règles (partie 5.3).
5. **Avant la publication de la fiche** : le bouton affiche « Bientôt sur Google Play » et n'est pas cliquable. L'autre choix est d'attendre la fiche publique pour mettre le site en ligne.
6. **Les captures** : les vraies, recadrées (sans la barre d'état du haut ni la barre de navigation Android du bas), dans un cadre sombre simple. Les captures 5 et 6 restent à prendre.
7. **« Natation : en préparation »** : l'annoncer sur le site, ou ne rien dire tant que ce n'est pas livré.
8. **Intervals.icu** : le texte du bloc 7, sans logo, avec « Kerozen est une appli indépendante, sans lien officiel avec Intervals.icu. »
9. **« À savoir »** : le même texte que sur la fiche Play Store. Une relecture par le PO reste conseillée, comme pour la fiche.
10. **Les 7 questions fréquentes** et leurs réponses (bloc 10).
11. **Confidentialité** : une page sur le site, avec le même texte que ta page Google Sites (ma recommandation), ou un simple lien vers la page Google Sites. Dans les deux cas, la page Google Sites reste en ligne : l'appli y renvoie.
12. **Mentions légales** : il me faut de quoi les remplir (qui édite le site, qui l'héberge). Voir partie 4.2.
13. **L'adresse de contact** affichée : hzecreation@gmail.com, celle de la politique de confidentialité.
14. **Français seulement** au lancement.
15. **L'hébergement et l'adresse du site** : les options sont en partie 8.3. C'est toi qui choisis.

---

## 1. Point de départ

### 1.1 Qui vient sur le site, et pour quoi

Le site se lit le plus souvent **sur un téléphone**, après un lien reçu ou trouvé (message d'un ami de club, forum, fiche Play Store). D'où le choix « téléphone d'abord ».

| Visiteur | Ce qu'il cherche | Ce que la page lui donne |
|---|---|---|
| « J'ai vu passer le nom » (téléphone, lien dans un message) | Comprendre en quelques secondes, savoir si c'est gratuit | Le héros : titre, chapeau, « Gratuit, sans pub, sans compte », bouton |
| « Je compare avant d'installer » (vient souvent de la fiche Play Store) | Voir l'appli, savoir ce qu'elle fait de ses données | Blocs 3 à 5 (les écrans), bloc 8 (les données), questions fréquentes |
| « J'utilise déjà l'appli » (lien depuis « À propos ») | De l'aide, la politique de confidentialité | Pied de page : Aide et contact, Confidentialité |
| « Je vérifie le sérieux » (un club, un entraîneur, un service relié comme Intervals.icu) | Qui édite, ce qui est promis, ce qui ne l'est pas | Blocs 7, 8 et 9, mentions légales |

Par rapport aux personas de `docs/besoins.md` : Sophie (pratiquante occasionnelle, veut une réponse simple) trouve tout dans le héros et les trois étapes ; Julien (cycliste « data », Intervals.icu, FTP) dans le bloc 7 et la question 3 ; Claire (trail, digestion) dans les puces de sport et le bloc « Après » ; Marc (triathlon) n'a pour l'instant que la pastille « Natation : en préparation ».

### 1.2 Ce que j'ai retenu de l'inspiration

Source : la page d'accueil de kuko.coach, lue le 08/12/2026. Je n'en garde que la structure.

| Retenu (structure et rythme) | Adapté pour Kerozen |
|---|---|
| Barre du haut très courte : la marque, peu de liens, le bouton | Marque, 4 liens d'ancre sur ordinateur, bouton |
| Héros : un grand titre, une phrase, un seul bouton | Idem, avec une vraie capture de l'accueil |
| « Comment ça marche » en étapes numérotées, chacune avec un écran de l'appli | 3 étapes numérotées (01 à 03) pour la préparation, puis « pendant » et « après » |
| Une section sur les services reliés | Un bloc « Intervals.icu, si tu veux » |
| Des questions fréquentes | 7 questions |
| Un appel final qui répète le bouton | Idem |
| Un pied de page en colonnes : marque, informations légales, contact | Idem |
| Pas de témoignage, pas de chiffre vantard, pas de lettre d'information | Idem : rien à collecter |

**Non repris** : ses textes, son nom, ses couleurs, sa police, ses photos, ses visuels, sa mise en page. Ce qui est propre à Kerozen et que l'inspiration n'a pas : les trois formes des nutriments, le bloc noir « pendant l'effort », le bloc « tes données », le bloc « à savoir ».

## 2. Arborescence

| Page | Adresse proposée | Contenu | Source du texte |
|---|---|---|---|
| Accueil | `/` | La page décrite en partie 3 | Ce document |
| Politique de confidentialité | `/confidentialite/` | Le texte publié, tel quel | `docs/publication/politique-de-confidentialite.md`, partie 1 (déjà en ligne sur Google Sites) |
| Mentions légales | `/mentions-legales/` | Éditeur, hébergeur, marques, pas de cookie | Partie 4.2, à compléter par le porteur |
| Aide et contact | `/aide/` | Adresse de contact et 5 réponses pratiques | Partie 4.3 |
| Page introuvable | `404` | Un message et un retour à l'accueil | Partie 4.4 |

Pas d'autre page : pas de blog, pas d'espace personnel, pas de formulaire.

## 3. La page d'accueil, bloc par bloc

Les textes ci-dessous sont à utiliser tels quels. Typographie française : apostrophe courbe (’), guillemets « » avec espaces insécables, espace insécable avant « : », « ? » et « ! ». Entre un nombre et son unité : espace insécable (règle de `024-j-specs.md` § 1.3).

D'où viennent les messages (tous validés pour la fiche Play Store) :

| Texte du site | Source |
|---|---|
| Titre principal | Accroche de la bannière |
| Chapeau du héros | 1er paragraphe de la description longue |
| Titres des étapes 01, 02, 03 | Accroches des captures 2, 3 et 4 |
| Titre de « Pendant » | Accroche de la capture 5 |
| Titre de « Après » | Accroche de la capture 6 |
| Titres des deux cartes | Accroches des captures 7 et 8 |
| Titre de l'appel final | Accroche de la capture 1 |
| Blocs « Intervals.icu », « Tes données », « À savoir » | Paragraphes du même nom de la description longue |

### 0. Barre du haut

- **But** : dire où l'on est et garder le bouton à portée.
- **Contenu** : la marque (fleur + « Kerozen »), qui ramène en haut de page ; sur ordinateur, 4 liens d'ancre : « Comment ça marche », « Pendant l'effort », « Tes données », « Questions » ; le bouton.
  - *Écart accepté (chef de projet, 08/12/2026, réserve R3 du ticket 117)* : les 4 liens d'ancre ne s'affichent qu'à partir de **1200 px** de large (et non 1024 px), faute de place entre 1024 et 1199 px à côté de la marque et du bouton ; dans cette plage, les mêmes liens restent dans le pied de page.
- **Bouton** : « Télécharger » sur téléphone (bouton tonal, pour laisser la vedette au bouton citron du héros), « Télécharger sur Google Play » sur ordinateur (citron).
- **Comportement** : la barre reste collée en haut au défilement. 64 px de haut sur téléphone, 80 px sur ordinateur. Pas de menu « hamburger » : sur téléphone, les liens sont dans le pied de page.

### 1. Héros

- **But** : dire en cinq secondes ce que fait Kerozen, pour qui, et combien ça coûte.
- **Puces** : « Vélo », « Course à pied », « Trail » (pictogramme + mot).
- **Titre (h1)** : « Ton ravito d’endurance, calculé et rappelé. » La première partie en citron, la seconde en blanc, comme le titre de l'accueil de l'appli.
- **Chapeau** : « Kerozen calcule tes besoins en glucides, en eau et en sodium, compose ton ravito avec tes produits, puis te rappelle chaque prise pendant l’effort. »
- **Bouton principal** : « Télécharger sur Google Play ». Avant la publication : « Bientôt sur Google Play » (partie 6.3).
- **Réassurance** : « Gratuit », « Sans pub », « Sans compte », chacun avec une coche. Dessous : « Pour Android 9 et plus récent. »
- **Visuel** : capture 1 (Accueil). Deux formes de nutriments en décor, discrètes, derrière le téléphone.
- **Téléphone** : tout est empilé ; le titre tient sur 4 lignes ; le bouton prend toute la largeur ; le haut de la capture apparaît dès le premier écran.
- **Ordinateur** : texte à gauche, capture à droite.

### 2. Trois repères, trois formes

- **But** : présenter les trois nutriments et le signe propre à Kerozen (une forme par nutriment).
- **Titre (h2)** : « Trois repères, trois formes. »
- **Texte** : « Glucides, eau, sodium : Kerozen te donne un chiffre par heure pour chacun. Dans l’appli, chaque nutriment a sa forme, pour le reconnaître d’un coup d’œil. »
- **Trois lignes** (un groupe connecté, comme les listes de l'appli) :

| Forme | Titre | Texte |
|---|---|---|
| Fleur citron, « g/h » | Glucides | « Une cible en grammes par heure, selon ton sport, la durée et l’intensité. » |
| Arche tonale, « mL/h » | Eau | « Des millilitres par heure, ajustés à la chaleur du jour et à ta transpiration. » |
| Gemme tonale, « mg/h » | Sodium | « Des milligrammes par heure, selon ta transpiration et la météo. » |

- **Pourquoi aucun chiffre d'exemple ici** : un chiffre isolé pourrait passer pour un conseil. Les chiffres n'apparaissent que dans les captures, où l'on voit qu'ils dépendent de la séance.
- **Téléphone** : 3 lignes empilées. **Ordinateur** : 3 cartes côte à côte.

### 3. Avant : prépare ta sortie au calme

- **But** : montrer la préparation en trois étapes, chacune avec son écran.
- **Étiquette** : « Avant ». **Titre (h2)** : « Prépare ta sortie au calme. » **Texte** : « Trois étapes, la veille ou le matin même. »

| N° | Titre (h3) | Texte | Capture |
|---|---|---|---|
| 01 | « Ce qu’il te faut, heure par heure. » | « Indique ton sport, la durée et l’intensité. La météo du jour peut être récupérée automatiquement, ou saisie à la main. Kerozen estime tes besoins par heure et pour toute la sortie. » | 2 (Résultat) |
| 02 | « Ton ravito, avec tes produits. » | « Compose ton plan avec tes gels, barres, boissons et pastilles, ou laisse l’appli en proposer un à partir de tes favoris et de ton stock. Des jauges montrent si tu es dans la cible, en dessous ou au-dessus. » | 3 (Composer le ravito) |
| 03 | « Chaque prise à la bonne heure. » | « Les prises sont réparties dans le temps, sur une frise que tu peux ajuster. Tu sais quoi prendre, et à quelle heure. » | 4 (Horaires des prises, thème clair) |

- **Téléphone** : les étapes s'empilent (numéro, titre, texte, capture). **Ordinateur** : 3 colonnes, les captures alignées sur une même ligne.
- **Ancre** : `#preparer` (lien « Comment ça marche »).

### 4. Pendant : un coup d’œil, même en plein effort

- **But** : montrer ce qui fait la différence de Kerozen, l'écran de la séance en cours.
- **Forme** : un grand bloc **noir** (`#000000`), à coins très arrondis, qui rappelle l'écran noir de la séance. En haut, l'onde du temps et les perles des prises, reprises de la bannière (seul endroit de la page où l'ambre apparaît, avec le cœur de la marque : l'ambre reste réservé aux prises).
- **Étiquette** : « Pendant ». **Titre (h2)** : « Un coup d’œil, même en plein effort. » **Texte** : « Démarre la séance, même depuis ta montre, et pars : Kerozen te rappelle chaque prise. »
- **Cinq points** (pictogramme, titre, phrase ; « Rappel de départ » ajouté le 27/12/2026 à la demande du porteur, ticket 126, pictogramme cloche `#i-bell`) :

| Titre | Texte |
|---|---|
| Rappel de départ | « À l’heure prévue, une notification « Démarrer » sur ton téléphone ou ta montre : tu peux démarrer la séance sans ouvrir l’appli. » (formulation du porteur, 27/12/2026 : rien ne démarre tout seul) |
| Gros chiffres sur fond noir | « Chrono et compte à rebours lisibles d’un coup d’œil, même en plein soleil. » |
| Quoi prendre, et quand | « Le compte à rebours de la prochaine prise, avec ce qu’il faut prendre. » |
| « Pris » ou « Sauté » | « Deux grands boutons, utilisables avec des gants. » |
| Sur ta montre ou ton compteur | « Les rappels s’y affichent aussi, s’il reçoit les notifications du téléphone. » |

- **Visuel** : capture 5 (Séance en cours). **Pas encore prise** : la maquette montre un emplacement.
- **Téléphone** : titre, capture, puis les 5 points en liste. **Ordinateur** : capture à gauche, texte et points (grille à 2 colonnes, le 5e point seul sur sa ligne) à droite.
- **Ancre** : `#effort`.

### 5. Après : prévu, réalisé, et ton ressenti

- **But** : montrer que l'appli sert aussi à apprendre de ses sorties.
- **Étiquette** : « Après ». **Titre (h2)** : « Prévu, réalisé, et ton ressenti. »
- **Trois lignes à coche** : « Compare le réalisé au prévu, nutriment par nutriment. » · « Note ton ressenti : effort, forme, digestion. » · « Retrouve tes séances dans l’historique, par sport ou par période. »
- **Phrase** : « De quoi ajuster tes prochaines sorties. »
- **Visuel** : capture 6 (Historique, fiche d'une séance, thème clair). **Pas encore prise.**
- **Ordinateur** : texte à gauche, capture à droite (l'inverse du bloc précédent, pour le rythme).

### 6. Tes produits, tes sports

- **But** : dire que l'appli s'adapte (tes produits, ton sport) ; utiliser les captures 7 et 8.
- **Titre (h2)** : « Tes produits, tes sports. »
- **Carte A** — titre : « Tes produits, ton stock. » Texte : « Enregistre tes gels, barres, boissons et pastilles, et suis ton stock si tu veux. Mets en favori ceux que tu emportes : l’appli s’en sert pour te proposer un plan. » Visuel : capture 7 (Produits).
- **Carte B** — titre : « Vélo, course ou trail : à toi de jouer. » Texte : « Choisis ton sport principal au premier lancement, et ajoute les autres si tu en pratiques plusieurs. » Pastille : « Natation : en préparation » (point 7 à valider ; à retirer si tu préfères ne rien annoncer). Visuel : capture 8 (Premier lancement).
- **Forme** : dans chaque carte, la capture dépasse par le bas et la carte la coupe. C'est voulu : on reconnaît l'écran sans allonger la page.
- **Téléphone** : 2 cartes empilées. **Ordinateur** : 2 cartes côte à côte.

### 7. Intervals.icu, si tu veux

- **But** : dire que le lien existe, qu'il est facultatif, et ce qu'il fait exactement.
- **Pastille** : « Facultatif ». **Titre (h2, au style `titre-carte`)** : « Intervals.icu, si tu veux. »
- **Texte** : « Tu planifies tes séances sur Intervals.icu ? Connecte ton compte : Kerozen lit tes séances prévues et pré-remplit le sport, la date, la durée et l’intensité. Il lit ton calendrier, rien d’autre, et n’écrit jamais dans ton compte. L’appli fonctionne très bien sans. »
- **Mention** : « Kerozen est une appli indépendante, sans lien officiel avec Intervals.icu. »
- **Visuel** : un pictogramme original (calendrier avec une flèche), dans un badge tonal. **Pas de logo, pas de rouge Intervals.icu, pas de capture où le logo apparaît.** Le nom s'écrit en toutes lettres, tel que l'éditeur l'écrit.

### 8. Tes données restent sur ton téléphone

- **But** : tenir la promesse « sans pub, sans compte » jusqu'au bout.
- **Titre (h2)** : « Tes données restent sur ton téléphone. »
- **Quatre points** (groupe connecté) :

| Pictogramme | Titre | Texte |
|---|---|---|
| Personne barrée | Pas de compte, pas de pub | « Rien à créer, aucune publicité, aucun traceur. » |
| Téléphone | Tout reste sur ton téléphone | « Et dans la sauvegarde Android, si tu l’as activée. Tu peux exporter tes données dans un fichier, les réimporter ou tout supprimer. » |
| Deux flèches | Deux échanges réseau, pas plus | « La météo, avec Open-Meteo : ta position est arrondie à environ 1 km et n’est jamais conservée. Et Intervals.icu, si tu l’as connecté. » |
| Réseau barré | Ça marche sans réseau | « Calculs, ravito, horaires, rappels et historique. » |

- **Bouton secondaire** (contour) : « Lire la politique de confidentialité ».
- **Ligne** : « Ce site non plus ne te suit pas : ni cookie, ni traceur, ni mesure d’audience. »
- **Ancre** : `#donnees`.

### 9. À savoir

- **But** : dire ce que l'appli n'est pas. Obligatoire sur la page d'accueil, pas seulement dans les mentions légales.
- **Forme** : le bloc « À savoir » de l'appli (pictogramme d'information citron, titre, texte). Le texte est en **couleur de texte principale** et à la taille du texte courant : ce n'est pas une petite ligne grise.
- **Titre (h2, au style `titre-carte`)** : « À savoir »
- **Texte** (celui de la fiche Play Store, sans changement) : « Les quantités proposées sont des estimations générales, calculées à partir de méthodes publiées et de tes réglages. Ce sont des repères, pas des prescriptions : elles ne remplacent pas l’avis d’un médecin ou d’un diététicien. Kerozen s’adresse aux adultes. Demande un avis médical si tu as une maladie ou un traitement qui agit sur la glycémie, les reins, le cœur ou la tension, si tu es enceinte ou si tu as des troubles du comportement alimentaire. Boire bien plus que nécessaire peut être dangereux. Teste toujours une nouvelle stratégie à l’entraînement, jamais le jour d’une course. »
- **Règle de rédaction pour tout le site** : aucun mot qui promet un résultat (« performance », « éviter la fringale », « optimal », « santé », « sûr »). L'appli « calcule », « estime », « propose », « rappelle ».

### 10. Questions fréquentes

- **But** : lever les dernières hésitations.
- **Titre (h2)** : « Questions fréquentes »
- **Forme** : 7 lignes dépliables, fermées à l'arrivée (la maquette montre la première ouverte pour illustrer l'état ouvert).

| # | Question | Réponse |
|---|---|---|
| 1 | Kerozen est-il vraiment gratuit ? | Oui. L’appli est gratuite, sans publicité et sans compte à créer. |
| 2 | Sur quels téléphones fonctionne-t-il ? | Sur les téléphones Android, à partir d’Android 9. Il n’existe pas de version iPhone. |
| 3 | Faut-il un capteur de puissance ou une montre ? | Non. Sans capteur, tu indiques la durée et l’intensité ressentie. Si tu connais ta FTP, tu peux aussi calculer à partir de la puissance. Une montre n’est pas nécessaire : les rappels arrivent sur ton téléphone. |
| 4 | Est-ce que ça marche sans réseau ? | Oui. Calculs, ravito, horaires, rappels et historique fonctionnent sans réseau. La connexion ne sert qu’à récupérer la météo et, si tu l’as connecté, tes séances Intervals.icu. |
| 5 | D’où viennent les chiffres ? | De méthodes publiées et de tes réglages. L’appli détaille le calcul et ses sources dans Réglages, « Comment c’est calculé ». Ce sont des estimations, à ajuster selon tes sensations. |
| 6 | Kerozen remplace-t-il un médecin ou un diététicien ? | Non. Les quantités proposées sont des repères, pas des prescriptions. En cas de maladie, de traitement ou de doute, demande l’avis d’un professionnel de santé. |
| 7 | Comment récupérer ou supprimer mes données ? | Dans Réglages, « Mes données » : tu peux les exporter dans un fichier, les importer sur un autre téléphone ou tout supprimer. Désinstaller l’appli efface aussi ses données du téléphone. |

- **Lien** : « Une autre question ? Écris-nous » (vers la page Aide et contact).
- **Ancre** : `#questions`.

### 11. Appel final

- **But** : redonner le bouton à qui a tout lu.
- **Forme** : une grande carte en dégradé (celui du bloc héros de l'appli), la marque, des formes en décor.
- **Titre (h2)** : « Ta prochaine sortie, déjà préparée. »
- **Texte** : « Installe Kerozen, choisis ton sport et planifie ta première séance. »
- **Bouton** : « Télécharger sur Google Play ». **Réassurance** : « Gratuit · Sans pub · Sans compte ».

### 12. Pied de page

- **Marque** et phrase : « Appli Android de ravito d’endurance. Gratuite, sans pub, sans compte. »
- **Colonne « L’appli »** : Comment ça marche · Pendant l’effort · Questions fréquentes · Kerozen sur Google Play.
- **Colonne « Informations »** : Politique de confidentialité · Mentions légales · Aide et contact.
- **Colonne « Contact »** : l'adresse de contact (lien `mailto:`).
- **Lignes légales** : « Kerozen n’est pas affilié à Intervals.icu. Données météo : Open-Meteo.com. » · « Google Play est une marque de Google LLC. » · « © 2026 hze creation ».
- **Téléphone** : libellés courts (« Questions », « Google Play », « Confidentialité ») ; deux colonnes de liens, chaque lien dans une zone de 48 px de haut.

## 4. Les pages annexes

Même barre du haut et même pied de page que l'accueil. Une colonne de texte de 680 px de large au plus, titres en Google Sans Flex 800 arrondi, texte courant à 16 px (18 px sur ordinateur). Un lien « Revenir à l’accueil » en haut.

### 4.1 Politique de confidentialité

Le texte existe et il est publié : `docs/publication/politique-de-confidentialite.md`, partie 1, en ligne sur https://sites.google.com/view/kerozen-confidentialite. L'appli (« À propos ») et la Play Console renvoient à cette adresse.

> **Note du 09/12/2026 (ticket 120, décision du porteur)** : l'option A est en place. La page du site, https://kerozen.pages.dev/confidentialite, devient la référence : la Play Console la déclare et l'appli y renvoie. La page Google Sites reste en ligne comme copie (anciennes versions de l'appli, Intervals.icu) ; la règle « reporté aux deux endroits le même jour » s'applique.

Deux façons de faire, au choix du porteur :

| | A. Page sur le site (recommandé) | B. Lien vers Google Sites |
|---|---|---|
| Ce que voit le visiteur | Le texte dans la charte de Kerozen, sans quitter le site | Une page Google Sites, d'aspect différent, servie par Google avec ses propres cookies (et, selon les cas, son bandeau) : à constater sur ta page |
| Travail | Copier le texte, sans le changer | Aucun |
| Risque | Deux copies à garder identiques | Le site dit « ni cookie, ni traceur » et renvoie vers une page qui, elle, dépend de Google |
| Page Google Sites | **Reste en ligne**, inchangée : l'appli déjà installée y renvoie | Reste la seule version |

Avec l'option A : une seule source (le fichier du dépôt), et la règle « toute modification du texte est reportée aux deux endroits le même jour ». Plus tard, une mise à jour de l'appli pourra pointer vers la page du site (un ticket à part, hors de ce document).

À ajouter au texte de la politique, par le PO, quelle que soit l'option : un court paragraphe sur le site lui-même (« Ce site ne dépose aucun cookie et ne mesure pas son audience. Comme tout site, son hébergeur reçoit l'adresse IP de l'appareil qui le consulte. »), une fois l'hébergeur choisi.

### 4.2 Mentions légales

En France, un site doit dire qui l'édite et qui l'héberge (loi du 21 juin 2004 pour la confiance dans l'économie numérique, article 1-1 depuis 2024 : **à vérifier sur Légifrance**, je ne suis pas juriste). Trame proposée :

1. **Éditeur du site** : nom ou dénomination (hze creation), statut, adresse, e-mail ; directeur de la publication. Un particulier qui édite un site à titre non professionnel peut ne pas publier son nom ni son adresse, à condition de les avoir donnés à son hébergeur : à vérifier selon ta situation.
2. **Hébergeur** : nom, adresse, téléphone (obligatoires dans tous les cas).
3. **Propriété intellectuelle** : le nom Kerozen, l'icône, les textes et les visuels du site ; Intervals.icu, Google Play, Android et Open-Meteo appartiennent à leurs propriétaires ; police Google Sans Flex, sous licence SIL Open Font License 1.1.
4. **Données personnelles et cookies** : le site ne dépose aucun cookie et n'utilise aucun traceur ; renvoi vers la politique de confidentialité.
5. **Santé et responsabilité** : le texte « À savoir ».
6. **Contact** : l'adresse de contact.

### 4.3 Aide et contact

- **Titre** : « Aide et contact »
- **Contact** : « Une question, un bug, une idée ? Écris à hzecreation@gmail.com. » Puis : « Pour un bug, indique la version de l’appli (Réglages, « À propos »), ton téléphone et ta version d’Android. N’envoie pas d’informations sur ta santé. »
- **Avant d’écrire** (5 réponses courtes, libellés de l'appli vérifiés dans le code) :

| Question | Réponse |
|---|---|
| Les rappels n’arrivent pas, ou en retard | Ouvre Réglages, « Rappels & batterie » : l’appli y montre ce qui bloque et te laisse tester un rappel. |
| Je change de téléphone | Réglages, « Mes données » : exporte tes données, puis importe le fichier sur le nouveau téléphone. La connexion à Intervals.icu est à refaire. |
| Je veux tout supprimer | Réglages, « Mes données », « Supprimer toutes mes données ». C’est définitif. |
| Connecter ou déconnecter Intervals.icu | Réglages, « Intervals.icu ». |
| Comprendre un chiffre | Réglages, « Comment c’est calculé ». |

- **Ligne** : « Kerozen ne donne pas d’avis médical. Pour une question de santé, adresse-toi à un professionnel de santé. »
- Pas de formulaire : un formulaire collecterait des données et demanderait un serveur.

### 4.4 Page introuvable

« Cette page n’existe pas, ou plus. » Bouton : « Revenir à l’accueil ». Une grande forme tonale (la gemme) en illustration, comme les états vides de l'appli.

## 5. La charte appliquée au web

Les valeurs viennent de `024-j-specs.md` (thème sombre). Rien n'est inventé, sauf ce qui est marqué « web ».

### 5.1 Couleurs et contrastes

Contrastes WCAG 2.1 recalculés pour chaque paire utilisée (luminance relative). Seuil AA : 4,5 pour un texte, 3 pour un grand texte ou un élément d'interface.

| Rôle | Valeur | Usage sur le site |
|---|---|---|
| `fond` | `#0A0C0F` | Fond de page |
| `fond-haut` (web) | `#15191D` → `#0A0C0F` | Dégradé du héros, repris de la bannière |
| `carte` | `#181C20` | Cartes, lignes des groupes connectés, formes de décor |
| `carte-haute` | `#1E2329` | Puces, pastilles neutres, badges ronds du bloc noir |
| `filet` | `#2A3037` | Filets, liseré des captures, contour du bloc noir (décoratif) |
| `noir` | `#000000` | Bloc « Pendant l'effort » uniquement |
| `carte-hero` | `#1F252A` → `#15191D` | Dégradé de la carte de l'appel final |
| `texte` | `#F5F7F5` | Titres, texte principal |
| `texte-2` | `#A0A8B0` | Texte secondaire, contour du bouton secondaire |
| `citron` | `#C8F03C` | Bouton principal, liens, 1re ligne des titres, coches, numéros |
| `encre` | `#0A0C0F` | Texte sur citron |
| `tonal` | `#36451A` | Étiquettes « Avant / Pendant / Après », badges, bouton de la barre sur téléphone |
| `sur-tonal` | `#CFDCA6` | Texte secondaire sur tonal |
| `ambre` | `#FFB870` | Perles des prises (onde) et cœur de la marque, rien d'autre |

| Texte | Sur | Contraste | AA |
|---|---|---|---|
| `texte` `#F5F7F5` | `fond` `#0A0C0F` | 18,2 | oui |
| `texte` | `carte` `#181C20` | 15,9 | oui |
| `texte` | `carte-haute` `#1E2329` | 14,7 | oui |
| `texte` | `#15191D` (haut du héros) | 16,4 | oui |
| `texte` | `#1F252A` (haut de la carte finale) | 14,4 | oui |
| `texte` | `noir` | 19,5 | oui |
| `texte` | `tonal` `#36451A` | 9,6 | oui |
| `texte-2` `#A0A8B0` | `fond` | 8,1 | oui |
| `texte-2` | `carte` | 7,1 | oui |
| `texte-2` | `carte-haute` | 6,6 | oui |
| `texte-2` | `#15191D` | 7,3 | oui |
| `texte-2` | `#1F252A` | 6,4 | oui |
| `texte-2` | `noir` | 8,7 | oui |
| `citron` `#C8F03C` | `fond` | 14,9 | oui |
| `citron` | `carte` | 13,0 | oui |
| `citron` | `carte-haute` | 12,0 | oui |
| `citron` | `#15191D` | 13,4 | oui |
| `citron` | `#1F252A` | 11,8 | oui |
| `citron` | `noir` | 16,0 | oui |
| `citron` | `tonal` | 7,9 | oui |
| `encre` `#0A0C0F` | `citron` | 14,9 | oui |
| `sur-tonal` `#CFDCA6` | `tonal` | 7,1 | oui |
| `ambre` `#FFB870` | `noir` / `fond` | 12,3 / 11,5 | oui (décor) |
| contour `texte-2` du bouton secondaire | `fond` | 8,1 | oui (≥ 3) |
| contour de focus `texte` | `fond` / `carte` / `noir` | ≥ 15,9 | oui (≥ 3) |
| liseré `filet` | `fond` / `noir` | 1,5 / 1,6 | décoratif, ne porte aucune information |

Règles reprises de la charte : le citron n'est jamais posé sur une surface claire ; l'ambre ne sert qu'aux prises ; un nutriment n'a pas de couleur, il a une forme ; une information n'est jamais portée par la couleur seule (un lien placé dans un texte ou seul sur sa ligne est souligné, les coches accompagnent un mot). Titres sur deux lignes ou en deux temps : le premier temps en citron, le second en blanc, comme le titre de l'accueil de l'appli.

**Thème clair** : non prévu au lancement (point 3 à valider). Les jetons clairs existent dans `024-j-specs.md` si le porteur le veut plus tard. Déclarer `color-scheme: dark` et `theme-color` `#0A0C0F`.

### 5.2 Typographie

Police **Google Sans Flex** (licence SIL OFL 1.1), **hébergée avec le site** : aucun appel à Google Fonts, pour qu'aucune adresse IP ne parte chez un tiers. Un fichier variable au format woff2, réduit aux caractères latins et aux deux axes utiles (graisse 400 à 800, arrondi `ROND` 0 à 100). Repli : police du système (`system-ui`, `Segoe UI`, `Roboto`, `Arial`). Chiffres tabulaires (`font-variant-numeric: tabular-nums`).

| Style | Téléphone (px / interligne) | Ordinateur | Graisse | Arrondi | Usage |
|---|---|---|---|---|---|
| `titre-1` | 42 / 46 | 72 / 76 | 800 | 100 | Titre du héros |
| `titre-2` | 28 / 34 | 48 / 54 | 800 | 100 | Titres de blocs |
| `titre-3` | 24 / 30 | 28 / 34 | 800 | 100 | Titres d'étapes |
| `titre-carte` | 22 / 28 | 26 / 32 | 800 | 100 | Titres de cartes, noms des nutriments, « À savoir », « Intervals.icu, si tu veux. » |
| `titre-point` | 16 / 22 | 18 / 24 | 800 | 100 | Titres des points |
| `chapeau` | 17 / 26 | 20 / 32 | 400 | 0 | Chapeau du héros |
| `texte` | 16 / 24 | 16 / 24 (18 / 28 sous un titre de bloc) | 400 | 0 | Texte courant |
| `texte-petit` | 15 / 22 | 15 / 22 | 400 | 0 | Texte dans les cartes |
| `mention` | 14 / 20 | 14 / 20 | 400 (600 dans une pastille) | 0 | Mentions, pastilles, pied de page |
| `bouton` | 18 | 20 (15 dans la barre) | 800 | 100 | Libellé du bouton principal |
| `question` | 16 / 22 | 18 / 24 | 700 | 0 | Questions de la FAQ |

Jamais moins de 14 px. Le texte courant fait au moins 16 px sur téléphone. Tailles en `rem`, pour suivre le réglage de taille de l'utilisateur. Largeur de lecture : 75 caractères par ligne au plus.

Repères pour une taille fluide entre 390 et 1440 px : `titre-1` `clamp(2.625rem, 1.5rem + 4.6vw, 4.5rem)` ; `titre-2` `clamp(1.75rem, 1.25rem + 2vw, 3rem)` ; `titre-3` `clamp(1.5rem, 1.35rem + 0.6vw, 1.75rem)` ; `chapeau` `clamp(1.0625rem, 1rem + 0.3vw, 1.25rem)`.

### 5.3 Espacements, grille, formes

- Grille de 4 px. Pas : 4, 8, 12, 16, 20, 24, 32, 40, 48, 64, 96, 120.
- **Téléphone** : marges de 20 px, contenu sur 350 px à 390 px de large ; 96 px entre deux blocs ; 12 px entre deux cartes ; 4 px dans un groupe connecté.
- **Ordinateur** : contenu de 1200 px au plus, centré ; 120 px entre deux blocs ; 24 px entre deux cartes ; 48 px entre deux colonnes.
- **Coins** (jetons de l'appli) : 8 (intérieur d'un groupe connecté), 16 (badge), 24 (carte, extrémités d'un groupe), 36 (bloc noir et carte finale sur téléphone), 48 (les mêmes sur ordinateur, valeur web), plein (boutons, pastilles).
- **Ombres** : aucune (thème sombre : la profondeur vient des surfaces).
- **Bouton Play Store, deux possibilités** (point 4) :
  - *Bouton à nous* (recommandé) : pilule citron, pictogramme de téléchargement, libellé « Télécharger sur Google Play ». « Google Play » y est écrit comme un nom, sans logo. Ajouter au pied de page : « Google Play est une marque de Google LLC. »
  - *Badge officiel de Google* : à utiliser tel quel (ni couleur, ni proportions, ni texte modifiés), en version française, avec autour un espace libre d'un quart de sa hauteur, et la mention légale de Google. Règles à relire sur la page officielle des badges au moment de la construction.

### 5.4 Composants

| Composant | Rôle et anatomie | Variantes et états | Tailles |
|---|---|---|---|
| `BarreHaut` | Marque, liens d'ancre (ordinateur), bouton | Collée en haut ; un filet `filet` apparaît dessous dès qu'on défile (facultatif, sans script : sinon filet permanent) | 64 px (téléphone), 80 px (ordinateur) |
| `Marque` | Fleur citron, anneau encre, cœur ambre, puis « Kerozen » | Lien vers le haut de la page | Fleur 28 à 32 px ; 52 à 60 px dans la carte finale |
| `Bouton` | Pictogramme facultatif + libellé | `Principal` (citron, libellé encre), `Tonal` (tonal, libellé citron), `Contour` (contour `texte-2`, libellé `texte`), `Bientôt` (fond `carte-haute`, libellé `texte-2`, non cliquable). États : survol (voile de la couleur du libellé à 8 %), appui (voile à 12 %), focus (contour `texte` de 2 px, décalé de 3 px) | 58 px de haut (téléphone, pleine largeur), 64 px (ordinateur, largeur au contenu), 44 à 48 px dans la barre ; zone tactile ≥ 48 px |
| `Puce` | Pictogramme 16 px + mot | Sport (héros), neutre (« Facultatif », « Natation : en préparation ») | 28 à 36 px de haut, coins pleins ; non cliquable |
| `Etiquette` | Mot sur fond tonal : « Avant », « Pendant », « Après » | — | 28 à 30 px de haut |
| `Reassurance` | Coche citron + mot, trois fois | Sur une ligne ; passe à la ligne sans couper un mot | 15 à 16 px |
| `FormeNutriment` | Fleur, arche ou gemme (tracés de `024-j-specs.md` § 1.4), unité dedans | `Hero` (citron, unité encre) pour la fleur ; `Tonal` (unité `texte`) pour l'arche et la gemme | 80 px (téléphone), 92 px (ordinateur) |
| `GroupeConnecte` | Lignes ou cartes séparées de 4 px, coins extérieurs 24, intérieurs 8 | Vertical (téléphone), horizontal ou grille 2 × 2 (ordinateur) | Marge intérieure 16 à 24 px |
| `Etape` | Numéro (pastille, chiffres citron), titre, texte, capture | — | Capture de 250 px de large (téléphone), 300 px (ordinateur) |
| `CadreCapture` | Capture recadrée, coins arrondis, liseré `filet` (même couleur que le gabarit du Play Store ; coins un peu plus ronds, parce que la capture est affichée plus petite) | Entière, ou coupée par le bas d'une carte | Coins = 10 % de la largeur ; liseré = 1,7 % de la largeur (4 à 6 px) |
| `Point` | Pictogramme dans un badge, titre, phrase | Badge rond `carte-haute` (bloc noir), badge carré arrondi tonal (bloc données) | Badge 40 à 48 px, pictogramme 22 à 26 px |
| `BlocNoir` | Fond `#000000`, contour `filet` 1 px, coins 36 ou 48 | — | Marges extérieures de 8 px (téléphone), 40 px (ordinateur) |
| `Onde` | Onde citron (temps écoulé), piste plate, perles (prises faites en citron, prise en cours en ambre plein, prises à venir en anneau ambre) | **Fixe**, décorative | 312 px (téléphone), 600 px (ordinateur) |
| `BlocInfo` | Pictogramme d'information citron, titre, texte | — | Coins 24, marge intérieure 24 à 40 px |
| `Question` | Ligne dépliable : question, chevron ; réponse dessous | Fermée, ouverte (chevron vers le haut), focus | ≥ 64 px de haut ; la ligne entière est cliquable |
| `CarteFinale` | Dégradé `carte-hero`, marque, titre, texte, bouton, réassurance, formes de décor | — | Coins 36 ou 48 |
| `PiedDePage` | Marque, phrase, colonnes de liens, lignes légales | 2 colonnes de liens (téléphone), 4 colonnes (ordinateur) | Liens dans une zone de 48 px de haut sur téléphone |

### 5.5 Pictogrammes

Dessinés pour le site, au trait de 2 px, bouts ronds, sur une grille de 24 px, de la même famille que ceux des planches de la direction J. En SVG dans la page (pas de police d'icônes, pas de fichier tiers). Liste : vélo, course, trail, coche, téléchargement, chevrons, information, calendrier avec flèche (Intervals.icu), personne barrée, téléphone, deux flèches, réseau barré, œil, minuteur, coche et croix, montre. Un pictogramme accompagne toujours un mot : il est masqué aux lecteurs d'écran (`aria-hidden`).

### 5.6 États

| Situation | Ce qu'on voit |
|---|---|
| Image pas encore chargée | Un rectangle `carte` aux bonnes proportions (largeur et hauteur déclarées) : la page ne saute pas |
| Image absente | Le texte alternatif, sur le rectangle `carte` |
| Police pas encore chargée | La police du système, puis Google Sans Flex (`font-display: swap`), sans texte invisible |
| Fiche Play Store pas encore publique | Bouton `Bientôt` : « Bientôt sur Google Play », non cliquable, partout où le bouton apparaît |
| Sans JavaScript | Tout fonctionne : la page n'en a pas besoin |
| Page introuvable | La page 404 de la partie 4.4 |
| Texte agrandi à 200 % | Les blocs s'empilent, aucun mot coupé, aucun défilement horizontal |
| Animations réduites demandées par l'utilisateur | Aucune animation (il n'y en a de toute façon que sur le survol) |

## 6. Comportements

### 6.1 Largeurs

| Largeur | Mise en page |
|---|---|
| Jusqu'à 599 px | Maquette mobile : une colonne, marges de 20 px |
| 600 à 1023 px | La maquette mobile, sur une colonne de 560 px au plus, centrée ; les deux cartes du bloc 6 et les points du bloc 8 passent sur 2 colonnes |
| 1024 px et plus | Maquette bureau : contenu de 1200 px au plus, marges d'au moins 40 px |

À vérifier à 360, 390, 768, 1024 et 1440 px de large.

### 6.2 Navigation

- Les liens d'ancre font défiler jusqu'au bloc ; prévoir une marge de défilement égale à la hauteur de la barre, pour que le titre ne passe pas dessous.
- Défilement doux seulement si l'utilisateur n'a pas demandé moins d'animations.
- Un lien « Aller au contenu » invisible, qui apparaît au clavier, avant la barre.
- Les liens vers l'extérieur (Play Store, page Google Sites) s'ouvrent dans le même onglet.

### 6.3 Le bouton Play Store

- L'adresse de la fiche est écrite **à un seul endroit** du site. Forme attendue, à confirmer par le porteur : `https://play.google.com/store/apps/details?id=com.hze.kerozen`.
- Tant que cette adresse est vide : état `Bientôt` partout, et le lien « Kerozen sur Google Play » du pied de page est retiré.
- Le jour où l'adresse est renseignée : tous les boutons deviennent actifs d'un coup. Aucun autre changement.

### 6.4 Mouvement

Sobre, comme l'appli : pas d'animation continue, pas d'apparition au défilement, pas de carrousel automatique, pas de vidéo en lecture automatique. Seulement un changement de 150 ms au survol et à l'appui.

## 7. Images et textes alternatifs

### 7.1 Préparer les captures

- Source : les captures du téléphone du porteur (1440 × 3120), les mêmes que pour la fiche Play Store, dans le même ordre (1 à 8).
- Recadrage : retirer la barre d'état (120 px en haut) et la barre de navigation Android (168 px en bas). Il reste 1440 × 2832. Sur le web, la limite de proportions de Google Play ne s'applique pas : la capture reste entière en largeur.
- Le cadre (coins, liseré) est fait par le site, pas dessiné dans l'image.
- Exporter chaque capture en 480, 720 et 960 px de large, en WebP (ou AVIF) avec un repli PNG.
- Règles de `store-captures.md` inchangées : aucune donnée personnelle, aucune marque tierce, aucun logo (Intervals.icu compris), chiffres non retouchés, même séance d'exemple sur les captures 1 à 5.
- Dans les maquettes, les captures sont **référencées** depuis `C:\DEV\claude\cap\` (elles ne sont pas dans le dépôt). Une fois les captures définitives prêtes, les copier dans le dépôt et corriger les 8 chemins en tête de chaque maquette.

Remarques sur les captures brutes du 08/12/2026 (utiles aussi pour la fiche Play Store) :
- Captures 2, 3, 7 et 8 : des icônes de notification sont visibles dans la barre d'état. Sans effet sur le site (elle est recadrée), mais `store-captures.md` demande une barre propre pour le Play Store.
- Capture 4 : une ligne de texte est coupée sous la barre du haut (écran défilé).
- **À vérifier** : les textes semblent affichés à environ 80 % de leur taille prévue (par exemple, le « 50 » de l'accueil, prévu à 36 sp, mesure environ 20 dp de haut au lieu de 26). La taille de police du téléphone est peut-être réglée sous 100 %, alors que `store-captures.md` demande 100 %. C'est une estimation faite sur les images.
- Capture 1 : la séance s'appelle « Vélo » et la liste du jour est vide ; `store-captures.md` prévoyait un nom de sortie et deux ou trois autres séances. Au choix du porteur.

### 7.2 Textes alternatifs

À ajuster si une capture change (les chiffres cités doivent être ceux de l'image).

| Image | Texte alternatif |
|---|---|
| Marque (barre du haut, pied de page) | « Kerozen, retour à l’accueil » (sur le lien) ; l'image elle-même est décorative |
| Capture 1 | « Écran d’accueil de Kerozen : demain à 08:30, tu roules 2 h 30. Besoins par heure : 50 g de glucides, 300 mL d’eau, 255 mg de sodium. Bouton Démarrer. » |
| Capture 2 | « Écran Résultat pour une sortie vélo de 2 h 30 : 125 g de glucides, 750 mL d’eau et 638 mg de sodium au total. » |
| Capture 3 | « Écran Composer le ravito : trois jauges dans la cible, et un plan fait d’une barre, d’une boisson et de pastilles de sel. » |
| Capture 4 | « Écran Horaires des prises : les prises placées sur une frise du temps, et le détail de la prise prévue à 40 minutes. » |
| Capture 5 | « Écran de la séance en cours, sur fond noir : chrono, compte à rebours de la prochaine prise, grands boutons Pris et Sauté. » |
| Capture 6 | « Fiche d’une séance terminée : prévu et réalisé pour chaque nutriment, et ressenti noté. » |
| Capture 7 (Produits, carte A ; plus dans la fiche depuis le 09/12) | « Écran Produits : les favoris, avec leurs apports et leur stock. » |
| ~~Capture 8 (refaite le 10/12, ticket 121)~~ | Retirée le 11/12/2026 (ticket 125) : fichiers `capture-8-*` supprimés |
| Capture sports (carte B, `capture-sports-*`, ticket 125) | « Écran Nouvelle séance : choix entre vélo, course à pied, trail, natation et triathlon. Le triathlon est choisi, au format M, environ 2 h 45. » |
| Capture natation (bloc 5 bis, ticket 121) | « Carte accompagnateur d’une séance de natation en eau libre, départ à 08:00 : quatre arrêts, de 09:00 à 10:30, avec pour chacun la boisson à tendre et les gels. » (pas de chiffre de dose dans le texte, CA3 du 121) |
| Capture triathlon (bloc 5 ter, `capture-triathlon-*`, ticket 125) | « Écran Horaires des prises d’un triathlon M, départ à 17:15 : rien pendant la natation ni pendant T1, puis une prise toutes les 20 minutes sur le vélo, premiers glucides à 18:06. » (aucun chiffre de dose) |
| Formes de décor, onde, pictogrammes, formes des nutriments du bloc 2 | Aucun (`alt=""` ou `aria-hidden`) : le mot est écrit à côté |

## 8. Recommandations pour la construction

### 8.1 Un site statique, sans rien de caché

- Des pages HTML et une feuille de style. **Aucun JavaScript nécessaire** : la FAQ utilise l'élément dépliable du navigateur (`details`), la barre du haut tient avec `position: sticky`.
- **Aucune requête vers un tiers** : pas de Google Fonts, pas de mesure d'audience, pas de carte, pas de vidéo intégrée, pas de bouton de réseau social, pas de fenêtre de discussion. Police, images et pictogrammes sont servis par le site.
- **Aucun cookie, aucun stockage** dans le navigateur. Donc pas de bandeau de cookies.
- Structure : un seul `h1`, les titres dans l'ordre, les zones `header`, `nav`, `main`, `footer`, `lang="fr"`.
- Poids visé sur téléphone, page d'accueil : 700 Ko au plus au premier chargement (police ≤ 120 Ko, styles ≤ 25 Ko, capture du héros ≤ 60 Ko, les autres images chargées à l'approche).
- Partage et recherche : titre « Kerozen — ton ravito d’endurance, calculé et rappelé » ; description « Appli Android gratuite, sans pub, sans compte : glucides, eau et sodium par heure, ravito avec tes produits, rappels pendant l’effort. Vélo, course, trail. » ; une image de partage de 1200 × 630 tirée de la bannière (à produire) ; l'icône du site tirée de `store-icone.svg` ; un plan du site des 4 pages.
- Si l'hébergeur le permet : en-têtes de sécurité (politique de contenu limitée au site lui-même, pas de chargement dans un cadre tiers).

### 8.2 Ce que ça ne change pas dans l'appli

Rien. Le site ne touche ni au code ni à la fiche Play Store. Deux suites possibles, chacune à décider à part : renseigner l'adresse du site dans la Play Console (champ « Site web ») ; ajouter un lien vers le site dans « À propos ».

### 8.3 Hébergement : les options (au porteur de choisir)

| Option | Coût | Pour | Contre |
|---|---|---|---|
| GitHub Pages | Gratuit | Déjà dans les habitudes du projet (GitHub Actions) ; HTTPS ; mise à jour par simple envoi de fichiers ; domaine personnel possible | Demande un dépôt public en offre gratuite (un petit dépôt à part pour le site) ; pas d'en-têtes de sécurité réglables ; hébergeur américain |
| Cloudflare Pages ou Netlify | Gratuit dans leurs limites | HTTPS ; dépôt privé possible ; en-têtes réglables ; domaine personnel possible | Un compte de plus à gérer ; hébergeur américain ; bien laisser éteintes leurs options de mesure d'audience |
| Hébergeur français ou européen (offre mutualisée) | Quelques euros par mois | Hébergement en Europe ; en-têtes réglables ; souvent le nom de domaine avec | Payant ; mise à jour un peu moins simple |
| Google Sites (comme la politique actuelle) | Gratuit | Déjà en place, très simple | La charte de Kerozen n'y est pas applicable (mise en page et polices imposées) ; page servie par Google avec ses propres cookies : difficile d'y écrire « ni cookie, ni traceur » |

**Adresse du site** : l'adresse fournie par l'hébergeur (gratuite), ou un nom de domaine à toi (une dizaine d'euros par an, et l'adresse reste la même si tu changes d'hébergeur). Je n'ai vérifié la disponibilité d'aucun nom.

Quel que soit le choix : l'hébergeur doit figurer dans les mentions légales, et il reçoit l'adresse IP des visiteurs comme tout serveur web (à écrire dans la politique, partie 4.1).

Mettre le site en ligne est une action visible de l'extérieur : elle demande l'accord du porteur.

## 9. Critères d'acceptation (pour la personne qui construit)

**Contenu**
1. La page d'accueil a les 12 blocs de la partie 3, dans cet ordre, avec les textes exacts de ce document.
2. Aucun texte ne promet un résultat de santé ou de performance ; le bloc « À savoir » est sur la page d'accueil, avec le texte de la partie 3 (bloc 9), en couleur `texte`.
3. Intervals.icu n'apparaît que par son nom ; aucun logo, aucune couleur de sa marque ; la mention d'indépendance est dans le bloc 7 et dans le pied de page.
4. Toutes les captures sont de vrais écrans de l'appli, sans donnée personnelle ni marque tierce.
5. Le site tutoie partout ; aucun « vous », « votre », « vos ».

**Vie privée et légèreté**
6. Au chargement de chaque page, toutes les requêtes vont vers le site lui-même (onglet Réseau du navigateur : aucun domaine tiers).
7. Aucun cookie et aucune donnée de stockage ne sont créés (onglet Application du navigateur : vide).
8. Chaque page s'affiche et se lit entièrement avec JavaScript désactivé.
9. La page d'accueil pèse 700 Ko au plus au premier chargement sur un écran de 390 px.

**Lisibilité et accès**
10. Toutes les paires texte / fond sont celles du tableau 5.1 ; aucune sous 4,5.
11. Aucun texte sous 14 px ; texte courant à 16 px au moins sur téléphone.
12. Toute zone cliquable fait au moins 48 × 48 px sur téléphone, avec 8 px au moins entre deux zones.
13. Chaque image porte le texte alternatif de la partie 7.2 ; les décors sont ignorés des lecteurs d'écran.
14. Un seul `h1` par page ; titres dans l'ordre ; `lang="fr"` ; lien « Aller au contenu ».
15. Tout se parcourt au clavier, avec un contour de focus visible (2 px, `texte`).
16. À 200 % de zoom du texte, à 360 px de large : aucun mot coupé, aucun défilement horizontal.

**Comportement**
17. Pas de défilement horizontal à 360, 390, 768, 1024 et 1440 px de large.
18. L'adresse du Play Store est définie à un seul endroit ; vide, tous les boutons sont à l'état `Bientôt` et ne sont pas des liens.
19. La barre du haut reste visible au défilement et ne cache pas le titre d'un bloc atteint par une ancre.
20. Aucune animation continue ; avec le réglage « réduire les animations », aucune transition.
21. La page 404 s'affiche pour une adresse inconnue, avec un retour à l'accueil.

## 10. Points d'attention

- **Captures 5 et 6** : le bloc « Pendant », le plus important de la page, attend sa capture. La maquette ne peut pas être jugée complètement sans elle.
- **Textes de santé** : relecture par le PO conseillée (bloc 9, questions 5 et 6 de la FAQ, ligne santé de la page Aide).
- **Mentions légales** : à faire vérifier ; je n'ai pas compétence pour trancher le statut de l'éditeur.
- **Marque Google Play** : le libellé du bouton emploie le nom « Google Play » ; relire les règles de marque de Google au moment de la construction.
- **Natation** : si la pastille est gardée, la retirer ou la changer le jour où la natation est livrée.
- **Deux copies de la politique** (option A) : prévoir qui reporte les modifications, et quand.
- **Longueur sur téléphone** : la page fait environ 11 500 px de haut, soit une quinzaine d'écrans. C'est le prix de captures assez grandes pour être reconnues. Si tu la trouves trop longue, deux allègements possibles sans toucher au message : retirer le bloc 6 (produits et sports), ou faire défiler les trois étapes du bloc 3 à l'horizontale.
- **Largeur des textes dans les maquettes** : je n'ai pas pu afficher les maquettes. Les lignes sont coupées à la main, d'après des mesures faites sur les rendus existants (bannière, cadre de capture). Un texte qui déborde ou une ligne trop courte dans le rendu est un défaut de maquette à me signaler, pas une intention.

## Sources

- Structure de l'inspiration : https://kuko.coach/ et https://kuko.coach/legal (lus le 08/12/2026, structure seulement).
- Mentions légales : https://www.legalplace.fr/guides/mentions-legales/ , https://www.simonnetavocat.fr/mentions-legales-dun-site-internet-obligations-sanctions-et-modele/ , https://www.donneespersonnelles.fr/mentions-legales-site-internet (sources secondaires ; le texte de loi reste à lire sur Légifrance).
- Badge et marque Google Play : https://developer.android.com/distribute/marketing-tools/brand-guidelines?hl=fr , https://developer.android.com/distribute/marketing-tools?hl=fr
- Cookies sur une page Google Sites : https://support.google.com/sites/answer/9396802

## Historique

| Version | Date | Auteur | Changement |
|---|---|---|---|
| 1 | 08/12/2026 | designer-ux | Première conception : plan, textes, charte web, maquettes mobile et bureau. |
| 2 | 10/12/2026 | developpeur | Ticket 121 : natation ajoutée (consigne « natation jamais mentionnée » levée, décision du porteur des 09 et 10/12/2026). Les maquettes SVG ne sont pas mises à jour : les rendus `rendus/121-apres-*.png` font foi. |
| 3 | 11/12/2026 | developpeur | Ticket 125 : triathlon ajouté (puce, bloc « 5 ter. Triathlon », carte B à cinq choix, descriptions `meta`). Le 085-e étant livré, le site dit qu'on suit son triathlon en séance (décision du porteur du 11/12/2026). Les maquettes SVG ne sont pas mises à jour : les rendus `rendus/125-apres-*.png` font foi. |

## Réponses du porteur (08/12/2026)

- Points 1 à 6, 9 à 11, 13 et 14 : **oui, recommandations suivies** (bouton citron à nous, « Bientôt sur Google Play » avant la fiche publique, page de confidentialité sur le site, site sombre, français seulement, contact hzecreation@gmail.com). Point 6 : les captures 5 (séance en cours) et 6 (fiche de séance) sont déjà prises.
- Point 7 : **ne rien afficher** sur la natation tant qu'elle n'est pas livrée (retirer la pastille « Natation : en préparation »). **Levé le 09/12/2026** (natation livrée, ticket 121).
- Point 8 : **oui**, bloc Intervals.icu gardé tel quel (sans logo, mention « appli indépendante »).
- Point 12 : oui sur la trame ; hébergeur = Cloudflare. Les informations de l'éditeur restent à fournir par le porteur.
- Point 15 : **Cloudflare Pages**. Le porteur n'a pas encore de compte : il le crée lui-même. Adresse du site à choisir (adresse gratuite de Cloudflare ou nom de domaine).
- Mentions légales (08/12/2026) : l'éditeur est publié sous **« hze creation » seulement** (éditeur non professionnel, sans nom ni adresse personnelle publiés ; ses coordonnées sont connues de l'hébergeur, Cloudflare, via son compte). Directeur de la publication : « hze creation ». Contact : hzecreation@gmail.com. Reste à vérifier sur Légifrance la base de cette possibilité (LCEN, article 1-1).
