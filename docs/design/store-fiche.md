# Fiche Play Store — textes

> designer-ux, 08/12/2026, ticket 021. **À valider par le porteur** (et relecture métier conseillée par le PO pour la partie santé). Textes originaux, au tutoiement, sans reprise d'une autre appli. Vérifiés contre `docs/besoins.md`, `docs/architecture.md` et les textes de l'appli (`strings_onboarding.xml`, `strings_method.xml`).
>
> **Mise à jour du 09/12/2026 (natation)** : la natation est fusionnée dans l'appli (PR #161) ; elle est ajoutée à la fiche (décision du porteur du 09/12/2026). Vérifiée contre les fiches `084-h`, `084-j`, `119`, la maquette `084-natation.md` et les chaînes `strings_swimming_session.xml`, `strings_result_swimming.xml`. ~~Le triathlon n'est pas livré : il n'est cité nulle part.~~ (levé le 11/12/2026, voir ci-dessous)
>
> **Mise à jour du 11/12/2026 (triathlon, ticket 125)** : le triathlon est livré dans `develop` (085-a à 085-f, 123, 124, BUG-214), séance en cours comprise (085-e). La 1re ligne de la description longue le cite et un paragraphe « TRIATHLON » est ajouté entre « NATATION » et « INTERVALS.ICU, SI TU VEUX ». Vérifié contre les fiches 085-c, 085-d1, 085-e, 123, 124 et les chaînes `strings_triathlon.xml`, `strings_live_triathlon.xml`. Aucun chiffre de dose. Titre et description courte inchangés.
>
> Visuels : `store-icone.svg` (512 × 512), `store-banniere.svg` (1024 × 500), `store-cadre-capture.svg` (1080 × 1920) et `store-captures.md`. Rendus PNG dans `docs/design/rendus/`. Contrôle de l'icône aux petites tailles : `store-icone-tailles.svg`.

## 1. Titre (≤ 30 caractères)

**Retenu par le porteur (09/12/2026) : « Kerozen : ravito d’endurance »** (28 caractères). **Gardé tel quel avec le triathlon, 11/12/2026** : il ne nomme aucun sport.

Il couvre les quatre sports (vélo, course à pied, trail, natation) sans en nommer un seul, et « ravito » est le mot que cherchent les sportifs francophones. Propositions écartées, pour mémoire : « Kerozen : ravito vélo, course » (29), « Kerozen – ravito vélo, trail » (28), qui oubliaient déjà un sport et en oublieraient deux avec la natation.

## 2. Description courte (≤ 80 caractères)

