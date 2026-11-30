# BUG-075 — Après la suppression d'une séance terminée, l'écran « Calcul en cours » revient sur la vignette Intervals.icu

- **Statut** : en revue — corrigé le 30/11/2026 (branche `fix/BUG-075-precalcul-apres-suppression`) ; signalé par le porteur sur le S25 (30/11/2026)
- **Gravité** : moyenne (lenteur, écran noir que le ticket 025 devait supprimer)
- **Lié à** : 025 (pré-calcul des séances Intervals.icu), 022 (calcul direct depuis la vignette), 045 (vignette « Terminée »), 016 (suppression depuis l'historique)

## Constat (porteur)
1. Une séance Intervals.icu est enregistrée puis **terminée** ; sa vignette affiche « Terminée ».
2. Je supprime cette séance terminée.
3. Je touche à nouveau la même vignette Intervals.icu pour créer une 2ᵉ séance : **l'écran noir « Calcul en cours… » réapparaît**, comme avant le ticket 025.

## Rappel du ticket 025 (porteur)
L'ouverture d'une séance Intervals.icu était lente, à cause du calcul fait au moment de l'appui. Le 025 fait ce calcul à l'avance, pour que l'appui affiche aussitôt le résultat, sans l'écran noir « Calcul en cours ».

## Attendu
Après la suppression d'une séance liée à un événement Intervals.icu (terminée, interrompue ou prévue), le pré-calcul de cet événement est **refait ou réutilisé**. L'appui suivant sur la vignette ouvre le résultat **immédiatement**, comme pour une vignette jamais enregistrée.

## Critères d'acceptation
- [x] CA1 : reproduire le problème dans un test (séance liée → terminée → supprimée → appui sur la vignette ⇒ résultat pré-calculé disponible, aucun calcul à la demande).
- [x] CA2 : cause identifiée et documentée (pré-calcul jamais fait pour un événement déjà enregistré ? cache invalidé à la suppression sans recalcul ? clé de cache ?).
- [x] CA3 : correction couvrant tous les chemins de suppression : fiche de l'historique (016), fiche ouverte depuis l'accueil (045), suppression d'une séance prévue (023), suppression totale (017, sans objet), et l'import (017).
- [x] CA4 : aucune régression du 025 (pré-calcul limité, pas de requête météo inutile, horizon de 16 jours) ni du 045 (statut « Terminée »).

## Cause (CA2)
Le pré-calcul était **jeté dès l'enregistrement** de la séance, puis devait être **entièrement refait** après la suppression.

- `HomeViewModel` (025) appelait `precalculator.precompute(workouts.filter { it.id !in saved }, profile)` : la liste transmise excluait les événements déjà enregistrés.
- `SessionPrecalculator.precompute` commence par `cache.keys.retainAll(ids)` : tout événement absent de cette liste est oublié. Le pré-calcul fait avant l'enregistrement disparaissait donc dès que la séance était enregistrée (et restait absent tant qu'elle l'était, terminée comprise).
- À la suppression, la liste des séances enregistrées change et la passe de l'accueil repart (la suppression est bien vue, sur tous les chemins), mais l'événement n'a plus rien en cache : il faut une nouvelle **position** (jusqu'à 10 s, `AndroidCoarseLocationProvider`) puis une nouvelle **prévision** Open-Meteo. Un appui pendant ce temps trouve le cache vide ⇒ calcul à la demande ⇒ écran « Calcul en cours… » (et une 2ᵉ position et prévision, en parallèle de la passe).
- Ni la clé du cache ni l'horizon ne sont en cause : la clé (contenu de l'événement, profil, paramètres moteur, permission) est inchangée après la suppression.

