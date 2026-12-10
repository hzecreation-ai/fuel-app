# Ticket 014 — Écran échéancier des prises

- **Statut** : terminé (28/11/2026) — PR #1 approuvée par le tech lead et mergée dans `develop` ; BUG-026 et BUG-027 corrigés ; hypothèses acceptées par le porteur le 03/12/2026
- **Taille** : S
- **Dépendances** : 007, 013
- **Réf.** : architecture §7

## User stories couvertes
RAV-4 (CA1 à CA3).

## Critères d'acceptation
- [x] RAV-4 CA1 : échéancier généré depuis le plan, intervalle réglable (défaut 20 min ; réglage global + par séance).
- [x] RAV-4 CA2 : pas de glucides avant 10 min ni dans les 15 dernières, sauf modification manuelle.
- [x] RAV-4 CA3 : déplacer, supprimer, ajouter une prise ; totaux recalculés.
- [x] Échéancier persisté en `ScheduledIntake` (statut `PENDING`) ; bouton « Démarrer la séance » (inactif, à brancher au ticket 015).

## Réalisation (developpeur, 28/11/2026)

### Ce qui a été fait
**Points d'entrée.**
- Composer le ravito : quand le plan est enregistré et inchangé, le bouton du bas devient « Horaires des prises ». Même principe que le bouton du Résultat au ticket 013.
- Accueil : une séance prévue qui a un plan affiche un second bouton « Horaires des prises ».
- Route `home/schedule/{sessionId}`.

**Écran « Horaires des prises »** (`feature/fueling/ScheduleScreens.kt`, `ScheduleViewModel.kt`, `ScheduleModel.kt`) :
- **Source** : le plan **enregistré** de la séance (`FuelingPlanOps.fromSession`) et les paramètres moteur figés dans la séance (`paramsJson`, section `schedule`).
- **Intervalle (CA1)** :
  - valeur par défaut = réglage global du profil (`UserProfile.reminderIntervalMin`, 20 min) ;
  - modifiable pour la séance, puis « Recalculer les horaires » ;
  - « Utiliser N min pour mes prochaines séances » enregistre la valeur comme réglage global ;
  - un intervalle hors bornes (5 à 120 min) affiche l'erreur traduite du moteur.
- **Liste chronologique** : pour chaque prise, l'heure relative (« 0:20 ») et l'heure réelle selon le départ prévu (« 11:05 »), le libellé du moteur (≤ 40 caractères) et les glucides / l'eau / le sodium.
- **Fenêtres sans glucides (CA2)** : les règles sont appliquées par le moteur. Une prise déplacée à la main dans une fenêtre interdite est acceptée. Elle est alors signalée deux fois :
  - sur sa ligne : « Glucides dans les premières ou dernières minutes : modification manuelle » ;
  - dans « À savoir », par l'avertissement `INTAKE_IN_NO_CARB_WINDOW` traduit.
- **Éditions (CA3)** : chaque prise a « Déplacer » (dialogue, saisie « 1:20 », « 1h20 » ou « 80 ») et « Supprimer ». « Ajouter une prise » ouvre un dialogue : produit du plan, quantité (0,5 = ½ bidon) et heure.
  - Les erreurs du moteur s'affichent traduites dans le dialogue : `INTAKE_TIME_OUT_OF_RANGE`, `TOO_MANY_INTAKES`, `ITEM_ID_CONFLICT`, etc.
  - Le total des prises est recalculé à chaque édition. S'il diffère du plan, l'écart est signalé : « Les prises n'apportent pas tout le plan. Plan : … ».
