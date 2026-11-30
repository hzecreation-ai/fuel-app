# BUG-052 — Accueil : double appui rapide sur ▶, prises de la séance en cours réécrites ou message d'échec

- **Statut** : corrigé (ticket 040, 30/11/2026). Trouvé en revue + QA du ticket 040 le 30/11/2026, sur `feature/040-lancer-seance-depuis-accueil` (15f4ec8).
- **Gravité** : mineure (fenêtre de temps étroite : deux appuis à quelques millisecondes, ou au moment exact où le premier démarrage s'écrit ; mais conséquence silencieuse pendant la séance : rappels perdus).
- **Lié à** : ticket 040 (CA2, CA3), ticket 015 (rappels).

## Cause
`PlannedSessionStarter.start` (`app/src/main/kotlin/app/fuel/feature/home/PlannedSessionStart.kt:39-45`) fait « séance active ? » puis `DefaultScheduleWriter.ensureSaved` **hors** du verrou de `LiveSessionController.start` ; `ensureSaved` (`app/src/main/kotlin/app/fuel/feature/fueling/DefaultSchedule.kt:130-155`) lit la séance, calcule puis appelle `replaceSchedule` sans revérifier le statut, et `SessionDao.replaceSchedule` (`data/.../dao/SessionDao.kt:214-225`) n'en vérifie aucun. `rememberStartSession` (`app/src/main/kotlin/app/fuel/ui/FuelApp.kt`) n'empêche pas un second lancement tant que le premier n'est pas terminé, et ▶ reste affiché et actif pendant tout le démarrage.

## Étapes
1. Séance prévue avec plan, sans horaires enregistrés, autorisation des notifications déjà donnée.
2. Appuyer deux fois très vite sur ▶ de sa carte.

### Cas A (reproduit en test, déterministe)
Le 2e appui lit la séance (pas d'horaires) avant l'écriture du 1er ; le 1er enregistre les prises, démarre la séance et programme les rappels (clés `i<id de prise>`) ; le 2e enregistre alors son échéancier sur la séance **RUNNING** : les prises `PENDING` sont supprimées et recréées avec de nouveaux identifiants.

### Cas B (par lecture du code, non reproduit de façon déterministe)
Le 2e appui voit « aucune séance active » juste avant que le 1er passe la séance à `RUNNING`, puis `ensureSaved` la lit `RUNNING` ⇒ `false` ⇒ `NotStartable` ⇒ toast « Cette séance ne peut pas être démarrée. » alors que l'écran Séance en cours s'ouvre.

## Attendu
Une seule séance démarrée, prises et rappels intacts ; aucun message d'échec (au pire, la séance en cours est rouverte).

## Obtenu (cas A)
```
AssertionError: les prises de la séance en cours ont été réécrites par le 2e appui expected:<[1, 2, 3, 4]> but was:<[5, 6, 7, 8]>
```
Les alarmes programmées visent `i1`…`i4`, qui n'existent plus ; `i5`…`i8` n'ont pas d'alarme ⇒ rappels de prise perdus ou incohérents pendant la séance.

## Piste
Sérialiser le démarrage depuis l'accueil : par exemple, enregistrer l'échéancier par défaut et démarrer sous le même verrou que `LiveSessionController.start` (ou un `Mutex` dans `PlannedSessionStarter` qui couvre tout `start`), et dans `ensureSaved`/la transaction, ne rien écrire si la séance n'est plus `PLANNED`. Un `ensureSaved` qui trouve la séance déjà active (même id) devrait rendre « déjà démarrée » plutôt que `NotStartable`. Éventuellement, ignorer les appuis tant qu'un démarrage est en cours.

## Test
`app/src/test/kotlin/app/fuel/feature/home/PlannedSessionStarterQaTest.kt` › `concurrent double tap - the second tap must not rewrite the intakes of the running session` (`@Ignore("BUG-052")`), à réactiver après correction.

## Correction (développeur, 30/11/2026)
- `SessionDao.replaceSchedule` (transaction) revérifie le statut : hors `DRAFT`/`PLANNED`, rien n'est écrit et l'appel rend `false` (`SessionRepository.replaceSchedule` aussi). Une séance démarrée entre la lecture et l'écriture garde donc ses prises et ses rappels. `ScheduleViewModel.save` traite ce refus comme un échec d'écriture.
- `DefaultScheduleWriter.ensureSaved` rend une issue (`ScheduleReadiness`) : `READY`, `NOT_PLANNED` (séance plus `PLANNED`, ou écriture refusée), `REFUSED` (sans plan, moteur). `PlannedSessionStarter` ne rend `NotStartable` que pour `REFUSED` ; pour `NOT_PLANNED`, il laisse `LiveSessionController.start` décider sous son verrou (même séance ⇒ `Started`, rouverte sans message d'échec : cas B).
- Pas de verrou commun autour de `ensureSaved` + `start` : la vérification atomique dans la transaction suffit (le contrôleur passe la séance à `RUNNING` avant de charger les prises : une écriture concurrente a lieu soit avant, et les rappels visent les nouvelles prises, soit après, et elle est refusée).
- Tests : `PlannedSessionStarterQaTest` › `concurrent double tap…` réactivé, avec en plus « 2e appui ⇒ `Started` » ; `SessionUpdateTest` › `intake times are not replaced once the session is running or done` (data).

## Mise à jour (30/11/2026, révision du ticket 040)
Le porteur a retiré la génération automatique des horaires : ▶ n'apparaît que si les horaires sont enregistrés et ouvre l'écran Séance en cours en mode « prête », où « Démarrer » appelle directement `LiveSessionController.start`. `DefaultScheduleWriter`, `ScheduleReadiness` et `PlannedSessionStarter` n'existent plus ; la cause du bug a disparu avec eux. La garde de `SessionDao.replaceSchedule` (refus hors `DRAFT`/`PLANNED`) est conservée : elle protège aussi l'écran Horaires resté ouvert pendant un démarrage. Tests : `PlannedSessionStartQaTest` › `intake times saved after the session started are refused…`, `HomeStartFlowQaTest` › `fast double tap on start…`, `SessionUpdateTest` › `intake times are not replaced once the session is running or done`.
