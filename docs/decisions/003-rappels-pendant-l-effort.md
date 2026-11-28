# ADR 003 — Rappels pendant l'effort (alarmes exactes + service de premier plan)

- **Statut** : **accepté (provisoire)** (25/11/2026) — variante A + FGS `specialUse`, sur la base des essais émulateur du ticket 002. **Validation sur appareils réels reportée** (décision du porteur) : S25 Ultra, Forerunner 265S, Edge 1030 ; **risque R4 ouvert**, à lever avant le test fermé (ticket 021) avec le protocole du ticket 002. Proposé le 24/11/2026.
- **Besoins** : RAP-1 (dérive ≤ 1 min sur 6 h, écran verrouillé), RAP-2 (relais des notifications sur Forerunner 265S / Edge 1030, sans intégration), ENF-7, ENF-8 (≤ 5 % batterie / 6 h), R4.

## Contexte (vérifié le 24/11/2026)
- Doze et l'App Standby retardent les alarmes non exactes et les tâches WorkManager (minimum 15 min) : inutilisables pour des rappels à la minute.
- `SCHEDULE_EXACT_ALARM` est **refusée par défaut** sur Android 14+ pour les nouvelles installations ; elle conditionne `setExact`, `setExactAndAllowWhileIdle` et `setAlarmClock`. Source : https://developer.android.com/about/versions/14/changes/schedule-exact-alarms
- `USE_EXACT_ALARM` est réservée par Google Play aux applis réveil/minuteur/agenda dont c'est la fonction principale.
- Les services de premier plan (FGS) exigent un type depuis Android 14 et une déclaration Play Console (description + vidéo). Types plausibles : `specialUse` (aucune permission d'exécution, justification revue par Google) ou `health` (exige p. ex. `ACTIVITY_RECOGNITION`). `dataSync`/`mediaProcessing` sont limités à 6 h/24 h : exclus. Source : https://developer.android.com/develop/background-work/services/fgs/service-types et https://support.google.com/googleplay/android-developer/answer/13392821
- Samsung One UI met en veille les applis et peut retarder les notifications ; seul remède fiable côté utilisateur : batterie « Non restreinte » + « Applis jamais en veille » (https://dontkillmyapp.com/samsung).

## Options
1. WorkManager seul — rejeté (pas exact).
2. FGS seul avec minuterie interne — dépend du maintien du CPU (wakelock) ; risque batterie et kill constructeur.
3. **Alarmes exactes par prise (`setExactAndAllowWhileIdle` ou `setAlarmClock`) + FGS d'affichage** — alarmes = source de vérité, FGS = chrono et maintien du processus.
4. `USE_EXACT_ALARM` — accordée d'office mais risque de refus Play ; gardée en réserve.

## Décision
- **Option 3**, avec permission `SCHEDULE_EXACT_ALARM` demandée à l'onboarding/au 1ᵉʳ démarrage de séance avec explication, horloge `ELAPSED_REALTIME_WAKEUP`, état persisté en Room, reprogrammation au boot/mise à jour.
- Dégradation si refus : FGS + minuterie interne + `setWindow` en filet, avertissement « fiabilité réduite ».
- Écran « Rappels & batterie » (diagnostic, liens système, guide Samsung, test « rappel dans 1 min »). Pas de `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` (encadrée par Play) : lien vers la liste système à la place.
- Notifications : canal « Prises » (haute importance, vibration), texte ≤ 40 caractères, actions Pris/Sauté ; canal « Séance en cours » silencieux et séparé (pour ne pas encombrer la montre).
- **Le PoC a tranché** (voir « Résultats du PoC » ci-dessous) : variante A `setExactAndAllowWhileIdle`, FGS `specialUse` conservé, `health` écarté ; comportement One UI non vérifié (reporté).

## Conséquences
- + Meilleure fiabilité atteignable sans privilège système ; fonctionne hors réseau.
- − Une autorisation spéciale à faire accorder par l'utilisateur (parcours guidé) ; déclaration FGS + vidéo à préparer pour la Play Console.
- − Fiabilité finale dépendante des réglages batterie Samsung : documentée et testée sur l'appareil du porteur.

## Résultats du PoC (ticket 002) et décisions — 25/11/2026

### Règles vérifiées dans la documentation officielle (lues le 25/11/2026)
- **Alarmes exactes** — https://developer.android.com/develop/background-work/services/alarms/schedule : `setExactAndAllowWhileIdle` déclenche « à un instant quasi précis même si des économies d'énergie sont actives » ; `setAlarmClock` est le plus prioritaire (« le système sort des modes basse consommation si nécessaire ») ; `SCHEDULE_EXACT_ALARM` est accordée par l'utilisateur, révocable, **non pré-accordée** aux nouvelles installations ciblant 33+ ; vérifier `canScheduleExactAlarms()` ; à la révocation, l'appli est arrêtée et ses alarmes exactes annulées ; à l'octroi, diffusion `ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED` (à traiter comme `BOOT_COMPLETED`). Les alarmes exactes **ne sont pas soumises aux restrictions de démarrage de FGS** depuis l'arrière-plan. Sans autorisation, `setWindow` voit ses fenêtres < 10 min portées à 10 min (Android 12+).
- **`USE_EXACT_ALARM`** — politique Play https://support.google.com/googleplay/android-developer/answer/16558241 (et https://developer.android.com/develop/background-work/services/alarms/schedule#exact-permission-declare) : permission restreinte, réservée aux applis **réveil/minuteur** ou **agenda** dont c'est la fonction principale, avec déclaration Play Console ; les autres doivent utiliser `SCHEDULE_EXACT_ALARM`. ⇒ **non retenue** (confirmé).
- **Types de FGS** — https://developer.android.com/develop/background-work/services/fgs/service-types :
  - `specialUse` : permission `FOREGROUND_SERVICE_SPECIAL_USE`, **aucun prérequis d'exécution**, propriété `PROPERTY_SPECIAL_USE_FGS_SUBTYPE` obligatoire dans le manifeste, justification revue par Google à la soumission.
  - `health` : permission `FOREGROUND_SERVICE_HEALTH` **et** au moins un prérequis : `HIGH_SAMPLING_RATE_SENSORS` déclarée, ou une permission d'exécution accordée parmi `BODY_SENSORS` (≤ API 35), `READ_HEART_RATE`, `READ_SKIN_TEMPERATURE`, `READ_OXYGEN_SATURATION`, `ACTIVITY_RECOGNITION`. Usage décrit : « applis de la catégorie fitness, comme les suivis d'exercice ».
  - Déclaration Play Console (Règles > Contenu de l'appli) obligatoire pour tout type : https://support.google.com/googleplay/android-developer/answer/13392821.
  - Android 15+ interdit de lancer depuis `BOOT_COMPLETED` les FGS `dataSync`, `mediaPlayback`, `phoneCall`, `mediaProjection`, `microphone`, `camera` : `specialUse` n'est pas concerné (vérifié sur émulateur, voir ticket 002).

### Mesures sur émulateur (API 36, `Medium_Phone_API_36.1`, écran éteint, `dumpsys deviceidle force-idle`)
Détail dans le ticket 002. Résumé : variantes A et B déclenchent **toutes les prises, dérive 11 à 52 ms**, en Doze profond forcé (A), avec ou sans FGS, et après un redémarrage (FGS `specialUse` relancé depuis `BOOT_COMPLETED`) ; B empêche l'entrée en Doze profond. Sans autorisation d'alarme exacte et sans FGS, le repli `setWindow` est **bloqué pendant tout le Doze** (3 prises livrées ensemble, +3 min 52 à +5 min 52). FGS `health` sans `ACTIVITY_RECOGNITION` : `SecurityException` au `startForeground` (les alarmes, elles, déclenchent). **Limite** : l'émulateur ne met jamais réellement le processeur en veille et n'a pas les mécanismes One UI ; ces mesures valident les chemins de code, **pas** la fiabilité sur le S25 Ultra.

### Décisions (acceptées à titre provisoire ; à confirmer sur S25 Ultra avant le ticket 021)
1. **Variante retenue par défaut : A — `setExactAndAllowWhileIdle` (`ELAPSED_REALTIME_WAKEUP`)**, une alarme par prise. Raisons : précision identique à B sur émulateur, pas d'icône réveil ni de « prochaine alarme » affichée sur l'écran de verrouillage (qui ferait croire à un réveil), consommation moindre (B empêche Doze profond tant qu'une alarme est proche : observé, `Unable to go deep idle; stopped at INACTIVE`). **B reste un interrupteur** (`AlarmVariant.ALARM_CLOCK`) si le S25 montre des retards > 1 min ou des prises manquées avec A.
2. **Type de FGS : `specialUse` seul.** `health` fonctionne (essai T5b) mais impose une permission d'exécution (`ACTIVITY_RECOGNITION` ou capteur corporel) **sans usage** pour l'appli (essai T5a : sans elle, `SecurityException`) : permission superflue, contraire au moindre privilège et exposée au refus Play. `FOREGROUND_SERVICE_HEALTH`, `ACTIVITY_RECOGNITION` et le mode `HEALTH` ont été **retirés** après la revue du ticket 002. Justification Play prête (anglais) dans `PROPERTY_SPECIAL_USE_FGS_SUBTYPE` du manifeste ; déclaration Play Console + vidéo à préparer (ticket 021).
3. **Nécessité du FGS** : les alarmes suffisent à déclencher les rappels sans FGS (émulateur, processus en arrière-plan). Le FGS est **conservé** pour : chrono et prochaine prise visibles, et protection du processus contre la mise en veille One UI (à confirmer sur S25 en comparant A avec / sans FGS). Si Play refuse `specialUse`, on livre sans FGS (alarmes seules) et l'écran « Séance en cours » ne s'affiche qu'appli ouverte.
4. **Dégradation sans autorisation** : `setWindow` + minuterie interne du FGS + bandeau « fiabilité réduite ». Sur appareil réel, la minuterie s'arrête quand le processeur dort : retards attendus jusqu'à la fenêtre de maintenance Doze ⇒ le parcours d'autorisation « Alarmes et rappels » est **obligatoire** dans l'onboarding (ticket 009) et rappelé au démarrage de séance.
5. Comportement One UI (optimisation batterie, « Applis en veille / en veille prolongée ») et relais Garmin : **non vérifiables sur émulateur**, protocole manuel dans le ticket 002.
6. **Filets de reprogrammation** : `BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, `SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED` **et ouverture de l'appli** (`MainActivity`, motif `APP_OPEN`) : un arrêt forcé ou la veille profonde One UI annule les alarmes sans prévenir ; rouvrir l'appli les restaure (vérifié sur émulateur après `am force-stop`). Chaque prise journalise `notif_ok` (notifications autorisées et canal actif).

### Risque résiduel (R4, ouvert)
Les mesures émulateur ne couvrent ni la veille réelle du processeur, ni les mécanismes One UI, ni le relais Garmin, ni la batterie (ENF-8). Tant que les essais E1–E6 du ticket 002 n'ont pas été faits sur le S25 Ultra, la fiabilité des rappels en conditions réelles **n'est pas démontrée**. Bascules prévues si les essais échouent : variante B (`setAlarmClock`) ; guide Samsung obligatoire à l'onboarding ; sans FGS si Play refuse `specialUse`.
