# Ticket 088 — Gestion des erreurs conforme à l'ADR 007

- **Statut** : à faire — issu de la revue de conception (02/12/2026)
- **Taille** : S
- **Priorité** : 1

## Contexte
Source : revue de conception du tech lead, `docs/revues/2026-12-02-revue-conception.md`, §3 « Gestion des erreurs » et recommandation 5.
- `ScheduleViewModel.kt:193` : `runCatching { profileRepository.current() }` autour d'un appel `suspend` avale `CancellationException` (contraire à l'ADR 007).
- `HistoryViewModels.kt:221` capture `SQLiteConstraintException` dans un ViewModel : l'erreur de base remonte jusqu'à l'interface.

## Critères d'acceptation
- [ ] CA1 : plus aucun `runCatching` autour d'un appel `suspend` dans `:app` ; un test garde-fou le vérifie (à ajouter au garde-fou existant de l'ADR 007 si possible).
- [ ] CA2 : le dépôt traduit `SQLiteConstraintException` en résultat typé (par exemple `SessionUpdateResult.NOT_FOUND`) ; le ViewModel n'importe plus de classe SQLite.
- [ ] CA3 : comportement visible inchangé ; tests du cas d'erreur.

## Hors périmètre
Les écritures en base sans filet (`NewSessionViewModel.save`, `FuelingViewModel.savePlan`) relèvent d'une décision assumée de l'ADR 007 ; à rouvrir seulement si le porteur le souhaite.
