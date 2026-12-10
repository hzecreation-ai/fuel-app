# Ticket 053 — Proposer de replanifier une séance « Pas démarrée »

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue (développeur, 01/12/2026, branche `feature/053-replanifier-seance`) — retenu par le porteur, décisions ci-dessous
- **Taille** : S/M
- **Dépendances** : 016 (historique, badge « Pas démarrée », « Enregistrer comme faite »), 023 (modifier une séance), 040 (▶), BUG-033 (météo au départ), 014 (horaires)

## Besoin (porteur)
Quand une séance passe au statut **« Pas démarrée »** (fin prévue dépassée sans démarrage), l'appli **propose de la replanifier**.

## Pistes à préciser lors de la planification
- **Où** : sur la fiche de la séance dans l'historique, à côté de « Enregistrer comme faite » (016) ; éventuellement sur l'accueil le jour même, ou par une notification le lendemain (à trancher : pas de notification sans accord).
- **Comment** : « Replanifier » ouvre le choix d'un nouveau jour et d'une nouvelle heure (aujourd'hui, demain, date libre). La séance repasse en « prévue » avec son plan de ravito ; les horaires des prises sont recalculés sur le nouveau départ, et la météo est récupérée de nouveau (BUG-033).
- **Séance Intervals.icu** : la date vient d'Intervals.icu. Faut-il seulement replanifier dans l'appli, ou aussi déplacer l'événement dans Intervals.icu ? Cette seconde option serait une écriture sur le compte du porteur, à rapprocher du ticket 048.
- **Variante** : « Dupliquer pour une autre date » au lieu de déplacer, pour garder la trace de la séance manquée.

## Critères d'acceptation (à préciser)
- [x] Action « Replanifier » visible sur une séance « Pas démarrée ».
- [x] Nouveau départ choisi ⇒ séance « prévue », plan conservé, horaires et météo recalculés.
- [x] Comportement défini pour une séance Intervals.icu.

## Note du porteur (01/12/2026) : repenser l'utilité de cette fonctionnalité
Avant de planifier ce ticket, se demander **si l'appli doit vraiment proposer cette fonctionnalité**. Il existe déjà un moyen de replanifier : **supprimer la séance de l'historique, puis la recréer**, depuis « Nouvelle séance » ou depuis Intervals.icu. Les questions ouvertes ci-dessus restent valables si le ticket est retenu.

## Décisions du porteur (01/12/2026)
- **Retenu** : le porteur veut la fonctionnalité.
- **Déplacer, pas dupliquer** : la même séance (même id) change de départ et redevient une séance prévue à venir, avec son plan de ravito et ses horaires. Elle quitte donc l'historique des séances manquées.
- **Intervals.icu : appli seulement.** Rien n'est écrit sur le compte du porteur (l'écriture relève du 048, en V2). La séance garde son origine et son id externe.
- **Choix du jour : Aujourd'hui, Demain, ou une date libre** choisie dans un calendrier (sélecteur de date Material 3).

