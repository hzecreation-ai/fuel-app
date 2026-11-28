# BUG-024 — Séance Intervals.icu : le travail prévu (`joules`) reste utilisé après modification de la durée ou de l'IF

- **Statut** : corrigé (28/11/2026, ticket 018)
- **Gravité** : majeure (calcul de glucides faux sans aucun signal : l'énergie vient du travail prévu pour une autre
  séance que celle saisie).
- **Trouvé par** : relecteur + qa, ticket 018 (25/11/2026, confirmé le 28/11/2026)
- **Environnement** : tests JVM (`IntervalsQaTest`), sans appareil.

## Étapes
1. Profil vélo avec FTP 250 W.
2. Nouvelle séance > « Choisir une séance Intervals.icu » > séance vélo 1 h 30, IF 0,724, `joules` = 918 kJ.
3. Modifier la durée en 2 h 30 (ou l'IF en 0,85), puis « Calculer ».

## Attendu
Le travail prévu ne correspond plus à la séance saisie : il n'est plus utilisé (calcul depuis l'IF et la durée saisis),
ou un avertissement le signale.

## Obtenu
`SessionForm.plannedWorkJoules` est gardé tel quel (seul `prefilled` l'écrit, aucune modification de durée, d'IF ou de
mode ne l'efface). Le moteur calcule 918 kJ / 2,5 h = 367 kJ/h au lieu de ~652 kJ/h (IF 0,724), sans avertissement :
la puissance moyenne implicite (102 W) reste dans la fourchette tolérée par `PLANNED_WORK_INCONSISTENT_WITH_INTENSITY`.
Même chose pour un IF modifié.

## Piste de correction
Dans `NewSessionViewModel` (mises à jour de la durée, de l'IF, de la Pmoy/VI et du mode), remettre
`plannedWorkJoules = null` dès que la valeur diffère de celle pré-remplie ; ou mémoriser durée et IF d'origine et
n'envoyer `plannedWorkJoules` au moteur que s'ils sont inchangés.

## Tests
`app/src/test/kotlin/app/fuel/feature/session/IntervalsQaTest.kt` : deux tests `@Ignore("BUG-024 …")` à réactiver,
et `documents BUG-024 - current behaviour keeps the joules silently` à supprimer après correction.

## Correction (28/11/2026)
`SessionForm.plannedWorkBasis` mémorise sport, mode, durée, IF, Pmoy et VI au pré-remplissage ; `plannedWorkJoulesInUse` (seul transmis au moteur) vaut `null` dès que l'un d'eux change, et `NewSessionViewModel.edit` efface alors `plannedWorkJoules`. Tests QA réactivés (`IntervalsQaTest`), test documentant l'ancien comportement retiré.