- **Non placés** : avertissement `ITEMS_NOT_SCHEDULED` traduit, suivi de « Non placés : <libellé> ».
- **Enregistrement** : `replacePlan(sessionId, plan inchangé, prises)`, avec **une ligne `ScheduledIntakeEntity` par prise** :
  - statut `PENDING` ;
  - `plannedOffsetSec = atMinutes × 60` ;
  - le libellé, les totaux et le type (`EAT` / `DRINK` / `BOTH`) ;
  - `sessionItemId` = produit principal de la prise (le plus de glucides, puis d'eau, puis de sodium).

  Une fois l'enregistrement fait, le bouton devient « Démarrer la séance ». Il reste **inactif** tant que le ticket 015 ne fournit pas `onStart`, et l'écran affiche « Le mode Séance en cours n'est pas encore disponible ».
- **Rechargement** : à la réouverture, les prises `PENDING` enregistrées sont relues, sans être recalculées. Les modifications manuelles sont donc conservées. L'intervalle n'est pas stocké : il est déduit de l'écart le plus fréquent entre deux prises successives, et à défaut c'est le réglage global qui sert.
- **Rotation et mort du processus** :
  - l'échéancier en cours (copie sérialisable `StoredSchedule`), l'intervalle saisi et l'indicateur « modifié » sont dans le `SavedStateHandle` ;
  - les dialogues utilisent `rememberSaveable` ;
  - quitter avec des horaires non enregistrés demande confirmation.
- **Séance non `PLANNED`** (démarrée, terminée) : l'écran est en lecture seule et l'enregistrement impossible. Cela évite le doublement des quantités signalé par la note M8 du 013 (`replacePlan` + `fromSession`). Test : deux enregistrements successifs laissent le plan à 4 gels et 2 bidons.
- **Accessibilité** :
  - TalkBack lit chaque prise d'un seul tenant (« Prise 1 à 0:20 de la séance, 11:05 : … ») ;
  - les boutons sont libellés (« Supprimer la prise de 0:20, Gel 25 g ») et font au moins 48 dp ;
  - les titres de section sont déclarés comme titres ;
  - le choix du produit est un groupe de boutons radio ;
  - les états sont écrits en toutes lettres, pas seulement signalés par la couleur.
- Snackbar via `rememberCoroutineScope` (schéma BUG-023). Les textes sont dans `res/values/strings_schedule.xml`.

### Hypothèses D1 (à valider par le porteur)

> **Acceptées par le porteur le 03/12/2026.** Points 2 et 3 réglés depuis (intervalle enregistré dans `intakeIntervalMin`, message « Les horaires seront à refaire »), comme les API manquantes (`IntakeScheduler.rebuild`). Points 1, 4, 5 et 6 : comportement actuel, accepté tel quel.
1. **Une ligne `ScheduledIntake` par prise**, pas par produit. Une prise donne un rappel, avec un libellé et des totaux, ce qui convient au ticket 015. Le détail des portions n'est pas stocké. Conséquence : une prise rechargée est vue par le moteur comme un seul élément `r<n>` (totaux, libellé enregistré). Si elle est ensuite fusionnée avec une autre prise par un déplacement, son libellé peut contenir la quantité en double (« Boisson 100 mL 100 mL »). « Recalculer » repart du plan.
2. **Intervalle par séance non persisté** : aucune colonne ne le stocke. Il est retrouvé à partir des prises enregistrées. Si le porteur veut l'enregistrer : ajouter `SessionEntity.intakeIntervalMin` (migration Room, ticket data).
3. **Réenregistrer le plan** dans « Composer le ravito » efface les horaires (`replacePlan(…, intakes = [])` du ticket 013). Il faut alors recalculer les horaires, ce qui est cohérent puisque le plan a changé. Rien ne le signale encore à l'utilisateur. Une proposition : un message « Les horaires seront à refaire ».
4. **Ajouter une prise** ne propose que les produits du plan. Un produit de la bibliothèque absent du plan passe d'abord par la composition.
5. **Écart avec le plan** (prises supprimées, non placées) : il est signalé mais pas bloquant. Des horaires plus légers que le plan peuvent être enregistrés.
6. L'heure réelle est calculée à partir du départ **prévu** (fuseau du téléphone). Au ticket 015, le départ réel la remplacera.

### API manquantes (aucune modification de `engine/`)
- `IntakeScheduler` n'a pas de fonction « reconstruire depuis des prises » (le `build` est privé). Pour recalculer les avertissements d'un échéancier relu, l'appli « déplace » la première prise à sa propre heure. Une fonction publique `IntakeScheduler.rebuild(schedule)` (ou `check`) serait plus propre.
- `IntakeSchedule` n'est pas `@Serializable`. Une copie (`StoredSchedule`) est maintenue dans l'appli.

### Tests
- `ScheduleModelTest` (6, JVM) :
  - formats d'heure, relative et réelle ;
  - saisie « 1:20 », « 1h20 », « 80 », et les refus ;
  - aller-retour `StoredSchedule` ;
  - prises à enregistrer : secondes, `PENDING`, libellé ≤ 40, type, produit principal ;
  - relecture depuis la séance, avec les libellés rétablis ;
  - intervalle retrouvé, y compris avec une prise déplacée à la main.
- `ScheduleViewModelTest` (8, Room en mémoire) :
  - prises toutes les 20 min par défaut, totaux égaux au plan ;
  - intervalle de la séance, hors bornes ou illisible ; réglage global enregistré et repris par la séance suivante ;
  - déplacer, supprimer, ajouter, avec avertissement fenêtre et erreur hors séance ;
  - enregistrement `PENDING` puis réouverture identique ;
  - pas de doublement du plan ;
  - mort du processus ;
  - `ITEMS_NOT_SCHEDULED` sur une séance de 25 min ;
  - séance démarrée en lecture seule, séance inconnue.
- `ScheduleScreenTest` (3, Compose) :
  - prise lue d'un tenant, suppression, dialogue Déplacer, avertissement affiché, enregistrement ;
  - « Démarrer la séance » inactif ;
  - bouton « Horaires des prises » de la composition.

### Résultats réels (28/11/2026)
- `spotlessCheck` : OK.
- `:app:lintDebug` : 0 erreur, 3 avertissements connus (`OldTargetApi`, `GradleDependency`, `PluralsCandidate` dans `strings_reminders.xml`).
- `:app:testDebugUnitTest` : 245 tests, 0 échec, 2 ignorés.
- `:data:testDebugUnitTest` : 44 tests, 0 échec, 1 ignoré (Windows).
- `:app:assembleDebug` : OK.

### Vérifié sur `Medium_Phone_API_36.1` (émulateur 5590, arrêté ensuite)
1. Séance vélo de 2 h 30 au tempo, départ demain à 10:45. « Proposer un plan » donne 120 g. « Enregistrer le plan », puis « Horaires des prises » :
   - prises toutes les 20 min, avec l'heure réelle (0:20 · 11:05) ;
   - libellés « Boisson v1 100 mL + Barre 40 g » ;
   - capture `014-horaires-generes.png`.
2. Prise 1 déplacée à 0:05, puis prise 0:40 supprimée :
   - avertissement traduit, et mention sur la ligne ;
   - total de 73 g contre 120 g pour le plan, écart signalé ;
   - confirmation demandée au retour ;
   - capture `014-horaires-modifies-avertissement.png`.
3. « Enregistrer les horaires », puis retour : pas de confirmation. L'accueil affiche « Horaires des prises ». À la réouverture :
   - prises identiques (0:05, 1:00, 1:20…), intervalle retrouvé à 20 min ;
   - « Démarrer la séance » est inactif, avec sa mention ;
   - capture `014-horaires-enregistres-demarrer.png`.

Non fait : TalkBack réel (ticket 020) ; rotation à la main (couverte par le `SavedStateHandle` testé et `rememberSaveable`).

### Comment tester
```sh
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :app:assembleDebug
```
À la main :
1. Accueil, « Nouvelle séance », Calculer, « Enregistrer la séance », « Composer le ravito », puis composer et « Enregistrer le plan ».
2. « Horaires des prises » : changer l'intervalle (30), « Recalculer ».
3. Déplacer une prise à 0:05 : l'avertissement apparaît. Supprimer une prise : l'écart avec le plan est signalé. Ajouter une prise.
4. « Enregistrer les horaires », quitter, rouvrir depuis l'accueil : les horaires reviennent à l'identique.
5. Base : `scheduled_intake` contient une ligne `PENDING` par prise, avec `plannedOffsetSec`.

### Fichiers
- Nouveaux :
  - `app/src/main/kotlin/app/fuel/feature/fueling/ScheduleModel.kt`, `ScheduleViewModel.kt`, `ScheduleScreens.kt` ;
  - `app/src/main/res/values/strings_schedule.xml` ;
  - tests `app/src/test/kotlin/app/fuel/feature/fueling/ScheduleModelTest.kt`, `ScheduleViewModelTest.kt`, `ScheduleScreenTest.kt` ;
  - `docs/captures/014-*.png` (3).
- Modifiés, de façon ciblée :
  - `feature/fueling/FuelingScreens.kt` : paramètre `onSchedule` et bouton « Horaires des prises » ;
  - `feature/home/HomeScreen.kt` : `onSchedule` et bouton sur une séance avec plan ;
  - `ui/FuelApp.kt` : route `home/schedule/{id}`.

### Pour le ticket 015
- Lire les prises : `SessionRepository.getDetails(id).orderedIntakes()`, statut `PENDING`, `plannedOffsetSec`. Une ligne correspond à une prise et à un rappel, et `label` fait au plus 40 caractères.
- Brancher « Démarrer la séance » en passant `onStart` à `ScheduleRoute` dans `FuelApp.kt`.

## Revue + QA (28/11/2026)

Branche `feature/014-horaires-revue`, depuis `develop` (40e8bf5). Code de production non modifié.

### Revue (relecteur)
**Bloquant** : aucun.

**Important**
1. `ScheduleViewModel.kt:236-250`, `ScheduleScreens.kt:277-282` : « Utiliser N min pour mes prochaines séances »
   enregistre n'importe quelle valeur (0, 200, 999) comme réglage global ; les séances suivantes s'ouvrent sans
   horaires. Borner à 5–120 min (paramètres du moteur) et ne pas afficher le bouton hors bornes. → **BUG-026**.
2. `ScheduleModel.kt:254-266` (`inferInterval`) : une prise **ajoutée** à la main fausse l'intervalle retrouvé
   (20 → 10 min sur le parcours émulateur). → **BUG-027** ; piste durable : hypothèse 2 (`intakeIntervalMin`).
3. `FuelingViewModel.kt:374` (hypothèse 3) : réenregistrer le plan efface sans prévenir des horaires enregistrés,
   modifications manuelles comprises. Proposer une confirmation quand la séance a des prises `PENDING`
   (« Les horaires enregistrés seront à refaire »).

**Mineur**
4. `ScheduleViewModel.kt:226-231` : « Recalculer » avec un intervalle hors bornes met l'échéancier à `null` : les
   modifications non enregistrées sont perdues, et la confirmation de sortie disparaît (`unsaved` exige
   `schedule != null`). Garder l'échéancier en cours et afficher seulement l'erreur.
5. `ScheduleScreens.kt:334-347`, `strings_schedule.xml:26` : « Les prises n'apportent pas tout le plan » s'affiche aussi
   quand les prises **dépassent** le plan (82 g contre 65 g après un ajout). Deux messages (en moins / en plus).
6. `ScheduleScreens.kt:339-344` (via `SessionFormat.number`, arrondi `HALF_EVEN`) : sodium du plan 350,5 mg affiché
   « 350 mg » alors que la composition affiche 351 mg et le total des prises initial « 351 mg ». Arrondir en `HALF_UP`.
7. Contournement moteur `ScheduleViewModel.kt:159-162` (déplacer la 1re prise à son heure) : correct, le calcul est
   déterministe ; mais `ITEMS_NOT_SCHEDULED` est perdu à la relecture (`ScheduleModel.kt:216`, `unplaced` vide), seul
   l'écart de totaux reste. Une fonction publique `IntakeScheduler.rebuild(schedule)` (ticket moteur) est à prévoir.
   `IntakeSchedule` non sérialisable : la copie `StoredSchedule` est complète (aller-retour testé).
8. Hypothèse 1 : prises relues fusionnées → libellé possiblement doublé (« … 100 mL 100 mL ») ; connu, accepté pour le
   MVP. Totaux et type (`BOTH`) corrects (test QA).

**Vérifié sans remarque** : heures relative/réelle (`relative`, `clock`, fuseau du téléphone) ; fenêtres sans glucides
alignées sur le moteur (bornes 10 min et fin − 15 min incluses, test QA) ; move/remove/add et totaux ; `replacePlan`
atomique (`@Transaction`), une ligne `PENDING` par prise, `plannedOffsetSec = atMinutes × 60`, libellé ≤ 40 (RAP-2
CA2) ; pas de doublement du plan (deux tests) ; lecture seule hors `PLANNED` ; `SavedStateHandle` + `rememberSaveable` ;
accessibilité (prise lue d'un tenant, boutons libellés ≥ 48 dp, titres, groupe radio, états écrits).

**Pour le ticket 015** : une ligne = une prise = un rappel (`orderedIntakes()`, `PENDING`, `plannedOffsetSec`,
`label`) convient à RAP-1 CA1/CA4 ; le réalisé se calcule sur `carbsG`/`waterMl`/`sodiumMg` de la ligne (HIS-1 CA2),
**pas** via `sessionItemId` (produit principal seulement). Si 015 permet d'éditer en cours de séance, `replacePlan`
avec le plan complet redoublerait les éléments référencés par les prises déjà traitées (note M8 du 013) : passer
uniquement le reste à prendre.

### QA
**Vérifications** (un passage, `JAVA_HOME` = jbr d'Android Studio) :
`spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :app:assembleDebug` → BUILD SUCCESSFUL ;
lint 0 erreur (3 avertissements connus) ; app 245 tests, 0 échec, 2 ignorés ; data 44 tests, 0 échec, 1 ignoré.
Avec les tests QA ajoutés (même commande, verte) : app 252 tests, 0 échec, 4 ignorés ; data inchangé.

**Tests ajoutés** : `app/src/test/kotlin/app/fuel/feature/fueling/ScheduleQaTest.kt` (7 : 5 passent, 2 `@Ignore`
documentant BUG-026 et BUG-027, vérifiés en échec sans l'annotation).

**Émulateur** `Medium_Phone_API_36.1` (port 5580, arrêté ensuite) : séance vélo 2 h → « Proposer un plan » (65 g,
600 mL) → « Enregistrer le plan » → « Horaires des prises » (5 prises toutes les 20 min, 0:20 · 15:20) → prise 1 à 0:05
(avertissement « À savoir » + mention sur la ligne) → suppression de 0:40 (écart signalé) → ajout d'un gel à « 1h30 » →
rotation paysage/portrait (modifications conservées) → « Enregistrer les horaires » (« Démarrer la séance » inactif +
mention) → retour sans confirmation → arrêt forcé de l'appli → réouverture depuis l'accueil : prises identiques
(0:05, 1:00, 1:20, 1:30, 1:40) mais intervalle 10 min (BUG-027). Captures locales `docs/captures/qa-014-*.png`.
Non vérifié : contenu SQL de `scheduled_intake` sur l'appareil (pas de `sqlite3` sur l'image ; couvert par les tests
Room) ; TalkBack réel (ticket 020).

**Critères d'acceptation**
- [x] RAV-4 CA1 — généré depuis le plan, intervalle réglable par séance et global (réserves BUG-026, BUG-027).
- [x] RAV-4 CA2 — aucune prise de glucides avant 10 min ni après fin − 15 min ; modification manuelle acceptée et signalée.
- [x] RAV-4 CA3 — déplacer, supprimer, ajouter ; totaux recalculés (réserve : message d'écart, remarque 5).
- [x] Persistance `ScheduledIntake` `PENDING`, rechargée à l'identique ; « Démarrer la séance » inactif.

**Bugs** : BUG-026 (moyenne), BUG-027 (mineure).

## Corrections après revue et QA (developpeur, 28/11/2026)

| Point | Correction |
|---|---|
| **BUG-026** (remarque 1) | Intervalle borné à 5–120 min : « Utiliser N min pour mes prochaines séances » masqué hors bornes et refusé par `saveIntervalAsDefault()` (erreur `INTERVAL_OUT_OF_RANGE`). `ProfileRepository.normalized()` ramène une valeur hors bornes à 20 min, à l'écriture et à la lecture. |
| **BUG-027** (remarque 2) | Hypothèse 2 levée : l'intervalle de la séance est **stocké** (`SessionEntity.intakeIntervalMin`, nullable). Base **v3**, migration automatique 2 → 3, schéma exporté `data/schemas/app.fuel.data.db.FuelDatabase/3.json`, test `SchemaTest`. Écrit par `SessionRepository.replaceSchedule` (même transaction que les prises). `inferInterval` ne sert plus qu'en repli pour les séances d'avant la v3 : plus grand intervalle qui divise la majorité des prises. |
| **Remarque 3** (hypothèse 3) | Dans « Composer le ravito », enregistrer le plan d'une séance qui a des prises `PENDING` demande confirmation : « Avec le nouveau plan, les horaires seront recalculés : vos ajustements seront perdus. » (après la confirmation des dépassements, s'il y en a). |
| **Remarque 4** | « Recalculer » refusé (intervalle hors bornes) : l'échéancier en cours et ses modifications sont gardés ; seule l'erreur s'affiche. |
| **Remarque 5** | Deux messages d'écart : « Les prises apportent moins que le plan. » / « … plus que le plan. » (les deux si besoin), suivis des totaux du plan. |
| **Remarque 6** | `SessionFormat.number` arrondit au demi supérieur (`HALF_UP`) : 350,5 mg s'affiche « 351 mg » partout (cohérent avec `gaugeDecimals`). Tous les tests `app` restent verts (session, composition, produits, réglages). |
| **Remarque 7** | Note « API moteur : `IntakeScheduler.rebuild` souhaitable » dans le ticket 015 ; `engine/` non modifié. |
| **Pour le 015** | Notes ajoutées : réalisé sur les totaux de chaque ligne ; `replacePlan` avec le seul reste à prendre si les horaires sont modifiés en cours de séance ; branchement de `onStart`. |

Hypothèses mises à jour : l'hypothèse 2 est remplacée par le stockage de l'intervalle ; l'hypothèse 3 est conservée
(le plan réenregistré efface les horaires) mais confirmée par l'utilisateur.

Tests ajoutés ou modifiés :
- `ScheduleQaTest` : `@Ignore` retirés, les 2 tests passent.
- `ScheduleViewModelTest` : 3 nouveaux tests (intervalle stocké après des modifications, refus hors bornes, écart en moins et en plus) ; test d'intervalle adapté (échéancier gardé si l'intervalle est refusé).
- `ScheduleScreenTest` : confirmation du réenregistrement du plan.
- `ScheduleModelTest` : nouvelle inférence.
- `SchemaTest` : migration v2 → v3.
- `ProfileRepositoryTest` : bornes de l'intervalle.

## PR #1 (tech lead, 28/11/2026)
- **Décision** : approuvée ; merge `--no-ff` de `feature/014-horaires-revue` dans `develop`, branche supprimée.
- **Forme** : un ticket, branche à jour avec `develop`, commits `type(014): …` conformes, aucun secret, aucune mention d'assistant IA, fichiers dans le périmètre (`feature/fueling`, `SessionFormat`, `data/` pour `intakeIntervalMin` et le schéma `3.json`, docs).
- **Fond** : critères cochés ; revue et QA traitées (BUG-026, BUG-027, remarques 3 à 7). Migration Room 2 → 3 automatique (colonne nullable, `SchemaTest`) ; `replaceSchedule` écrit prises et intervalle dans une même transaction ; bornes 5–120 min alignées sur le moteur (écran, `saveIntervalAsDefault`, `ProfileRepository.normalized`) ; arrondi `HALF_UP` dans `SessionFormat.number`.
- **Vérifications** (JBR d'Android Studio) : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :app:assembleDebug` vert — app 256 tests, data 46 tests, 0 échec ; lint 0 erreur ; APK debug produit.
- **CI GitHub** : aucune exécution sur le dépôt (aucun check rapporté) — problème d'infrastructure (Actions non déclenchées), non bloquant au vu des vérifications locales ; à faire activer par le porteur.