## Critères d'acceptation (précisés par le chef de projet, 01/12/2026)
- [x] CA1 : sur la fiche d'une séance « Pas démarrée » dans l'historique, un bouton « Replanifier » (≥ 48 dp, libellé d'accessibilité) s'affiche à côté de « Enregistrer comme faite ».
- [x] CA2 : « Replanifier » ouvre le choix du nouveau départ : jour (Aujourd'hui, Demain, date libre au calendrier) et heure. Seul un départ **futur** est accepté : les jours passés sont grisés dans le calendrier, et une heure déjà passée aujourd'hui est refusée avec un message clair.
- [x] CA3 : après validation, la **même séance** (même id, pas de doublon) a le nouveau départ et réapparaît sur l'accueil parmi les séances prévues. Plan de ravito conservé ; prises gardées avec leurs décalages relatifs, heures réelles recalculées sur le nouveau départ (même règle que « départ seul » du 023, CA3).
- [x] CA4 : météo. Si la température et l'humidité venaient de la prévision automatique (`AUTO`, BUG-033), elles sont récupérées de nouveau pour le nouveau départ. Si la prévision n'est pas disponible (hors ligne ou trop loin dans le temps), on garde les valeurs précédentes, avec le même comportement qu'aujourd'hui en saisie. Des valeurs saisies à la main restent inchangées. Si la météo change les besoins, les jauges sont à jour et la règle du 023 (CA3, « horaires à recalculer ») s'applique.
- [x] CA5 : séance Intervals.icu : origine et id externe conservés, aucun appel d'écriture à Intervals.icu. Une synchronisation suivante ne remet pas l'ancienne date et ne recrée pas la séance en double (à vérifier dans l'import du 022).
- [x] CA6 : la séance replanifiée ne s'affiche plus comme « Pas démarrée » dans l'historique. Si elle est à nouveau manquée, elle y revient (statut calculé comme aujourd'hui).
- [x] CA7 : textes au tutoiement dans les ressources ; état conservé à la rotation et à la mort du processus ; tests du dépôt, du ViewModel et Compose (séance manuelle, séance Intervals.icu, date passée refusée, météo `AUTO` contre saisie manuelle).

## Hors périmètre
Notification de séance manquée ; déplacer l'événement sur Intervals.icu (048) ; dupliquer une séance.

## Réalisation (développeur, 01/12/2026)

### Ce qui a été fait
- **Logique** (`feature/session/SessionReplanner.kt`) : `ReplanForm` (pur) porte le choix du jour (`TODAY`, `TOMORROW`, `OTHER` + date ISO) et de l'heure (même lecture que la saisie : « 7:30 », « 07h30 », « 7h ») et refuse tout départ non futur (`DATE_NEEDED`, `TIME_INVALID`, `PAST_START`). Proposition à l'ouverture : l'heure d'origine, aujourd'hui si elle est encore à venir, sinon demain. `SessionReplanner.replan` **réutilise le chemin du 023** sans dupliquer la logique : `SessionEditing.formOf` reconstruit la saisie depuis l'instantané, seul le départ change, puis `SessionCalculator`, `toSessionEntity` et `SessionRepository.updateCalculation` sur **la même ligne** (même id, statut `PLANNED`, origine et id externe conservés, plan et prises gardés avec leurs décalages relatifs). Aucune modification du module `:data`, aucune migration.
- **Météo (CA4)** : météo `AUTO` ⇒ prévision de la nouvelle fenêtre départ → fin (BUG-033), seulement si l'horizon est couvert et la position **déjà** autorisée (mêmes conditions que le pré-calcul du 025, aucune boîte de dialogue). Indisponible ⇒ valeurs précédentes gardées et la météo devient manuelle (BUG-019), comme en saisie. Météo manuelle ou absente : inchangée, aucun appel réseau.
- **Horaires (CA3, CA4)** : départ seul ⇒ prises conservées (heures réelles recalculées sur le nouveau départ par l'écran Horaires). Si la nouvelle météo change les **cibles** (glucides, eau, sodium) et que des prises `PENDING` existent, confirmation « Recalculer les horaires ? » (règle du 023) avant de les effacer ; le plan reste et sera réévalué par « Composer le ravito ».
- **ViewModel** (`feature/history/ReplanViewModel.kt`) : ouverture, jour, date, heure, erreur affichée, confirmation, échec et issue gardés dans le `SavedStateHandle` (rotation, mort du processus). Échecs : séance supprimée, démarrée entre-temps, impossible à recalculer avec le profil actuel.
- **Écran** : fiche d'une séance « Pas démarrée » : bouton « Replanifier » (56 dp, libellé « Replanifier la séance : … ») sous « Enregistrer comme faite ». Le choix s'ouvre **dans la carte** (`ReplanPanel.kt`) : puces Aujourd'hui / Demain / Autre date (≥ 48 dp), calendrier Material 3 (`DatePickerDialog`, jours et années passés non sélectionnables), champ heure, mentions « La météo sera récupérée de nouveau » (`AUTO`) et « Séance Intervals.icu : seule l'appli change » ; boutons Annuler / Valider. Après validation : retour à la liste avec le message « Séance replanifiée : mer. 2 déc. 2026 · 07:00. » complété si besoin par « Météo mise à jour pour ce départ. », « Prévision indisponible : météo précédente gardée. » ou « Horaires des prises à recalculer. ». Textes au tutoiement dans `strings_replan.xml`, aucune couleur en dur.
- **Intervals.icu (CA5)** : aucun appel d'écriture (le replanificateur ne connaît pas le client Intervals). Vérifié dans l'import du 022 : les séances Intervals.icu ne sont jamais réécrites en base par une synchronisation (la liste des événements reste en mémoire) ; l'événement est relié à la séance par son id externe (`savedIntervalsSessions`, depuis le début du jour) : la vignette d'un événement d'aujourd'hui affiche « Enregistrée » et ouvre la même séance, aucune séance n'est recréée. Un événement d'un jour passé n'apparaît plus dans la liste.
- **CA6** : le statut reste calculé comme aujourd'hui (requête de l'historique : `PLANNED` dont la fin prévue est passée) ; la séance replanifiée sort de l'historique et y revient, « Pas démarrée », si elle est de nouveau manquée.

### Comment tester
- Auto : `./gradlew :app:testDebugUnitTest --tests "*ReplanFormTest" --tests "*SessionReplannerTest" --tests "*ReplanViewModelTest" --tests "*ReplanScreenTest"`
  - `ReplanFormTest` (pur) : proposition initiale, aujourd'hui / demain / date, heure passée, illisible, date manquante ou passée après minuit.
  - `SessionReplannerTest` (Room en mémoire) : même id, plan et prises gardés, sortie puis retour dans l'historique (CA3, CA6) ; séance Intervals.icu : origine, id externe, lien `savedIntervalsSessions`, pas de doublon (CA5) ; météo `AUTO` récupérée et confirmation avant d'effacer les horaires, même prévision ou cibles inchangées ⇒ horaires gardés, prévision indisponible ⇒ valeurs gardées et météo manuelle, météo manuelle sans appel réseau (CA4) ; départ passé, séance supprimée ou terminée refusés.
  - `ReplanViewModelTest` : heure passée refusée avec message, date du calendrier, confirmation des horaires (refus puis acceptation), survie à la mort du processus, séance démarrée entre-temps.
  - `ReplanScreenTest` (Compose) : bouton seulement sur une séance « Pas démarrée » (≥ 48 dp, libellé), puces, heure, message d'erreur, calendrier Material 3, mentions météo / Intervals.icu, confirmation, message final.
- Manuel : créer une séance prévue ce matin (ou hier) avec ravito et horaires ; une fois sa fin passée, Historique › la séance « Pas démarrée » › « Replanifier » › Demain, 07:00 › Valider : retour à la liste, message, la séance n'y est plus ; Accueil › « Séances prévues » : elle y est, demain 07:00, ravito et horaires conservés. Essayer « Aujourd'hui » avec une heure passée : message « Ce départ est déjà passé ». « Autre date » : les jours passés sont grisés. Avec une séance à météo automatique et la position autorisée : message « Météo mise à jour » ; en mode avion : « Prévision indisponible : météo précédente gardée ».

### Hypothèses / limites
- **Choix dans la fiche, pas dans une boîte de dialogue** : un champ texte dans une `AlertDialog` part en boucle de mise en page sous Robolectric (tests Compose impossibles) et le clavier y est moins lisible ; le panneau remplace les deux boutons de la carte « Pas démarrée ». Le calendrier et la confirmation restent des boîtes de dialogue.
- **Heure saisie au clavier** (même champ et même format que « Nouvelle séance »), pas de sélecteur d'heure Material 3 : le ticket ne demandait le sélecteur que pour la date.
- **« Les besoins changent »** = l'entrée moteur change **et** au moins une cible (glucides/h, glucides totaux, eau/h, sodium/h) change. Une prévision plus chaude qui laisse les cibles au plancher (sortie courte), ou une prévision devenue manuelle hors ligne (heure la plus chaude retirée), ne fait pas effacer les horaires. Le profil courant est pris en compte comme au 023 (FTP, poids, transpiration modifiés depuis l'enregistrement).
- Refus de la confirmation des horaires : retour au choix du départ, rien n'est modifié (pas de replanification « sans la météo »).
- Météo `AUTO` sans position déjà autorisée : pas de demande de permission depuis la fiche ; valeurs gardées (message « Prévision indisponible »).
- Séance impossible à recalculer avec le profil actuel (cas très rare) : message invitant à la supprimer puis la recréer, rien n'est modifié.
- Pas d'essai sur appareil.

## Revue + QA (01/12/2026)

**Verdict : favorable, à merger** après décision sur BUG-096 (mineur, peut aussi être traité plus tard). BUG-095 corrigé dans cette passe.

### Revue du code
- Architecture respectée : `SessionReplanner` réutilise le chemin du 023 (`SessionEditing.formOf`, `SessionCalculator`, `toSessionEntity`, `changeOf`, `updateCalculation` sur la même ligne), aucune modification de `:data`, aucune migration. Le replanificateur ne connaît pas le client Intervals.icu (CA5).
- Dates : `startDateIso` toujours renseignée dans le formulaire reconstruit, donc « Demain » ou une date libre ne retombent jamais sur aujourd'hui. Heure d'été / d'hiver : `ZonedDateTime.of` décale un départ inexistant (02:30 ⇒ 03:30) et garde la première occurrence d'une heure doublée ; la reconversion dans le replanificateur retombe sur le même instant (tests F1, F2). Minuit : erreur recalculée sur le jour courant à chaque action et à la restauration.
- Météo : `AUTO` ⇒ prévision seulement si l'horizon est couvert et la position déjà autorisée ; sinon valeurs gardées et météo manuelle (`forecastOutdated`, BUG-019). Manuelle ⇒ aucun appel.
- Mort du processus : choix, erreur, confirmation, échec et message final dans le `SavedStateHandle` ; `working` ne l'est pas (au pire, une seconde validation replanifie de nouveau la même séance, sans doublon).
- Accessibilité minimale : bouton 56 dp avec libellé, puces, champ et boutons ≥ 48 dp, couleurs de la palette ; textes au tutoiement.
- Remarques sans gravité (non corrigées) : la date du calendrier est lue en UTC (convention du composant, correct) ; une exception non prévue dans `replan` (ex. position) remonterait comme au 023 (pas de `try/catch`) ; le message final ne signale pas que les cibles ont changé quand il n'y avait pas de prises à effacer (le ravito sera réévalué à l'ouverture de « Composer le ravito »).

### Hypothèses du développeur
1. Choix dans la fiche plutôt qu'en boîte de dialogue : d'accord (tests Compose possibles, clavier lisible).
2. Heure au clavier : d'accord, CA2 ne demande le sélecteur Material 3 que pour la date.
3. **Confirmation « Recalculer les horaires ? » seulement si une cible change** : **juste**. Les horaires (`fueling`) ne dépendent que des cibles (glucides/h, glucides totaux, eau/h, sodium/h), de la durée (inchangée) et du plan ; ni la température ni l'heure la plus chaude n'y entrent. Une prévision qui ne bouge pas les cibles laisse donc des horaires valides : les effacer serait une perte inutile des ajustements. C'est plus fin que le 023 (qui demande dès que l'entrée moteur change) mais sans risque. En revanche, l'entrée moteur compare aussi le **profil** : le texte de la confirmation accusait la météo seule ⇒ **BUG-095** (corrigé).
4. Refus de la confirmation ⇒ rien n'est modifié : d'accord.
5. Pas de demande de permission depuis la fiche : d'accord (« Prévision indisponible »).
6. Profil courant pris en compte comme au 023 : d'accord, mais une FTP retirée change le mode d'intensité en silence ⇒ **BUG-096** (à décider).

### Critères d'acceptation
| CA | Résultat | Preuve |
|---|---|---|
| CA1 | OK | `ReplanScreenTest` (bouton, 56 dp, libellé, seulement « Pas démarrée ») |
| CA2 | OK | `ReplanFormTest`, `ReplanViewModelTest`, `ReplanScreenTest` (heure passée, date passée après minuit, calendrier) |
| CA3 | OK | `SessionReplannerTest` (même id, plan, décalages) ; accueil vérifié par la requête (`PLANNED` depuis le début du jour), pas par un test d'écran |
| CA4 | OK | `SessionReplannerTest` (AUTO rafraîchie, indisponible : réseau / position / horizon, manuelle sans appel, confirmation) |
| CA5 | OK | `SessionReplannerTest` (origine, id externe, `savedIntervalsSessions`, pas de doublon), lecture du code (aucune écriture) |
| CA6 | OK | `SessionReplannerTest` (sort de l'historique puis y revient) |
| CA7 | OK | `strings_replan.xml`, `ReplanViewModelTest` (mort du processus, y compris le message final) |

### Tests ajoutés (docs/tests.md §47)
`ReplanFormTest` F1 à F3 (heure d'été, d'hiver, proposition initiale), `SessionReplannerTest` R1 à R6 (position refusée, hors horizon, sans plan, profil modifié, double replanification, constat BUG-096), `ReplanViewModelTest` V1 à V3 (message après mort du processus, séance supprimée, actions choix fermé), `ReplanScreenTest` S1 à S3 (échec, état « en cours », texte BUG-095).

### Bugs
- **BUG-095** (mineur, corrigé) : la confirmation « Recalculer les horaires ? » accusait la météo alors que le profil peut être la cause.
- **BUG-096** (mineur, ouvert, à décider) : FTP retirée du profil ⇒ séance en IF replanifiée en mode « niveau » sans le dire.

### Build
`spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :app:assembleDebug` : OK (appli 1 063 tests dont 53 ignorés, données 158 dont 1 ignoré, moteur 439 ; 0 échec ; lint 0 erreur).

### Non vérifié
Parcours manuel sur le S25 ; synchronisation Intervals.icu réelle ; prévision Open-Meteo réelle.