## Correction (CA3)
- `SessionPrecalculator.precompute(workouts, profile, saved)` : nouveau paramètre `saved` (ids d'événements déjà enregistrés). Ces événements restent dans la liste, donc **leur pré-calcul est gardé**, mais ils ne sont **pas calculés** (aucune position ni prévision pour eux, comme avant).
- `HomeViewModel` : transmet toute la liste et `saved = saved.keys`.
- Après une suppression, la passe relancée par l'accueil **réutilise** le pré-calcul s'il est encore valable (< 30 min, même profil, même événement, mêmes paramètres, même permission) : l'appui ouvre aussitôt le résultat. S'il a vieilli (séance faite il y a plus de 30 min), la passe le **refait aussitôt**, en arrière-plan, sans attendre l'appui (une position, une prévision par événement périmé).
- Un seul point de correction pour tous les chemins, puisqu'ils passent tous par la base observée par l'accueil (`savedIntervalsSessions`) : fiche de l'historique (016) et fiche ouverte depuis l'accueil (045) — même `SessionRecordViewModel.delete` ⇒ `deleteIfNotActive` ; carte d'une séance prévue (023, `deletePlanned`) ; import (017, `BackupDao.replaceAll`). La suppression totale (017) est sans objet.

### Limite connue (non corrigée, signalée)
Pré-calcul périmé (séance supprimée plus de 30 min après le dernier calcul) : il est refait dès la suppression, mais si l'on touche la vignette **avant la fin** de cette passe (position + prévision, quelques secondes au plus), l'ouverture repasse par le calcul à la demande, avec l'indicateur de chargement (comportement du 025, CA2). Faire attendre l'ouverture sur la passe en cours toucherait le parcours de Nouvelle séance : à décider à part si le porteur le juge utile.

## Non-régression (CA4)
- 025 : séances à compléter jamais calculées ; séances enregistrées jamais calculées, même périmées (pas de requête météo inutile) ; une seule position par passe ; invalidation inchangée (clé, 30 min) ; horizon de prévision inchangé (`coverage` sur la fenêtre, 16 jours) ; cache toujours vidé à la déconnexion et oubli des événements sortis de la liste.
- 045 : `savedIntervalsSessions`, `UpcomingItem.done` et `target()` non modifiés ; la vignette reste « Terminée » et ouvre la fiche.

## Comment tester
- `./gradlew spotlessCheck lint test assembleDebug` : vert (877 tests, 0 échec, 46 ignorés ; aucune trace BUG-036 dans les rapports XML).
- Reproduction (CA1), rouge avant la correction (4 tests sur 6 en échec), verte après : `./gradlew :app:testDebugUnitTest --tests "*PrecalculationAfterDeleteTest"` — accueil réel sur Room en mémoire, Intervals.icu sur `MockEngine`, position et météo simulées et comptées :
  - séance liée → terminée → supprimée (fiche) → appui : résultat aussitôt, `autoCalculating` faux, ni position ni prévision supplémentaires (position bloquée pendant la suppression : seul un pré-calcul réutilisé peut répondre) ;
  - séance prévue supprimée depuis la carte (023), séance interrompue supprimée, import sans la séance (017) : pré-calcul toujours disponible ;
  - pré-calcul périmé : refait par l'accueil dès la suppression (une position, une prévision par événement périmé), puis ouverture immédiate ;
  - séance enregistrée périmée + actualisation : non recalculée, vignette toujours « Terminée » → fiche (025/045).
- `SessionPrecalculatorTest > saved workouts are not computed but their precomputation is kept (BUG-075)`.
- 3 passes `--rerun-tasks` de `PrecalculationAfterDeleteTest`, `SessionPrecalculatorTest`, `HomeRecordNavQaTest` : vertes.
- Sur appareil (position autorisée) : enregistrer une séance depuis une vignette Intervals.icu, la démarrer puis la terminer, la supprimer depuis sa fiche ; toucher la même vignette ⇒ résultat affiché aussitôt, sans « Calcul en cours… ». Variante : attendre plus de 30 min avant de supprimer, puis laisser quelques secondes à l'accueil avant l'appui.

## Fichiers modifiés
- `app/src/main/kotlin/app/fuel/feature/session/SessionPrecalculator.kt` (paramètre `saved`, corps réindenté par Spotless)
- `app/src/main/kotlin/app/fuel/feature/home/HomeScreen.kt` (`HomeViewModel` : liste complète + `saved`)
- `app/src/test/kotlin/app/fuel/feature/home/PrecalculationAfterDeleteTest.kt` (nouveau)
- `app/src/test/kotlin/app/fuel/feature/session/SessionPrecalculatorTest.kt` (1 test)
