# Ticket 017 — Export / import et suppression totale des données

- **Statut** : en revue — corrections de la revue et de la QA faites le 30/11/2026 (BUG-040, BUG-041 corrigés), branche `feature/017-export-import`
- **Taille** : S
- **Dépendances** : 016
- **Réf.** : ADR 002, architecture §5.4 ; ENF-4, ENF-5, R10

## User stories couvertes
HIS-5 (CA1, CA2) ; ENF-4 (suppression en un geste).

## Critères d'acceptation
- [x] HIS-5 CA1 : export d'un fichier JSON unique, versionné, lisible (profil, produits, modèles, historique) via le sélecteur de fichiers système.
- [x] HIS-5 CA2 : import sur un autre appareil/émulateur restituant les mêmes données (test aller-retour = identité).
- [x] Le fichier ne contient aucun secret (clé Intervals.icu exclue — test).
- [x] Fichier invalide ou de version future ⇒ message clair, aucune donnée modifiée.
- [x] ENF-4 : « Supprimer toutes mes données » (double confirmation) vide base, profil et coffre (clé Intervals.icu), annule les alarmes.

## Réalisation (développeur, 29/11/2026)

### Ce qui a été fait
- **Écran Réglages › Mes données** (route `settings/data`), palette validée (`PaletteMaterialTheme`), trois cartes : « Exporter mes données », « Importer une sauvegarde », « Effacer ce téléphone » (bouton « Supprimer toutes mes données », en rouge). Tous les boutons font au moins 48 dp et portent un libellé texte. Pendant une opération, un indicateur s'affiche et les boutons sont désactivés. Le résultat est écrit en toutes lettres dans un encadré (vert si réussi, bordure rouge sinon : la couleur ne fait que doubler le texte).
- **Fichiers via le sélecteur système (SAF)** : `CreateDocument("application/json")` avec un nom proposé `fuel-export-AAAAMMJJ.json`, puis `OpenDocument` (JSON, texte, octets : certains gestionnaires de fichiers ne reconnaissent pas le JSON). Aucune permission de stockage n'est demandée. L'écriture tronque le document (`"wt"`). La lecture est bornée à 20 Mo, et un éventuel BOM UTF-8 est ignoré.
- **Format** (`data/.../backup/BackupFormat.kt`) : un JSON indenté, avec l'en-tête `format: "app.fuel.backup"`, `formatVersion: 1`, `schemaVersion: 6` (version de la base Room, désormais `FuelDatabase.SCHEMA_VERSION`) et `exportedAt`. Il contient :
  - `profile` : sports, FTP, poids, transpiration, intervalle des rappels, unités, rythme de boisson, option « gorgées » ;
  - `products` : **tous** les produits, avec l'icône et l'accent du 032 (écrits par leur nom), y compris les **génériques** (`builtInKey`) et les produits supprimés logiquement, puisque des modèles et des séances les référencent ;
  - `templates` : les modèles, avec leurs lignes ;
  - `sessions` : **toutes** les séances (prévues, terminées, interrompues), avec leurs éléments, leurs instantanés produit, leurs prises et leur ressenti. Les colonnes JSON (entrée moteur, paramètres, étapes du calcul) et les instantanés sont **imbriqués** en JSON lisible, puis réécrits octet pour octet à l'import.

  Les identifiants sont conservés, ce qui garde valides les références entre tables.
- **Jamais exportés** : la clé Intervals.icu (coffre), l'identifiant d'athlète Intervals.icu et l'acceptation de l'avertissement santé (propre à la personne qui utilise le téléphone). L'import ne modifie ni le coffre ni ces deux champs du profil local.
- **Stratégie d'import : remplacement complet après confirmation** (celle de l'architecture §5.4, et la plus sûre). Une fusion devrait deviner quels produits ou quelles séances sont « les mêmes » (aucun identifiant global), dupliquerait tout à chaque réimport et mélangerait deux profils. Le déroulé est le suivant :
  1. le fichier est entièrement lu et vérifié **avant toute écriture** : en-tête, versions, champs, énumérations, identifiants uniques, références (produit d'une ligne de modèle, élément d'une prise dans la même séance), notes de ressenti de 1 à 5, instantanés lisibles ;
  2. un dialogue « Remplacer vos données ? » affiche la date de la sauvegarde et les nombres de produits, modèles et séances ;
  3. la base est remplacée en **une seule transaction Room** (`BackupDao.replaceAll`) : en cas d'erreur, rien ne change. Le profil est mis à jour ensuite.

  Les génériques absents du fichier sont ajoutés de nouveau.
