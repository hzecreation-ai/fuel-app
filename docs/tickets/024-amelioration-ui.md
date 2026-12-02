# Ticket 024 — Amélioration de l'interface (UI / design)

- **Statut** : en cours, **dernier ticket (080, clôture) en revue le 02/12/2026** ; clôture et dégel du backlog à prononcer par le porteur après le parcours sur le S25 — demandé par le porteur (28/11/2026) ; retours reçus le 01/12/2026 ; **direction J « Expressif » retenue par le porteur (01/12/2026)** ; spécifications validées ; découpé en tickets 056 à 080 (section « Découpage »)
- **Taille** : M
- **Dépendances** : 009, 010, 012, 013, 014 (écrans existants) ; à coordonner avec 020 (finitions accessibilité/perf) et 022/023
- **Réf.** : ENF-10, ENF-11, ENF-12 (originalité, pas de ressemblance avec Bike Fuel)

## Objectif
Rendre l'appli plus agréable, lisible et cohérente, en particulier pendant l'effort et en extérieur.

## Retours du porteur (01/12/2026)
- **Priorité** : le porteur veut moderniser toute l'appli. Le reste du projet est gelé tant que le 024 n'est pas terminé.
- **Ambiances à voir** :
  - un exemple « Sport énergique » : fond sombre, couleur vive d'accent, gros chiffres, look compteur de vélo ou montre GPS ;
  - un exemple « Épuré clair » : beaucoup de blanc, cartes arrondies, couleurs douces, look appli santé moderne ;
  - les propositions du designer (1 ou 2 directions de plus).
- **Ce qui gêne** : les couleurs et le look sont datés (« Material par défaut », sans identité) ; l'accueil ne met pas assez en avant la prochaine séance.
- **Inspirations aimées** : Strava et Garmin Connect, dans l'esprit seulement. Ne copier ni leurs couleurs exactes, ni leurs logos, ni leurs mises en page reconnaissables. Rien de Bike Fuel (nom, design, textes).

## Directions proposées (designer, 01/12/2026)
Document : `docs/design/024-directions.md`. Il contient pour chaque direction l'intention, la palette clair et sombre avec les contrastes AA, la typographie et sa licence, les formes, les icônes, les changements de l'accueil, les avantages et risques, l'effort, ainsi que le tableau comparatif, la recommandation et les critères d'acceptation des écrans Accueil, Résultat et Ravito.

| Direction | Maquette (Accueil, Résultat, Ravito + autre mode) |
|---|---|
| A « Compteur » (sport énergique, sombre, citron électrique) | `docs/design/024-direction-a-compteur.svg` |
| B « Épuré » (appli santé, blanc, pastels, anneaux) | `docs/design/024-direction-b-epure.svg` |
| C « Deux temps » (préparation claire vert sapin, effort noir ; palette du 28/11 conservée) — recommandée dans la 1re série | `docs/design/024-direction-c-deux-temps.svg` (+ séance en cours) |
| D « Topo » (carnet de route, sable et bleu nuit, étiquette nutritionnelle) | `docs/design/024-direction-d-topo.svg` |

### Retour du porteur sur A à D (01/12/2026)
« Je veux d'autres propositions ! » Il n'a pas précisé ce qui lui déplaît. Le reste est inchangé : le look actuel est daté, l'accueil n'est pas assez centré sur la prochaine séance, et il aime l'esprit Strava et Garmin Connect (sans rien copier).

### 2e série (designer, 01/12/2026)
Quatre territoires nouveaux, chacun différent de A à D par sa structure et pas seulement par sa palette. Les sections E à H, le tableau comparatif A à H et la recommandation mise à jour sont dans `docs/design/024-directions.md`.

