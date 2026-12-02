# Ticket 092 — Découper la navigation (FuelApp.kt) et routes typées

- **Statut** : à faire — issu de la revue de conception (02/12/2026)
- **Taille** : M
- **Priorité** : 3

## Contexte
Source : revue de conception du tech lead, `docs/revues/2026-12-02-revue-conception.md`, §2 point 4, §3 « Concurrence », recommandation 9.
`FuelApp.kt` fait 1 155 lignes : `MainScaffold` (l. 170-797) contient tout le graphe, une vingtaine de fabriques de ViewModels et des routes en chaînes construites à la main (l. 898-1059). `rememberStartSession` (l. 1092-1125) navigue depuis `appScope` avec un `NavController` capturé : si l'activité est recréée entre-temps, la navigation vise un contrôleur détruit. `AppViewModel` est construit à deux endroits.

## Critères d'acceptation
- [ ] CA1 : un `NavGraphBuilder.xxxGraph()` par fonctionnalité ; `FuelApp.kt` ne garde que la coque.
- [ ] CA2 : routes typées (`@Serializable`, Navigation 2.9) à la place des chaînes construites à la main ; liens et retours inchangés.
- [ ] CA3 : la navigation après démarrage d'une séance passe par un événement ponctuel exposé par un ViewModel ; test de recréation d'activité.
- [ ] CA4 : `AppViewModel` construit à un seul endroit.
- [ ] CA5 : aucun changement visible ; tests de navigation verts.