- **Refus clairs, sans rien modifier** : fichier qui n'est pas une sauvegarde ou qui est abîmé ; version future (format **ou** schéma plus récents ; l'en-tête est lu en premier, pour qu'un fichier futur au contenu inconnu soit bien signalé comme futur) ; fichier trop volumineux ; fichier illisible ; séance en cours.
- **Séance en cours** :
  - l'import est **refusé** tant qu'une séance est en cours ou en pause sur le téléphone (`LiveSessionController.runIfIdle`, sous le verrou des rappels) ;
  - une séance `RUNNING`/`PAUSED` **contenue dans le fichier** est importée « Interrompue » (`ABANDONED`), jamais active. Elle est terminée à sa dernière heure connue : début de la pause en cours, sinon fin prévue, jamais l'heure de l'import. Ses prises `PENDING`/`FIRED` passent `MISSED`.
- **Supprimer toutes mes données** (double confirmation : « Supprimer toutes vos données ? » › Continuer, puis « Dernière confirmation » › Tout supprimer). `LiveSessionController.stopAllAndRun` annule les alarmes et les notifications de la séance en cours, arrête le service, efface le marqueur `live_session`, puis, **sous le même verrou**, `DataBackup.wipeAll` vide la base (seuls les génériques sont remis, comme au premier lancement), le coffre et le profil. Les caches mémoire (séances Intervals.icu à venir, pré-calculs) sont aussi vidés. Le profil vide ramène automatiquement l'appli à l'onboarding (`AppGate`). Import et suppression vont jusqu'au bout même si l'écran disparaît (`NonCancellable`).

### Fichiers
- Nouveaux :
  - `data/src/main/kotlin/app/fuel/data/backup/BackupFormat.kt` (format, conversion, vérification, fonctions pures) et `DataBackup.kt` (export, vérification, import, suppression) ;
  - `data/src/main/kotlin/app/fuel/data/db/dao/BackupDao.kt` (lecture complète, remplacement et vidage transactionnels) ;
  - `app/src/main/kotlin/app/fuel/feature/settings/DataSettings.kt` (`DataManagement`, `AppDataManagement`, `DocumentFiles`/`ContentResolverFiles`, `DataSettingsViewModel`) et `DataSettingsScreens.kt` ;
  - `app/src/main/res/values/strings_data.xml`.
- Modifiés :
  - `FuelDatabase.kt` : `backupDao()`, `SCHEMA_VERSION` ; **schéma inchangé**, aucune migration ;
  - `DataModule.kt` (`backup`), `AppContainer.kt` (`dataManagement`), `LiveSessionController.kt` (`stopAllAndRun`, `runIfIdle`), `SettingsScreens.kt` (entrée « Mes données »), `FuelApp.kt` (route) ;
  - `Theme.kt` : `PaletteMaterialTheme`, extrait de `HistoryTheme`.
- **Hors périmètre, signalé** : `feature/history/HistoryScreens.kt`. `HistoryTheme` délègue désormais à `PaletteMaterialTheme`, partagé avec l'écran 017. Le rendu est identique.

### Écarts et points à surveiller
- Le profil est écrit **après** la transaction de la base : si l'écriture du DataStore échouait (très improbable), la base serait importée mais le profil ancien. Un message « L'import n'a pas pu se terminer » s'afficherait alors, et réimporter le même fichier suffit.
- Le fichier choisi n'est pas conservé si le système tue le processus entre la lecture et la confirmation : il faut le rechoisir.
- L'export contient les séances prévues et en cours, pas seulement l'historique terminé : cela donne un aller-retour exact.
- L'export n'est pas chiffré : il contient des données personnelles (poids, ressentis). C'est à rappeler dans la politique de confidentialité (ticket 021).
- Dans les captures, les dialogues apparaissent en haut de l'écran (rendu Robolectric) ; sur l'appareil, ils sont centrés.
- `docs/architecture.md` §5.4 n'est pas modifié : le format réel ajoute `format` et `schemaVersion`, et exclut aussi l'identifiant d'athlète et l'acceptation de l'avertissement. À reporter par l'architecte si besoin.