```
Glucides, eau, sodium : ton plan de ravito et des rappels pendant l’effort.
```
**75 caractères**, espaces compris. **Gardée telle quelle avec la natation** (09/12/2026). **Gardée telle quelle avec le triathlon, 11/12/2026** : elle ne cite aucun sport et reste vraie (plan de ravito, rappels pendant le vélo et la course d'un triathlon).

Pourquoi ne pas y ajouter la natation : nommer les quatre sports coûte 32 caractères (« Vélo, course, trail, natation : »), ce qui oblige à retirer soit les nutriments (glucides, eau, sodium : les mots cherchés), soit les rappels (le bénéfice pendant l'effort). Exemple testé : « Vélo, course, trail, natation : ton plan de ravito, glucides, eau et sodium. » (76) — tient, mais se lit comme une liste de mots-clés et perd les rappels. Le texte actuel ne cite aucun sport, il reste donc vrai pour la natation (plan de ravito, glucides, eau, sodium) ; le titre dit « endurance » et la 1re phrase de la description longue nomme la natation. Les rappels n'existent pas en natation, mais la phrase ne le prétend pas, et la description longue le dit (« Aucun rappel pendant la nage »).

## 3. Description longue (≤ 4 000 caractères)

**3 994 caractères** (recompté par script le 27/12/2026, version 1.2.0) ; plafond 4 000, marge 6. Version du 27/12/2026 avec le rappel de départ (validée par le porteur : puce « Démarrer » en tête de « PENDANT L’EFFORT », quatre phrases raccourcies) ; version précédente du 11/12/2026 avec le triathlon : 3 966 (avant : 3 376 avec la natation, 2 766 sans). Le texte est en texte brut (la Play Console n'interprète pas le Markdown) ; les titres en capitales servent d'intertitres. Dans « « Pris » et « Sauté » », utiliser de préférence des espaces insécables autour des mots entre guillemets (même nombre de caractères).

```
Kerozen calcule ce que tu dois prendre pendant tes sorties de vélo, de course à pied et de trail : glucides, eau et sodium. Il compose ton ravito avec tes propres produits, cale les horaires des prises et te les rappelle pendant l’effort. Il prépare aussi tes séances de natation, en piscine ou en eau libre, et tes triathlons.

PRÉPARER AU CALME
• Indique ton sport, la durée et l’intensité de ta séance : Kerozen estime tes besoins par heure.
• La chaleur compte : la météo du jour peut être récupérée automatiquement, ou saisie à la main.
• Compose ton ravito avec tes gels, barres, boissons et pastilles, ou laisse l’appli proposer un plan à partir de tes favoris et de ton stock.
• Des jauges montrent si tu es dans la cible, en dessous ou au-dessus.
• Les prises sont réparties dans le temps, sur une frise que tu peux ajuster.

PENDANT L’EFFORT
• À l’heure prévue, une notification « Démarrer » : tu peux lancer ta séance depuis ton téléphone ou ta montre.
• Un écran noir à gros chiffres, lisible d’un coup d’œil, même en plein soleil.
• Le compte à rebours de la prochaine prise, et quoi prendre.
• De grands boutons « Pris » et « Sauté », utilisables avec des gants.
• Des rappels par notification, que ta montre ou ton compteur peut aussi afficher s’il reçoit les notifications du téléphone.

APRÈS LA SÉANCE
• Compare le réalisé au prévu pour chaque nutriment.
• Note ton ressenti (effort, forme, digestion) pour ajuster les prochaines sorties.
• Retrouve tes séances dans l’historique.

NATATION
• En piscine, ou en eau libre sans ravitaillement, rien n’est prévu pendant la nage : Kerozen te donne des repères pour avant et après la séance.
• En eau libre avec ravitaillement, au-delà de 1 h 30 : des prises à l’arrêt, en quantité limitée, et une carte pour ton accompagnateur avec l’heure et le contenu de chaque arrêt.
• Seule l’eau compte dans le calcul (température, combinaison), pas la météo de l’air.
• Aucun rappel pendant la nage : l’écran de la séance montre l’heure du prochain arrêt et quoi tendre.

TRIATHLON
• Choisis un format (S, M, L, XXL) ou saisis librement chaque segment.
• Rien n’est prévu en nageant ni dans les transitions : les glucides de la nage sont reportés sur le vélo, sans dépasser son plafond.
• Une seule limite de perte d’eau pour tout le triathlon, pas une par segment. Si elle risque d’être dépassée, Kerozen te prévient : bois selon ta soif, sans te forcer.
• Pendant la séance, un appui par sport (« Je pars à vélo », « Je pars courir ») : Kerozen te rappelle les prises du vélo et de la course, jamais pendant la natation ni les transitions.

INTERVALS.ICU, SI TU VEUX
Si tu planifies tes séances sur Intervals.icu, connecte ton compte (facultatif) : Kerozen lit tes séances prévues, natation comprise, et pré-remplit sport, date, durée et intensité. L’appli fonctionne très bien sans.

TES DONNÉES RESTENT SUR TON TÉLÉPHONE
• Pas de compte à créer, pas de publicité.
• Tes données sont enregistrées sur ton téléphone (et dans la sauvegarde Android, si tu l’as activée). Tu peux les exporter dans un fichier, les réimporter ou tout supprimer.
• Les seuls échanges réseau : la météo (Open-Meteo, avec une position arrondie à environ 1 km, jamais conservée) et Intervals.icu si tu l’as connecté.
• Calculs, ravito, horaires, rappels et historique marchent sans réseau.

À SAVOIR
Les quantités proposées sont des estimations générales, calculées à partir de méthodes publiées et de tes réglages. Ce sont des repères, pas des prescriptions : elles ne remplacent pas l’avis d’un médecin ou d’un diététicien. Kerozen s’adresse aux adultes. Demande un avis médical si tu as une maladie ou un traitement qui agit sur la glycémie, les reins, le cœur ou la tension, si tu es enceinte ou si tu as des troubles du comportement alimentaire. Boire bien plus que nécessaire peut être dangereux. Teste toujours une nouvelle stratégie à l’entraînement, jamais le jour d’une course.

Kerozen n’est pas affilié à Intervals.icu. Données météo : Open-Meteo.com.
```

**Compte du 11/12/2026 (script, ticket 125)** : points de code Unicode du bloc ci-dessus, fins de ligne en LF, aucun espace insécable dans le dépôt. Caractères par ligne (lignes vides à 0) : 344, 0, 17, 121, 96, 142, 70, 77, 0, 16, 79, 69, 70, 125, 0, 15, 52, 83, 76, 0, 8, 145, 179, 86, 102, 0, 9, 70, 133, 168, 185, 0, 25, 216, 0, 37, 42, 174, 150, 72, 0, 8, 587, 0, 74 = 3 922, plus 44 sauts de ligne = **3 966**. Changements du 11/12/2026 : 1re ligne + 19 (« , et tes triathlons »), paragraphe « TRIATHLON » + 571 (9 + 70 + 133 + 168 + 185 = 565 caractères et 6 sauts de ligne, ligne vide comprise). La 4e puce n'est pas celle du ticket (« Pour l’instant, pas d’écran de séance en cours… », retirée : le 085-e est livré, décision du porteur du 11/12/2026) : elle décrit la séance en cours du triathlon. Titre 28 / 30, description courte 75 / 80 (même script). À recontrôler par le compteur de la Play Console au moment de coller ; si l'on ajoute des espaces insécables, le compte ne change pas.

Ancien détail (09/12/2026, compté à la main, base de 3 382 alors que le script donnait 3 376) : 327, 0, 17, 121, 96, 142, 71, 77, 0, 16, 79, 69, 70, 124, 0, 15, 52, 84, 76, 0, 8, 145, 179, 86, 102, 0, 25, 218, 0, 37, 42, 174, 150, 72, 0, 8, 588, 0, 74 = 3 344, plus 38 sauts de ligne = **3 382**. Changements du 09/12/2026 : 1re ligne + 70 (phrase « Il prépare aussi tes séances de natation… »), paragraphe « NATATION » + 520 caractères et 6 lignes (ligne vide comprise), ligne Intervals.icu + 20 (« , natation comprise, »). À recontrôler par le compteur de la Play Console au moment de coller.

Choix d'écriture du paragraphe « NATATION » (prudence, valeurs non encore relues par un diététicien du sport, CA20 du 084) :
- **Aucun chiffre de la natation** dans la fiche (ni 60 g, ni 300 mL, ni 400 mL/h) : ce sont des valeurs [P] que la relecture peut changer ; « en quantité limitée » reste vrai quelles que soient les valeurs retenues. Seul « 1 h 30 » est cité (seuil de règle, pas une dose).
- « des repères » (comme le paragraphe « À SAVOIR ») plutôt que « ce que tu dois manger » ; aucun bienfait promis, rien sur le froid, l'eau chaude ou la sécurité en eau libre.
- Rien sur « réalisé / prévu » : en natation, l'appli ne contrôle pas les prises (elle prescrit) ; la section « APRÈS LA SÉANCE » reste juste pour les autres sports, et le ressenti et l'historique valent pour tous.
- Dans « 1 h 30 », mettre des espaces insécables (même nombre de caractères).

### Vérification des affirmations (sources)
| Affirmation | Vrai parce que |
|---|---|
| Vélo, course à pied, trail, natation (piscine ou eau libre) | catalogue `Sport` : `CYCLING`, `RUNNING`, `TRAIL`, `SWIMMING` (variantes `WaterVenue.POOL` / `OPEN_WATER`) ; natation visible partout depuis le 084-j (PR #161, `SPORTS = Sport.entries`). Triathlon : séance `MULTISPORT` (085), voir les lignes « Triathlon » ci-dessous |
| Natation : rien pendant en piscine ou en eau libre sans ravitaillement ; repères avant et après | 084-f : bloc « Rien à prendre » (`result_nothing_during_no_feed_possible`, `…_no_feed_support`), listes « Avant » (repas ou collation, verre d'eau, collation dès 1 h 15) et « Après » (boire selon sa soif, glucides, repas) |
| Prises à l'arrêt en eau libre avec ravitaillement, au-delà de 1 h 30 | 084-e (aide « Prises à l'arrêt, seulement si la séance dépasse 1 h 30 »), `result_nothing_during_short_session`, `result_stops_title` / `result_stops_text` |
| « en quantité limitée » par arrêt | ticket 119 (moteur v9) : au plus 60 g de glucides et 300 mL par arrêt (`result_stops_cap`), plus le plafond horaire de la natation (60 g/h, 90 g/h avec « intestin entraîné » au-delà de 2 h 30 ; 400 mL/h). Valeurs [P] **à relire par un diététicien avant publication** (CA20 du 084) : c'est pourquoi la fiche ne donne aucun chiffre |
| Carte pour l'accompagnateur, heure et contenu de chaque arrêt | 084-g : « Carte accompagnateur » (`companion_*` : heure d'horloge, « après 1 h 00 », boisson, gels, glucides, total) |
| Seule l'eau compte, pas la météo de l'air | 084-e : « Conditions de l'eau » (température facultative, combinaison), « Pas de météo de l'air en natation : seule l'eau compte dans le calcul. » |
| Aucun rappel pendant la nage ; l'écran montre l'heure du prochain arrêt et quoi tendre | 084-g : séance en cours sans rappel (`live_silent_next` « Prochaine prise à », « Aucun rappel », « tendue par l'accompagnateur », « dans la combinaison ») ; aucune notification, aucun son (084-a § 5) |
| Triathlon : formats S, M, L, XXL ou saisie libre de chaque segment | `strings_triathlon.xml` (`session_tri_format_*`), 085-d1 ; « Libre » = durée de chaque segment saisie, transitions préremplies |
| Triathlon : rien pendant la nage ni les transitions ; glucides de la nage reportés sur le vélo, sans dépasser son plafond | 085-c (moteur), `result_tri_nothing_in_swim`, `result_tri_catch_up`, `result_tri_surplus_text` ; eau et sodium jamais reportés (`detail_tri_catch_up_water`) |
| Triathlon : une seule limite de perte d’eau pour tout le triathlon ; avertissement « bois selon ta soif, sans te forcer » | tickets 123 (perte cumulée) et 124 (marge de 2 % partagée, moteur v12) ; `engine_warning_expected_loss_above_target_triathlon`. Valeur (2 %) non citée : relecture diététicien en cours |
| Triathlon en séance : un appui par sport (« Je pars à vélo », « Je pars courir ») ; rappels des prises du vélo et de la course, jamais pendant la natation ni les transitions | 085-e (fusionné le 11/12/2026, PR #182) : `strings_live_triathlon.xml` (`live_tri_start_bike`, `live_tri_start_run`, `live_tri_quiet_swim`, `live_tri_quiet_transition`) ; `SessionCapabilities.canStart` vrai pour un triathlon ; rappels seulement pour les segments à `remindersDuringEffort` (vélo, course). Non dit, mais vrai : les transitions passent seules, un sport sans appui passe au suivant à + 50 % de sa durée prévue, rien les 10 premières et les 15 dernières minutes de la course |
| Intervals.icu : « natation comprise » | 084-h : types `Swim` ⇒ piscine, `OpenWaterSwim` ⇒ eau libre sans ravitaillement, durée reprise. Testé sur une réponse construite : le type réel d'une séance planifiée reste à constater sur le compte du porteur (voir § 6, point 9) |
| Météo automatique ou à la main ; position arrondie ~1 km, jamais conservée | architecture § 8.2, ticket 011, permission approximative seulement |
| « Proposer un plan » à partir des favoris et du stock | `strings_method.xml` (`method_proposal_rules`), tickets 046, 049, 050 |
| Rappels relayés sur la montre ou le compteur | RAP-2 : relais des notifications du téléphone, sans intégration ; formulé au conditionnel (« s'il reçoit les notifications ») |
| Ressenti effort, forme, digestion | tickets 034, 042, 072 |
| Pas de compte, pas de publicité | H1, H2, ENF-3 (à confirmer par le porteur : voir § 6) |
| Données locales, sauvegarde Android, export / import / suppression | architecture § 5.4 et R10 (sauvegarde automatique activée, coffre à secrets exclu), ticket 017 |
| Seuls appels réseau : Open-Meteo et Intervals.icu | architecture : « Aucun serveur » |
| Hors ligne | ENF-2 |
| Avertissement santé | reprend le fond de l'avertissement de l'appli (`disclaimer_*`), en plus court ; aucune promesse de performance ni de santé |
| Attribution Open-Meteo | licence CC BY 4.0 (architecture § 8.2) |

## 4. Catégorie, tags, mots-clés
- **Catégorie** : Santé et remise en forme (*Health & Fitness*). Type : application.
- **Tags de la Play Console** (à choisir dans la liste de Google, 5 au plus) : cyclisme, course à pied, natation, nutrition, entraînement (selon ce que la liste propose ; « natation » remplace « suivi de la forme » si la limite de 5 est atteinte). **11/12/2026** : si la liste de Google propose « triathlon », le préférer à « entraînement » (5 tags au plus).
- **Mots-clés** : le Play Store n'a pas de champ de mots-clés ; il indexe le titre et les descriptions. Mots déjà présents dans le texte : ravito, ravitaillement (à ajouter si on veut : voir § 6), glucides, eau, sodium, hydratation (absent : idem), vélo, course à pied, trail, natation, piscine, eau libre, triathlon, endurance, gels, barres, boissons, rappels, horaires, météo, Intervals.icu. Ne jamais citer une autre appli ni une marque de nutrition.
- **Classification du contenu** : aucun contenu sensible ; public cible **18 ans et plus** (l'avertissement de l'appli l'exige).
- **Coordonnées** : adresse e-mail de contact et lien de la politique de confidentialité, fournis par le porteur.

## 5. Visuels (récapitulatif)
| Élément Play | Fichier | Format à déposer | Contrôles faits |
|---|---|---|---|
| Icône | `store-icone.svg` → `rendus/store-icone.png` | 512 × 512, PNG 32 bits, carré plein (Google arrondit lui-même les coins) | fleur citron `#C8F03C` sur encre `#0A0C0F` : 14,9:1 ; cœur ambre `#FFB870` sur l'anneau encre : 11,5:1 ; lisible à 48 et 36 px (`rendus/store-icone-tailles.png`), en masque carré arrondi ou rond, sur fond clair ou sombre |
| Bannière | `store-banniere.svg` → `rendus/store-banniere.png` | 1024 × 500, PNG 24 bits sans transparence ou JPEG | nom `#F5F7F5` sur `#0A0C0F` à `#15191D` : ≥ 16:1 ; accroche citron ≥ 13:1, blanche ≥ 16:1 ; tout l'important à ≥ 165 px des bords latéraux et ≥ 80 px du haut et du bas ; formes de décor (coupables) dans les coins |
| Captures | `store-cadre-capture.svg` + `store-captures.md` | 1080 × 1920, PNG 24 bits ou JPEG, 2 à 8 | voir `store-captures.md` |

Accroche de la bannière : « Ton ravito d’endurance, calculé et rappelé. » (44 caractères).

## 6. Points à valider par le porteur
1. **Icône** : l'icône du lanceur dans le code est encore la goutte provisoire bleue (`ic_launcher_foreground.xml`, fond `#00658E`). La fiche utilise l'icône proposée par la direction J (fleur citron, cœur ambre, question 9 de `024-j-specs.md`). Google demande que l'icône de la fiche corresponde à celle de l'appli installée : **il faut un ticket pour remplacer l'icône adaptative** (avant-plan dans la zone sûre de 66 dp, version monochrome, écran de démarrage, BUG-098) avant la publication. Revue d'originalité de la fleur faite à vue seulement, pas de recherche de marque.
2. ~~**Titre**~~ : réglé le 09/12/2026, « Kerozen : ravito d’endurance » retenu.
3. **Gratuit, sans publicité, sans compte** : confirmer que c'est le modèle retenu (H1, H2) avant de l'écrire sur la fiche.
4. **Intervals.icu** : la release n'a que la connexion OAuth (clé API hors release) et la demande d'accès Kerozen auprès d'Intervals.icu est en attente (ticket 054). Si l'accès n'est pas accordé à la date de publication, retirer le paragraphe « INTERVALS.ICU, SI TU VEUX », la mention « et Intervals.icu si tu l’as connecté » et la phrase « Kerozen n’est pas affilié à Intervals.icu. » (environ − 310 caractères).
5. **Relais montre / compteur** : formulé au conditionnel ; à garder seulement si le porteur l'a vu fonctionner sur son matériel.
6. **Ordre et accroches des captures**, choix des captures facultatives 7 et 8, cadre sombre pour toutes (ou variante claire). (Validés le 08/12 ; captures 7 et 8 revues le 09/12 pour la natation : point 11.)
7. **Avertissement santé** : relecture par le PO du paragraphe « À SAVOIR » (version courte de l'avertissement de l'appli).
8. Ajouter « hydratation » et « ravitaillement » dans la description longue si le porteur veut mieux ressortir sur ces recherches (par exemple « glucides, eau (hydratation) et sodium »).

### Ajouts du 09/12/2026 (natation)
9. **Intervals.icu et natation** : « , natation comprise, » repose sur des tests avec une réponse construite ; le type réel d'une séance de natation planifiée n'a pas encore été vu sur un vrai compte (084-h, point ouvert 1). Si l'essai sur le compte du porteur échoue avant la publication, retirer « , natation comprise, » (− 20 caractères).
10. **Relecture par un diététicien du sport** (CA20 du 084) avant publication : la fiche ne cite aucune valeur de la natation ; si la relecture change une **règle** (prises seulement au-delà de 1 h 30, rien en piscine, conseils avant / après), relire le paragraphe « NATATION ».
11. **Captures** : la capture 8 est à refaire (4 tuiles, nouvelle accroche) et une capture de la natation (carte accompagnateur) est proposée à la place de la capture 7 « Produits » : voir `store-captures.md`.

### Ajouts du 11/12/2026 (triathlon, ticket 125)
12. **Politique de confidentialité inchangée** (source et site) : le triathlon enchaîne des sports déjà cités (« vélo, course à pied, trail, natation ») et n'ajoute aucune donnée.
13. **Relecture du diététicien** : la fiche ne cite aucune valeur du triathlon ; si la relecture change une **règle** (report de la nage sur le vélo, marge de perte d'eau unique, rien pendant les transitions), relire le paragraphe « TRIATHLON » (fiche et site).
14. **Marge de la description longue** : 34 caractères. Si un ajout est demandé (point 8 par exemple), retirer d'abord « , et tes triathlons » de la 1re ligne (− 19).
15. **Capture 8** : remplacée par les horaires d'un triathlon (voir `store-captures.md`).

## Réponses du porteur (11/12/2026)
- Le 085-e (séance en cours du triathlon) est livré avant la 1.1.0 : la fiche décrit le triathlon suivi en séance (pas de puce « Pour l’instant, pas d’écran de séance en cours… »).
- Capture 8 : les horaires d'un triathlon.
- Barre d'état de la capture 8 : la capture brute est retouchée (barre des anciennes captures), pas de nouvelle prise en mode démo.

## Réponses du porteur (09/12/2026)
- Titre : **« Kerozen : ravito d’endurance »** retenu.
- Natation : **ajoutée à la fiche dès maintenant**.

## Réponses du porteur (08/12/2026)
- « Gratuit, sans pub, sans compte » : **oui**, la mention peut être écrite.
- Rappels sur montre ou compteur : **vérifiés par le porteur**, ils fonctionnent ; le passage peut rester.
- Passages sur Intervals.icu : **gardés**, même tant que Kerozen n'y est pas visible par tous.
- Ordre des captures (1 à 8) et cadre sombre : **validés** par le porteur.
