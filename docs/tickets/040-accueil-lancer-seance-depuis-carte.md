# Ticket 040 — Accueil : lancer une séance prévue depuis sa carte (icône « lecture »)

- **Statut** : en revue — demande du porteur (30/11/2026), développé le 30/11/2026 (branche `feature/040-lancer-seance-depuis-accueil`)
- **Taille** : S
- **Dépendances** : 015 (séance en cours, `LiveSessionController.start`), 031 (cartes « Séances prévues »), 014 (horaires des prises)

## Besoin (porteur)
Sur l'accueil, la carte d'une **séance prévue dont le plan de ravito est défini** doit permettre de **lancer la séance directement**, grâce à une **icône « lecture » (▶) en haut à droite de la carte**.

## Critères d'acceptation
> Révisés le 30/11/2026 après deux décisions du porteur : « le bouton ▶ n'apparaît que pour les séances dont tout a été défini, plan et horaires » (CA3) ; « le bouton doit juste ouvrir le même écran que quand une séance est démarrée, mais avec le bouton Démarrer au lieu de Terminer » (CA2).

- [x] CA1 : icône ▶ en haut à droite de la carte, cible ≥ 48 dp, libellé « Démarrer la séance », uniquement sur une séance prévue prête (CA3). Le logo d'origine Intervals.icu, aujourd'hui à cet endroit, est déplacé à côté du titre ou dans la ligne d'information, sans être supprimé.
- [x] CA2 (révisé) : un appui sur ▶ **ne démarre pas** la séance : il ouvre l'écran Séance en cours en mode « prête » (même mise en page, fond noir, chrono à 0, première prise à son heure prévue, liste des prises par « Prises »). Pris / Sauté masqués ; en bas, un grand « Démarrer » à la place de Pause / Terminer. « Démarrer » lance le démarrage habituel (015 : autorisation des notifications sur Android 13+, rappels programmés) et l'écran passe en mode « en cours » sans changer de page. Retour : accueil, rien n'est démarré.
- [x] CA3 (révisé) : ▶ seulement si la séance a un plan de ravito **et** des horaires des prises enregistrés et à jour ; pas de ▶ sur une carte « Horaires des prises à recalculer » (023). Aucun horaire n'est généré automatiquement.
- [x] CA4 : si une autre séance est déjà en cours, « Démarrer » ne lance pas de second démarrage : message clair (« Une autre séance est déjà en cours. ») et ouverture de la séance en cours.
- [x] CA5 : pas d'icône ▶ sur une séance sans plan (l'invitation « Composer le ravito » reste), ni sur une séance d'un jour passé (une séance du jour à l'heure dépassée garde ▶, décision du porteur), ni sur une séance déjà en cours.
- [x] CA6 : tests (icône visible ou masquée selon plan et horaires, écran en mode prêt, Démarrer puis bascule en cours, retour sans démarrage, double appui sur Démarrer, autre séance en cours) ; captures `docs/captures/040-*.png`.

## Réalisation (développeur, 30/11/2026, version finale)

### Ce qui a été fait
- **CA1, CA3, CA5** (`feature/home/HomeScreen.kt`, `PlannedSessionStart.kt`) : bouton plein vert sapin ▶ (`ic_play`, 48 × 48 dp) en haut à droite de la carte, libellé « Démarrer la séance : <séance> » (`strings_home_start.xml`). `PlannedSessionStart.canStart` : plan **et** horaires enregistrés (`PlannedSession.hasSchedule`), pas « à recalculer », statut `PLANNED`, séance d'aujourd'hui ou plus tard. `HomeViewModel` calcule `hasSchedule` avec la même règle que l'écran Horaires (`hasSavedSchedule`, sortie de `ScheduleViewModel` : des prises, ou un rythme enregistré pour un plan de boissons seules). Conséquence relevée au passage : un plan de boissons seules aux horaires enregistrés n'est plus marqué « Horaires des prises à recalculer ». Logo Intervals.icu dans la ligne d'information, devant le nom de la séance. Durée du résumé en espaces insécables (« 1 h 15 » jamais coupé).
- **CA2** (`feature/live/*`, `ui/FuelApp.kt`) : ▶ navigue vers l'écran Séance en cours (`liveRoute`). Séance `PLANNED` ⇒ mode « prête » (`LiveSessionUi.ready`) : pastille « PRÊTE », chrono 0:00:00 et fin prévue si l'on part maintenant, carte « Prochaine prise dans » (jamais « À prendre » avant le départ), phrase d'aide tutoyée, cumuls à 0, « Démarrer » (76 dp) et « Prises ». « Démarrer » appelle `rememberStartSession(…, openOnStarted = false)` : même chemin que les horaires (autorisation, `LiveSessionController.start`) mais sans nouvelle navigation ; la séance lue dans Room passe `RUNNING` et l'écran bascule en mode « en cours ». Retour : `popBackStack`, rien n'est démarré.
- **CA4** : `StartResult.OtherActive` ⇒ message existant et ouverture de la séance en cours (inchangé).
- **BUG-052** : `SessionDao.replaceSchedule` (transaction) refuse d'écrire hors `DRAFT`/`PLANNED` et rend `false` ; `ScheduleViewModel.save` le signale comme un échec d'écriture. Double appui sur « Démarrer » : le verrou de `LiveSessionController.start` ne démarre qu'une fois (2e appui ⇒ même séance, rouverte sans message).
- Retirés (plus de génération automatique) : `DefaultSchedule`, `DefaultScheduleWriter`, `PlannedSessionStarter` ; `ScheduleViewModel` revenu au code d'origine, sauf `hasSavedSchedule` (partagé avec l'accueil) et la prise en compte du refus de `replaceSchedule`.

