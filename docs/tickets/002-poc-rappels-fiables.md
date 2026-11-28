# Ticket 002 — Preuve de concept : rappels fiables en arrière-plan (risque R4)

- **Statut** : **terminé** (25/11/2026) — **avec réserve** : validation sur appareils réels (S25 Ultra, Forerunner 265S, Edge 1030) **reportée** par décision du porteur ; risque R4 **ouvert**, à refaire avant le test fermé (ticket 021) avec le protocole manuel ci-dessous.
- **Taille** : L
- **Dépendances** : 001
- **Réf.** : ADR 003, architecture §8.3 et §9 ; ENF-7, ENF-8, R4, décision D3

## Objectif
Prouver tôt, sur le Samsung S25 Ultra du porteur, que des rappels à la minute tiennent 6 h écran éteint et sont relayés sur Forerunner 265S et Edge 1030 ; trancher les options ouvertes de l'ADR 003.

## User stories couvertes
RAP-1 (CA2, CA3, CA4 en version brute), RAP-2 (CA1 : vérification du relais).

## Périmètre (code dans `app/reminders/`, réutilisable par le ticket 015)
- Écran de debug : « Démarrer un test » (N prises toutes les X min), pause/reprise, arrêt.
- Variante A : `setExactAndAllowWhileIdle` ; variante B : `setAlarmClock` ; chacune avec et sans service de premier plan (type `specialUse`, puis essai `health`).
- Demande `POST_NOTIFICATIONS` et `SCHEDULE_EXACT_ALARM` (écran système) ; détection `canScheduleExactAlarms()` et `isIgnoringBatteryOptimizations()`.
- Canal « Prises » avec actions Pris/Sauté (journalisées), texte ≤ 40 caractères ; canal « Séance en cours » silencieux.
- Journal horodaté (heure prévue / heure réelle) exportable en CSV pour calculer la dérive.
- `BootReceiver` qui reprogramme après redémarrage.

## Protocole de mesure (à consigner ici puis dans `docs/tests.md`)
- S25 Ultra : réglages batterie **par défaut**, puis « Non restreinte » + « Applis jamais en veille ». Émulateurs API 29, 33 et dernière avec `adb shell dumpsys deviceidle force-idle`.
- 6 h, rappels toutes les 20 min, écran éteint, téléphone immobile puis en mouvement.
- Relais : Forerunner 265S et Edge 1030 couplés au téléphone via l'appli mobile du fabricant (simple relais des notifications Android, aucune intégration ni API), **pendant une activité enregistrée** ; noter les réglages Garmin nécessaires, l'affichage, les actions, la latence.
- Batterie consommée par l'appli sur 6 h (`dumpsys batterystats`).

## Critères d'acceptation
- [~] Rapport de mesures par variante (dérive max, rappels manqués, batterie) joint au ticket. (émulateur : fait ci-dessous, sans batterie ; S25 : grille à remplir)
- [ ] Au moins une variante atteint : dérive ≤ 1 min, 0 rappel manqué sur 6 h, ≤ 5 % de batterie, sur le S25 Ultra avec les réglages guidés. **Reporté** (décision du porteur, 25/11/2026) : essais E1–E5 avant le ticket 021.
- [~] Comportement sans autorisation d'alarme exacte mesuré (dégradation documentée). (émulateur : fait ; S25 : essai E6)
- [ ] Relais vérifié (ou limite documentée) sur Forerunner 265S et Edge 1030, avec les étapes de réglage des notifications dans l'appli mobile du fabricant. Étapes rédigées (§0 et §3 du protocole) ; **vérification reportée** avant le ticket 021.
- [x] ADR 003 mis à jour : « accepté (provisoire) », variante A + FGS `specialUse`, sources officielles citées ; validation sur appareils réels reportée.

## Réalisation (developpeur, 25/11/2026)

