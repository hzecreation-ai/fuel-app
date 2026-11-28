# BUG-025 — Réglages Intervals.icu : « Déconnecter » pendant « Enregistrer et tester » laisse la clé enregistrée

- **Statut** : corrigé (28/11/2026, ticket 018)
- **Gravité** : mineure (vie privée, ENF-5 : l'utilisateur voit « Déconnecté : la clé a été supprimée. » alors qu'une
  clé est de nouveau dans le coffre ; fenêtre courte, jusqu'à 15 s de délai réseau).
- **Trouvé par** : relecteur + qa, ticket 018 (25/11/2026, confirmé le 28/11/2026)
- **Environnement** : test JVM (`IntervalsSettingsQaTest`).

## Étapes
1. Une clé est déjà enregistrée (bouton « Déconnecter » visible).
2. Saisir une nouvelle clé, « Enregistrer et tester » sur un réseau lent ou coupé.
3. Pendant « Test en cours », « Déconnecter » puis confirmer.

## Attendu
La déconnexion l'emporte : aucune clé dans le coffre, bouton de choix de séance absent.

## Obtenu
`disconnect()` efface la clé, puis la fin du test (`runTest`, `IntervalsSettings.kt:143-164`) appelle
`account.save(credentials)` (hors ligne, délai, 429, 5xx, ou succès) : la nouvelle clé est réenregistrée, et le statut
passe de « Déconnecté » à « Clé enregistrée… ».

## Piste de correction
Garder le `Job` du test et l'annuler dans `disconnect()` (ou désactiver « Déconnecter » pendant `Testing`).

## Tests
`app/src/test/kotlin/app/fuel/feature/settings/IntervalsSettingsQaTest.kt` : test `@Ignore("BUG-025 …")` à réactiver,
et `documents - disconnect during a pending test…` à supprimer après correction.

## Correction (28/11/2026)
`IntervalsSettingsViewModel` garde le `Job` du test (`testJob`) et l'annule dans `disconnect()` avant de supprimer la clé. Test QA réactivé (`IntervalsSettingsQaTest`), test documentant l'ancien comportement retiré.
