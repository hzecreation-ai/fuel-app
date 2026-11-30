# Ticket 038 — Accueil : retirer les accès rapides, bouton « + » masqué quand « Nouvelle séance » est visible

- **Statut** : en revue — demande du porteur (30/11/2026), développé le 30/11/2026
- **Taille** : S
- **Dépendances** : 031 (accueil revu), 033 (bouton « + »)

## Besoin (porteur)
- La dernière section de l'accueil, « Accès rapides », est supprimée. On ne garde que le bouton **« Nouvelle séance »**. « Mes produits » et « Mon historique » sont déjà accessibles par les onglets du bas.
- Le **bouton flottant « + »** doit **disparaître dès que le bouton « Nouvelle séance » apparaît à l'écran**, et réapparaître quand il en sort (par défilement).
- **Décision du porteur (30/11) : pas de lien Nouvelle séance dans l'encart Intervals.icu.** L'encart vide « Aucune séance planifiée ces 7 prochains jours. » garde son texte, sans bouton. Le « + » garde la règle du 038 : masqué quand le bouton « Nouvelle séance » du bas est visible.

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

## Revue et QA (30/11/2026, une seule passe)

**Verdict : favorable, aucun bug bloquant.** `./gradlew spotlessCheck lint test assembleDebug` : BUILD SUCCESSFUL (tests inchangés de la tête 038, plus `HomeAddButtonVisibilityQaTest` : 9/9).

### Revue de code
- **Détection de visibilité** (`HomeScreen.kt:394`) : `boundsInWindow()` n'est rognée que par les parents qui découpent (couche `clip`) ; c'est le cas de `verticalScroll` (`clipScrollableContainer`), puis de la fenêtre. La zone utile s'arrête au-dessus de la barre d'onglets (`NavHost` déjà décalé par `innerPadding`), donc un bouton passé sous la barre compte bien comme hors zone. `onGloballyPositioned` est rappelé à chaque déplacement (défilement, données chargées après coup, police agrandie qui allonge l'accueil) : la règle suit. Le « + » est posé par-dessus la liste sans la redimensionner : pas de boucle d'oscillation.
- **Tirer pour rafraîchir** : l'indicateur M3 se superpose au contenu sans le décaler ; vérifié par QA-AR08. **Rotation / retour de navigation** : l'état (`remember`, `HomeScreen.kt:325`) repart de `null` puis est recalculé au premier placement ; le défilement (`rememberScrollState`) est restauré, le « + » reste masqué (QA-AR04 à AR06). **Clavier** : aucun champ sur l'accueil, sans objet.
- **Recompositions** : l'état n'est lu que dans la lambda `shown` (`HomeScreen.kt:400`), donc seul `ContextualHomeAddButton` est recomposé ; réécrire la même valeur à chaque image ne déclenche rien.
- **Animation** (`HomeAddMenu.kt:104`) : fondu + échelle 150 ms, conforme au CA2. Le menu ouvert disparaît avec le « + » et se rouvre fermé (QA-AR07).
- **`onOpenProducts` / `onOpenHistory`** retirés de `HomeActions` et de `FuelApp.kt` : plus aucun appelant ; `navigateToTab` reste utilisé par la barre d'onglets (`FuelApp.kt:766`). Pas de régression : Produits et Historique restent accessibles par les onglets.
- **Tests 031 / 033 / 015 modifiés** : aucun affaibli. Les assertions retirées portent sur les éléments supprimés (« Mes produits », « Mon historique », titre « Accès rapides ») ; le test 033 « Nouvelle séance toujours là » est repris, en plus strict (56 dp, pleine largeur, clic), dans `HomeAddButtonVisibilityTest`. Passer les tests 033 / 015 sur un accueil long est nécessaire, puisque le « + » est désormais masqué sur un accueil court.
- Chaînes supprimées : plus aucune référence (pas de dossier de traduction). Aucune mention d'IA dans le diff ni dans les commits.

### Critères d'acceptation
- **CA1 — conforme** : section, phrase d'aide et deux boutons absents ; « Nouvelle séance » en fin d'accueil, plein vert sapin, ≥ 56 dp, pleine largeur (QA-AR00, capture bas).
- **CA2 — conforme** : masqué dès 1 px visible, réapparition, animation 150 ms, accueil court sans « + » (QA-AR00 à AR09). L'animation elle-même n'est pas rendue par Robolectric.
- **CA3 — conforme** : marge basse 16 dp mesurée. Quand le « + » est affiché, il recouvre le bas de la dernière carte visible, mais un défilement de quelques pixels fait apparaître « Nouvelle séance » et masque le « + » : rien n'est inaccessible.
- **CA4 — conforme** (tests) : séance en cours en tête (QA-AR02 / AR03), vignettes Intervals, séances prévues, modèles (tests 022 / 026 / 031 verts), onglets inchangés (relecture `FuelApp.kt`).
- **CA5 — conforme** : tests présents, captures régénérées et relues (hors dépôt, à valider par le porteur).

### Observations (non bloquantes, à arbitrer)
1. Le lien « Nouvelle séance » de l'état vide Intervals (`UpcomingSection.kt:178`) n'est pas pris en compte : sur un accueil long sans séance Intervals, ce lien et le « + » sont visibles ensemble en haut d'écran (QA-AR09 fixe ce comportement). Lecture littérale du CA2 (« le bouton Nouvelle séance » = celui de fin d'accueil) : conforme. Au PO de dire si c'est voulu. **Tranché** : voir « Décision du porteur (30/11) » ci-dessous.
2. Sur un accueil long, le « + » apparaît en fondu à chaque arrivée sur l'accueil (état initial `null`, donc masqué, puis affiché après le premier placement). Effet de 150 ms, sans gêne ; à confirmer sur le S25.

### Non vérifié
- Appareil réel : fluidité au défilement rapide, police système 200 %, tirer pour rafraîchir au doigt.

### Ajouts QA
- `app/src/test/kotlin/app/fuel/feature/home/HomeAddButtonVisibilityQaTest.kt` (QA-AR01 à AR09) ; `docs/tests.md` § 23 ; notes « retiré par le ticket 038 » dans `docs/design/principes.md` et `docs/design/022-accueil-seances-a-venir.md`.

## Correctif après décision du porteur (30/11, branche `fix/038-encart-intervals-sans-lien`)
- `UpcomingSection.kt` : `EmptyState` n'affiche plus que son texte ; le paramètre `onNewSession` est retiré de `EmptyState` et de `UpcomingSection` (appel mis à jour dans `HomeScreen.kt`). Détection du « + » inchangée (un seul bouton suivi).
- Tests : QA-AR09 (`HomeAddButtonVisibilityQaTest`) vérifie désormais l'encart sans lien, un seul « Nouvelle séance », « + » affiché en haut et masqué en bas ; `HomeUpcomingScreenTest` « empty week » vérifie l'absence du lien. `docs/tests.md` (QA-AR09) mis à jour.
- Comment tester : `./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.home.*"` ; sur téléphone, Intervals connecté sans séance sur 7 jours ⇒ l'encart affiche le texte seul.
