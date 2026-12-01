# BUG-097 — Nouvelle séance, carte Intervals.icu appliquée : texte d'erreur « champs manquants » à 4,08:1 en sombre

- **Statut** : corrigé dans la PR #69 (revue + QA du ticket 056, 01/12/2026)
- **Gravité** : majeure (régression AA introduite par le thème J, texte d'erreur sous 4,5:1 ; ADR 009 : l'appli doit rester conforme AA à chaque merge)
- **Lié à** : ticket 056 (thème J), ticket 022 (séance Intervals.icu appliquée au formulaire), ENF-10

## Étapes
1. Téléphone en mode sombre.
2. Nouvelle séance › « Choisir une séance Intervals.icu » › une séance à laquelle il manque un champ (sport, durée ou intensité).
3. Regarder la carte « Séance … appliquée » sous le bouton.

## Attendu
Le texte « À compléter : … » (couleur `error`) est lisible : contraste ≥ 4,5:1 avec le fond de la carte.

## Obtenu
La carte avait pour fond `colorScheme.secondaryContainer`, soit le conteneur tonal de J en sombre `#36451A`. Le texte d'erreur `#FF7A6E` posé dessus donne **4,08:1** (< 4,5:1). En clair : 5,30:1 (OK). Sur `develop` (ancien schéma Material 3 par défaut), la paire passait.

Constat : `ThemeJQaTest` › `text on default and tonal cards meets AA` (avant la correction : `[sombre] error / secondaryContainer : 4.08:1`).

## Cause
J déclare le conteneur tonal « décoratif » sur une carte (§1.1) et ne prévoit pas de texte d'erreur dessus. `IntervalsSection.kt` y posait pourtant `colorScheme.error`. Le test de contrastes du développeur ne mesurait pas `error / secondaryContainer`.

## Correction (QA, petite et sûre)
`IntervalsSection.kt` : la carte prend `colorScheme.surfaceContainer` (la carte de J, `#181C20` / `#FFFFFF`) au lieu du conteneur tonal. Texte d'erreur : 6,7:1 en sombre, 6,5:1 en clair. Seule la couleur de fond de la carte change ; aucun texte, aucune mise en page. Le ticket d'écran du formulaire de séance pourra revoir ce bloc avec le kit de J.

Tests : `ThemeJQaTest` › `text on default and tonal cards meets AA` (paire mesurée sur `surfaceContainer`, et 4,08:1 sur le tonal gardé pour mémoire) et `applied Intervals card does not put error text on the tonal container`.
