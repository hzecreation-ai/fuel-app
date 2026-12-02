# BUG-147 — Captures du 018 : `IntervalsCaptureTest` « list then prefilled form » échoue (liste jamais calculée)

- **Statut** : corrigé au ticket 080 (02/12/2026), en revue (constaté en revue + QA du ticket 076, PR #95, 02/12/2026)
- **Gravité** : mineure (outillage : test de capture seulement, ignoré sans `FUEL_CAPTURES_DIR`, donc invisible en CI ; aucun effet sur l'appli)
- **Lié à** : BUG-053 (`openIntervalsList`), 018, 036

## Étapes
```
export FUEL_CAPTURES_DIR=<dossier absolu>
./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.session.IntervalsCaptureTest"
```

## Attendu
Les deux tests passent et écrivent `018-reglages-intervals.png`, `018-liste-seances.png`, `018-seance-preremplie.png`.

## Obtenu
`settings, list and prefilled form` passe ; `list then prefilled form` échoue à chaque essai (3 sur 3) :
```
androidx.compose.ui.test.ComposeTimeoutException: Condition still not satisfied after 5000 ms
	at app.fuel.testing.IntervalsListWaitsKt.openIntervalsList(IntervalsListWaits.kt:21)
	at app.fuel.feature.session.IntervalsCaptureTest.list then prefilled form(IntervalsCaptureTest.kt:156)
```
Reproduit **à l'identique sur develop** (`5b83a3f`, `IntervalsSection.kt` de develop remis en place) : ce n'est pas une régression du 076. `018-liste-seances.png` et `018-seance-preremplie.png` ne peuvent plus être régénérées.

## Piste
Le test n'a pas de `MainDispatcherRule` (choix voulu pour la capture : vraie frame sur le looper de Robolectric) ; `vm.upcoming.value.available` ne passe jamais à vrai dans ce montage (le `combine` avec Room n'émet pas tant que le looper principal n'est pas pompé par `waitUntil`). Pistes : `shadowOf(Looper.getMainLooper()).idle()` dans la condition, ou attendre la ligne affichée (`onAllNodesWithContentDescription("Sweet spot 3x15", substring = true)`) au lieu de l'état du ViewModel ; ou retirer ce test si les captures 076 / 036 suffisent (décision du chef de projet).

## Correction (ticket 080, 02/12/2026)
Test **réparé** (pas retiré) : dans `IntervalsCaptureTest`, l'attente de la liste fait avancer le looper principal de Robolectric (`shadowOf(Looper.getMainLooper()).idle()`) dans la condition de `waitUntil` ; la valeur combinée avec Room arrive alors. Les deux tests passent avec `FUEL_CAPTURES_DIR` et écrivent `018-reglages-intervals.png`, `018-liste-seances.png`, `018-seance-preremplie.png` (vérifiées : liste J du 076, puis formulaire pré-rempli « Sweet spot 3x15 »). `openIntervalsList` (BUG-053) est inchangé pour les autres tests (ils ont un `MainDispatcherRule`).