### Comment tester
- `./gradlew spotlessCheck lint test assembleDebug` est vert le 29/11/2026 : appli 615 tests dont 26 ignorés (les 11 captures 017 en font partie), données 93 dont 1 ignoré, moteur 316, réseau 52.
- Tests ajoutés :
  - `:data` `BackupFormatTest` (logique pure) : encodage puis décodage donnant les mêmes tables, en-tête versionné, JSON lisible et imbriqué, aucun secret ni identifiant d'athlète, version du schéma égale au dernier schéma Room exporté, fichiers invalides (pas du JSON, autre format, champs manquants, énumération inconnue, références cassées, doublons, note hors 1–5, instantané illisible), version future (y compris avec un contenu inconnu), icône ou accent inconnus tolérés, séance en cours ou en pause importée interrompue, colonnes JSON réécrites octet pour octet ;
  - `:data` `DataBackupTest` (Room en mémoire, deux « appareils ») : **aller-retour = identité** (toutes les tables, identifiants compris, et un réexport identique), clé et identifiant absents du fichier et coffre de l'appareil qui importe intact, remplacement et non fusion, import transactionnel (rien ne change sur erreur), génériques remis, suppression totale ;
  - `DataManagementTest` (vrai contrôleur de rappels, alarmes Robolectric) : la suppression annule les alarmes, arrête le service, efface le marqueur, vide base, profil et coffre ; l'import est refusé pendant une séance ; une séance exportée en cours revient interrompue ;
  - `DataSettingsViewModelTest` (`viewModels.track` + `stopAll()` avant `db.close()`) et `DataSettingsScreenTest` (≥ 48 dp, libellés, confirmations, messages).
