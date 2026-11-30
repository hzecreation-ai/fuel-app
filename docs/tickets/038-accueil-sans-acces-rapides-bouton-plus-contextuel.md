# Ticket 038 — Accueil : retirer les accès rapides, bouton « + » masqué quand « Nouvelle séance » est visible

- **Statut** : en revue — demande du porteur (30/11/2026), développé le 30/11/2026
- **Taille** : S
- **Dépendances** : 031 (accueil revu), 033 (bouton « + »)

## Besoin (porteur)
- La dernière section de l'accueil, « Accès rapides », est supprimée. On ne garde que le bouton **« Nouvelle séance »**. « Mes produits » et « Mon historique » sont déjà accessibles par les onglets du bas.
- Le **bouton flottant « + »** doit **disparaître dès que le bouton « Nouvelle séance » apparaît à l'écran**, et réapparaître quand il en sort (par défilement).

## Critères d'acceptation
- [x] CA1 : plus de titre « Accès rapides » ni de texte d'aide, ni de boutons « Mes produits » et « Mon historique ». « Nouvelle séance » reste en fin d'accueil, bouton plein vert sapin de 56 dp, pleine largeur.
- [x] CA2 : le « + » est masqué, avec une animation courte, tant que le bouton « Nouvelle séance » est visible, même partiellement, dans la zone affichée. Il réapparaît dès qu'il ne l'est plus. Si l'accueil est court et que « Nouvelle séance » est visible d'entrée, le « + » n'apparaît pas.
- [x] CA3 : la marge basse réservée au « + » (88 dp, ticket 033) est ajustée pour ne pas laisser de vide inutile.
- [x] CA4 : aucune régression : séance en cours en tête, vignettes Intervals.icu, séances prévues, modèles, onglets Produits et Historique.
- [x] CA5 : tests (section retirée, « + » visible ou masqué selon le défilement, accueil court) ; captures `docs/captures/038-*.png` (haut de l'accueil avec le « + », bas avec « Nouvelle séance » sans le « + »). Les tests 031 et 033 sont mis à jour en conséquence.

## Réalisation (développeur)
- **Section retirée** : `QuickAccess` supprimée (`UpcomingSection.kt`), ainsi que les chaînes `home_quick_access`, `home_quick_products`, `home_quick_history`, `home_new_session_hint`. `HomeActions` perd `onOpenProducts` / `onOpenHistory`, et `FuelApp.kt` ne les branche plus (hors dossier `feature/home`, retouche nécessaire à la compilation). « Nouvelle séance » devient `NewSessionButton` (`HomeScreen.kt`) : plein vert sapin, 56 dp, pleine largeur.
- **« + » contextuel** (`HomeAddMenu.kt`) : `ContextualHomeAddButton` enveloppe `HomeAddButton` dans un `AnimatedVisibility` (fondu + échelle, 150 ms). La visibilité de « Nouvelle séance » est lue par `onGloballyPositioned` + `boundsInWindow()` : ces bornes sont rognées par la zone de défilement, donc non vides dès qu'un pixel du bouton est affiché (`Rect.isPartlyShown`). L'état (`Boolean?`, `null` avant le premier placement) ne change qu'au franchissement du bord : réécrire la même valeur à chaque image n'invalide rien, et il n'est lu que dans le bouton « + » (lambda `shown`), seul recomposé. Règle `isAddButtonShown` : affiché seulement si « Nouvelle séance » est placé ET hors zone ; accueil court ⇒ le « + » n'apparaît jamais.
- **Marge basse** : 88 dp → 16 dp (constante `HOME_FAB_CLEARANCE` supprimée). En bas de l'accueil, « Nouvelle séance » est visible donc le « + » est masqué : rien n'est recouvert.
- **Tests** : nouveau `HomeAddButtonVisibilityTest` (règle d'affichage, bornes rognées, section retirée + bouton 56 dp pleine largeur, accueil court sans « + », masquage/réapparition au défilement, marge basse de 16 dp). Fixture partagée `HomeTestFixtures.kt` (`LONG_HOME_PLANNED`, accueil plus haut que l'écran). Mis à jour : `HomeAddButtonTest` (033, accueil long ; test « accès rapides » retiré), `HomeAddMenuCaptureTest` (033, accueil long), `HomePlannedCardTest` et `HomePlannedCardQaTest` (031, ordre et section sans accès rapides), `HomeLiveCardQaTest` (015 : la coexistence carte / « + » suppose désormais un accueil long).
- **Captures** : `HomeAddButtonVisibilityCaptureTest` → `docs/captures/038-accueil-haut-avec-plus.png`, `docs/captures/038-accueil-bas-sans-plus.png`.
- **Non modifié (à arbitrer)** : les docs de design et anciennes fiches citent encore les accès rapides (`docs/design/principes.md`, `docs/design/022-accueil-seances-a-venir.md`, `022-accueil.svg`, `docs/tests.md`) ; elles restent l'historique des décisions.

## Comment tester
- `./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.home.*"`
- Captures : `FUEL_CAPTURES_DIR=<chemin>/docs/captures ./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.home.HomeAddButtonVisibilityCaptureTest"`
- Sur téléphone : accueil avec plusieurs séances prévues ⇒ « + » visible en haut ; défiler jusqu'à « Nouvelle séance » ⇒ le « + » disparaît en fondu ; remonter ⇒ il revient. Accueil vide ⇒ pas de « + ». Onglets Produits et Historique inchangés.
