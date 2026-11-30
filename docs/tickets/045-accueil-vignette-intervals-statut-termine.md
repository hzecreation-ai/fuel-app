# Ticket 045 — Accueil : vignette Intervals.icu « Terminée » et badge « Enregistrée »

- **Statut** : en revue — développé le 30/11/2026 (branche `feature/045-vignette-terminee`)
- **Taille** : S
- **Dépendances** : 026 (vignettes Intervals.icu), 036 (liste de Nouvelle séance), 016 (séance terminée)

## Besoin (porteur)
1. Quand une séance est **terminée**, son statut sur la vignette Intervals.icu de l'accueil passe à **« Terminée »**, écrit dans une **couleur différente** de celle des autres statuts.
2. Le badge « Déjà enregistrée » devient simplement **« Enregistrée »**.

## Critères d'acceptation
- [x] CA1 : une séance Intervals.icu liée à une séance de l'appli au statut DONE affiche « Terminée » sur sa vignette, à la place de « Enregistrée », dans une couleur propre à la palette. Le texte est toujours présent, la couleur ne porte jamais seule l'information. Contraste AA en clair et en sombre.
- [x] CA2 : le badge « Déjà enregistrée » est renommé « Enregistrée » partout : accueil, liste « Tout voir », liste de Nouvelle séance (036), descriptions d'accessibilité.
- [x] CA3 : même règle dans la liste de Nouvelle séance (036). **Décision du porteur (30/11)** : toucher une vignette « Terminée », depuis l'accueil, « Tout voir » ou la liste de Nouvelle séance, ouvre la même page que la séance touchée dans l'historique (fiche de séance du 016/034).
- [x] CA4 : tests (statuts Enregistrée et Terminée, couleur, libellés) ; captures `docs/captures/045-*.png`.

## Réalisation (développeur, 30/11/2026)
- **Données** : `savedIntervalsSessions` renvoie maintenant, par id d'événement, une `SavedIntervalsSession(sessionId, done)` (`done` = statut `DONE` ; une séance abandonnée reste « Enregistrée »). `UpcomingItem` gagne `done` (défaut `false`). Même calcul pour l'accueil, « Tout voir » et la liste de Nouvelle séance.
- **Pastilles** : nouvelle `TileBadge.Done` « Terminée » (remplace « Enregistrée », prime sur « À compléter », la pastille « Course X » reste en tête). « Déjà enregistrée » devient « Enregistrée » (pastille et lecture : « Enregistrée. Appuie pour ouvrir la séance. ») ; vignette terminée lue « … Terminée. Appuie pour ouvrir la fiche de la séance. ».
- **Couleur** : `FuelPalette.done` / `doneContainer`, bleu indigo (`#3A4A9F` sur `#E1E5FF` en clair, `#B4C0FF` sur `#28316A` en sombre), contrastes ≥ 6,3:1 ; ajoutée à `docs/design/principes.md`.
- **Navigation (CA3)** : `UpcomingItem.target()` (fiche / séance enregistrée / calcul), utilisée par l'accueil, « Tout voir » et la liste de Nouvelle séance (`NewSessionRoute(onOpenRecord = …)`). La fiche (`SessionRecordRoute`, 016/034) est désormais déclarée deux fois par `recordScreens` : `history/session/{id}` (historique) et `home/record/{id}` (depuis l'accueil, l'onglet Accueil reste sélectionné, le retour revient à la vignette) ; même écran, même ViewModel, ressenti en `…/feedback`.

## Comment tester
- `./gradlew spotlessCheck lint test assembleDebug` : vert (796 tests, 0 échec, aucune trace BUG-036).
- Tests ajoutés : `UpcomingDoneTest` (libellés, pastilles, `target()`, lecture et appui sur la vignette, contrastes AA et teinte distincte en clair/sombre), `UpcomingWorkoutsTest` (statut `DONE` → `done`, abandonnée non, passage à `DONE` suivi ; accueil : vignette terminée → fiche), `IntervalsPickTest` (liste de Nouvelle séance : « Terminée » lu, appui ⇒ `onOpenRecord`, ni pré-remplissage ni doublon).
- Captures : `FUEL_CAPTURES_DIR=docs/captures ./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.home.UpcomingDoneCaptureTest"` ⇒ `045-accueil-clair.png`, `045-accueil-sombre.png`, `045-tout-voir-clair.png`, `045-nouvelle-seance-sombre.png` (non versionnées).
- Sur appareil : enregistrer une séance Intervals.icu du jour, la démarrer puis la terminer ⇒ vignette « Terminée » (indigo) sur l'accueil, « Tout voir » et Nouvelle séance › Choisir une séance Intervals.icu ; l'appui ouvre la fiche de la séance (comme dans l'historique), retour ⇒ vignette.

## Hors périmètre (signalé, non modifié)
- `docs/tests.md` (Q-IL01, Q-IL02) et `docs/design/022-accueil-seances-a-venir.md` citent encore « Déjà enregistrée » : à mettre à jour par la QA et le designer.
