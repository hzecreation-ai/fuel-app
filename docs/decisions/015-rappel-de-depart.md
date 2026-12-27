# ADR 015 — Rappel de départ avec actions « Démarrer », « Relancer » et « Annuler »

- **Statut** : **Acceptée** (27/12/2026 : maquette et défauts validés par le porteur, voir ticket 126). Écarts tranchés : interrupteur dans le menu Réglages (pas dans « Rappels & batterie ») ; pas de rappel pour la natation en eau libre (Q4) ; balayer = « Dans 5 min » (Q2). **L’essai Garmin 126-a passe avant tout code de production.**
- **Besoin** : validé par le porteur le 27/12/2026 (ticket 126, en cours d'écriture par le PO). Précision du porteur du 27/12 : trois actions, dans cet ordre : « Démarrer », « Relancer », « Annuler ». Le libellé définitif de « Annuler » sera fixé sur la maquette (par exemple « Ne plus rappeler »).
- **Liens** : ADR 003 (rappels pendant l'effort, alarmes exactes, FGS `specialUse`), ADR 007 (erreurs en arrière-plan, `goAsync`), tickets 002 et 015 (protocole S25 + Garmin, **jamais exécuté**), RAP-1, RAP-2, R4, architecture § 8.3 et § 9.

## 1. Contexte

### 1.1 Le besoin, résumé
1. Une séance prévue **prête à démarrer** déclenche une notification à son heure de départ (`plannedStartAt`).
2. La notification a trois actions, dans cet ordre :
   - **Démarrer** : lance la séance sans ouvrir l'appli ;
   - **Relancer** : ferme la notification, qui revient 5 min plus tard ;
   - **Annuler** : arrête seulement les relances de cette séance. La séance et son ravito restent programmés et rien n'est supprimé.
3. Avec la Forerunner 265S ou l'Edge 1030 (relais des notifications par Garmin Connect, sans appli Garmin, RAP-2), l'athlète démarre depuis la montre. Sans montre, il démarre depuis le téléphone (S25 Ultra, One UI).
4. L'échéancier part de l'**heure de l'appui**. **Rien ne démarre tout seul.**
5. Sans réponse, la notification reste affichée et relance toutes les 5 min, jusqu'à une limite d'arrêt que fixe le PO.
6. Si la séance est déplacée, supprimée ou démarrée avant l'heure, le rappel suit ou disparaît.
7. Le rappel est actif par défaut et se désactive dans les Réglages.

### 1.2 Existant (lu dans le code le 27/12/2026)
- **Démarrage** : `LiveSessionController.start(sessionId)`, sous `Mutex`, crée la séance en cours.
  - Il accepte seulement une séance `PLANNED` qui passe `SessionCapabilities.canStart`.
  - Il fige l'intervalle et le rythme (I1), pose `startedAt = clock()`, programme les alarmes et publie.
  - Si une autre séance est active, il renvoie `OtherActive`. En cas d'échec, `undoStart` défait tout (BUG-065).
  - `startedAt = clock()` donne **déjà** le point 4 : l'échéancier part de l'appui.
  - Côté écran, l'appel passe par `StartSessionViewModel` (dans `appScope`), précédé de la demande `POST_NOTIFICATIONS`.
- **Service « Séance en cours »** : `publish` → `AndroidLiveEffects.syncService` → `LiveSessionService.startOrUpdate`.
  - Si le démarrage du FGS est refusé (`IllegalStateException`), l'erreur est **attrapée** et seule la notification est mise à jour. La séance tourne quand même et les alarmes sont programmées.
  - À la première alarme de prise, l'alarme exacte est exemptée et `startOrUpdate` relance le service.
  - Conclusion : **un refus de FGS au démarrage depuis la notification n'est pas bloquant**, c'est une dégradation visible.
- **Actions de notification** : `NotificationActionReceiver` (non exporté) traite « Pris », « Sauté », « Pause » et « Reprendre » par `goAsync` + `appScope` (`runAsync`). Les actions sont créées avec l'**icône 0**.
- **Alarmes** : `ReminderScheduler` utilise `ELAPSED_REALTIME_WAKEUP`, la variante A `setExactAndAllowWhileIdle`, la variante B `setAlarmClock`, et se replie sur `setWindow` sans autorisation. `BootReceiver` gère `BOOT_COMPLETED`, `MY_PACKAGE_REPLACED` et `SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED`. `MainActivity` lance aussi `reschedule()` à l'ouverture.
- **Il n'y a aucun récepteur `TIME_SET` ni `TIMEZONE_CHANGED`**. La limite est connue (tests § 19.2).
- **« Séance prête »** : le prédicat est dans `PlannedSessionStart.canStart(PlannedSession, today)`. Il exige :
  - `SessionCapabilities.canStart` ;
  - le statut `PLANNED` ;
  - plan + horaires à jour, sauf pour un triathlon sans glucides ;
  - au moins une prise pendant la séance.

  `PlannedSession` est construit dans `HomeViewModel.withDetails` (couche écran).
- **Écritures de séances** dans `SessionRepository` : `create`, `createMultisport`, `update`, `updateCalculation`, `updateMultisportCalculation`, `replacePlan`, `replaceSchedule`, `replaceMultisportSchedule`, `deletePlanned`, `delete`, `deleteIfNotActive`, `recordAsDone`, `cancelStart`. Il faut y ajouter l'import et l'effacement (ticket 017) et la synchro Intervals.icu. Cela fait **une quinzaine de chemins**.
- **Cibles** : `targetSdk 36`, `minSdk 28`.
- **Garmin** : le protocole du ticket 002 (§ 2 « Actions », § 3 « Relais ») n'a **jamais été exécuté**. On ne sait toujours pas si « Pris » et « Sauté » apparaissent et fonctionnent sur la montre (RAP-2 CA1 non coché, R4 ouvert).

### 1.3 Règles Android vérifiées dans la documentation officielle (lue le 27/12/2026)
- **Démarrage d'un FGS depuis l'arrière-plan (Android 12+)** — https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start. Exemptions qui nous concernent :
  - « *The user performs an action on a UI element related to your app. For example, they might interact with a bubble, notification, widget, or activity.* » ;
  - « *Your app invokes an exact alarm to complete an action that the user requests.* » ;
  - réception de `ACTION_BOOT_COMPLETED` ou `ACTION_MY_PACKAGE_REPLACED` (Android 15 limite certains types depuis `BOOT_COMPLETED`, pas `specialUse`, voir ADR 003) ;
  - réception de **`ACTION_TIMEZONE_CHANGED` et `ACTION_TIME_CHANGED`** ;
  - « *The user turns off battery optimizations for your app* » (batterie « Non restreinte », déjà conseillée par le guide Samsung).
- **Alarmes** — https://developer.android.com/develop/background-work/services/alarms/schedule et référence `AlarmManager` :
  - les alarmes exactes « *aren't affected by foreground service launch restrictions* » ;
  - `setExactAndAllowWhileIdle` : « *Under normal system operation, it will not dispatch these alarms more than about every minute […]; when in low-power idle modes this duration may be significantly longer, such as 15 minutes.* » **Une relance à 5 min peut donc glisser jusqu'à environ 15 min en Doze profond** ;
  - `setAlarmClock` : « *the system never adjusts their delivery time […] leaves low-power modes if necessary* », mais l'heure s'affiche comme « prochaine alarme » ;
  - les alarmes sont effacées au redémarrage ;
  - retirer `SCHEDULE_EXACT_ALARM` arrête l'appli et annule ses alarmes exactes.
- **Diffusions implicites encore reçues par le manifeste** — https://developer.android.com/develop/background-work/background-tasks/broadcasts/broadcast-exceptions : `BOOT_COMPLETED`, `LOCKED_BOOT_COMPLETED`, **`android.intent.action.TIME_SET`, `ACTION_TIMEZONE_CHANGED`**. `PACKAGE_REPLACED` n'y est pas, mais `MY_PACKAGE_REPLACED` est explicite.
- **Actions de notification** — https://developer.android.com/reference/android/app/Notification.Action.Builder :
  - `setAuthenticationRequired` (API 31) : « *If this is `true` and the device is locked […] the OS will show the keyguard and require successful authentication […]. If this is `false` and the device is locked, the OS will decide whether authentication should be required.* » ;
  - les icônes d'action « *are available to notification listeners, which may display them in other contexts, for example on a wearable device* » ;
  - depuis Android 12, une action reçue par un récepteur **ne peut pas ouvrir d'activité**. Ce n'est pas un problème ici : aucune de nos trois actions n'ouvre l'appli.
  - Android affiche **trois boutons d'action au maximum** par notification (guide « Create a notification »). Nos trois actions tiennent toutes.
- **« Notification cooldown »** (Android 15 et 16, réglage système) : baisse le volume des notifications successives d'une même appli pendant **environ 2 min**, d'après la presse. Il n'existe pas de page officielle développeur. Une relance toutes les 5 min est hors de cette fenêtre, mais le comportement de One UI est **à vérifier**.

### 1.4 Relais Garmin : ce qui est documenté et ce qui ne l'est pas
| Point | État | Source |
|---|---|---|
| La montre affiche les notifications d'applis Android choisies dans Garmin Connect (Réglages > Notifications) | **Documenté** | Manuel Forerunner 265, « Connectivity », p. 79-80 |
| Sur la montre : ouvrir la notification, puis **START** « *for more options* » | **Documenté** (sans liste des options) | Manuel Forerunner 265, « Viewing Notifications », p. 79 |
| « *The available actions depend on the type of notification and your phone operating system* » | **Documenté** (autre modèle Garmin, même logiciel de notifications) | Manuel Garmin Legacy Series, « Viewing Notifications » |
| Des actions d'applis tierces Android (« Archive », « Delete », « Mark as read ») apparaissent sur certaines montres, varient selon le modèle et ont parfois **disparu** d'un modèle à l'autre | **Témoignages** de forums, pas de doc officielle | forums Garmin FR45, FR945, Venu 3 |
| La Forerunner 265S affiche **nos** actions personnalisées, combien, dans quel ordre, avec quelle troncature | **Inconnu** | aucune source |
| L'Edge 1030 affiche des actions d'applis tierces | **Inconnu, peu probable**. Le manuel ne cite que l'affichage des notifications et la réponse aux SMS (Android) | Manuel Edge 1030, « Bluetooth Connected Features » |
| Une action déclenchée depuis la montre exécute le `PendingIntent` de l'action Android (par l'écouteur de notifications de Garmin Connect) | **Probable** si l'action est affichée, **non documenté** | — |
| Ce déclenchement relayé bénéficie de l'exemption « interaction avec une notification » pour démarrer le FGS | **Non documenté**. Hypothèse : les `PendingIntent` d'une notification sont pré-autorisés par le système, quel que soit l'émetteur. **À tester (G3)** | — |
| « Ignorer » une notification sur la montre l'efface aussi sur le téléphone | **Documenté** (Legacy) : « *When you dismiss a notification on your phone or the […] device, it no longer appears* » | Manuel Legacy Series |
| Une mise à jour de la même notification (même id) fait revibrer la montre | **Inconnu** | — |

**Conclusion** : le point 3 du besoin (démarrer depuis la montre) **n'est garanti par aucune documentation**. Pour l'Edge 1030, c'est probablement impossible sans Connect IQ (RAP-4). C'est **le risque n° 1**. Il se tranche par l'essai G1 (§ 6) avant toute maquette.

## 2. Options

### 2.1 Qui déclenche le rappel
| Option | Pour | Contre |
|---|---|---|
| **A. Une seule alarme « prochain départ »**, recalculée à partir de la base (synchronisation idempotente) | une alarme à la fois ; un seul chemin de calcul ; robuste au redémarrage | il faut savoir quand recalculer (§ 2.2) |
| B. Une alarme par séance prévue | simple à poser | N alarmes à suivre ; annulation à chaque chemin d'écriture ; restes après import ou effacement |
| C. WorkManager périodique | aucune autorisation | pas exact (15 min minimum, Doze), **rejeté** comme dans l'ADR 003 |

### 2.2 Quand recalculer (séance déplacée, supprimée, démarrée)
| Option | Pour | Contre |
|---|---|---|
| **A. Observer la base** : un `Flow` Room « séances prévues à venir + réglage », collecté dans `appScope` dès `FuelApplication.onCreate`, avec `distinctUntilChanged`, qui appelle `sync()` | couvre **tous** les chemins d'écriture, présents et futurs (import, effacement, Intervals, triathlon) sans toucher le dépôt ; une écriture n'a lieu que processus vivant, donc l'observateur est vivant | un collecteur de plus dans `appScope` ; il faut un test qui prouve que chaque chemin déclenche bien |
| B. Appel explicite de `sync()` après chaque écriture de `SessionRepository` | explicite | une quinzaine d'endroits, oubli probable au prochain ticket |

### 2.3 Relance toutes les 5 min
| Option | Pour | Contre |
|---|---|---|
| **A. Une alarme exacte par relance** (`setExactAndAllowWhileIdle`, variante A), reprogrammée à chaque tir, qui **republie** la notification | même mécanisme que l'ADR 003 ; une alarme à la fois | en Doze profond, une relance peut glisser jusqu'à environ 15 min (doc) |
| B. `setAlarmClock` pour les relances | jamais retardée | icône réveil et « prochaine alarme » sur l'écran verrouillé, en concurrence avec le vrai réveil de l'athlète |
| C. `setRepeating` | — | inexact depuis l'API 19, **rejeté** |
| D. Minuterie du processus (`Handler`) | — | s'arrête quand le processeur dort, **rejeté** |

### 2.4 Démarrer depuis l'action
| Option | Pour | Contre |
|---|---|---|
| **A. `PendingIntent` broadcast** vers `NotificationActionReceiver` (`ACTION_START`), puis `runAsync` puis `LiveSessionController.start` | même chemin que « Pris » et « Pause » ; `start` gère déjà la concurrence, l'autre séance active et l'échec ; le FGS reste démarré par `syncService`, refus attrapé | dépend de l'exemption « notification » pendant le traitement `goAsync` (quelques centaines de ms, sous la fenêtre de pré-autorisation) |
| B. `PendingIntent.getForegroundService` directement vers `LiveSessionService` | démarrage du FGS au plus près de l'appui | le service devrait porter la logique de démarrage et appeler `startForeground` avant de savoir si la séance démarre ; second chemin de démarrage, **rejeté** |
| C. `PendingIntent` d'activité (ouvrir l'appli) | exemptions maximales | contraire au besoin (« sans ouvrir l'appli ») ; impossible depuis la montre écran verrouillé, **rejeté** |

## 3. Décision proposée

### 3.1 Composants
1. **`DepartureReminders`** (nouveau, `app/.../reminders/`). Il expose `suspend fun sync(reason)`, **idempotente**, sous son propre `Mutex`.
   1. Elle lit la **prochaine séance éligible** (§ 3.2), le réglage (§ 3.6) et l'état de relance (§ 3.4).
   2. Elle en déduit l'unique alarme à poser :
      - heure de départ ;
      - prochaine relance ;
      - ou rien.
   3. Elle affiche, met à jour ou retire la notification.

   Elle est appelée par :
   - l'**observateur** de la base (option 2.2 A) ;
   - les récepteurs : `BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, `SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED`, **et, nouveaux, `TIME_SET` et `TIMEZONE_CHANGED`** ;
   - l'**ouverture de l'appli** (filet de l'ADR 003 § 6, après un arrêt forcé) ;
   - le **tir de l'alarme** ;
   - les actions « Relancer » et « Annuler ».

   **Une seule alarme de départ à la fois** pour tout l'appareil. Elle porte un `PendingIntent` unique (`fuel://departure`), remplacé à chaque `sync`.
2. **Heure de l'alarme de départ** : on utilise **`RTC_WAKEUP` sur `plannedStartAt`**, et non `ELAPSED_REALTIME` comme les prises. Raisons :
   - `plannedStartAt` est un instant (epoch ms) fixé parfois plusieurs jours à l'avance ;
   - une alarme RTC suit d'elle-même une mise à l'heure manuelle ;
   - un changement de fuseau ne déplace pas l'instant, et c'est la sémantique actuelle de la séance.

   Les relances, relatives, restent en `ELAPSED_REALTIME_WAKEUP`. On ajoute à `ReminderScheduler` une méthode dédiée qui garde le même repli (`setWindow`) et la même variante.
3. **Mécanisme** : la variante A de l'ADR 003 (`setExactAndAllowWhileIdle`) pour le départ et pour les relances. La variante B (`setAlarmClock`) reste un **interrupteur** si l'essai G4 montre des retards inacceptables. **Pas de `USE_EXACT_ALARM`**, qui reste réservée par Play aux réveils et agendas.
4. **Canal de notification « Départ »** (nouveau) :
   - importance haute, son et vibration, `VISIBILITY_PUBLIC` ;
   - distinct de « Prises », pour que l'athlète puisse le régler à part et le cocher à part dans Garmin Connect si Garmin filtre par canal ;
   - catégorie `CATEGORY_REMINDER` ;
   - **pas `setOngoing`**. Les relances republient la notification de toute façon, et une notification permanente risque de ne pas être relayée par Garmin, à vérifier en G1.
   - **`setOnlyAlertOnce(false)`** et republication à chaque relance, avec le même id et un texte qui change (« Départ prévu à 8:00 · il y a 10 min »). Si G2 montre que la montre ne revibre pas sur une mise à jour, on passe au repli : `cancel` puis `notify`.
   - `setTimeoutAfter` jusqu'à la limite d'arrêt du PO, et `setDeleteIntent` (§ 3.4).
   - Titre et texte de 40 caractères au plus (RAP-2 CA2).
5. **Les trois actions**, dans l'ordre **Démarrer, Relancer, Annuler** :
   - chacune est un `PendingIntent.getBroadcast` vers `NotificationActionReceiver` (`ACTION_DEPARTURE_START`, `ACTION_DEPARTURE_SNOOZE`, `ACTION_DEPARTURE_STOP`), immuable, avec une donnée unique par séance et par action (`fuel://departure/{id}/{action}`) ;
   - **aucune activité** n'est ouverte ;
   - chaque action a une **icône réelle** (pas 0), parce que la doc indique que les écouteurs, montres comprises, peuvent n'afficher que l'icône ;
   - **`setAuthenticationRequired(false)` explicite** sur les trois. Démarrer une séance n'expose aucune donnée, et l'athlète a des gants et le téléphone en poche.

   Point à surveiller : avec `false`, la doc laisse « *the OS decide* ». Si One UI exige le déverrouillage, c'est le résultat de l'essai G5 et il n'y a pas de parade côté appli.
6. **Action « Démarrer »** : `runAsync` puis `LiveSessionController.start(sessionId)`.
   - `Started` : la notification de départ est retirée. Une **confirmation courte** est publiée sur le canal « Départ », relayée vers la montre (« Séance démarrée · 1re prise 8:25 »), car l'athlète qui appuie sur sa montre n'a aucun autre retour. Le texte et la présence de cette confirmation sont à trancher en maquette.
   - `OtherActive` : la notification est remplacée par « Une séance est déjà en cours ».
   - `NotStartable` (séance modifiée entre-temps) : la notification est retirée et `sync()` est relancée.
   - Exception : elle est journalisée (ADR 007), la notification reste et la relance continue.

   Le démarrage reste celui de l'écran. L'intervalle et le rythme sont figés (I1) et l'**échéancier part de `clock()` au moment de l'appui** : le point 4 du besoin est obtenu sans changement du contrôleur.
7. **Rien ne démarre tout seul** : aucun chemin du code de rappel n'appelle `start` hors de `ACTION_DEPARTURE_START`. Un test le vérifie (§ 7).

### 3.2 Séance éligible
- Une séance est éligible si elle passe **le même prédicat que l'icône « lecture » de l'accueil** (ticket 040). Ce prédicat est **extrait** de `PlannedSessionStart` et `HomeViewModel.withDetails` vers une fonction de domaine (`PlannedSessionReadiness.isReady(details, today)`), lue par l'accueil **et** par `DepartureReminders`. Aucun second prédicat n'est créé.
- Les conditions :
  - statut `PLANNED` et réglage actif ;
  - `plannedStartAt` dans la fenêtre `[maintenant − limite d'arrêt, +∞[` ;
  - aucune séance `RUNNING` ou `PAUSED`. Si une séance est en cours, aucune notification de départ n'est publiée, et l'alarme est recalculée à la fin de la séance par l'observateur.
- Plusieurs séances le même jour : on retient la plus proche. Après son départ, ou une fois qu'elle n'est plus éligible, `sync()` passe à la suivante.
- **Deux séances à moins de 65 min d'écart** (Q126-2, corrigé le 27/12/2026 à la demande du porteur, CA4) : parmi les séances dont le rappel est actif, on retient celle dont l'heure prévue, **déjà passée**, est la plus récente ; sinon la prochaine à venir. Exemple 8:00 et 8:30 sans appui : rappel de 8:00 de 8:00 à 8:25, puis bascule à 8:30 sur la séance de 8:30 (une seule notification, même id, une seule sonnerie). Le rappel remplacé est arrêté pour de bon (mémoire « arrêtées ») : il ne revient pas si la 2e est arrêtée, démarrée ou déplacée. L'unique alarme vise la plus proche de deux heures : prochaine relance du rappel affiché ou heure prévue de la séance suivante (RTC). Une séance en cours garde la priorité (point précédent) : à sa fin, le rappel de la séance suivante encore dans sa fenêtre revient sans son, puis ses relances reprennent.

### 3.3 Le rappel suit la séance (point 6 du besoin)
Ces cas sont couverts par l'observateur (option 2.2 A), sans code dans les écrans :
- **Séance déplacée** : `plannedStartAt` change, l'alarme est reprogrammée et l'état de relance est remis à zéro.
- **Séance supprimée**, ou ravito ou horaires effacés : la séance n'est plus éligible, l'alarme et la notification sont retirées.
- **Démarrée avant l'heure** depuis l'appli : le statut passe à `RUNNING`, l'alarme et la notification sont retirées.
- Après `cancelStart` (BUG-155), la séance redevient `PLANNED` : elle redevient éligible si son heure est dans la fenêtre.
- **Import, effacement des données, synchro Intervals.icu** : même mécanisme. `stopAllAndRun` doit **aussi** annuler l'alarme de départ, de la même manière que l'alarme de test (ticket 017).

### 3.4 État de relance, « Relancer », « Annuler », effacement
- L'état est stocké par séance dans `SharedPreferences departure_reminder`, **exclu des sauvegardes** comme `live_session` :
  - `sessionId` ;
  - `plannedStartAt` vu (pour détecter un déplacement) ;
  - `nextAlertAt` ;
  - `stopped`.
- Sans état, la prochaine relance tombe à `plannedStartAt + k × 5 min`. Après un redémarrage dans la fenêtre, `sync()` republie la notification et reprogramme la relance suivante.
- **Relancer** :
  1. la notification est retirée ;
  2. `nextAlertAt = maintenant + 5 min` ;
  3. l'alarme est reprogrammée.

  La relance automatique sans appui continue d'exister : c'est simplement la même alarme, qui n'a pas été repoussée.
- **Annuler** :
  - `stopped = true` pour **cette** séance seulement : la notification et l'alarme sont retirées ;
  - la séance, son ravito et ses horaires restent inchangés ;
  - un déplacement de la séance remet l'état à zéro, ce qui réarme le rappel (à confirmer par le PO, Q3).
- **Glisser la notification** (`setDeleteIntent`) et « Ignorer » sur la montre, qui efface aussi côté téléphone : **proposition**, on ne fait rien de spécial. La relance suivante la republie. Ignorer n'est pas un choix explicite, et un geste involontaire sur la montre ne doit pas couper le rappel. Seul « Annuler » arrête les relances (à confirmer par le PO, Q2).
- **Limite d'arrêt** (PO, ticket 126) : au-delà, la notification est retirée (`setTimeoutAfter` + `sync`) et aucune alarme n'est reposée pour cette séance.

### 3.5 Démarrage du service depuis l'action (écran verrouillé, montre)
- **Depuis le téléphone**, l'appui sur une action est une interaction avec une notification, exemptée d'après la doc officielle : `startForegroundService` est autorisé pendant le traitement du récepteur. `goAsync` + `start` durent quelques centaines de ms.
- **Depuis la montre**, l'exemption n'est **pas documentée** pour un `PendingIntent` envoyé par l'écouteur de Garmin Connect (essai G3). **Si elle est refusée**, voici ce qui se passe, d'après la lecture du code :
  - la séance démarre quand même et les alarmes de prise sont posées ;
  - `startOrUpdate` attrape le refus et publie la notification « Séance en cours » sans service ;
  - la première alarme de prise (exemptée) démarre le service.

  La perte se limite à la protection du processus contre la mise en veille One UI pendant les premières minutes. **Ce n'est pas bloquant.** Le cas « batterie Non restreinte » est lui-même une exemption documentée.
- **Pas de `setAuthenticationRequired(true)`** (voir § 3.1 point 5).

### 3.6 Réglage
- Nouveau champ `UserProfile.departureReminderEnabled = true` (DataStore `ProfilePreferences`), avec un interrupteur dans **Réglages > Rappels & batterie**, à côté des rappels de prise.
- Le champ entre dans le format de sauvegarde (`BackupFormat`). Le défaut `true` s'applique à l'import d'une ancienne sauvegarde. Le changement de format reste rétrocompatible.
- L'observateur lit aussi le profil : désactiver le réglage retire l'alarme et la notification, le réactiver les repose.
- Sans autorisation « Alarmes et rappels », le repli `setWindow` peut retarder le départ de 10 min ou plus. L'écran « Rappels & batterie » l'affiche déjà (« fiabilité réduite »), avec une ligne de plus pour le départ.
- Sans `POST_NOTIFICATIONS`, rien n'est affiché et l'alarme n'est pas posée, pour éviter les réveils inutiles.
- **Demande de `POST_NOTIFICATIONS`** : aujourd'hui, elle n'est faite qu'au premier « Démarrer ». Le rappel de départ tombe **avant** tout démarrage. Il faut donc la demander aussi à l'enregistrement de la première séance prête, ou à l'activation du réglage. **À trancher en maquette, Q5.**

### 3.7 Manifeste
- Ajouter `android.intent.action.TIME_SET` et `android.intent.action.TIMEZONE_CHANGED` au filtre de `BootReceiver`, qui appelle `liveSession.reschedule()` **et** `departure.sync()`. Cela améliore aussi la limite connue des prises en heure murale (§ 19.2 de `docs/tests.md`).
- Aucune nouvelle permission. `PROPERTY_SPECIAL_USE_FGS_SUBTYPE` reste inchangé : le service démarre toujours à la demande de l'utilisateur. La phrase « *started by the user* » reste vraie, et la vidéo de la déclaration Play peut montrer le démarrage par la notification.

## 4. Conséquences
- \+ Un seul chemin de démarrage (`LiveSessionController.start`) : pas de seconde logique, la règle I1 et BUG-065 sont gardés.
- \+ Le rappel suit **tous** les chemins d'écriture sans modifier les écrans.
- \+ Une alarme à la fois : la batterie est négligeable hors fenêtre de relance. Pendant la fenêtre, il y a un réveil toutes les 5 min jusqu'à la limite du PO.
- \+ `TIME_SET` et `TIMEZONE_CHANGED` profitent aussi aux rappels de prise.
- − Le prédicat « prête » est extrait de la couche écran : c'est un petit refactor de l'accueil, couvert par les tests existants du ticket 040.
- − Le comportement sur la montre est incertain : la valeur « démarrer depuis la montre » **dépend de G1**. Il faut prévoir un message honnête dans l'aide RAP-2 CA3 si la montre n'affiche pas les actions.
- − Une relance en Doze profond peut arriver jusqu'à environ 15 min après la précédente (doc `AlarmManager`). L'essai G4 doit dire si c'est acceptable, sinon on bascule sur la variante B pour les seules relances.

## 5. Risques classés
| # | Risque | Gravité | Probabilité | Parade |
|---|---|---|---|---|
| **R1** | **La Forerunner 265S n'affiche pas nos actions**, ou les affiche dans le désordre, en partie seulement, ou sans libellé | **Bloquant pour le point 3** | **Moyenne** (forums : actions tierces variables, parfois retirées) | **Essai G1 en premier.** Si c'est négatif : le porteur décide entre livrer « téléphone seulement » (points 1, 2 et 4 à 7 gardés), ou Connect IQ (RAP-4, V3) |
| **R2** | **L'Edge 1030 n'affiche aucune action** | Fort pour le vélo | **Élevée** (le manuel ne cite que les SMS) | Essai G1 ; aide qui dit clairement « sur le compteur : notification seule » |
| R3 | L'action relayée par la montre ne démarre pas le FGS (exemption non reconnue) | Faible | Moyenne | Dégradation déjà gérée (§ 3.5) ; essai G3 |
| R4 | One UI demande le déverrouillage pour une action sur l'écran verrouillé malgré `setAuthenticationRequired(false)` | Moyen (gants) | Faible à moyenne | Essai G5 ; aucune parade appli (réglage système) ; à documenter dans l'aide |
| R5 | La montre ne revibre pas à la relance (mise à jour de la même notification), ou le « cooldown » atténue le son | Moyen | Moyenne | Essai G2 ; repli `cancel` + `notify` |
| R6 | Relance retardée en Doze profond (jusqu'à environ 15 min) ou appli « en veille prolongée » One UI (alarme posée plusieurs jours avant, appli non ouverte) | Moyen | Moyenne (R4 de l'ADR 003 toujours ouvert) | Variante B pour les relances si G4 échoue ; guide Samsung ; filet à l'ouverture |
| R7 | « Ignorer » involontaire sur la montre (bouton DOWN) efface la notification | Faible | Moyenne | Ne pas traiter l'effacement comme « Annuler » (§ 3.4) |
| R8 | Pas d'autorisation de notifications au moment du premier rappel de départ | Moyen | Élevée pour un nouvel utilisateur | Demande anticipée (§ 3.6, Q5) |
| R9 | Un chemin d'écriture n'émet pas sur l'observateur (écriture hors Room, par exemple les préférences) | Moyen | Faible | Test par chemin (§ 7) ; filet à l'ouverture et au boot |

## 6. Protocole d'essai Garmin (à faire **avant** la maquette)

### 6.1 Prototype de test (à coder par le développeur, debug seulement, jetable)
Un écran ou un bouton dans l'écran de debug existant (`BuildConfig.DEBUG`), « Notification de départ de test », publie **dans 1 min** (alarme exacte, même mécanisme qu'en réel) une notification :
- sur un canal de test « Départ (essai) », importance haute, son et vibration ;
- titre « Départ prévu à HH:MM », texte « Sortie vélo · 2 h 30 » (40 caractères au plus) ;
- trois actions dans l'ordre « Démarrer », « Relancer », « Annuler », chacune avec une icône réelle, `setAuthenticationRequired(false)`, en broadcast vers un récepteur de test ;
- le récepteur de test **ne démarre pas de séance**. Il :
  - journalise l'action et l'heure (`adb logcat -s FuelDeparture`) et l'ajoute au CSV existant ;
  - tente `startForegroundService` d'un service de test `specialUse` qui s'arrête au bout de 10 s, et journalise `FGS_OK` ou `FGS_REFUSED` ;
  - publie une notification « Reçu : Démarrer » relayable (retour visible sur la montre).
