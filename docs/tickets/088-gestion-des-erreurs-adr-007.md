# Ticket 088 — Gestion des erreurs conforme à l'ADR 007

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue (02/12/2026, branche `feature/087-088-calculs-enregistres-et-erreurs`, PR commune avec 087) — issu de la revue de conception (02/12/2026)
- **Taille** : S
- **Priorité** : 1

## Contexte
Source : revue de conception du tech lead, `docs/revues/2026-12-02-revue-conception.md`, §3 « Gestion des erreurs » et recommandation 5.
- `ScheduleViewModel.kt:193` : `runCatching { profileRepository.current() }` autour d'un appel `suspend` avale `CancellationException` (contraire à l'ADR 007).
- `HistoryViewModels.kt:221` capture `SQLiteConstraintException` dans un ViewModel : l'erreur de base remonte jusqu'à l'interface.

## Critères d'acceptation
- [x] CA1 : plus aucun `runCatching` autour d'un appel `suspend` dans `:app` ; un test garde-fou le vérifie (à ajouter au garde-fou existant de l'ADR 007 si possible).
- [x] CA2 : le dépôt traduit `SQLiteConstraintException` en résultat typé (par exemple `SessionUpdateResult.NOT_FOUND`) ; le ViewModel n'importe plus de classe SQLite.
- [x] CA3 : comportement visible inchangé ; tests du cas d'erreur.

## Hors périmètre
Les écritures en base sans filet (`NewSessionViewModel.save`, `FuelingViewModel.savePlan`) relèvent d'une décision assumée de l'ADR 007 ; à rouvrir seulement si le porteur le souhaite.

## Réalisation (développeur, 02/12/2026)

Livré avec le ticket 087 (même branche, même PR).

### Fait
- **`runSuspendCatching`** (`app/src/main/kotlin/app/fuel/SuspendCatching.kt`, `inline`) : comme `runCatching`, mais relance `CancellationException` et ne rattrape que les `Exception` (ADR 007, décision 6).
- **Plus aucun `runCatching` autour d'un appel `suspend` dans `:app`** : `ScheduleViewModel.kt:193` (`profileRepository.current()`) et, trouvés par le garde-fou, 6 autres dans `LiveSessionController` (`profiles.current()` ×2, `load(session)` ×2, `sessions.intakes(…).first()` ×2) passent à `runSuspendCatching`. Les `runCatching` restants entourent du code non `suspend` (décodage JSON, `LocalDate.parse`, services système).
- **Garde-fou** ajouté au test existant de l'ADR 007 (`BackgroundScopeGuardTest`, objet `SuspendCatchingRules`) : échec si un bloc `runCatching { … }` de `app/src/main` appelle une fonction déclarée `suspend` dans `:app`, `:data` ou `:network`, ou une fonction courante de kotlinx.coroutines (`first`, `delay`, `withContext`, `withLock`…). Commentaires et chaînes ignorés (même lecteur que les autres règles). Vérifié : sur le code d'avant, il signale exactement les 7 cas.
- **Dépôt** : `SessionRepository.saveFeedback` renvoie `SessionUpdateResult` : `UPDATED`, ou `NOT_FOUND` quand la clé étrangère est refusée (séance supprimée entre la lecture et l'écriture) ; `SQLiteConstraintException` ne sort plus du dépôt. `FeedbackViewModel.save` (`HistoryViewModels.kt`) n'importe plus de classe SQLite ; même issue qu'avant (on quitte l'écran).
- ADR 007 : section « Complément (ticket 088) » ajoutée (outil, garde-fou, traduction par le dépôt) — fichier hors fiche, signalé.

### Comment tester
- Auto : `BackgroundScopeGuardTest` (règle sur `app/src/main` + exemple fautif / formes acceptées), `SessionFeedbackSaveTest` (data : enregistrement puis remplacement → `UPDATED` ; séance supprimée → `NOT_FOUND`, sans exception, rien d'écrit). Non-régression : `HistoryViewModelTest` (séance supprimée pendant la saisie du ressenti), `LiveSessionControllerTest`, `ScheduleViewModelTest`.
- Sur téléphone : écran Horaires d'une séance, démarrer / annuler / terminer une séance, enregistrer un ressenti : comportement inchangé.

### Hypothèses
- `runSuspendCatching` ne rattrape plus les `Error` (`runCatching` rattrapait `Throwable`) : conforme à l'ADR 007 (« on rattrape `Exception` »). Seul effet : une `Error` (mémoire épuisée…) pendant la lecture du profil ou des prises remonte au lieu d'être masquée.
- L'annulation de la coroutine pendant ces lectures n'est plus avalée : `cancel()` / `stopAllAndRun()` du contrôleur s'interrompent donc si leur coroutine est annulée avant l'écriture en base, au lieu de continuer (comportement attendu par l'ADR).
- Garde-fou textuel, par nom : un homonyme non `suspend` dans un `runCatching` (par exemple `List.first()`) est signalé aussi ; l'écrire autrement ou utiliser `runSuspendCatching`.
- `saveFeedback` traduit toute `SQLiteConstraintException` : pour le ressenti, seule la clé étrangère de la séance peut échouer (clé primaire en remplacement, pas de contrainte CHECK).

### Tests modifiés
- `BackgroundScopeGuardTest` : 2 tests ajoutés, aucun modifié ni retiré.

### Libellés
- Aucun ajouté ni renommé.

## Revue + QA (02/12/2026)

**Verdict : favorable**, après une correction faite en QA (commune aux tickets 087 et 088, détail dans `docs/tests.md` §80).

- **087** : CA1, CA2, CA3 vérifiés. Un seul décodage de `paramsJson` / `inputsJson` (`StoredCalculation.kt`), `SessionTargets.of` identique ligne à ligne à l'ancien `targetsOf` (ENF-13 : aucun résultat changé, aucun format enregistré touché, `ENGINE_VERSION` inchangé). Tests du repli complets.
- **088** :
  - CA1 **corrigé en QA** : `NewSessionScreens.kt` gardait `runCatching { targets.errorCard.bringIntoView() }` (`bringIntoView` est `suspend`, dans un `LaunchedEffect`), que le garde-fou ne voyait pas. Passé à `runSuspendCatching`. Garde-fou étendu : lambda finale (`mutex.withLock { … }`) et fonctions `suspend` courantes de Compose / Room. Vérifié : sur le code d'avant, il signale exactement ce cas.
  - CA2, CA3 vérifiés (`SessionFeedbackSaveTest`, `HistoryViewModelTest`).
- Hypothèses du développeur :
  1. `Error` non rattrapée : conforme à l'ADR 007, accepté.
  2. Annulation pendant `cancel()` / `stopAllAndRun()` : séance laissée cohérente (toujours en cours, alarmes, marqueur et service intacts), verrou libéré, nouvelle demande complète. Prouvé par `LiveSessionCancellationTest` (ajouté). Avant, `stopAllAndRun()` pouvait annuler les alarmes sans effacer : le nouveau comportement est meilleur.
  3. Garde-fou par nom : tenable, faux positifs à contournement trivial ; faux négatifs connus documentés (KDoc, ADR).
  4. Complément de l'ADR 007 : exact, complété pour l'extension du garde-fou.
- Tests ajoutés : `SuspendCatchingTest`, `LiveSessionCancellationTest`, exemples du garde-fou.
- Aucun bug ouvert. Reste à vérifier sur le S25 : plan, horaires et historique d'une séance existante ; « Calculer » refusé sans champ en erreur (défilement vers « À corriger ») ; démarrer / annuler / terminer ; ressenti.
- Suite complète verte (app 1896, data 166, engine 439, network 82).
