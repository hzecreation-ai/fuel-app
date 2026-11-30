# Ticket 040 — Accueil : lancer une séance prévue depuis sa carte (icône « lecture »)

- **Statut** : en revue — demande du porteur (30/11/2026), développé le 30/11/2026 (branche `feature/040-lancer-seance-depuis-accueil`)
- **Taille** : S
- **Dépendances** : 015 (séance en cours, `LiveSessionController.start`), 031 (cartes « Séances prévues »), 014 (horaires des prises)

## Besoin (porteur)
Sur l'accueil, la carte d'une **séance prévue dont le plan de ravito est défini** doit permettre de **lancer la séance directement**, grâce à une **icône « lecture » (▶) en haut à droite de la carte**.

## Critères d'acceptation
- [x] CA1 : icône ▶ en haut à droite de la carte, cible ≥ 48 dp, libellé « Démarrer la séance », uniquement sur une séance prévue avec un plan défini. Le logo d'origine Intervals.icu, aujourd'hui à cet endroit, est déplacé à côté du titre ou dans la ligne d'information, sans être supprimé.
- [x] CA2 : un appui démarre la séance, comme « Démarrer la séance » depuis les horaires (015) : autorisation des notifications sur Android 13+, rappels programmés, ouverture de l'écran Séance en cours.
- [x] CA3 : si les horaires des prises ne sont pas encore enregistrés, ils sont générés automatiquement avec l'intervalle par défaut avant le démarrage, comme le ferait l'écran Horaires. Sinon, ce sont les horaires enregistrés qui servent.
- [x] CA4 : si une autre séance est déjà en cours, pas de second démarrage : message clair avec un accès à la séance en cours.
- [x] CA5 : pas d'icône ▶ sur une séance sans plan (l'invitation « Composer le ravito » reste), ni sur une séance passée, ni sur une séance déjà en cours.
- [x] CA6 : tests (icône visible ou masquée selon le cas, démarrage avec et sans horaires enregistrés, séance déjà en cours) ; captures `docs/captures/040-*.png`.

## Réalisation (développeur, 30/11/2026)

