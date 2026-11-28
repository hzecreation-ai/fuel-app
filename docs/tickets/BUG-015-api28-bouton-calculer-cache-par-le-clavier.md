# BUG-015 — Android 9 (API 28) : « Calculer » (et « Terminer » de l'accueil) restent sous le clavier

- **Statut** : corrigé (25/11/2026, corrections après revue du ticket 010)
- **Gravité** : mineure (ergonomie ; contournement : fermer le clavier). Touche aussi la correction de BUG-005.
- **Trouvé par** : qa, ticket 010 (25/11/2026)
- **Environnement** : émulateur `QA_API_28` (API 28), clavier numérique AOSP. Non reproduit sur API 36.

## Étapes
1. Nouvelle séance, toucher le champ « IF (ex. 0,70) », saisir `0,70`.
2. Le clavier reste ouvert : chercher le bouton « Calculer ».
3. Même chose à l'accueil, étape 3, champ « FTP (W) » : chercher « Terminer ».

## Attendu
La barre du bas (« Calculer », « Terminer ») reste visible au-dessus du clavier, comme sur API 36.

## Obtenu
La barre reste sous le clavier (capture `docs/captures/qa-010-api28-calculer-sous-clavier.png`). Clavier fermé,
« Calculer » fonctionne (capture `qa-010-api28-mode-avion.png`).

## Analyse / piste
Les barres utilisent `windowInsetsPadding(WindowInsets.ime)` (BUG-005). Avant Android 11, Compose ne reçoit les
marges du clavier que si l'activité a `android:windowSoftInputMode="adjustResize"` ; le manifeste n'en déclare
aucun. Correction proposée : ajouter `android:windowSoftInputMode="adjustResize"` à `MainActivity` dans
`app/src/main/AndroidManifest.xml`, puis revérifier API 28 et API 36 (pas de double marge avec
`consumeWindowInsets` de `MainScaffold`).

## Correction (developpeur, 25/11/2026)
Corrigé avec la revue du ticket 010 : voir la section « Corrections après revue et QA » du ticket 010 (point BUG-015).
