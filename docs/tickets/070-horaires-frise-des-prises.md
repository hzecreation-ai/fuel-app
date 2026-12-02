# Ticket 070 — Horaires des prises J (2/2) : frise des prises

- **Statut** : en revue (02/12/2026), branche `feature/070-horaires-frise-des-prises`
- **Taille** : M
- **Dépendances** : 058, 059, 060
- **Réf.** : ticket 024 ; `docs/design/024-j-specs.md` §2 (`IntakeTimeline`), §3.8 ; planche 2 écran 2 ; tickets 028 (boisson continue), 030 (frise)
- **Parallélisme** : en même temps que 069 (ce ticket possède `ScheduleTimelineView.kt` et `ScheduleTimeline.kt`, y compris le choix « Frise / Liste » et la carte de la prise choisie dans la vue Frise ; voir 069). Aussi en parallèle avec les autres écrans.

## Objectif
La frise de J : badges ambre des prises au-dessus de l'axe du temps, ligne de boisson dessous avec un repère en arche par bidon fini et une phrase, prise choisie en ambre plein et détaillée dessous.

## Périmètre
- `ScheduleTimelineView.kt` : `IntakeTimeline` (dans `feature/fueling/`), 120 dp de haut ; badges de prise (forme du nutriment principal, conteneur ambre, sélectionnée en ambre plein) avec cible ≥ 48 dp ; graduations ; ligne de boisson (repères en arche, phrase « Eau : 2 bidons, le premier fini vers 1:15 ») ; `ChoiceGroup` « Frise / Liste » (+ « Ajouter » sur la même rangée) ; carte de la prise choisie (bloc connecté : heure de course, heure d'horloge, contenu, paire « Déplacer » + « Supprimer »).
- Au-delà de 130 % de police : bascule automatique en vue Liste.
- `ScheduleTimeline.kt` (modèle pur) : inchangé, sauf ajout pur et testé si la maquette demande une information nouvelle.
- Garde-fou 061 : retrait de l'exception `ScheduleTimelineView.kt`.

## Critères d'acceptation
- [ ] CA1 : chaque prise de la frise est une cible ≥ 48 dp avec une description (« Prise de 1:00, gel 25 g ») ; deux prises proches restent séparables (règle d'écartement du 030 conservée).
- [ ] CA2 : prise choisie repérable sans la couleur (ambre plein + taille) ; ses actions sont les mêmes qu'en vue Liste.
- [ ] CA3 : la ligne de boisson donne en texte le nombre de bidons et l'heure du premier fini.
- [ ] CA4 : à plus de 130 % de police, la vue Liste s'affiche à la place de la frise (test `fontScale = 1.5`).
- [ ] CA5 : aucune couleur ni taille de texte en dur (garde-fou sans exception pour ce fichier).

## Tests existants impactés
`ScheduleTimelineScreenTest`, `ScheduleTimelineQaTest`, `ScheduleTimelineLayoutQaTest`, `ScheduleTimelineTest`, `ScheduleTimelineCaptureTest` : textes et descriptions conservés ; les seuils de mise en page (écartement, non-chevauchement) restent ceux du 030.

## Captures et validation du porteur
Captures avant / après, clair et sombre, 100 % et 150 % (bascule) : frise 6 prises, prise choisie, boisson continue → `docs/captures/070-*.png`. Installation sur le S25 ; accord du porteur noté ici avant le merge.

## Réalisation (developpeur, 02/12/2026)

### Fait
- **Frise `IntakeTimeline`** (`ScheduleTimelineView.kt`), dans un bloc du kit (`SegmentedBlock`) : badges des prises au-dessus de l'axe, **à la forme du nutriment principal** du produit principal (paramètre `nutrient` du 059 : fleur, arche, gemme), conteneur ambre (`tertiaryContainer`) ; prise choisie en **ambre plein et plus grande** (44 dp au lieu de 36, `stateDescription` « Détail affiché ») ; cible de 48 dp par badge ; tiges ambre ; pastille « +N » / « ×2 » en `inverseSurface`. Placement, écartement, rangées et regroupement du 030 inchangés (`ScheduleTimeline.layout`).
- **Graduations** : heures de course et d'horloge en `bodySmall`, hauteur calculée depuis l'interligne du thème (plus de hauteur fixe de 20 dp qui rognait les heures quand la police grandit).
- **Ligne de boisson** : piste continue, un **repère en arche** (forme de l'eau) par bidon / flasque fini, numéroté ; phrase sous la frise « Eau : 2 bidons, le premier fini vers 1:15. Bois ~67 mL toutes les 10 min, en continu. » (pluriel, flasques au féminin pour la course à pied). Elle remplace la légende « Sous la frise : … ».
- **Prise choisie** en bloc connecté (`SegmentedGroup`) : heure de course en `figureSmall`, « à 10:30 », libellé, apports, produits (pastille à la bonne forme), fenêtre sans glucides ; paire « Déplacer » (`Tonal`) + « Supprimer » (`Danger`, confirmation du 069 conservée) à parts égales ; ligne boisson (gorgées, bidon fini à côté) ; « Fermer le détail » en bouton `Text`.
- **Rangée « Frise / Liste » + « Ajouter »** : `ChoiceGroup` du kit et bouton tonal « Ajouter » (description « Ajouter une prise ») sur la même rangée ; l'ancien bouton « Ajouter une prise » sous la liste est retiré (`ScheduleScreens.kt`, modification minimale : appel de la rangée, vue affichée, suppression du bouton). La rangée est placée juste au-dessus de la frise (après les totaux).
- **Bascule au-delà de 130 %** (CA4, et correctif du constat de la revue du 069 à 200 % : « Supprim/er » coupé, heures qui se chevauchent) : `ScheduleViewRules` (modèle pur, `ScheduleTimeline.kt`) ; au-delà de 1,3, la liste s'affiche, « Frise » est grisée, « Ajouter » passe sous le choix et une phrase l'explique (« Avec cette taille de texte, tes prises s'affichent en liste. »). Le choix de l'utilisateur est gardé : revenu à une police normale, la frise revient.
- `ScheduleView` déplacé dans `ScheduleTimeline.kt` (même paquet, aucune signature changée pour les appelants).
- **Garde-fou 061** : `fueling/ScheduleTimelineView.kt` retiré de la liste d'exceptions ; plus aucune couleur ni taille de texte en dur dans le fichier.
- **Kit** (petite modification) : `ProductIconBadge` expose le nutriment de sa forme en sémantique (`ShownNutrient`), pour les tests ; test ajouté.

### Textes
Nouveaux dans `res/values/strings_timeline_j.xml` (`timeline_add`, `timeline_list_only`, `timeline_drink_bottles`, `timeline_drink_flasks`, `timeline_drink_rhythm`), espaces insécables entre nombre et unité. Supprimés car plus utilisés : `timeline_legend_bottle`, `timeline_legend_flask`. **Libellé visible renommé** : le bouton d'ajout (prises présentes) affiche « Ajouter » au lieu de « Ajouter une prise » ; « Ajouter une prise » reste sa description et le libellé de l'état vide. Aucun test ne cherchait l'ancien bouton par son texte.

### Tests
- Nouveaux : `ScheduleTimelineJTest` (Compose) : CA4 à 150 % (liste, « Frise » grisée, phrase, « Ajouter » présent) et frise conservée à 130 % ; CA2 (un seul badge agrandi, état « Détail affiché », cibles ≥ 48 dp) ; forme de chaque badge = nutriment principal, arche pour les bidons ; CA3 (phrase de la ligne de boisson) ; « Ajouter » ≥ 48 dp ouvre le dialogue ; carte de la prise choisie à 130 % sur 360 dp en rendu natif (aucune ellipse, aucun texte rogné, aucun mot coupé) ; `ShownNutrient` du kit. `ScheduleTimelineTest` (JVM) : seuil de bascule.
- Adapté : `ScheduleTimelineQaTest` (séance sans boisson) : le contrôle d'absence de la légende supprimée vise la nouvelle phrase « Eau : … ». Clics de confirmation de suppression du 069 conservés. Aucun test retiré ; seuils d'écartement et de non-chevauchement du 030 inchangés.
- Captures : `ScheduleTimelineJCaptureTest` (ignoré sans `FUEL_CAPTURES_DIR`, suffixe facultatif `FUEL_CAPTURES_SUFFIX`) → `docs/captures/070-{frise,prise-choisie}-{100,150}-{clair,sombre}[-avant].png` (sortie de 2 h 30, 6 prises, deux bidons).

### Comment tester
`./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.fueling.Schedule*" --tests "app.fuel.ui.theme.VisualTokensGuardTest"` ; captures : `FUEL_CAPTURES_DIR=<chemin absolu> ./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.fueling.ScheduleTimelineJCaptureTest"`. Sur le téléphone : « Caler les horaires » d'une séance avec boisson : badges ambre à la forme du nutriment, toucher une prise (badge plein et plus grand, bloc dessous), « Supprimer » (confirmation), « Ajouter » sur la rangée ; police du système > 130 % : la liste remplace la frise.

### Hypothèses et points à suivre
- **Hauteur « 120 dp »** (§2) : la frise garde les deux rangées de badges et les deux lignes d'heures du 030 (heure réelle exigée par les tests) ; elle fait environ 150 dp sans rangée décalée, plus avec la ligne de boisson. Les seuils du 030 priment (fiche, « Tests existants impactés »).
- **Phrase de boisson** : « Eau : » comme la maquette, même pour une boisson sucrée (la ligne est celle de l'eau, forme en arche) ; le rythme des gorgées suit dans la même phrase.
- **Tiges ambre** : l'ambre reste réservé aux prises (tiges et badges uniquement).
- **Rangée à 100-130 %** : si la place manque, le choix Frise / Liste passe sur deux rangées (comportement du `ChoiceGroup`) plutôt que de rogner « Ajouter ».
- Test « Ajouter » en configuration par défaut (`w320dp-h470dp`) : piège Robolectric du dialogue à champ (docs/tests.md §59.1).
- Validation du porteur sur le S25 : à faire avant le merge.

### Build
`./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :app:assembleDebug` : vert (app : 1 503 tests, aucun échec).

## Revue + QA (02/12/2026)

**Verdict : favorable**, sous réserve de la décision du PO sur BUG-131 (libellé, non bloquant) et de l'accord du porteur sur le S25. Détail : `docs/tests.md` §64.

### Revue
- Conforme au §2 / §3.8 et au kit (`SegmentedBlock`, `SegmentedGroup`, `ChoiceGroup`, `FuelButton`, `ProductIconBadge`) ; aucun composant refait en double. Aucun ViewModel, moteur ni donnée touché ; `ScheduleViewRules` est un ajout pur testé (JVM) ; `ScheduleView` déplacé sans changement de signature.
- Garde-fou 061 sans exception pour le fichier ; restent des `dp` de géométrie (hors périmètre du garde-fou).
- Comportements conservés : confirmation de suppression (testée depuis la carte de la frise), état vide avec son action, lecture seule (ni ajout ni suppression), sélection refermée à chaque changement d'échéancier.
- `ScheduleTimelineQaTest` adapté à juste titre ; aucun test retiré.
- Hypothèses : hauteur ~150 dp au lieu de 120 (acceptée, seuils du 030) ; « Eau : » pour une boisson sucrée ⇒ **BUG-131** (PO) ; tiges ambre (ambre réservé aux prises) : OK.
- Kit : `ProductIconBadge` n'ajoute qu'une sémantique (`ShownNutrient`), rendu inchangé.
- Captures : lisibles, ambre plein du badge choisi bien repérable, bascule à 150 % claire (« Frise » grisée + phrase).

### QA
- CA1 à CA5 : OK (tests du développeur + `ScheduleTimelineJQaTest`).
- 100 / 115 / 130 % sur 360 dp en rendu natif : rien de rogné, heures sans chevauchement, « Supprimer » entier, rangée Frise / Liste / Ajouter dans l'écran. 200 % : liste, rien de coupé.
- « Ajouter » : sur la rangée en vue Frise et en vue Liste, pleine largeur sous le choix au-delà de 130 %, action de l'état vide conservée ; un seul bouton d'ajout.
- Contrastes clair / sombre : OK (icône du badge ambre 4,19:1 en clair, au-dessus des 3:1 d'un pictogramme).
- Correctif fait en QA (demande du chef de projet) : BUG-112, la boîte « Quitter sans enregistrer ? » des horaires passe en deux boutons texte ; test adapté.

### Reste à vérifier sur le S25
Hauteur de la frise et défilement au doigt, bascule avec la police du système > 130 %, pastille « +N » au bord droit, badge choisi en plein soleil.