### Comment tester
- `./gradlew :app:testDebugUnitTest --tests "*PlannedSessionStartTest"` (JVM : plan, horaires, « à recalculer », statuts, jour passé / du jour / plus tard).
- `--tests "*HomeStartButtonTest"` (Compose : ▶ par carte, 48 dp ; absent sans plan, sans horaires, « à recalculer », jour passé, en cours / en pause ; durée insécable ; origine Intervals.icu).
- `--tests "*PlannedSessionStartQaTest"` (Room, vrai `HomeViewModel` et `LiveSessionController`, règle BUG-036) : ▶ après enregistrement des horaires, absent avant ; plan modifié ⇒ « à recalculer », pas de ▶ ; boissons seules ; démarrage sans génération ; double appui ; autre séance en cours ; BUG-052 (enregistrement des horaires refusé une fois la séance démarrée) ; retour à l'accueil.
- `--tests "*LiveReadyScreenTest"` (mode prêt : chrono 0, première prise à 20:00, ni Pris / Sauté ni Pause / Terminer ; « Démarrer » ≥ 72 dp ; bascule en mode « en cours » sur le même écran).
- `--tests "*HomeStartFlowQaTest"` (bout en bout, `MainScaffold`) : ▶ ⇒ écran prêt, retour sans démarrage ; « Démarrer » avec autorisation refusée ⇒ séance démarrée, écran en cours, retour : carte « Séance en cours » ; double appui ; autre séance en cours ⇒ message et séance en cours ouverte.
- Captures : `FUEL_CAPTURES_DIR=docs/captures ./gradlew :app:testDebugUnitTest --tests "*HomeStartCaptureTest"` ⇒ `040-accueil-lecture-clair.png`, `040-accueil-lecture-sombre.png`, `040-accueil-lecture-360dp.png` (cartes avec ▶), `040-ecran-pret.png` (écran en mode prêt).
- Sur appareil : séance prévue avec plan et horaires ⇒ ▶ ⇒ écran noir « PRÊTE » ⇒ retour (rien ne démarre) ; ▶ ⇒ « Démarrer » ⇒ autorisation (Android 13+) ⇒ écran « EN COURS ».

