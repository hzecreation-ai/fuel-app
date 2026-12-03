# Ticket 069 — Horaires des prises J (1/2) : écran, intervalle, liste, prise choisie

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue (02/12/2026), branche `feature/069-horaires-ecran-et-liste`
- **Taille** : M
- **Dépendances** : 058, 060
- **Réf.** : ticket 024 ; `docs/design/024-j-specs.md` §3.8 ; planche 2 écran 2 ; tickets 014, 028, 030 ; RAV-4
- **Parallélisme** : en même temps que 070 **à condition de respecter le partage des fichiers** : ce ticket possède `ScheduleScreens.kt` ; 070 possède `ScheduleTimelineView.kt` et `ScheduleTimeline.kt`. Les signatures entre les deux fichiers ne changent pas (sinon : se coordonner, le premier mergé gagne). Aussi en parallèle avec les autres écrans.

## Objectif
Habiller l'écran des horaires : titre « 6 prises sur 2 h 30 », intervalle réglé par un compteur, vue « Frise / Liste » en choix groupé, liste des prises, actions de la prise choisie et « Enregistrer les horaires » en bouton géant.

## Périmètre (`feature/fueling/ScheduleScreens.kt`)
- Titre en phrase (nombre de prises + durée) et sous-titre (départ, fin).
- Intervalle en `QuantityStepper` (pas de 5 min) avec « Recalculer les horaires » en pied du bloc ; réglage « Boire toutes les 10 / 15 / 20 min » en `ChoiceGroup`.
- Vue « Liste » : prises en `SegmentedGroup` (heure de course `figureSmall`, heure d'horloge, contenu), actions « Déplacer » + « Supprimer » (`Danger`, avec confirmation) ; « Ajouter » une prise.
- Dialogues (déplacer, ajouter, confirmation de recalcul) avec les composants du kit ; `InfoBlock` `Warning` « Horaires à recalculer » ; `EmptyState` sans prise.
- « Enregistrer les horaires » et « Démarrer la séance » en `FloatingBottomAction`.
- Écran en lecture seule ouvert depuis « Prises » pendant la séance (014) : même style, sans action de modification.

## Critères d'acceptation
- [ ] CA1 : le nombre de prises du titre égale celui de la liste, de la frise et de l'accueil (test Compose sur un même plan).
- [ ] CA2 : chaque prise est atteignable par une cible ≥ 48 dp ; la vue Liste donne toutes les actions sans geste fin.
- [ ] CA3 : heure de course et heure d'horloge affichées pour chaque prise.
- [ ] CA4 : « Supprimer » est en `Danger` et demande confirmation ; l'ambre n'est utilisé que pour les prises.
- [ ] CA5 : recalcul après modification manuelle : confirmation inchangée ; modifications non enregistrées protégées au retour.
- [ ] CA6 : à 200 %, aucune heure ni quantité tronquée.

## Tests existants impactés
`ScheduleScreenTest`, `ScheduleQaTest`, `ScheduleModelTest` (JVM, inchangé) : textes conservés ; libellés renommés listés ici.

## Captures et validation du porteur
Captures avant / après, clair et sombre, 100 % et 200 % : vue Liste, prise choisie, avertissement « à recalculer », lecture seule pendant la séance → `docs/captures/069-*.png`. Installation sur le S25 ; accord du porteur noté ici avant le merge.

## Réalisation (developpeur, 02/12/2026)

### Fait (`feature/fueling/ScheduleScreens.kt`)
- **Titre en phrase** `headlineSmall` : « 7 prises sur 3 h 00 » (pluriel ; « Aucune prise sur … » à zéro ; durée en espaces insécables) ; sous-titre « Départ prévu à 09:30 · fin vers 12:30 ».
- **Intervalle** : bloc connecté « Intervalle / entre deux prises » avec `QuantityStepper` (pas de 5 min, bornes du moteur, valeur hors pas ramenée au multiple de 5 voisin : `IntervalSteps`, logique pure testée) et « Recalculer les horaires » en `SegmentedFooterAction` ; aide et « Utiliser N min pour mes prochaines séances » (bouton `Text`) conservés.
- **Recalcul** : confirmation « Recalculer les horaires ? » si des horaires ont été retouchés à la main (déplacer, supprimer, ajouter depuis l'ouverture) ou relus d'un enregistrement ; sinon recalcul direct.
- **Avertissements** : `InfoBlock` `Warning` « Horaires à recalculer » quand le plan a changé depuis les derniers horaires (`ScheduleUiState.scheduleOutdated`, même règle que l'accueil : intervalle connu, plus d'horaires enregistrés) ; erreurs et avertissements du moteur et produits non placés regroupés dans un `InfoBlock` `Warning` « À savoir ».
- **Vue Liste** : `SegmentedGroup`, une ligne par prise : heure de course en `figureSmall` et « à 10:10 » au début (description complète de la prise conservée), libellé et apports, pastilles des produits (forme du nutriment principal), mention « fenêtre sans glucides » ; « Déplacer » (`Tonal`) et « Supprimer » (`Danger`) en boutons de 48 dp qui passent sous le texte. « Ajouter une prise » en bouton tonal sous la liste ; sans prise : `EmptyState` avec l'action.
- **Suppression** : dialogue de confirmation « Supprimer cette prise ? » (« Supprimer la prise » en `Danger`), **aussi depuis la carte de la frise** (le rappel `onRemove` passe par l'écran).
- **Dialogues** déplacer / ajouter : `FuelTextField`, boutons `FuelButton` ; choix du produit en liste segmentée sélectionnable avec la pastille à la bonne forme (`nutrient = snapshot.mainNutrient`).
- **Hydratation** : `SectionHeader`, rythme « Boire toutes les 10 / 15 / 20 min » en `ChoiceGroup`.
- **Action du bas** : « Enregistrer les horaires » (chargement pendant l'enregistrement) puis « Démarrer la séance » en `FuelButton` géant dans `FloatingBottomAction` (dégradé, élévation).
- **Lecture seule** (séance démarrée, ouverte depuis « Prises ») : même écran sans intervalle, sans action de modification ni bouton du bas ; `InfoBlock` « Séance en cours : tu consultes tes horaires ici, ils ne se modifient plus. » (séance terminée : message existant).
- **Textes** : nouveaux dans `res/values/strings_schedule_screen.xml` ; espaces insécables entre nombre et unité dans `strings_schedule.xml` (apports, totaux, débit, rythme, intervalle par défaut). Supprimés car plus utilisés : `schedule_header`, `schedule_interval_label`, `schedule_intake_time`. **Aucun libellé cherché par les tests renommé.**
- Garde-fou 061 : aucune valeur visuelle en dur (le fichier n'était pas dans la liste d'exceptions).

### Tests
- Nouveaux : `ScheduleIntervalStepsTest` (JVM : pas, bornes, valeurs hors pas, condition « à recalculer ») ; `ScheduleScreenJTest` (Compose) : CA1 (titre = frise = liste), CA2/CA3 (heures de course et d'horloge, actions ≥ 48 dp), CA4 (confirmation de suppression, annuler), CA5 (recalcul direct puis confirmé après un déplacement), compteur ±5, bloc « à recalculer », état vide, lecture seule, CA6 (200 % sur 360 dp en rendu natif : heures et apports entiers, aucun mot coupé, aucune unité séparée de son nombre, police réellement agrandie).
- Adaptés : `ScheduleScreenTest` (clic sur « Supprimer la prise » après « Supprimer » ; avertissement cherché en `substring` car regroupé dans un bloc) ; `ScheduleTimelineScreenTest` (1 ligne) et `ScheduleTimelineQaTest` (4 lignes) : confirmation de suppression ajoutée. Aucun test retiré.
- Captures : `ScheduleScreenCaptureTest` (ignoré sans `FUEL_CAPTURES_DIR`) → `docs/captures/069-{liste,prise-choisie,a-recalculer,lecture-seule}-{100,200}-{clair,sombre}[-avant].png`.

### Comment tester
`./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.fueling.Schedule*"` ; captures : `FUEL_CAPTURES_DIR=<chemin absolu> ./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.fueling.ScheduleScreenCaptureTest"`. Sur le téléphone : Accueil → « Caler les horaires » d'une séance planifiée : compteur ±5, « Recalculer » (confirmation après un déplacement), vue Liste, « Supprimer » (confirmation), retour avec modifications (confirmation) ; démarrer la séance puis « Prises » : lecture seule.

### Hypothèses et points à suivre
- **Action flottante** : l'écran enveloppe `SubScreen` dans `FloatingBottomAction` depuis `ScheduleScreens.kt` (marge clavier consommée pour le contenu) ; `SubScreen` n'est pas modifié. Quand le 065 (`SubScreen(floatingAction = …)`) sera fusionné, basculer sur son paramètre.
- **« Ajouter » sur la rangée Frise / Liste** (§3.8) : la bascule appartient au 070 (signature inchangée) ; « Ajouter une prise » reste sous la liste en attendant.
- **Frise à 200 %** (070) : la carte de la prise choisie coupe « Supprimer » et les heures de la frise se chevauchent (capture `069-prise-choisie-200-*`) : relève du 070 (bascule en Liste au-delà de 130 %).
- **Confirmation du recalcul** : « retouché à la main » est suivi par l'écran (perdu si le système tue le processus) ou déduit d'horaires relus d'un enregistrement ; le ViewModel n'a pas été modifié.
- **CA1 « accueil »** : l'accueil n'affiche pas encore de nombre de prises ; le test compare titre, frise et liste. À compléter au 063.
- **Tests Compose à 360 dp** : en rendu Robolectric par défaut (mesures de texte factices), un dialogue contenant un champ de texte ne devient jamais « au repos » avec `w360dp-h800dp` ; les tests de dialogue restent sur la configuration par défaut, le test 200 % est en rendu natif.
- Branche : correctif du catalogue du kit (`ic_session`) récupéré par la fusion de `origin/integration/024-etape2`.
- Validation du porteur sur le S25 : à faire avant le merge.

### Build
`./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :app:assembleDebug` : vert.

## Revue + QA (02/12/2026)

**Verdict : favorable**, sous réserve de l'essai sur le S25 et de l'accord du porteur. Aucun bug fiché (BUG-121 et BUG-122 non utilisés). Détail des cas : `docs/tests.md` §59.

### Critères d'acceptation
- CA1 : OK (titre = frise = liste) ; « accueil » invérifiable tant que l'accueil n'affiche pas de compteur (063).
- CA2 : OK (Déplacer / Supprimer ≥ 48 dp en Liste, rythme ≥ 48 dp).
- CA3 : OK (heure de course et d'horloge sur chaque prise).
- CA4 : OK (`Danger` + confirmation, aussi depuis la frise ; pas d'ambre hors des prises).
- CA5 : OK (recalcul confirmé après déplacement, suppression, horaires relus ; retour protégé). La marque « retouché » est en `rememberSaveable` : elle **survit** à la rotation et à la mort du processus (test QA) ; l'hypothèse « perdue si le système tue le processus » est trop prudente, pas de perte silencieuse.
- CA6 : OK en Liste à 200 % sur 360 dp, clair et sombre, écran entier. La frise à 200 % reste au 070.

### Revue
- Périmètre respecté : `ScheduleScreens.kt`, textes, tests ; aucun ViewModel, moteur ni donnée touché ; garde-fou 061 vert ; kit utilisé sans doublon.
- Tests de la frise (070) modifiés pour le clic de confirmation : légitime.
- Action flottante : pas de double marge clavier aujourd'hui (`consumeWindowInsets(ime)` annule `imePadding` de `SubScreen`). **À la fusion avec le 065** : passer à `SubScreen(floatingAction = …)` et retirer l'enveloppe, sinon double marge et double dégradé.
- Boîte « Quitter sans enregistrer ? » : « Quitter » passe en `Danger` ; à harmoniser avec BUG-112 (« action destructrice pas mise en avant »).
- Recalcul refusé par le moteur après confirmation : la marque « retouché » est remise à zéro ; sans gravité (l'utilisateur a déjà accepté).
- Piège Robolectric noté dans `docs/tests.md` §59.1 (dialogue à champ jamais « au repos » en `w360dp` sans rendu natif).

### Corrigé en QA
- `ScheduleScreenJTest` : l'expression des unités était dans une chaîne non brute (`\b` = retour arrière) ; le contrôle « unité séparée de son nombre » ne vérifiait rien. Passée en chaîne brute, le test reste vert.
- `strings_schedule.xml` : espace insécable dans « Bidon / Flasque N (500 mL) ».
- Ajout de `ScheduleScreenJQaTest` (6 tests) : horaires relus ⇒ confirmation, suppression confirmée ⇒ confirmation, marque gardée après recréation, « Démarrer la séance », rythme ≥ 48 dp, écran entier à 200 % en sombre.

### Build
`spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :app:assembleDebug` : vert (app 1273 tests, data 158, engine 439, aucun échec).

### Reste à vérifier sur le S25
Compteur ±5 (appui long), « Recalculer » confirmé après un déplacement, « Supprimer » confirmé (liste et frise), geste retour avec modifications, lecture seule depuis « Prises », rendu de l'action flottante.
