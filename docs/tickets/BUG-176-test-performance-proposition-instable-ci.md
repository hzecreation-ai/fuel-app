# BUG-176 — Test de performance de la proposition instable sur la CI GitHub (Q-055-14)

- **Statut** : revue + QA favorables — corrigé dans le ticket 090 (branche `feature/090-tests-stables`)
- **Gravité** : mineure (test seulement ; aucun effet sur l'appli, mais une CI rouge au hasard bloque des PR sans rapport et consomme des minutes GitHub Actions)
- **Lié à** : 055 (conseil « eau plate »), ENF-9 (recalcul ≤ 100 ms sur le téléphone), 090 (tests stables)

## Constat
`engine/src/test/kotlin/app/fuel/engine/composition/ProposalPlainWaterAdviceQaTest.kt`, test « Q-055-14 worst case of the advice stays under 100 ms », a échoué sur la CI GitHub sur deux PR sans rapport avec la composition, alors qu'il passe en local (médiane ≈ 15 à 21 ms).

## Cause
Le test comparait une médiane de temps **absolue** au seuil d'ENF-9 (100 ms). ENF-9 vise le téléphone ; les machines de la CI sont partagées, plus lentes et de charge variable (les tests de `:app` tournent en parallèle sur plusieurs JVM pendant ceux du moteur). Le pire cas mesuré localement (≈ 20 ms) dépasse 100 ms dès que la machine est environ 5 fois plus lente ou chargée : le résultat dépend de la machine, pas du code.

## Correction (sans relâcher le contrôle en local)
1. **Contrôle relatif, partout (CI comprise)** : la médiane du moteur actuel est comparée à celle du moteur d'avant le 055 (`LegacyPlanComposerTicket055`, déjà mesuré par le test pour comparaison). Les deux sont mesurés **en alternance** (un passage de chacun, 30 fois, après une chauffe commune) : une charge passagère frappe les deux mesures, le rapport reste stable. Exigence : `actuel ≤ 1,0 × moteur d'avant` (« le conseil ne rend pas la proposition plus lente qu'avant le 055 »). Mesuré en local le 03/12/2026 : rapport 0,46 à 0,47 sur 4 exécutions, soit une marge d'environ 2.
2. **Seuil absolu d'ENF-9 (100 ms), hors CI** : vérifié comme avant quand la variable d'environnement `CI` ne vaut pas `true` (poste de développement, référence la plus proche du téléphone). GitHub Actions définit `CI=true` ; le test l'écrit dans sa sortie (« CI : seuil absolu non vérifié »).

Pourquoi pas un seuil plus large : un seuil absolu reste dépendant de la machine (le relever à 300 ms ne ferait que repousser l'échec) et cacherait une régression réelle en local. Le contrôle relatif détecte une régression d'algorithme (par ex. un plan supplémentaire calculé en boucle) sur toute machine ; le seuil absolu reste vérifié là où il a un sens.

Les autres mesures de durée du moteur (`GaugeRecalculationPerformanceTest`, `PlanComposerTest`, `PlanComposerQaTest`, `IntakeSchedulerQaTest`) et de l'appli (`FuelingRecalculationPerformanceTest`) n'ont pas échoué en CI à ce jour ; elles gardent leur seuil absolu. Si l'une échoue à son tour, lui appliquer la même méthode (référence mesurée en alternance + seuil absolu hors CI).

## Comment tester
- Local : `./gradlew :engine:test --rerun --tests '*ProposalPlainWaterAdviceQaTest*Q-055-14*'` ; la sortie du test (rapport XML) donne les deux médianes et le rapport.
- Comportement CI : `CI=true ./gradlew :engine:test --rerun --tests '*ProposalPlainWaterAdviceQaTest*Q-055-14*'` ; la sortie se termine par « CI : seuil absolu non vérifié », le contrôle relatif reste fait.

## Revue + QA (03/12/2026)
Vérifié (`docs/tests.md` §88, Q-176-1 à 3) : rapport 0,44 à 0,47 en local et sous charge CPU avec `CI=true` ; seuil absolu de 100 ms vérifié en local (mutation à 1 ms ⇒ échec) et sauté avec `CI=true` (même mutation ⇒ succès, sortie « CI : seuil absolu non vérifié ») ; rapport toujours contrôlé en CI (mutation à 0,2 ⇒ échec). **Verdict : corrigé.** À confirmer sur la CI GitHub à la PR.
