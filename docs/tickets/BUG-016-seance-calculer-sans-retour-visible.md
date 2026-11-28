# BUG-016 — Nouvelle séance : « Calculer » ne montre rien quand l'erreur est hors de l'écran

- **Statut** : corrigé (25/11/2026, corrections après revue du ticket 010)
- **Gravité** : mineure (ergonomie, accessibilité ENF-11)
- **Trouvé par** : qa, ticket 010 (25/11/2026)
- **Environnement** : émulateur `Medium_Phone_API_36.1` (API 36)

## Étapes
1. Nouvelle séance, Heure `25:00`, durée 1 h.
2. Faire défiler jusqu'à la météo (bas du formulaire).
3. « Calculer ».

## Attendu
Un retour visible : défilement jusqu'au premier champ en erreur (et focus), ou message près du bouton / snackbar,
annoncé par TalkBack.

## Obtenu
Rien ne change à l'écran (capture `docs/captures/qa-010-calculer-sans-retour-visible.png`) : l'erreur « Heure
illisible (ex. 07:30). » n'est visible qu'en remontant en haut. Même cas inverse pour la carte « À corriger » des
erreurs du moteur, placée tout en bas du formulaire, quand l'utilisateur est en haut.

## Analyse / piste
`SessionFormContent` (`NewSessionScreens.kt:218-224`) affiche les erreurs sur place, sans défilement ni annonce.
Proposition : exposer dans l'état un « premier champ en erreur » et faire `bringIntoView` / `requestFocus` sur ce
champ après « Calculer » ; mettre la carte « À corriger » en `liveRegion = Polite` (ou la placer juste au-dessus du
bouton).

## Correction (developpeur, 25/11/2026)
Corrigé avec la revue du ticket 010 : voir la section « Corrections après revue et QA » du ticket 010 (point BUG-016).
