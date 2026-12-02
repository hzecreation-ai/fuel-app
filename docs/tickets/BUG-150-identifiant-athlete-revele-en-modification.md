# BUG-150 — Intervals.icu : modifier l'identifiant athlète enregistré le révèle presque en entier

- **Statut** : à décider (porteur / architecte), à corriger dans le 078 ou juste après
- **Gravité** : mineure (confidentialité ; l'identifiant n'est pas un secret d'accès, la clé API reste en points)
- **Lié à** : 078 CA1 (« aucune clé ni identifiant affiché en clair »), 018
- **Trouvé par** : revue + QA du 078 (02/12/2026)

## Étapes
1. Intervals.icu connecté avec l'identifiant `i987654` (inventé).
2. Réglages > Intervals.icu : le champ « Identifiant athlète » montre `i9•••54` (correct).
3. Toucher le champ et effacer un seul caractère.

## Attendu
L'identifiant enregistré n'apparaît jamais en clair, même partiellement, à l'écran (CA1).

## Obtenu
Dès que la valeur diffère de l'identifiant enregistré, le masque est retiré (`IntervalsSettings.kt` :
`visualTransformation = if (athleteId == state.athleteId) AthleteIdMask else VisualTransformation.None`) : le champ affiche `i98765`, soit 6 caractères sur 7 en clair. De même, « tout sélectionner » puis « copier » sur le champ masqué met l'identifiant complet dans le presse-papiers (la valeur sous le masque est intacte).

Test : `SettingsJQaTest.editing the saved athlete id never shows most of it in clear` (`@Ignore("BUG-150 …")`) ; sans l'`@Ignore` :
```
Did not expect any node but found '1' node that satisfies: (affiche l'identifiant presque entier)
EditableText = 'i98765'
```

## Piste
Au premier changement du champ pré-rempli par l'identifiant enregistré, repartir d'un champ vide (comme on remplace un mot de passe) au lieu d'afficher la valeur modifiée ; ou garder le champ vide avec l'identifiant masqué en aide (« Enregistré : i9•••54 »). Retirer ensuite l'`@Ignore`.
