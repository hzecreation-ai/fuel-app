# BUG-085 — Page « Comment c'est calculé » : « eau conseillée » écrit à la place du « maximum conseillé », plancher de sodium inexact

- **Statut** : corrigé (01/12/2026, branche `feature/019-pages-methode-apropos`) — constaté pendant la revue et QA du ticket 019 le 01/12/2026.
- **Gravité** : faible (texte d'explication seulement ; aucun calcul faux). À corriger avant clôture du 019, car INF-2 CA1 demande une description fidèle du moteur.
- **Lié à** : ticket 019 (INF-2 CA1), BUG-082 (effort court, jauge « bois selon ta soif »), ticket 005 (plancher de sodium, revue 005 M4).

## Étapes
1. Réglages > « Comment c'est calculé », section « Proposer un plan », puis section « Eau et sodium ».
2. Comparer au moteur v6 (`PlanComposer`, `HydrationCalculator`).

## Attendu / obtenu
Dans l'appli, « eau conseillée » désigne la **cible** d'eau (`engine_step_water_target_per_hour`) ; la limite haute s'appelle le « maximum conseillé » (`engine_warning_planned_water_above_recommended_ceiling`, étape `WATER_CEILING`).

1. `app/src/main/res/values/strings_method.xml:53` (`method_proposal_short`) : « si même 250 mL dépassent **l'eau conseillée**, aucune boisson n'est imposée ». Le moteur compare le pas de 250 mL au **maximum conseillé** (`PlanComposer.drinkByThirst`, `waterStepCaps`). Exemple vérifié : 45 min, sueur moyenne, effort facile, 20 °C / 50 % : eau conseillée 225 mL, maximum 360 mL ; la proposition **impose bien** une boisson de 250 mL (au-delà de l'eau conseillée et de sa marge de 10 %).
2. `strings_method.xml:49` (`method_proposal_caps`) : « Plafonds jamais dépassés : 120 g/h de glucides, **l'eau conseillée** et 1 500 mg/h de sodium ». Même confusion : la proposition peut dépasser l'eau conseillée (même cas : 250 mL pour 225 mL) ; elle ne dépasse jamais le **maximum conseillé**.
3. `strings_method.xml:37` (`method_hydration_sodium`) : « Il reste entre 200 et 1 500 mg/h ». Le plancher réel est min(200 mg/h, eau × sodium de la sueur la plus salée) (`HydrationCalculator`, revue 005 M4). Par temps froid avec une petite sueur, la cible passe sous 200 mg/h (vérifié : 1 h, profil léger, très facile, 0 °C ⇒ moins de 200 mg/h). La phrase sur l'eau dit bien que « la limite liée à ta sueur passe avant ce minimum » ; celle du sodium ne le dit pas.

Tests (qui passent et fixent le comportement du moteur) : `app/src/test/kotlin/app/fuel/feature/settings/MethodAboutQaTest.kt`, « engine v6 - a 250 mL drink is proposed although it exceeds the advised water (BUG-085) » et « engine v6 - sodium target can fall below the 200 mg per hour quoted by the page (BUG-085) ».

## Piste
Textes seulement (aucune valeur nouvelle à lire : `MethodFacts` a déjà ce qu'il faut) :
1. « … si même %1$s mL dépassent le maximum d'eau conseillé pour la séance, aucune boisson n'est imposée : bois selon ta soif. »
2. « Plafonds jamais dépassés : %1$s g/h de glucides, le maximum d'eau conseillé et %2$s mg/h de sodium. »
3. « Il reste entre %2$s et %3$s mg/h (moins si l'eau conseillée est très faible : jamais plus salé que la sueur la plus salée). »

## Correction (développeur, 01/12/2026)
Textes seulement (`app/src/main/res/values/strings_method.xml`), valeurs toujours lues dans `MethodFacts` :
1. `method_proposal_short` : « Sur un effort très court, si même %1$s mL dépassent le maximum d'eau conseillé pour la séance, aucune boisson n'est imposée : bois selon ta soif. »
2. `method_proposal_caps` : « Plafonds jamais dépassés : %1$s g/h de glucides, le maximum d'eau conseillé et %2$s mg/h de sodium. »
3. `method_hydration_sodium` : « Il reste entre %2$s et %3$s mg/h (moins si l'eau conseillée est très faible : jamais plus salé que la sueur la plus salée). »

Tests : les deux tests moteur de la QA restent tels quels (ils fixent le comportement décrit) ; nouveau test `method page names the advised maximum and the sodium exception (BUG-085 fixed)` dans `MethodAboutQaTest`.