### Ce qui a été fait
- **CA1, CA5** (`feature/home/HomeScreen.kt`, `PlannedSessionStart.kt`) : bouton plein vert sapin ▶ (`ic_play`, 48 × 48 dp) en haut à droite de la carte, libellé « Démarrer la séance : <résumé de la séance> » (`strings_home_start.xml`), affiché seulement si `PlannedSessionStart.canStart` : plan défini, statut `PLANNED` (donc ni en cours, ni en pause, ni terminée), séance d'aujourd'hui ou plus tard. Le logo Intervals.icu passe dans la ligne d'information, devant le nom de la séance Intervals.icu (20 dp), sur toutes les cartes Intervals. Carte sans plan : inchangée (« Composer le ravito »). Aucune modification des vignettes Intervals.icu (ticket 036).
- **CA2** (`ui/FuelApp.kt`) : l'appui passe par `rememberStartSession`, le chemin de « Démarrer la séance » des horaires (autorisation des notifications sur Android 13+, `LiveSessionController.start`, ouverture de l'écran Séance en cours) ; seul le démarrage proprement dit est injecté (`startLive`, par défaut `liveSession::start` : écran Horaires inchangé).
- **CA3** (`feature/fueling/DefaultSchedule.kt`) : les règles de l'échéancier par défaut de `ScheduleViewModel` (paramètres figés, intervalle de la séance sinon du profil, rythme d'hydratation, calcul sans les boissons, piste hydratation, « horaires déjà enregistrés ») sont sorties dans `DefaultSchedule`, que le ViewModel utilise désormais (comportement inchangé). `DefaultScheduleWriter.ensureSaved` s'en sert pour enregistrer l'échéancier par défaut (`replaceSchedule`, comme « Enregistrer » de l'écran Horaires) quand la séance n'a pas d'horaires ; des horaires enregistrés sont gardés tels quels.
- **CA4** (`PlannedSessionStarter`) : une autre séance en cours ou en pause ⇒ rien n'est écrit ni démarré ; message existant « Une autre séance est déjà en cours. » puis ouverture de la séance en cours (même comportement que depuis les horaires). Second appui sur la séance déjà démarrée : elle est rouverte.

### Comment tester
- `./gradlew :app:testDebugUnitTest --tests "*PlannedSessionStartTest"` (JVM : plan, statuts, jour passé / aujourd'hui / plus tard).
- `--tests "*HomeStartButtonTest"` (Compose : ▶ par carte, 48 dp, appui → bon id ; absent sans plan avec « Composer le ravito » présent ; absent sur une séance d'un jour passé ou en cours ; origine Intervals.icu toujours affichée et lue).
- `--tests "*PlannedSessionStarterTest"` (Room en mémoire, vrai `LiveSessionController`, règle BUG-036) : sans horaires ⇒ prises enregistrées **identiques** à celles de l'écran Horaires ouvert puis enregistré, séance `RUNNING` ; horaires enregistrés gardés (mêmes prises) ; autre séance en cours ⇒ `OtherActive`, rien d'écrit ; séance sans plan ⇒ non démarrée.
- Non-régression : `*ScheduleViewModelTest`, `*ScheduleQaTest`, tests de l'accueil.
- Captures : `FUEL_CAPTURES_DIR=docs/captures ./gradlew :app:testDebugUnitTest --tests "*HomeStartCaptureTest"` ⇒ `docs/captures/040-accueil-lecture-clair.png`, `040-accueil-lecture-sombre.png`, `040-accueil-lecture-360dp.png`.
- Sur appareil : séance prévue avec plan, sans horaires ⇒ ▶ ⇒ autorisation (Android 13+), écran Séance en cours avec les prises toutes les 20 min (réglage du profil).
- `spotlessCheck lint test assembleDebug` : **BUILD SUCCESSFUL** (app 704 tests dont 33 ignorés, data 111, network 70, engine ; 0 échec).

### Points à valider
- « Séance passée » interprétée comme une séance d'un **jour antérieur** : une séance du jour dont l'heure est dépassée garde ▶ (départ en retard). L'accueil ne liste de toute façon que les séances depuis le début de la journée.
- Libellé lu : « Démarrer la séance : <séance> » (comme « Horaires des prises : <séance> »), pour distinguer les cartes.
- Échéancier refusé par le moteur (cas rare, ex. trop de prises) : message existant « Cette séance ne peut pas être démarrée. » ; l'écran Horaires en donne la raison.
- Sur les cartes à titre long, le titre passe sur deux lignes à côté de ▶ (pas d'ellipse).

## Revue et QA (30/11/2026, une seule passe)

Sur `feature/040-lancer-seance-depuis-accueil` (15f4ec8). Détail des cas : `docs/tests.md`, section 27.

**Verdict : favorable sous réserve de BUG-052 (mineur).** `./gradlew spotlessCheck lint test assembleDebug` : BUILD SUCCESSFUL, avant et après l'ajout des tests QA (`PlannedSessionStarterQaTest` 6 cas dont 1 `@Ignore("BUG-052")`, `HomeStartFlowQaTest` 2 cas de bout en bout, stables sur 3 exécutions).

### Critères d'acceptation
- CA1 : vérifié (▶ 48 × 48 dp, libellé « Démarrer la séance : <séance> », logo Intervals.icu 20 dp dans la ligne d'information ; captures `040-accueil-lecture-{clair,sombre,360dp}` régénérées et relues : rien ne déborde, contraste vert sapin / blanc). Captures non versionnées (`captures/` ignoré) : à fournir au porteur.
- CA2 : vérifié de bout en bout (`MainScaffold`) : autorisation demandée sur Android 13+, **refus ⇒ séance démarrée quand même**, écran Séance en cours ouvert, prises enregistrées.
- CA3 : vérifié, y compris plan **modifié après** des horaires enregistrés (prises effacées par le Ravito ⇒ échéancier par défaut recalculé, identique à l'écran Horaires) et plan fait seulement de boissons (rythme enregistré).
- CA4 : vérifié (tests du développeur) ; même séance déjà démarrée ⇒ rouverte.
- CA5 : vérifié ; séance du jour à l'heure dépassée ⇒ ▶ gardé et démarrage (choix du développeur, à confirmer par le porteur) ; après démarrage puis retour à l'accueil : ▶ disparu, carte « Séance en cours » en tête (ViewModel et bout en bout).
- CA6 : vérifié.

### Revue de code
- Extraction `DefaultSchedule` : équivalence ligne à ligne avec l'ancien code de `ScheduleViewModel` (paramètres, intervalle séance/profil, rythme, `hasSaved`, calcul sans boissons, piste hydratation) ; `*ScheduleViewModelTest` et `*ScheduleQaTest` verts. Aucune régression de l'écran Horaires.
- `ensureSaved` : `replaceSchedule` est transactionnel, mais la lecture, le calcul et l'écriture ne le sont pas ensemble et le statut n'est pas revérifié à l'écriture ⇒ **BUG-052** (double appui rapide : prises de la séance en cours réécrites, rappels perdus ; ou toast « ne peut pas être démarrée »). Course avec l'écran Horaires ouvert : impossible en pratique (l'accueil est caché tant que l'écran Horaires est affiché, son ViewModel est détruit en le quittant).
- Chemin de démarrage partagé : `rememberStartSession` réutilisé, seul `startLive` injecté ; défaut `liveSession::start` ⇒ écran Horaires inchangé.
- Remarques (non bloquantes) :
  1. `HomeStartButtonTest` › `no play icon on a session from a past day or already running` : la séance en cours y est aussi d'un jour passé ; le cas « en cours aujourd'hui » n'est couvert que par `PlannedSessionStartTest` (JVM). Par ailleurs l'accueil n'affiche pas les séances non `PLANNED`, la garde est donc défensive.
  2. Carte « Horaires à recalculer » (ticket 023) : ▶ recalcule silencieusement les horaires par défaut avec l'intervalle enregistré ; cohérent avec CA3, à signaler au porteur.
  3. Capture 411 dp : « 1 h / 15 » coupé en fin de titre à côté de ▶ (déjà signalé par le développeur) ; une espace insécable dans la durée l'éviterait.
- Aucune mention d'IA dans le code, les commits ni la PR.

### Non vérifié
- Essai sur appareil (S25) : vraie boîte d'autorisation, notifications réelles, rendu du bouton en plein soleil.

## Corrections après revue et QA (développeur, 30/11/2026)
- **BUG-052 corrigé** (voir sa fiche) : écriture des horaires refusée dans la transaction hors `DRAFT`/`PLANNED`, second appui ⇒ séance rouverte sans message d'échec. Test QA du double appui concurrent réactivé.
- `HomeStartButtonTest` : cas « jour passé » et « en cours / en pause » séparés (chacun avec un témoin).
- Durée du résumé de la carte en espaces insécables (« 1 h 15 » jamais coupé), carte prévue seulement.
- Carte « Horaires des prises à recalculer » (023) : ▶ ouvre l'écran Horaires (échéancier recalculé, puis « Démarrer la séance » de cet écran) au lieu de démarrer ; libellé « Recalcule les horaires des prises avant de démarrer : <séance> ». Test ajouté.
- Décisions du porteur appliquées : captures validées ; ▶ garde une séance du jour à l'heure dépassée ; nouveaux textes au tutoiement (`strings_home_start.xml`).
