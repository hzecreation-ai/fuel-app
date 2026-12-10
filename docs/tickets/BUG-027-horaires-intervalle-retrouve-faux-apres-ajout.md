# BUG-027 — Horaires des prises : une prise ajoutée à la main change l'intervalle retrouvé

- **Statut** : corrigé (28/11/2026, branche `feature/014-horaires-revue`)
- **Gravité** : mineure (l'intervalle affiché à la réouverture est faux ; « Recalculer » ou « Utiliser N min pour mes
  prochaines séances » partent alors de cette valeur fausse)
- **Trouvé par** : qa, ticket 014 (28/11/2026)
- **Environnement** : émulateur `Medium_Phone_API_36.1` (API 36), APK debug de `develop` (40e8bf5) ; test JVM.

## Étapes
1. Séance vélo 2 h, plan proposé et enregistré, « Horaires des prises » (intervalle 20 min).
2. Déplacer la prise 0:20 à 0:05, supprimer la prise 0:40, ajouter un gel à 1:30.
3. « Enregistrer les horaires », quitter l'appli (arrêt forcé), rouvrir les horaires depuis l'accueil.

## Attendu
Intervalle 20 min (celui qui a servi à générer les horaires ; hypothèse 2 du ticket 014).

## Obtenu
Intervalle **10 min**, et le bouton « Utiliser 10 min pour mes prochaines séances » s'affiche. Prises enregistrées à
5, 60, 80, 90, 100 min : écarts 5, 55, 20, 10, 10 ; `ScheduleMapping.inferInterval` (`ScheduleModel.kt:254-266`) prend
l'écart le plus fréquent (10). La documentation du code ne couvre que la prise déplacée, pas la prise ajoutée.
Capture locale : `docs/captures/qa-014-rouvert.png`.

## Piste de correction
Stocker l'intervalle de la séance (hypothèse 2 : `SessionEntity.intakeIntervalMin`, migration Room) ; à défaut, retenir
le plus grand écart qui divise la majorité des décalages, ou n'accepter un écart que s'il apparaît au moins deux fois et
plus souvent que les autres, sinon prendre le réglage global.

## Tests
`app/src/test/kotlin/app/fuel/feature/fueling/ScheduleQaTest.kt` : test `@Ignore("BUG-027 …")` à réactiver.

## Correction (developpeur, 28/11/2026)
- Intervalle stocké avec les horaires : colonne `session.intakeIntervalMin` (nullable), base **v3** par migration
  automatique 2 → 3 (schéma `data/schemas/…/3.json`), écrite par `SessionRepository.replaceSchedule` dans la même
  transaction que les prises. À la réouverture, l'écran prend cet intervalle.
- Repli pour les séances enregistrées avant la v3 : `ScheduleMapping.inferInterval` retient le plus grand
  intervalle (5–120 min) qui divise la majorité stricte des minutes des prises (5, 60, 80, 90, 100 ⇒ 20).
- Tests : `ScheduleQaTest` (réactivé), `ScheduleViewModelTest.the session interval is stored…`,
  `SchemaTest.v2 session is migrated to v3…`, `ScheduleModelTest`.