- deux variantes de relance, choisies par un interrupteur : **V-upd** (même id, `setOnlyAlertOnce(false)`, texte modifié) et **V-new** (`cancel` puis `notify`) ;
- une option « relance toutes les **1 min** » pour l'essai, au lieu de 5.

Cet écran sera retiré ou masqué en release, comme l'écran de PoC du ticket 002.

### 6.2 Préparation
Reprendre le ticket 002 § 0, point 4 (couplage Garmin Connect) :
- l'appli cochée dans *Garmin Connect > Réglages > Notifications > Notifications d'applis* ;
- l'accès aux notifications accordé à Garmin Connect ;
- Garmin Connect en batterie « Non restreinte » ;
- notifications intelligentes « Pendant l'activité » **et** « Utilisation générale » activées sur la montre et sur l'Edge ;
- pas de mode Ne pas déranger.

L'appli doit avoir notifications et « Alarmes et rappels » accordées, batterie par défaut.

### 6.3 Essais (court : environ 45 min en tout)
| # | Essai | Conditions | À relever |
|---|---|---|---|
| **G1** | **Affichage et ordre des 3 actions** | a) téléphone déverrouillé, notification repliée puis dépliée ; b) **écran verrouillé** ; c) **265S hors activité** ; d) **265S pendant une activité** enregistrée ; e) **Edge 1030 hors activité** ; f) **Edge pendant une activité** | nombre d'actions visibles, **ordre (« Démarrer » en premier ?)**, libellés complets ou tronqués (photo), icône seule ou texte, nombre d'appuis pour atteindre « Démarrer » (START > options…) |
| **G2** | **Relance** | V-upd puis V-new, relance à 1 min, 3 relances chacune, sur le téléphone, la 265S et l'Edge | la montre et l'Edge **revibrent-ils** à chaque relance ? doublons dans la liste des notifications de la montre ? son et vibration du téléphone atténués (cooldown) ? |
| **G3** | **Exécution depuis la montre** | appuyer sur « Démarrer », puis « Relancer », puis « Annuler » **depuis la 265S** (et l'Edge si G1 montre des actions), téléphone verrouillé en poche | ligne de journal reçue (oui/non), **latence**, `FGS_OK` / `FGS_REFUSED`, notification « Reçu » vue sur la montre |
| G4 | Doze | téléphone posé, écran éteint plus de 60 min avant le tir (`adb shell dumpsys deviceidle get deep` = `IDLE` si branché en debug), relance à 5 min, 4 relances | retard réel du départ et de chaque relance |
| G5 | Écran verrouillé, téléphone | appuyer sur chaque action depuis l'écran verrouillé du S25, puis avec des gants | déverrouillage demandé ou non, action exécutée |
| G6 | « Ignorer » | ignorer sur la montre, puis glisser sur le téléphone | la notification disparaît-elle des deux ? la relance suivante revient-elle ? |

**Lecture des résultats** :
- **G1-c/d positif** (265S affiche « Démarrer » en 1 à 2 appuis) **et G3 positif** : le besoin est faisable tel quel. L'ADR passe à « acceptée » et le ticket 126 part en maquette.
- **265S positif, Edge négatif** : on livre ainsi, l'aide le dit, et le porteur valide.
- **265S négatif** : on remonte au porteur, avec deux choix :
  1. téléphone seulement : le rappel de départ garde sa valeur, le démarrage se fait en deux gestes sur le téléphone ;
  2. Connect IQ (RAP-4, V3).
- Ordre non respecté ou libellés tronqués : on adapte les libellés en maquette (courts : « Go », « +5 min », « Stop » à envisager, **au porteur de choisir**).
- **Bonus** : profiter de G1 et G3 pour constater enfin « Pris » et « Sauté » sur la montre (ticket 002 § 2, RAP-2 CA1). Même mécanisme, et cela coûte deux minutes de plus.

## 7. Découpage technique suggéré
Le ticket 126 est **à découper**. L'ordre propose de lever le risque d'abord :

| Lot | Contenu | Dépend de | Taille |
|---|---|---|---|
| **126-a** | Prototype de notification de test (§ 6.1), essais G1 à G6 par le porteur, résultats dans le ticket, mise à jour de cet ADR | — | S (dev) + 45 min porteur |
| 126-b | Maquette (designer-ux) : notification (titres de 40 caractères au plus, libellés des 3 actions, confirmation « Séance démarrée »), interrupteur dans Rappels & batterie, demande anticipée des notifications, aide montre | 126-a | S |
| 126-c | Domaine et données : extraction de `PlannedSessionReadiness` (accueil inchangé), `UserProfile.departureReminderEnabled` + `BackupFormat`, requête Room « séances prévues à venir » pour l'observateur | — (en parallèle de 126-a) | M |
| 126-d | `DepartureReminders` (`sync`, état `departure_reminder`, alarme RTC + relances), canal « Départ », 3 actions dans `NotificationActionReceiver`, observateur dans `FuelApplication`, `TIME_SET` / `TIMEZONE_CHANGED`, ouverture de l'appli, `stopAllAndRun` | 126-b, 126-c | M à L |
| 126-e | Réglage dans Rappels & batterie + demande anticipée `POST_NOTIFICATIONS` + aide RAP-2 mise à jour | 126-b, 126-d | S |
| 126-f | Essai complet sur S25 + 265S + Edge (scénarios du § 6, version réelle), à faire avant la PR de 126-d/e | 126-d, 126-e | porteur |

Fichiers touchés (prévision) :
- `reminders/DepartureReminders.kt` (nouveau) ;
- `ReminderScheduler.kt` (méthode RTC) ;
- `ReminderNotifications.kt` (canal, notification) ;
- `ReminderReceivers.kt` (3 actions, nouveaux filtres de `BootReceiver`) ;
- `AndroidManifest.xml` (filtres) ;
- `FuelApplication` / `AppContainer` (observateur) ;
- `MainActivity` (filet à l'ouverture) ;
- `LiveSessionController.stopAllAndRun` ;
- `feature/home/PlannedSessionStart.kt` et `HomeViewModel.kt` (extraction du prédicat) ;
- `data/.../UserProfile.kt`, `ProfilePreferences.kt`, `BackupFormat.kt`, `SessionDao` (requête) ;
- écran Réglages ;
- `docs/architecture.md` § 8.3 et § 9 (renvoi vers cet ADR).

## 8. Impact sur les tests
- **Unitaires (Robolectric, horloge injectée, comme `LiveSessionControllerTest`)** sur `DepartureReminders.sync`, avec un `ShadowAlarmManager` et des notifications lues :
  - séance prête dans 2 h : une alarme RTC à `plannedStartAt`, aucune notification ;
  - au tir : notification avec **exactement 3 actions dans l'ordre Démarrer, Relancer, Annuler**, icônes non nulles, `authenticationRequired == false`, canal « Départ » ; relance programmée à +5 min ;
  - Relancer : notification retirée, alarme à maintenant + 5 min ;
  - Annuler : plus d'alarme ni de notification **pour cette séance**, séance et prises inchangées en base, la séance suivante est reprogrammée ;
  - limite d'arrêt dépassée : rien ;
  - redémarrage dans la fenêtre : notification republiée, relance suivante posée ;
  - déplacement : alarme déplacée et état remis à zéro ;
  - **un test par chemin d'écriture** (création, modification de l'heure, suppression, effacement du ravito, `recordAsDone`, démarrage depuis l'appli, `cancelStart`, import, effacement des données, désactivation du réglage) : l'observateur retire ou reprogramme. C'est la garantie de l'option 2.2 A ;
  - séance en cours : aucune notification de départ pour une autre séance ;
  - sans `POST_NOTIFICATIONS` : aucune alarme ;
  - sans alarme exacte : repli `setWindow`.
- **Action « Démarrer »** : `start` appelé une fois, échéancier calé sur l'heure de l'appui (prise 1 = appui + intervalle, **pas** `plannedStartAt` + intervalle). Cas `OtherActive`, `NotStartable`, exception (ADR 007). Double appui (téléphone + montre) : un seul démarrage, ce que garantit déjà le `Mutex` de `start`.
- **« Rien ne démarre tout seul »** : sur un scénario complet (tir, 12 relances, redémarrage, changement d'heure), `start` n'est **jamais** appelé sans `ACTION_DEPARTURE_START`.
- **Prédicat extrait** : les tests du ticket 040 (`PlannedSessionStart`) passent inchangés, plus des tests directs du nouveau prédicat (triathlon sans glucides, natation sans prise pendant, horaires obsolètes).
- **Sauvegarde** : ancien fichier sans le champ, défaut `true` ; aller-retour du champ.
- **Instrumenté (émulateur API 36)** : chemin réel `PendingIntent` → récepteur → `start` → FGS. Il comble en partie la lacune § 19.2 « chemin `PendingIntent` → récepteurs non exécuté de bout en bout ». Changement d'heure par `adb shell date` + diffusion `TIME_SET`.
- **Manuel (porteur)** : § 6, à recopier dans `docs/tests.md` par la QA. Écrire « non vérifié sur appareil » dans le ticket si ce n'est pas fait.

## 9. Questions ouvertes
| # | Pour | Question | Proposition |
|---|---|---|---|
| Q1 | Porteur | Si G1 montre que la 265S n'affiche pas les actions, livrer « téléphone seulement » ? | Oui : la valeur du rappel reste, le démarrage depuis la montre passe à Connect IQ (V3) |
| Q2 | PO | « Ignorer » ou glisser la notification (téléphone ou montre) arrête-t-il les relances ? | Non : seul « Annuler » les arrête (geste involontaire fréquent sur la montre) |
| Q3 | PO | Après « Annuler », un déplacement de la séance réarme-t-il le rappel ? | Oui (nouvelle heure = nouveau rappel) |
| Q4 | PO | Éligibilité : un triathlon sans glucides (démarrable sans ravito) et une natation en eau libre ont-ils un rappel de départ ? Le besoin dit « avec un ravito défini » | Triathlon sans glucides : non (pas de ravito). Natation en eau libre prête : oui |
| Q5 | PO + designer | Où demander l'autorisation des notifications pour un athlète qui n'a encore jamais démarré de séance ? | À l'enregistrement des horaires de la première séance prête, avec une phrase d'explication |
| Q6 | PO + designer | Confirmation « Séance démarrée » relayée sur la montre après « Démarrer » ? | Oui, courte, une seule vibration |
| Q7 | PO | Limite d'arrêt des relances (en cours dans le ticket 126) | — (le PO tranche ; l'architecture accepte toute durée) |

## 10. Sources (consultées le 27/12/2026)
- Android, restrictions de démarrage des FGS : https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start
- Android, alarmes : https://developer.android.com/develop/background-work/services/alarms/schedule et https://developer.android.com/reference/android/app/AlarmManager
- Android, diffusions implicites autorisées : https://developer.android.com/develop/background-work/background-tasks/broadcasts/broadcast-exceptions
- Android, `Notification.Action.Builder` (`setAuthenticationRequired`, icônes pour les écouteurs, pas d'activité depuis un récepteur) : https://developer.android.com/reference/android/app/Notification.Action.Builder
- Garmin, manuel Forerunner 265 (Connectivity, p. 79-80) : https://www8.garmin.com/manuals/webhelp/GUID-F41EAFB3-6CC9-42DE-9C6C-9E358DBB0671/EN-US/Forerunner_265_OM_EN-US.pdf
- Garmin, « Viewing Notifications » (actions selon le type de notification et l'OS) : https://www8.garmin.com/manuals/webhelp/legacy/EN-GB/GUID-42E25863-50ED-4009-AC6E-EAE698BD226E.html
- Garmin, Edge 1030 « Bluetooth Connected Features » : https://www8.garmin.com/manuals/webhelp/edge1030/EN-US/GUID-6201FE16-EF74-4550-9C6B-4E207539707D.html
- Forums Garmin (témoignages, non officiels) : https://forums.garmin.com/sports-fitness/sports-fitness/f/forerunner-45-series/169954/smart-notification-quick-actions · https://forums.garmin.com/sports-fitness/running-multisport/f/forerunner-945/162663/smart-notification-actions-are-only-accessible-after-going-into-the-notification · https://forums.garmin.com/sports-fitness/healthandwellness/f/venu-3-series/346619/venu-3---mark-as-read-not-an-option-on-text-messages
- Presse, « notification cooldown » (Android 15 et 16, pas de doc officielle développeur) : https://androidauthority.com/android-16-notification-cooldown-3501276
