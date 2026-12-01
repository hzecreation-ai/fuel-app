# Ticket 061 — Garde-fou automatique des valeurs visuelles en dur (P4)

- **Statut** : à faire
- **Taille** : S
- **Dépendances** : 057 (les jetons de texte doivent exister pour que la règle soit applicable)
- **Réf.** : ADR 009 (R1, J5, P4) ; modèle : `BackgroundScopeGuardTest` (ADR 007)
- **Parallélisme** : en même temps que 058, 059, 060 et 062 (un seul fichier de test).

## Objectif
Empêcher le retour de couleurs, tailles de texte et polices écrites en dur dans les écrans, et suivre l'avancement de la refonte : la liste des fichiers pas encore repris **se vide** ticket après ticket et doit être vide à la clôture (080).

## Périmètre
- Test JVM `VisualTokensGuardTest` (tests unitaires de `:app`) qui parcourt `app/src/main/kotlin/app/fuel/feature/` et échoue s'il trouve : `Color(0x`, `Color.Black`, `Color.White`, un nombre suivi de `.sp`, `FontFamily(`, ou une importation de `PaletteMaterialTheme`.
- Liste d'exceptions **par fichier**, avec le ticket qui doit la retirer (au départ : `ScheduleTimelineView.kt` → 070, `PlanPreview.kt`, `UpcomingSection.kt`, `UpcomingTiles.kt` → 063 / 064, `LiveSessionScreen.kt` → 067 ; à confirmer par un relevé au démarrage).
- Message d'échec clair : fichier, ligne, motif, et rappel de la règle R1.
- Section dans `docs/tests.md`.

## Critères d'acceptation
- [ ] CA1 : un `Color(0xFF…)` ou un `16.sp` ajouté dans un fichier de `feature/` hors liste d'exceptions fait échouer le test, avec fichier et ligne (test du garde-fou sur un texte d'exemple).
- [ ] CA2 : les commentaires et les chaînes ne déclenchent pas de faux positif (cas testés).
- [ ] CA3 : une exception devenue inutile (fichier sans motif interdit) fait aussi échouer le test, pour que la liste se vide réellement.
- [ ] CA4 : le test tourne dans la CI existante (`test`), en moins de 2 s.

## Tests existants impactés
Aucun.

## Captures et validation du porteur
Sans effet visible : pas de capture ni de validation sur le téléphone.