| Direction | Maquette |
|---|---|
| E « Cockpit » (tableau de bord à tuiles, sombre, mini-graphiques, bouton rond Démarrer ; esprit Garmin) — recommandée dans la 2e série | `docs/design/024-direction-e-cockpit.svg` |
| F « Peloton » (clair chaleureux, corail profond, illustration de paysage, cartes d'activité ; esprit Strava) | `docs/design/024-direction-f-peloton.svg` |
| G « Aurore » (dégradés, verre dépoli, chiffre géant ; déconseillée pour l'extérieur) | `docs/design/024-direction-g-aurore.svg` |
| H « Affiche » (aplats outremer, jaune et noir, sans arrondi, typographie énorme ; lisibilité maximale) | `docs/design/024-direction-h-affiche.svg` |

**Question au porteur** : quelles sont tes deux préférées parmi A à H ? Pour chacune, une chose que tu aimes et une chose que tu n'aimes pas. On pourra combiner des éléments de plusieurs directions.

### Retour du porteur sur les 8 directions (01/12/2026)
« J'adore les couleurs de A et le design de B. »

### Mélange A + B (designer, 01/12/2026)
La palette de A (fond sombre, citron électrique, chiffres condensés) est appliquée à la structure de B (« Bonjour ! », bande de la semaine, grande carte arrondie, tuiles par nutriment, pastilles d'état, « Voir le plan » et « Démarrer », anneaux au ravito, résultat en trois cartes). Détails, palettes et contrastes : section « Mélange A + B » de `docs/design/024-directions.md`.

| Variante | Maquette (accueil, résultat, ravito en sombre + accueil clair + séance en cours) |
|---|---|
| AB1 « Citron nuit » : fidèle, citron seul accent, nutriments en teintes sombres, anneaux colorés selon l'état | `docs/design/024-direction-ab1-citron-nuit.svg` |
| AB2 « Citron vif » : en-tête citron plein, une couleur vive par nutriment, anneaux colorés selon le nutriment, état en pastille | `docs/design/024-direction-ab2-citron-vif.svg` |

Décisions proposées, à confirmer par le porteur :
- le citron sert aux actions ; **l'ambre reste la couleur du ravito et de la prochaine prise** (28/11) ;
- « À composer » (ambre, icône « carré + ») est distinct de « sous la cible » (jaune, flèche vers le bas) ;
- en clair, le citron passe sur un bouton encre et le vert olive `#4A6B00` sert aux liens ;
- la séance en cours reste sur fond noir.

Recommandation du designer : AB1, avec l'en-tête citron plein d'AB2.

**Question au porteur** : AB1, AB2, ou AB1 avec l'en-tête citron d'AB2 ?

Icône d'appli : une proposition sans texte par direction (en haut à droite de chaque SVG). Elle sera finalisée après le choix du nom (D4).

**Décision attendue du porteur** : choisir une direction, avec d'éventuels emprunts à une autre. A et D remettent en cause l'ambre « ravito » validé le 28/11 : c'est à trancher si l'une d'elles est retenue. Ensuite : spécifications détaillées de la direction retenue, puis P1 à P3 (ADR 009), puis implémentation.

## 3e série (01/12/2026, soir) : J, K, L, M
- **Retour du porteur après AB1 et AB2** : il ne choisit pas encore et demande « d'autres exemples ».
- Quatre nouvelles maquettes, chacune sur un territoire différent, toutes avec les couleurs de A et la douceur de B. Brief : `docs/design/024-serie3-brief.md`. Détail : `docs/design/024-directions.md`, section « Troisième série ». Rendus fidèles (vraies polices) : `docs/design/rendus/`.
  - J « Expressif » : Material 3 Expressive poussé (titre en phrase, une forme par nutriment, boutons géants, barre flottante).
  - K « Cadran » : un grand arc gradué porte la prochaine séance, se remplit pendant l'effort et sert de jauge au ravito.
  - L « Immersif » : la prochaine séance en plein écran (heure géante, profil d'intensité), le reste dans une feuille qui se tire.
  - M « Plein jour » : clair d'abord, blocs encre à chiffres citron, jauges « niveau à bulle ».
- **Question au porteur** : quelle direction retenir parmi J, K, L et M (ou AB1, AB2), avec d'éventuels emprunts ?

## Décision du porteur (01/12/2026, soir) : direction J « Expressif »
- Le porteur retient **J « Expressif »**, sans emprunt demandé aux autres directions. Maquette : `docs/design/024-direction-j-expressif.svg`, rendu `docs/design/rendus/024-j-expressif.png`.
- Rappel : ces maquettes illustrent le thème, ce n'est pas le résultat final. Le porteur valide les maquettes détaillées avant le code, puis chaque écran sur son téléphone.
- Suite :
  1. le designer écrit la fiche de J, les spécifications (`docs/design/024-j-specs.md` : jetons, kit de composants, règles pour tous les écrans) et une deuxième planche pour les écrans pas encore maquettés ;
  2. l'architecte fait passer l'ADR 009 de « proposé » à « accepté » et découpe en tickets : thème (P1), jetons (P2), kit de composants (P3), puis les écrans par lots ;
  3. boucle habituelle par ticket (développeur, puis revue et QA), avec installation sur le S25.
- Le nom et l'icône de l'appli (D4) restent à décider : l'icône viendra avec le ticket 021.

## Pistes déjà identifiées par l'équipe
- [ ] Identité visuelle : nom et icône définitifs (dépend de D4), palette de couleurs propre à l'appli (clair + sombre), typographie et espacements cohérents sur tous les écrans.
- [ ] Accueil plus « tableau de bord » : prochaine séance mise en avant, séances à venir (022), accès rapides (nouvelle séance, ravito, horaires).
- [ ] Résultat : chiffres clés plus visuels (glucides / eau / sodium en grandes tuiles avec icônes), avertissements hiérarchisés (sécurité en premier).
- [ ] Jauges du ravito (013) : couleurs « sous / dans / au-dessus de la cible » bien distinctes en mode sombre (constat QA 013), état aussi en texte/icône.
- [ ] Horaires (014) : frise chronologique visuelle de la séance (prises placées sur une ligne de temps), plutôt qu'une simple liste.
- [ ] Composants homogènes (cartes, boutons, champs numériques, messages d'erreur), animations sobres, états vides illustrés (pas de produits, pas de séance).
- [ ] Lisibilité en extérieur : contrastes WCAG AA vérifiés, tailles de texte, cibles ≥ 48 dp.
- [ ] Revue d'originalité avant publication (ENF-12).

## Préparation (01/12/2026)
Ticket reporté par le porteur. Pour qu'une refonte future reste fluide, voir l'**ADR 009** (`docs/decisions/009-interface-remplacable.md`, statut proposé) :
- règles R1 à R5 pour tous les nouveaux tickets : pas de couleur ni de taille de texte en dur dans `feature/`, composants maison pour ce qui se répète, écrans sans logique, ViewModels sans Android, tests indépendants du style ;
- préparation P1 (un seul thème de couleurs, effet visible, taille S), P2 (jetons typographie et dimensions, S), P3 (petit kit de composants maison, S à M), P4 (garde-fou automatique, optionnel, XS). Ces chantiers sont à transformer en tickets après validation du porteur.

## Critères d'acceptation
- [ ] Maquettes ou captures avant/après validées par le porteur avant implémentation.
- [ ] Mode clair et sombre conformes, contrastes AA, aucune régression des tests UI existants.
- [ ] Captures `docs/captures/024-*.png` des écrans modifiés.

État au ticket 080 (02/12/2026) : maquettes validées (01/12) ; contrastes AA (`ThemeContrastTest`) et suite complète verts ; captures `024-*.png` produites (clair et sombre, détail dans la fiche 080). Cases à cocher par le porteur à la clôture.

## Validation du porteur (01/12/2026, soir)
- Maquettes de J validées pour lancer le code : planche 1 (v6) et planche 2 (`docs/design/024-direction-j-expressif-2.svg`), spécifications `docs/design/024-j-specs.md`.
- Réponses aux questions ouvertes des spécifications :
  - Q8 mode par défaut : **suivre le réglage du téléphone** (la séance en cours reste toujours sur fond noir).
  - Q2 barre d'onglets : **masquée sur les écrans de détail**, comme sur les planches.
  - Q1 police : **Google Sans Flex embarquée** (OFL 1.1).
  - Q3, Q4, Q6, Q10 : propositions du designer retenues par défaut (titre en phrase, citron par défaut pour les produits, trois boutons à la séance en cours, « + » contextuel dans Produits), à revoir sur le téléphone. Q5 au PO, Q7 à l'architecte, Q9 avec le 021.
- Agents de développement, revue et QA : modèle Opus (décision du porteur).

## Découpage (architecte, 01/12/2026)
ADR 009 passée à « accepté » et complétée (section « Application à la direction J » : thème maison, police embarquée, kit, navigation, règles des tickets, réponse à Q7). Q7 : **pas de montée** vers Material 3 1.5 / compileSdk 37 pendant le 024 ; ticket devops à créer après la clôture.

### Tickets
| # | Titre | Taille | Dépend de |
|---|---|---|---|
| 056 | Thème J : une seule source de couleurs (P1) | M | — |
| 057 | Typographie, police Google Sans Flex, dimensions, formes, mouvement (P2) | M | — |
| 058 | Kit 1/3 : boutons, paire d'actions, blocs connectés, messages (P3) | M | 056, 057 |
| 059 | Kit 2/3 : formes de nutriment, badges, jauges, pastille de produit (P3) | M | 056, 057 |
| 060 | Kit 3/3 : choix en groupe, compteur, champs, bande de la semaine (P3) | M | 056, 057 |
| 061 | Garde-fou automatique des valeurs visuelles en dur (P4) | S | 057 |
| 062 | Coque de navigation : barre flottante, « + », barre masquée sur les détails | M | 056, 057 (058 souhaitable) |
| 063 | Accueil 1/2 : titre en phrase et bloc héros | L | 058, 059, 062 |
| 064 | Accueil 2/2 : semaine, séances à venir, états, « Tout voir » | M | 063, 060 |
| 065 | Résultat et détail du calcul | M | 058, 059 |
| 066 | Composer le ravito | M/L | 058, 059, 060 |
| 067 | Séance en cours 1/2 : chiffres, carte de la prise, actions | M | 058, 059 |
| 068 | Séance en cours 2/2 : frise ondulée et cumuls | S/M | 067, 059 |
| 069 | Horaires 1/2 : écran, intervalle, liste, prise choisie | M | 058, 060 |
| 070 | Horaires 2/2 : frise des prises | M | 058, 059, 060 |
| 071 | Historique : liste et fiche | M/L | 058, 059, 060, 062, réponse PO (Q5) |
| 072 | Séance terminée et ressenti | S/M | 058, 059 |
| 073 | Produits 1/2 : liste | M | 058, 059, 060, 062 |
| 074 | Produits 2/2 : éditeur | M | 073, 060 |
| 075 | Nouvelle séance et modification | M/L | 065, 058, 060 |
| 076 | Choisir une séance Intervals.icu | S | 058 |
| 077 | Premier lancement et profil | M | 058, 059, 060 |
| 078 | Réglages 1/2 : menu, profil, Intervals.icu, rappels | M | 058, 060, 062 |
| 079 | Réglages 2/2 : mes données, « À propos », méthode | S/M | 058 |
| 080 | Clôture : nettoyage, garde-fou vide, captures, documentation | S | 056 à 079 |

### Ordre et parallélisme
1. **Fondations** : 056 ∥ 057 (fichiers distincts ; une ligne commune dans `FuelTheme`, le second à merger rebase). Effet visible sur toute l'appli : validation du porteur sur le S25.
2. **Kit, garde-fou, coque** : 058 ∥ 059 ∥ 060 ∥ 061 ∥ 062. Les trois kits ne créent que des fichiers neufs dans `ui/components` ; leurs catalogues de captures sont montrés ensemble au porteur. 062 touche `FuelApp.kt`, `SubScreen.kt` et, au minimum, les 4 écrans racines : il passe avant 063, 071, 073, 078.
3. **Écrans de la planche 1** (en parallèle, fichiers disjoints) : accueil 063 → 064 ; résultat 065 ; ravito 066 ; séance en cours 067 → 068.
4. **Écrans de la planche 2** (en parallèle) : horaires 069 ∥ 070 ; historique 071 ∥ ressenti 072 ; produits 073 → 074 ; nouvelle séance 075 (après 065) ∥ Intervals.icu 076.
5. **Premier lancement et réglages** : 077 ∥ 078 ∥ 079.
6. **Clôture** : 080.

Les étapes 3 à 5 ne dépendent que des fondations, du kit et de la coque : elles peuvent toutes démarrer dès l'étape 2 terminée. L'ordre 3 → 4 → 5 est une priorité (écrans les plus vus d'abord), pas une contrainte.

**Partage des fichiers entre tickets parallèles** (chaque fichier a un seul propriétaire) :
- `feature/session/NewSessionScreens.kt` : 065 en sort le résultat dans son premier commit (`ResultScreens.kt`), puis seul 075 y touche.
- Horaires : 069 possède `ScheduleScreens.kt`, 070 possède `ScheduleTimelineView.kt` et `ScheduleTimeline.kt`.
- Historique : 071 possède `HistoryScreens.kt`, `HistoryRoutes.kt`, `ReplanPanel.kt`, `FeelingViews.kt` ; 072 possède `FeedbackScreen.kt`, `FeedbackScales.kt`.
- Nouvelle séance : 075 possède le formulaire, `WeatherSection.kt`, `SessionEditScreens.kt` ; 076 possède `IntervalsSection.kt`, `IntervalsPick.kt`.
- Réglages : 077 possède `feature/onboarding/*` et `ProfileFormFields.kt` ; 078 possède `SettingsScreens.kt`, `IntervalsSettings.kt`, `RemindersSettings.kt` ; 079 possède les données, « À propos » et la méthode.
- `ui/FuelApp.kt` : seulement 056 (une ligne) et 062 ; un ticket d'écran n'y modifie au plus que l'appel de son écran (nouveau paramètre avec valeur par défaut).
- `ui/components` : un ticket d'écran peut corriger un composant du kit (petite modification + test) ; si deux tickets en ont besoin, le premier mergé gagne et l'autre rebase.
- Textes : les nouveaux textes vont dans un fichier propre au ticket (`res/values/strings_<écran>.xml`) pour éviter les conflits sur `strings.xml`.

### Impact sur les tests existants et risque de régression
- **Ce qui ne bouge pas** : moteur, données, ViewModels et modèles purs (`…Model`) ne sont pas modifiés par les tickets d'écran ; leurs tests restent tels quels. Les tests d'interface cherchent par texte ou description (R5) et aucun ne vérifie une couleur ou une position : ils survivent à un changement de style tant que les libellés restent.
- **Textes cherchés par les tests** : les libellés existants sont conservés (spécifications §4). Exceptions connues :
  - `home_title` (« Bienvenue ! … », environ 15 recherches dans 6 fichiers) disparaît au 063 : remplacé par une étiquette de test stable sur le titre en phrase ;
  - libellés de la carte de séance renommés par J (« Composer le ravito », « Caler les horaires », « Voir le plan », « Démarrer », « Reprendre ») : listés et tests mis à jour dans le 063 ;
  - tout autre libellé renommé est listé dans son ticket, avec ses tests mis à jour dans la même PR.
- **Comportements retirés par décision du porteur** (062) : bouton « Nouvelle séance » et « + » contextuel de l'accueil (033, 038), changement d'onglet depuis un sous-écran (BUG-029) : tests adaptés ou retirés avec la raison, notée dans le ticket et dans `docs/tests.md`. La protection des modifications non enregistrées au **retour** est vérifiée écran par écran.
- **Sémantique du kit** : les choix groupés gardent l'état sélectionné (`assertIsSelected`), les compteurs gardent les descriptions de leurs boutons, les champs restent trouvables par leur libellé (critères de 060) : les tests qui manipulent puces, boutons radio et champs restent valables.
- **Mise en page** : la nouvelle police et les tailles de J peuvent faire échouer des tests de non-troncature ou d'écartement (ressenti, frise, boutons de carte) : on corrige l'écran, jamais le seuil.
- **Contrastes** : `ThemeContrastTest` est réécrit au 056 et reste la barrière AA ; `AccessibilityAuditTest` (libellés, cibles ≥ 48 dp, clair et sombre) doit rester vert à chaque PR.
- **Stratégie** : une PR par ticket, petite ; suite complète verte avant merge (`spotlessCheck lint test assembleDebug`) ; aucun test retiré sans raison écrite ; garde-fou 061 dont la liste d'exceptions se vide ; captures avant / après (clair, sombre, 200 %) et installation sur le S25 avant chaque merge visible ; backlog gelé pendant le 024, donc pas de conflit avec d'autres fonctions. L'appli doit rester utilisable et conforme AA **à chaque merge** (mélange ancienne mise en page / nouvelles couleurs entre 056 et les tickets d'écran).
- **Risque à surveiller** : rendu de la police variable par Robolectric (captures) ; vérifié au 057, sinon captures sur émulateur ou sur le S25.

### Questions ouvertes issues du découpage
- **PO** (063) : la séance mise en avant par le titre et le bloc héros est-elle la plus proche parmi les séances de l'appli **et** les séances Intervals.icu non enregistrées ? Proposition : oui, séance en cours prioritaire.
- **PO** (059) : nutriment principal d'un produit pour la forme de sa pastille. Proposition : boisson → arche, pastille de sel → gemme, sinon fleur.
- **PO** (071) : question 5 des spécifications (tolérance « Comme prévu », libellés d'écart).
- **Porteur, à la validation du 064** : un appui sur un jour de la bande de la semaine fait-il défiler jusqu'à ses séances (proposition), ou la bande reste-t-elle indicative ?
