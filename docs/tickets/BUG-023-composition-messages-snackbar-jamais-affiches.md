# BUG-023 — Composer le ravito : les messages (plan enregistré, échec, modèle…) ne s'affichent jamais

- **Statut** : corrigé (28/11/2026, revue du ticket 013)
- **Gravité** : majeure (un échec d'enregistrement passe inaperçu : l'utilisateur croit son plan enregistré ;
  aucune confirmation des actions « Enregistrer le plan », « Enregistrer comme modèle », « Utiliser un modèle »).
- **Trouvé par** : qa, ticket 013 (25/11/2026)
- **Environnement** : émulateur `QA_API_28` (API 28), APK debug du 25/11/2026 21:49.

## Étapes
1. Accueil > « Composer le ravito » d'une séance prévue.
2. Ajouter un produit, puis « Enregistrer le plan ».
3. Captures à 0,3 s et 1,3 s après l'appui.

(Même chose avec « Enregistrer comme modèle », « Utiliser un modèle » et « Proposer un plan » sans favori.)

## Attendu
Un message « Plan enregistré dans la séance. » (resp. « Modèle enregistré. », « Modèle appliqué : pensez à
enregistrer le plan. », « Aucun favori… », ou « L'enregistrement a échoué… ») reste visible quelques secondes.

## Obtenu
Aucun message (capture `docs/captures/qa-013-enregistrer-sans-message.png`). Le plan est pourtant bien écrit en base
(`session_item` vérifié par `sqlite3`), et le modèle aussi (`plan_template`).

## Analyse / piste
`app/src/main/kotlin/app/fuel/feature/fueling/FuelingScreens.kt:101-115` :

```kotlin
LaunchedEffect(state.message) {
    val message = state.message ?: return@LaunchedEffect
    onMessageShown()          // message = null ⇒ la clé du LaunchedEffect change
    snackbar.showSnackbar(…)  // ⇒ l'effet est relancé, cette coroutine est annulée, le snackbar disparaît
}
```

Consommer le message change la clé de l'effet, qui annule la coroutine suspendue dans `showSnackbar`.
Correction proposée : garder la clé stable, par exemple lancer l'affichage dans un `rememberCoroutineScope()`
(`scope.launch { snackbar.showSnackbar(…) }` puis `onMessageShown()`), ou consommer le message **après**
`showSnackbar` (en acceptant de le revoir après une rotation), ou un `Channel`/`SharedFlow` d'événements.
Ajouter un test Compose qui vérifie que le texte du snackbar est affiché (`onNodeWithText(…).assertExists()` après
`mainClock.advanceTimeBy(500)`).

Le même motif existe dans `feature/settings/SettingsScreens.kt:127-131` (`onSavedMessageShown()` avant
`showSnackbar`) : à vérifier (hors ticket 013, fichier du ticket 018 en cours).

## Correction (developpeur, 28/11/2026)
`FuelingScreens.kt` : le `LaunchedEffect(state.message)` lance `snackbar.showSnackbar(…)` dans un
`rememberCoroutineScope()` (portée indépendante de la clé), **puis** consomme le message. L'effet relancé par la
consommation ne touche plus le snackbar en cours. Une rotation ne le réaffiche pas.
- Messages couverts : « Plan enregistré », échec d'écriture, modèle enregistré, modèle appliqué (avec produits ignorés et gels maison retirés), aucun favori, gels maison ajoutés, gels maison non repris par la proposition.
- Test Compose : `FuelingScreenTest.gauges, adding a product and saving the plan`. Le texte « Plan enregistré dans la séance. » est affiché et le message est consommé.
- Même correction, ciblée, dans `feature/settings/SettingsScreens.kt` (« Profil enregistré »).
