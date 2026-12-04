# Ticket 103 — Activer R8 (réduction du code) sur la version publiée

- **Statut** : à faire — décision du porteur (04/12/2026), préalable au test fermé (ticket 021)
- **Taille** : S à M
- **Priorité** : 1 (avant la publication)
- **Dépendances** : 021 (build release signé, `release.yml`), 054 (clé API désactivée en release)

## Contexte
`app/build.gradle.kts` a `isMinifyEnabled = false` en release. Le porteur a validé l'activation de R8 : code inutilisé retiré (notamment la saisie de clé API Intervals.icu, désactivée par un booléen de build en release, cf. revue du 054 point 4), appli plus légère, code renommé. Risque : R8 retire ou renomme du code utilisé par réflexion (Room, Ktor, sérialisation JSON de l'export `app.fuel.backup`, DataStore, WorkManager/notifications, Navigation à routes typées, Compose) et l'appli plante seulement en release.

## Critères d'acceptation
- [ ] CA1 : release avec `isMinifyEnabled = true` et `isShrinkResources = true` ; debug inchangé.
- [ ] CA2 : `app/proguard-rules.pro` (et règles des modules `data`, `network`, `engine` via `consumerProguardFiles` si utile) ne garde que le nécessaire, chaque règle commentée (pourquoi). Pas de `-dontobfuscate` ni de `-keep class app.fuel.** { *; }` global.
- [ ] CA3 : `:app:assembleRelease`/`bundleRelease` passe en local (signature absente : build non signé ou plan B `-Pintervals.disabled=true` / `INTERVALS_CLIENT_ID` factice), sans avertissement R8 bloquant ; `mapping.txt` produit et conservé en artefact dans `release.yml` (pour lire les plantages du Play Store), jamais commité.
- [ ] CA4 : preuve que le code de saisie de la clé API est absent de l'APK release (ex. recherche dans `mapping.txt`/`usage.txt` ou dans le dex).
- [ ] CA5 : test automatisé ou script qui démarre l'APK release minifié sur un émulateur / Robolectric n'est pas exigé ; à défaut, une **liste d'essais manuels** sur le S25 (lancement, créer une séance, plan, notifications, export puis import, Réglages › Intervals.icu, À propos) est écrite pour le porteur, et l'essai est noté comme réserve (CA6).
- [ ] CA6 : essai du parcours complet en release minifiée sur le S25 par le porteur (plus tard).
- [ ] CA7 : taille de l'APK/AAB release avant/après notée dans la fiche.
- [ ] CA8 : la CI (`android.yml`) construit aussi la release minifiée (non signée) pour attraper une régression R8 sur chaque PR, si le coût en temps reste raisonnable (le noter).