- Captures : `FUEL_CAPTURES_DIR=docs/captures ./gradlew :app:testDebugUnitTest --tests "*DataSettingsCaptureTest"` produit `docs/captures/017-*.png` (écran clair et sombre, export terminé, confirmation d'import clair et sombre, version future, fichier invalide en sombre, import terminé, suppression 1 et 2 clair et sombre).
- Parcours manuel (appareil ou émulateur) :
  1. Réglages › Mes données › Exporter : choisir un dossier, puis ouvrir le fichier, qui doit être lisible.
  2. Sur un second émulateur (ou après « Supprimer toutes mes données ») : terminer l'onboarding, puis Importer ce fichier › vérifier la confirmation › Remplacer. On doit retrouver l'historique, les produits (icônes) et les modèles. La clé Intervals.icu est à ressaisir.
  3. Modifier `formatVersion` dans le fichier (par ex. 99) puis réimporter : le message « version plus récente » doit s'afficher, sans aucun changement.
  4. Démarrer une séance puis tenter un import : il doit être refusé. Ensuite, « Supprimer toutes mes données » › Continuer › Tout supprimer : la notification « Séance en cours » doit disparaître, aucun rappel ne doit sonner, et l'appli doit revenir à l'onboarding.

## QA (30/11/2026, `feature/017-export-import` c55f6bb)

**Verdict : conforme avec réserves.** Tous les critères d'acceptation passent sur les fichiers produits par l'appli. Deux bugs **mineurs** sont ouverts sur des fichiers modifiés hors de l'appli : BUG-040 (valeurs négatives acceptées) et BUG-041 (BOM UTF-8 non retiré). Aucun bloquant ni majeur.

`./gradlew spotlessCheck lint test assembleDebug` est vert après les ajouts QA. Résultats : appli 629 tests dont 27 ignorés, données 106 dont 2 ignorés, moteur 316, réseau 52. Le 27ᵉ ignoré de l'appli est le test cible de BUG-041, le 2ᵉ des données celui de BUG-040. Détail des cas : `docs/tests.md` § 21.

Tests ajoutés :
- `BackupQaTest` (`:data`, 13 cas, dont 1 `@Ignore`) ;
- `DataSettingsQaTest` (9 cas, dont 1 `@Ignore`) ;
- `DataSettingsScreenQaTest` (5 cas).

| Critère | Vérification | Résultat |
|---|---|---|
| HIS-5 CA1 — fichier JSON unique, versionné, lisible | en-tête `format` / `formatVersion` / `schemaVersion`, JSON indenté, colonnes imbriquées (tests du développeur) ; vrai fichier écrit par `ContentResolverFiles`, tronqué au ré-export (Q-EX12) | passe. Sélecteur système réel non exercé (pas d'émulateur) |
| HIS-5 CA2 — aller-retour = identité | base riche (60 séances de tous statuts, produits modifiés, supprimés, icônes, modèles, prises mixtes, ressentis, séances Intervals.icu, textes exotiques) sur trois « appareils », 2ᵉ export identique au 1ᵉʳ (Q-EX01) ; de bout en bout par le ViewModel (Q-EX12) ; séance en pause revenue interrompue (Q-EX02, Q-EX17) ; version passée du schéma (Q-EX07) ; 5 Mo (Q-EX11) | passe |
| Aucun secret | recherche brute : ni clé, ni fragment de clé, ni identifiant d'athlète (Q-EX03, Q-EX12) ; coffre de l'appareil qui importe intact (test du développeur) | passe |
| Fichier invalide ou futur ⇒ message clair, rien ne change | tronqué en 41 points, mauvais formats, versions futures, identifiants dupliqués, références cassées, NaN et infinis, plus de 20 Mo, fichier absent : base, profil et coffre comparés avant et après (Q-EX04 à Q-EX09, Q-EX13, Q-EX14) ; textes de tous les refus (Q-EX20) | passe, **sauf** : nombres négatifs acceptés (**BUG-040**, mineur) ; fichier valide avec BOM refusé à tort (**BUG-041**, mineur) |
| Import pendant une séance en cours | refusé de bout en bout, séance et alarmes intactes (Q-EX16) | passe |
| ENF-4 — suppression totale, double confirmation | annulation à chaque étape sans effet, puis base vide sauf génériques, profil remis à zéro ⇒ onboarding, coffre vide, alarmes et notification « Prise » retirées, contrôleur sans séance (Q-EX18, `DataManagementTest`) | passe |
| Accessibilité minimale | mode sombre : tous les boutons de l'écran et des dialogues (dont les « Annuler ») ≥ 48 × 48 dp (Q-EX19) ; libellés texte ; captures sombres lisibles | passe |

Non vérifié : aucun essai sur émulateur ni sur appareil (vrai sélecteur système, deux émulateurs, retrait effectif de la notification de premier plan, retour visuel à l'onboarding). Voir `docs/tests.md` § 21.4.

## Corrections après revue et QA (développeur, 30/11/2026)
- **Décision du porteur (30/11/2026)** : l'import fait un **remplacement complet après confirmation**, sans fusion. C'est la stratégie déjà en place, et elle est maintenant reportée dans `docs/architecture.md` §5.4.
- **BUG-041 (mineur)** : la constante du BOM est désormais écrite sous forme d'échappement (`"\uFEFF"`). Le caractère invisible avait disparu du source. Le test QA est réactivé, le test de reproduction retiré, et `ContentResolverFilesTest` est ajouté (BOM retiré, taille bornée, réécriture qui tronque). Corrigé.
- **BUG-040 (mineur)** : `BackupCodec.isPlausible` refuse comme « abîmé » un fichier qui contient :
  - des valeurs négatives : glucides, sodium, volume, caféine, ratio des produits, quantités des modèles et des produits emportés, glucides, eau et sodium des prises, distance, D+, cibles et pauses des séances ;
  - une durée de séance ou de modèle ≤ 0 ;
  - un `plannedOffsetSec` < 0 ;
  - une FTP ou un poids hors des bornes de l'écran Profil (mêmes garde-fous du moteur) ;
  - un générique (`isBuiltIn`) sans `builtInKey` (mineur 5 de la revue).

  Les zéros légitimes restent acceptés (pastille de sel sans glucides, prise d'eau seule). Le test QA est réactivé, le test de reproduction retiré, et un test est ajouté dans `BackupFormatTest`. Corrigé.
- **Mineur 3** : une séance `RUNNING` importée se termine à `départ + durée + pauses terminées`, borné à l'heure de l'export (jamais avant le départ). Une séance en pause se termine toujours au début de sa pause.
- **Mineur 4** : une erreur inattendue pendant la vérification du fichier affiche « fichier abîmé » au lieu de faire planter l'écran.
- **Mineur 6 et remarque QA** : la suppression totale annule aussi l'alarme de test « dans 1 min » (`ReminderScheduler.cancelTest`). Les alarmes de la séance en cours sont annulées même si son plan ne peut pas être reconstruit, à partir de l'union des clés du plan, du dernier état publié et de chaque prise de la séance.
- Vérifications : `spotlessCheck lint test assembleDebug` est vert le 30/11/2026. Appli : 633 tests, dont 26 ignorés (les 11 captures et les 15 ignorés hérités ; il ne reste aucun test 017 ignoré). Données : 107 tests, dont 1 ignoré (hérité). Moteur : 316. Réseau : 52.