### Points à valider
- Libellé de ▶ gardé : « Démarrer la séance : <séance> » (il ouvre l'écran prêt, le démarrage se fait par « Démarrer »).
- Mode prêt : les cumuls « Réalisé / cible à 0:00 » restent affichés (même mise en page), à 0.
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

### Revue et QA de la version révisée (30/11/2026, une seule passe)

Sur `c78feaa` (tête de `feature/040-lancer-seance-depuis-accueil`, develop intégré). Détail : `docs/tests.md`, section 27 (Q-ST12 à Q-ST15 ajoutés).

**Verdict : favorable, aucun bug.** `./gradlew spotlessCheck lint test assembleDebug` : BUILD SUCCESSFUL avant et après l'ajout de `LiveReadyQaTest` (4 cas) ; tests de bout en bout du 040 (`LiveReadyQaTest`, `HomeStartFlowQaTest`) stables sur 3 exécutions forcées.

Critères d'acceptation révisés :
- CA1 : vérifié (tests développeur `HomeStartButtonTest`, inchangé depuis la passe précédente).
- CA2 : vérifié de bout en bout : ▶ ⇒ écran « PRÊTE » sans démarrage ; **aucune alarme, notification ni service** tant que « Démarrer » n'est pas appuyé (Q-ST12) ; « Démarrer » ⇒ autorisation (Android 13+), rappels programmés, même écran en mode « EN COURS » ; retour sans démarrer. Rotation (Q-ST13) et mort du processus (Q-ST14, simulée) sur l'écran prêt : toujours prêt, rien de démarré, « Démarrer » fonctionne ensuite. Horaires réenregistrés pendant l'écran prêt (Q-ST15) : affichage mis à jour, la séance démarre avec les nouvelles prises.
- CA3 : vérifié (▶ absent sans horaires, sur « à recalculer » ; plus aucune génération : `DefaultSchedule`, `DefaultScheduleWriter`, `PlannedSessionStarter` absents du code).
- CA4, CA5, CA6 : vérifiés (tests du développeur et Q-ST10).

Revue de code :
- Mode prêt sans effet de bord sur 015 / 037 : `LiveSessionUi.ready` = statut `PLANNED`, seul cas qui affichait auparavant « pas de séance en cours » ; `ActiveContent`, `cardState` hors mode prêt et `StatusRow` par défaut inchangés.
- Bascule prête ⇒ en cours : flux Room du ViewModel, sans navigation (`rememberStartSession(openOnStarted = false)`, `FuelApp.kt:676`, `:690`) ; écran Horaires inchangé (valeur par défaut `true`). Autre séance en cours : message, l'écran prêt quitte la pile (`popUpTo(HOME)`).
- `hasSavedSchedule` partagé (`ScheduleViewModel.kt:150`, `HomeScreen.kt:174`) : mêmes lignes que l'écran Horaires. Effet sur le 023 **correct** : un plan de boissons seules aux horaires enregistrés n'est plus marqué « à recalculer » (faux positif : l'intervalle est enregistré mais un tel plan n'a jamais de prises), comme l'écran Horaires qui le dit enregistré.
- BUG-052 toujours couvert : garde transactionnelle de `SessionDao.replaceSchedule`, `SessionUpdateTest` et Q-ST02b verts.
- Textes tutoyés (`strings_live_ready.xml`, `strings_home_start.xml`) ; aucune mention d'IA (code, commits).
- Remarques (non bloquantes, pas de fiche) :
  1. « Démarrer » ne revérifie pas CA3 (`LiveSessionScreen.kt:258`) : si les prises étaient effacées pendant l'écran prêt, la séance démarrerait sans prises (carte « Plus de prise prévue » visible). Aucun chemin de l'interface ne le permet aujourd'hui (l'écran Horaires ne mène pas au Ravito).
  2. Plan mixte aux horaires enregistrés, puis réduit à des boissons seules dans le Ravito : le rythme enregistré reste, la carte garde ▶ sans repasser par l'écran Horaires (règle d'origine de l'écran Horaires, `ScheduleViewModel.kt:150`). À signaler au porteur.
  3. Refus BUG-052 affiché « Enregistrement impossible. Réessayez. » (`ScheduleViewModel.kt:458`, texte existant `schedule_write_failed`, au vouvoiement) : réessayer échouera toujours pour une séance démarrée ; cas rarissime.

Non vérifié : essai sur appareil (S25) : vraie rotation et vraie mort du processus (« Ne pas conserver les activités »), boîte d'autorisation, notifications réelles, écran prêt en plein soleil.

## Corrections après revue et QA (développeur, 30/11/2026)
- **BUG-052 corrigé** (voir sa fiche) : écriture des horaires refusée dans la transaction hors `DRAFT`/`PLANNED`, second appui ⇒ séance rouverte sans message d'échec. Test QA du double appui concurrent réactivé.
- `HomeStartButtonTest` : cas « jour passé » et « en cours / en pause » séparés (chacun avec un témoin).
- Durée du résumé de la carte en espaces insécables (« 1 h 15 » jamais coupé), carte prévue seulement.
- Carte « Horaires des prises à recalculer » (023) : ▶ ouvre l'écran Horaires (échéancier recalculé, puis « Démarrer la séance » de cet écran) au lieu de démarrer ; libellé « Recalcule les horaires des prises avant de démarrer : <séance> ». Test ajouté.
- Décisions du porteur appliquées : captures validées ; ▶ garde une séance du jour à l'heure dépassée ; nouveaux textes au tutoiement (`strings_home_start.xml`).
- **Révision du 30/11 (décisions du porteur)** : ▶ seulement si plan et horaires enregistrés (plus de génération automatique, ▶ absent sur « à recalculer », l'ouverture des horaires ajoutée plus haut est retirée) ; ▶ ouvre l'écran Séance en cours en mode « prête » avec « Démarrer ». Voir « Réalisation (version finale) ».