### Ce qui a été fait
Code dans `app/src/main/kotlin/app/fuel/reminders/` (réutilisable par le ticket 015) :

| Fichier | Rôle |
|---|---|
| `ReminderModels.kt` | Séance de test (`PocSession`), variantes (`AlarmVariant` A/B), mode FGS (`NONE`/`SPECIAL_USE` ; `HEALTH` retiré après la revue), événements du journal |
| `ReminderPlan.kt` | Logique pure : heure prévue de chaque prise (heure murale, survit au redémarrage), prises échues, pause/reprise décalée, format `h:mm`, troncature ≤ 40 caractères |
| `ReminderLogCsv.kt` | Format CSV du journal (heure prévue / réelle / dérive, source, état Doze et écran) + synthèse (dérive max/moyenne, manquées, pris/sautés) |
| `ReminderScheduler.kt` | Une alarme par prise : A `setExactAndAllowWhileIdle(ELAPSED_REALTIME_WAKEUP)`, B `setAlarmClock` ; sans autorisation → repli `setWindow` ; annulation |
| `ReminderController.kt` | Orchestration : démarrer, pause/reprise, arrêter, déclenchement (anti-doublon), rattrapage après redémarrage (≤ 5 min de retard → notifiée, au-delà → `MISSED`), actions Pris/Sauté |
| `ReminderNotifications.kt` | Canal « Prises » (haute importance, vibration, actions Pris/Sauté, titre ≤ 40 car. « Prise 3/18 · 1:00 ») ; canal « Séance en cours » silencieux, `setLocalOnly` (non relayé), chrono |
| `LiveSessionService.kt` | FGS « Séance en cours », type `specialUse` ; minuterie interne de secours (15 s, sans wakelock) **uniquement** sans autorisation d'alarme exacte ; `startForeground` appelé en premier dans tous les cas (même séance absente) |
| `ReminderReceivers.kt` | `AlarmReceiver`, `NotificationActionReceiver`, `BootReceiver` (`BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, `SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED`) |
| `SessionStore.kt` | Persistance provisoire (SharedPreferences en `commit`) + journal CSV `files/reminders/reminder_poc_log.csv` — **Room arrive au ticket 008**, le ticket 015 migrera vers `ScheduledIntake` |
| `debug/ReminderPocScreen.kt` | Écran de debug, **build debug uniquement** (Réglages → « Test des rappels (PoC) ») : état des 3 autorisations + liens système, N prises / intervalle en s, variante, FGS, Démarrer / Pause / Reprendre / Arrêter, synthèse, export CSV (partage via `FileProvider`), derniers événements |

Autres fichiers : `AndroidManifest.xml` (permissions, service, récepteurs, `FileProvider`), `AppContainer.kt` (`reminderController`), `FuelApplication.kt` (création des canaux), `ui/FuelApp.kt` (bouton dans Réglages + route `reminders_poc`), `res/values/strings_reminders.xml`, `res/drawable/ic_stat_fuel.xml`, `res/xml/file_paths.xml`. `gradle/libs.versions.toml` **non modifié** (aucune dépendance ajoutée).

Tests unitaires (`app/src/test/kotlin/app/fuel/reminders/`) : `ReminderPlanTest` (8), `ReminderLogCsvTest` (5), `ReminderControllerTest` (8, Robolectric : type d'alarme par variante, repli `setWindow` sans autorisation, dérive journalisée et anti-doublon, pause/reprise, rattrapage après redémarrage, arrêt → manquées, titre ≤ 40 car. pour 200 prises).

### Points d'attention
- Écran de debug visible **seulement en build debug** (`BuildConfig.DEBUG`, `buildConfig = true`) ; à retirer au ticket 015.
- Type `health` essayé au PoC (T5a/T5b) puis **retiré** après la revue : permissions `FOREGROUND_SERVICE_HEALTH` et `ACTIVITY_RECOGNITION`, `FgsMode.HEALTH` et l'option de l'écran supprimés.
- Le plan est en heure murale : un changement manuel d'heure en cours de séance décalerait les rappels (acceptable ; à revoir au 015 avec `elapsedRealtime` + compteur de démarrages).
- Le système regroupe automatiquement les notifications « Prises » à partir de 4 (`AUTOGROUP_SUMMARY`) : vérifier que le relais Garmin n'en souffre pas ; sinon annuler la notification précédente à chaque nouvelle prise (ticket 015).
- La description `PROPERTY_SPECIAL_USE_FGS_SUBTYPE` du manifeste est en anglais (lue par l'équipe de revue Play).

### Builds et tests (25/11/2026, JBR 21 d'Android Studio)
- `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :app:assembleDebug :app:connectedDebugAndroidTest` : **BUILD SUCCESSFUL**.
- Tests unitaires `:app` : 22/22 (8 + 5 + 8 rappels, 1 `FuelAppTest`) ; test instrumenté `MainActivitySmokeTest` : OK sur l'émulateur API 36.
- Lint : 0 erreur ; 3 avertissements (`GradleDependency`, `OldTargetApi` déjà connus du ticket 001 ; `PluralsCandidate` sur un texte de l'écran de debug, accepté).
- Formatage : appliqué **fichier par fichier** (`spotlessApply -PspotlessIdeHook=…`) pour ne pas toucher `engine/` (ticket 003 en parallèle).

### Résultats émulateur (`Medium_Phone_API_36.1`, Android 16 / API 36)
Méthode : écran éteint (`input keyevent KEYCODE_SLEEP`), batterie « débranchée » (`dumpsys battery unplug`), Doze profond forcé (`dumpsys deviceidle force-idle` → `IDLE`), journal relu par `adb shell run-as app.fuel cat files/reminders/reminder_poc_log.csv`. Intervalles courts (20 à 90 s) : les durées de 6 h ne sont pas reproductibles sur émulateur.

| Essai | Variante | FGS | Autorisation exacte | Doze | Résultat | Dérive |
|---|---|---|---|---|---|---|
| T1 | A | specialUse (`types=0x40000000`) | oui | IDLE profond | 4/4 déclenchées, `device_idle=true` | 14–18 ms |
| T2 | A | aucun (processus en arrière-plan) | oui | IDLE profond | 3/3 | 25–52 ms |
| T3 | B `setAlarmClock` | aucun | oui | **refus d'entrer en Doze profond** (`Unable to go deep idle; stopped at INACTIVE`) tant qu'une alarme réveil est proche | 3/3 | 42–52 ms |
| T4 | A → repli `setWindow` | specialUse | **non** (défaut d'une nouvelle installation, confirmé : « Alarmes et rappels : non ») | IDLE profond | 3/3 par la **minuterie** du FGS (source `TIMER`) | 0,2–0,4 s ⚠ non représentatif : l'émulateur ne suspend jamais le processeur |
| T4b | A → repli `setWindow` | aucun | non | IDLE profond 6 min 40 | **0/3 pendant le Doze** ; les 3 livrées ensemble à la sortie de Doze | **+3 min 52 à +5 min 52** |
| T5a | A | health **sans** `ACTIVITY_RECOGNITION` | oui | écran allumé | `startForeground` → `SecurityException` (journal `FGS_ERROR`), le service s'arrête ; **les alarmes déclenchent quand même** 2/2 | 24–25 ms |
| T5b | A | health **avec** `ACTIVITY_RECOGNITION` | oui | écran allumé | FGS OK (`types=0x100`), 2/2 | 27–29 ms |
| T6 | A | specialUse | oui | redémarrage `adb reboot` 17 s après le démarrage du test, appli non rouverte | `RESCHEDULED BOOT_COMPLETED`, FGS relancé depuis `BOOT_COMPLETED` (`types=0x40000000`), 3/3 | 11–30 ms |
| T7 | A | aucun | oui | écran allumé | action « Pris » touchée dans le volet → `TAKEN #1` ; pause 22,3 s puis reprise → `paused_total_ms=22335`, prise 2 décalée d'autant | 13–23 ms |

Constats complémentaires :
- Notifications « Prises » : importance 4 (haute), catégorie `reminder`, 2 actions, titre « Prise 3/4 · 0:03 » ; le système les **regroupe automatiquement** à partir de 4 (`AUTOGROUP_SUMMARY`).
- Notification du FGS : canal `live_session` silencieux, `LOCAL_ONLY` (ne doit pas être relayée sur la montre).
- Après `am force-stop`, Android 16 envoie `BOOT_COMPLETED` au prochain lancement (sortie de l'état « arrêté ») : le `BootReceiver` a reprogrammé les alarmes (observé). Un « arrêt forcé » ou une mise en veille profonde One UI **annule** en revanche les alarmes jusqu'à ce lancement : à vérifier sur S25.
- `am kill` n'a pas réussi à tuer le processus (toujours présent) : la robustesse au kill du processus est vérifiée seulement via le redémarrage (T6).
- Non testé : émulateurs API 29 et 33 (images système absentes : seules 34 et 36.1 sont installées) ; consommation batterie (sans signification sur émulateur).

### Comment tester (développeur / relecteur)
```sh
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell pm grant app.fuel android.permission.POST_NOTIFICATIONS
adb shell appops set app.fuel SCHEDULE_EXACT_ALARM allow     # ou bouton « Régler » de l'écran
# Appli : Réglages > Test des rappels (PoC) > N=3, intervalle=60, A, specialUse > Démarrer
adb shell dumpsys battery unplug && adb shell input keyevent KEYCODE_SLEEP && adb shell dumpsys deviceidle force-idle
# 3 min plus tard :
adb shell run-as app.fuel cat files/reminders/reminder_poc_log.csv
adb shell dumpsys deviceidle unforce && adb shell dumpsys battery reset
```
Attention : tant que Doze est forcé, l'émulateur ignore les saisies tactiles (`unforce` avant de manipuler l'écran).

## Corrections après revue (developpeur, 25/11/2026)

| # | Correction | Fichiers | Vérification |
|---|---|---|---|
| 1 | « Démarrer » sur un test actif/en pause relançait le nouveau test **sans FGS** (`running` resté vrai) : `LiveSessionService.stop()` remet `running = false` ; échec de démarrage journalisé (`FGS_ERROR`) | `LiveSessionService.kt` | test `startOnActiveSessionRestartsForegroundService` ; émulateur : 2ᵉ « Démarrer » → `isForeground=true types=0x40000000` |
| 2 | Horloges murale et `elapsedRealtime` injectées dans `ReminderScheduler` (partagées avec le contrôleur) | `ReminderScheduler.kt`, `ReminderController.kt` | tests : déclenchements à `elapsed0 + i × intervalle`, décalage exact après reprise, heures murales de `setAlarmClock` |
| 3 | Reprogrammation à l'ouverture de l'appli : `reschedule("APP_OPEN")` dans `MainActivity.onCreate` (première création seulement, pas dans `Application.onCreate`) — filet contre l'arrêt forcé / la veille profonde One UI | `MainActivity.kt` | émulateur : après `am force-stop` puis ouverture, alarmes reprogrammées, FGS relancé, ligne `RESCHEDULED APP_OPEN` |
| 4 | `notif_ok=` dans le détail des lignes `FIRED` (notifications autorisées **et** canal « Prises » non désactivé) | `ReminderNotifications.kt`, `ReminderController.kt` | émulateur : `notif_ok=false` sur installation neuve, `true` après autorisation |
| 6 | Colonne `elapsed_ms` dans le CSV ; heures locales avec décalage (`yyyy-MM-dd HH:mm:ss.SSSXXX`) | `ReminderModels.kt`, `ReminderLogCsv.kt` | tests `ReminderLogCsvTest` (dont `localTimesCarryTheirUtcOffset`) ; émulateur : écart `elapsed_ms` entre deux prises = 30 000 ms exactement |
| 7 | Minuterie 15 s du service lancée **seulement** sans alarme exacte ; elle s'arrête d'elle-même dès l'octroi | `LiveSessionService.kt` | lecture ; T4 de l'émulateur (source `TIMER` en mode dégradé) |
| 8 | Actions d'une ancienne séance : notification annulée avant la vérification d'identifiant ; garde `index in 1..intakeCount` | `ReminderController.kt` | test `actionsAreLoggedOnlyForCurrentSessionAndValidIndex` |
| 10 | Export CSV : `ClipData.newRawUri` sur l'intention de partage | `debug/ReminderPocScreen.kt` | lecture |
| 11 | `requestCode` distincts pour les deux `PendingIntent` d'ouverture (1 : notifications, 2 : `AlarmClockInfo`) | `ReminderNotifications.kt`, `ReminderScheduler.kt` | lecture |
| 13 | Nouveaux tests : Démarrer sur séance active, double `reschedule` sans doublon, octroi de l'autorisation (`setWindow` → exacte), `onAction` TAKEN/SKIPPED/séance périmée/index invalide, `fireDue(TIMER)`, redémarrage en pause | `ReminderControllerTest.kt` | 14 tests verts |
| 5 | Décision `specialUse` seul : `FOREGROUND_SERVICE_HEALTH`, `ACTIVITY_RECOGNITION`, `\|health`, `FgsMode.HEALTH` et l'option de l'écran **retirés** ; écran de debug (bouton + route) visible seulement si `BuildConfig.DEBUG` | manifeste, `ReminderModels.kt`, `LiveSessionService.kt`, `ui/FuelApp.kt`, `app/build.gradle.kts` (`buildConfig = true`), `strings_reminders.xml` | build debug et release compilent (`assembleDebug`) |
| 12 | Échec de `startForeground` : le service appelle désormais `startForeground` **en premier dans tous les cas** (même sans séance, notification minimale), ce qui évite « did not then call Service.startForeground() » sur un redémarrage `START_STICKY`. Avec `specialUse`, un refus (`ForegroundServiceStartNotAllowedException`) n'est possible qu'hors exemption ; non reproductible sur émulateur → **à surveiller** lors des essais réels (ligne `FGS_ERROR` + éventuel plantage dans le journal système). | `LiveSessionService.kt` | lecture |
| — | Reliquats du ticket 001 : règles de sauvegarde `res/xml/data_extraction_rules.xml` (API 31+, cloud + transfert) et `res/xml/backup_rules.xml` (API 28–30), référencées dans le manifeste, excluant `files/reminders/` et `reminder_poc.xml`, avec emplacements réservés (commentaires) pour le DataStore du coffre et le keyset Tink (ticket 018) ; `FuelAppTest` et `MainActivitySmokeTest` lisent leurs libellés dans `R.string` ; Robolectric en `@Config(sdk = [36])` (pris en charge par 4.18.1) | `res/xml/*`, manifeste, tests | tests verts |

La migration SharedPreferences → Room (`ScheduledIntake`) est notée dans le ticket 015.

**Vérifications finales (25/11/2026)** : `./gradlew spotlessApply` puis `spotlessCheck :app:lintDebug :app:testDebugUnitTest :app:assembleDebug` → **BUILD SUCCESSFUL** ; 29 tests unitaires `:app` verts (`ReminderControllerTest` 14, `ReminderLogCsvTest` 6, `ReminderPlanTest` 8, `FuelAppTest` 1) ; lint 0 erreur, 3 avertissements connus (`GradleDependency`, `OldTargetApi`, `PluralsCandidate` sur l'écran de debug). Émulateur API 36, après corrections : variante A + `specialUse`, 2 prises en Doze profond forcé, dérive 32 ms, `notif_ok=true`, service arrêté en fin de test. Test instrumenté `MainActivitySmokeTest` réécrit mais **non relancé** après la modification (émulateur arrêté) : à relancer par la qa (`:app:connectedDebugAndroidTest`).

## Protocole de test manuel — Samsung Galaxy S25 Ultra + Forerunner 265S + Edge 1030 (porteur ; **reporté**, à exécuter avant le ticket 021)

À exécuter par le porteur ; à recopier ensuite dans `docs/tests.md` (agent qa). Chaque essai produit un CSV (bouton « Exporter le journal (CSV) ») à joindre au ticket.

### 0. Préparation (une fois)
1. Installer l'APK debug : `./gradlew :app:assembleDebug`, puis `adb install -r app/build/outputs/apk/debug/app-debug.apk` (options développeur + débogage USB activés), ou copier l'APK sur le téléphone.
2. Ouvrir l'appli → onglet **Réglages** → **Test des rappels (PoC)**.
3. Dans la section **Autorisations** :
   - **Notifications** → « Régler » → Autoriser.
   - **Alarmes et rappels** → « Régler » → activer « Autoriser la définition d'alarmes et de rappels » (sur One UI : *Paramètres > Applications > Fuel > Alarmes et rappels*). Revenir : la ligne doit indiquer « oui ».
   - Ne **pas** toucher « Hors optimisation batterie » pour l'instant (réglages par défaut).
4. Couplage Garmin (appli **Garmin Connect** sur le S25) :
   - Garmin Connect > **Appareils** > Forerunner 265S > **Notifications et alertes** > **Notifications intelligentes** : activées, « Pendant l'activité » : **Afficher** / activé ; **Gérer les notifications / Notifications d'applis** : vérifier que **Fuel** est cochée (sur Android, la liste dépend de l'accès aux notifications accordé à Garmin Connect : *Paramètres Android > Notifications > Accès aux notifications > Garmin Connect* = autorisé).
   - Même chose pour l'**Edge 1030** (Appareils > Edge 1030 > Notifications intelligentes : activées, y compris pendant l'activité).
   - Sur la montre : *Paramètres > Téléphone > Notifications intelligentes > Pendant l'activité* = **Afficher** ; sur l'Edge : *Menu > Paramètres > Téléphone > Notifications intelligentes* = activées.
   - Garmin Connect doit lui-même être en batterie **Non restreinte** sur le S25 (sinon le relais peut être retardé, indépendamment de Fuel).
   - Vérifier que le téléphone n'est pas en mode **Ne pas déranger** / **Modes et routines** (Sommeil, Sport…) qui filtrerait les notifications.
5. Vérifier rapidement : lancer un test **N = 2, intervalle = 60 s**, variante A, FGS specialUse → deux notifications « Prise 1/2 · 0:01 » / « Prise 2/2 · 0:02 » doivent vibrer sur le téléphone **et** apparaître sur la montre / le compteur.

### 1. Essais de dérive (6 h, rappels toutes les 20 min = **N 18, intervalle 1200 s**)
Pour chaque essai : téléphone chargé ≥ 90 %, **débranché**, Wi-Fi/Bluetooth comme d'habitude, **écran éteint** juste après « Démarrer », ne plus toucher au téléphone jusqu'à la fin (sauf répondre « Pris » / « Sauté » sur la montre). Exporter le CSV à la fin et **Effacer le journal** avant l'essai suivant.

| # | Variante | FGS | Réglages batterie Samsung | Conditions |
|---|---|---|---|---|
| E1 | A | specialUse | **par défaut** (Optimisée) | immobile (posé, nuit ou bureau) |
| E2 | A | Aucun | par défaut | immobile |
| E3 | B | Aucun | par défaut | immobile |
| E4 | A | specialUse | **guidés** (voir ci-dessous) | **en mouvement** : vraie sortie course/vélo avec activité Garmin enregistrée |
| E5 | B | specialUse | guidés | en mouvement (si E4 n'atteint pas l'objectif) |
| E6 | A | specialUse | guidés | **sans** autorisation « Alarmes et rappels » (la retirer avant), immobile, 2 h suffisent (N 6) |

**Réglages batterie « guidés »** (One UI 7/8 ; libellés à confirmer et corriger ici) :
1. *Paramètres > Applications > Fuel > Batterie* → **Non restreinte**.
2. *Paramètres > Batterie > Limites d'utilisation en arrière-plan* → désactiver **« Mettre en veille les applis inutilisées »** et ajouter Fuel (et Garmin Connect) à **« Applis jamais en veille »**.
3. Vérifier que Fuel n'est **pas** dans « Applis en veille » ni « Applis en veille prolongée ».
4. Mode **Économie d'énergie** désactivé pendant l'essai (le noter s'il s'active).
Référence : https://dontkillmyapp.com/samsung

**À relever pour chaque essai (copier le tableau dans le ticket)** : dérive max et moyenne (ligne de synthèse de l'écran de debug ou colonne `drift_ms` des lignes `FIRED`), nombre de prises déclenchées / 18, `MISSED`, part des lignes avec `device_idle=true`, source (`ALARM` / `TIMER` / `RESCHEDULE`), batterie.

**Batterie** (pour chaque essai de 6 h) : avant de démarrer, `adb shell dumpsys batterystats --reset` (téléphone branché en USB puis débranché) ; à la fin, `adb shell dumpsys batterystats app.fuel > fuel-E1.txt` et `adb shell dumpsys batterystats --charged | findstr /C:"Estimated power use"` (ou *Paramètres > Batterie > Utilisation depuis la dernière charge complète > Fuel*, en %). Objectif ENF-8 : **≤ 5 % sur 6 h** attribués à Fuel.

### 2. Essais fonctionnels (courts : N 3, intervalle 120 s)
- **Pause / reprise** : démarrer, attendre la prise 1, « Pause » 3 min, « Reprendre » → la prise 2 arrive 3 min plus tard que prévu initialement (vérifier `RESUMED paused_total_ms≈180000` puis `FIRED #2` avec dérive < 1 s).
- **Redémarrage** : démarrer (N 3, 300 s), redémarrer le téléphone **sans** ouvrir Fuel → les prises restantes doivent arriver ; ligne `RESCHEDULED BOOT_COMPLETED` dans le journal ; avec FGS, la notification « Séance en cours » réapparaît. Noter si One UI bloque (le téléphone doit avoir été déverrouillé une fois après le démarrage).
- **Actions** : sur la notification du téléphone, toucher « Pris » → ligne `TAKEN` ; sur la montre puis sur l'Edge, ouvrir la notification et chercher les actions « Pris » / « Sauté » → noter si elles apparaissent et si elles produisent `TAKEN` / `SKIPPED` (sur Android, Garmin ne relaie pas toujours les actions d'applis tierces : **à constater**).
- **Retrait d'autorisation en cours de séance** : *Paramètres > Applications > Fuel > Alarmes et rappels* → désactiver pendant un test → l'appli est arrêtée par le système (attendu) ; la noter, puis réactiver → ligne `RESCHEDULED SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED`.

### 3. Relais Forerunner 265S / Edge 1030 (pendant E4/E5, activité enregistrée)
Pour chaque appareil noter : notification affichée (oui/non), **latence** perçue vs vibration du téléphone (chronométrer 3 prises), texte affiché (titre complet ? tronqué ?), vibration/bip, actions disponibles, comportement si l'écran d'activité est en cours (bannière, plein écran), notifications « Séance en cours » **non** relayées (attendu : canal silencieux + `setLocalOnly`). Si une notification n'arrive pas : vérifier Garmin Connect (accès aux notifications, batterie non restreinte, liste d'applis) avant de conclure.

### Grille de résultats (à remplir)
| Essai | Déclenchées / prévues | Manquées | Dérive max | Dérive moy. | Batterie Fuel | Relais 265S | Relais Edge | Remarques |
|---|---|---|---|---|---|---|---|---|
| E1 | | | | | | | | |
| E2 | | | | | | | | |
| E3 | | | | | | | | |
| E4 | | | | | | | | |
| E5 | | | | | | | | |
| E6 | | | | | | | | |

**Critère de succès** (ticket) : au moins une variante avec dérive ≤ 1 min, 0 manquée sur 6 h, ≤ 5 % de batterie, avec les réglages guidés. Si E4 réussit ⇒ ADR 003 « accepté » avec A + specialUse ; si seule E5 réussit ⇒ B ; si E1 (réglages par défaut) échoue mais E4 réussit ⇒ le guide Samsung devient une étape obligatoire de l'onboarding.

## QA (qa, 25/11/2026)

Émulateurs uniquement (`ANDROID_SERIAL=emulator-5554`) ; aucun appareil physique utilisé. Build : voir ticket 001 § QA (`:app:lintDebug`, `:app:testDebugUnitTest` 29/29, `:app:assembleDebug`, `connectedDebugAndroidTest` API 28 et 36 : OK ; `spotlessCheck` rouge à cause de `data/` en cours, ticket 008).

### Essai court du PoC (N 3, 60 s, variante A, FGS specialUse, écran éteint, batterie débranchée, `deviceidle force-idle` = IDLE)
| AVD | FIRED | Dérive | `device_idle` | `notif_ok` | Remarques |
|---|---|---|---|---|---|
| `Medium_Phone_API_36.1` (API 36) | 3/3 + FINISHED | 20 / 17 / 15 ms | true | true | FGS `types=0x40000000` pendant le test, arrêté à la fin |
| `QA_API_28` (API 28) | 3/3 + FINISHED | 12 / 13 / 6 ms | true | true | Doze profond désactivé par défaut sur cet AVD (`deviceidle enable deep` nécessaire) ; FGS OK sans type (API < 29), arrêté à la fin |

Doze (`unforce`) et batterie (`battery reset`) remis à l'état normal après chaque essai ; émulateurs arrêtés.
Vérifié aussi : manifeste sans `FOREGROUND_SERVICE_HEALTH` / `ACTIVITY_RECOGNITION`, FGS `specialUse` + `PROPERTY_SPECIAL_USE_FGS_SUBTYPE`, règles de sauvegarde référencées.

### Critères d'acceptation
| Critère | Statut |
|---|---|
| Rapport de mesures par variante (dérive, manquées, batterie) | **partiel** — émulateur : fait (T1–T7 + essais QA ci-dessus), batterie non mesurable sur émulateur ; S25 : **reporté** |
| Une variante atteint dérive ≤ 1 min, 0 manquée sur 6 h, ≤ 5 % batterie sur S25 Ultra | **reporté sur appareil réel** (E1–E5) |
| Comportement sans autorisation d'alarme exacte mesuré | **partiel** — émulateur : fait (T4/T4b) ; S25 : **reporté** (E6) |
| Relais Forerunner 265S / Edge 1030 | **reporté sur appareil réel** (étapes rédigées) |
| ADR 003 mis à jour (provisoire, A + specialUse, sources citées) | **passe** |

Le statut « terminé avec réserve » est cohérent : rien n'est démontré sur appareil réel, risque R4 ouvert. Protocole E1–E6 reporté dans `docs/tests.md` § 4.4.

Points à surveiller (pas des bugs) : quota Doze des alarmes `…AllowWhileIdle` sur appareil réel (non visible en Doze forcé sur émulateur) ; sur API 28, `uiautomator dump` renvoie un arbre Compose périmé (outil de test, pas l'appli). Bugs : **aucun**.
