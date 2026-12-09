# Ticket 084-j — Natation visible : onboarding, profil, historique, accueil, icône

- **Statut** : à faire
- **Taille** : S
- **Agent** : developpeur, puis revue + QA, puis recette PO
- **Dépendances** : 084-a à 084-i
- **Parent** : [084](084-regles-metier-par-sport-natation.md) — CA2 ; décision D6

## Objectif
Rendre la natation choisissable partout, avec son icône originale, et clore le 084.

## Critères d'acceptation
- [ ] CA1 — La natation apparaît dans l'onboarding, le profil (sports pratiqués, sport principal), le choix du sport du formulaire et le filtre de l'historique, avec son libellé et l'**icône originale** de la maquette 084-a (CA2 du 084) ; l'historique et les cartes indiquent la variante (piscine / eau libre) selon la maquette ; titre de l'accueil « tu nages ».
- [ ] CA2 — Le champ provisoire `SportUi.offered` (D6) est **supprimé** avec ses lecteurs (tous les sports sont proposés) ; aucune liste n'a de cas particulier pour la natation.
- [ ] CA3 — Les séances `Swim` / `OpenWaterSwim` d'Intervals.icu apparaissent dans l'accueil et Nouvelle séance (084-h).
- [ ] CA4 — Parcours complets testés (tests de l'appli réelle, `RealAppRule`) : onboarding avec la natation ; séance de piscine 60 min (rien pendant, conseils) ; séance d'eau libre 3 h avec ravitaillement (plan, carte accompagnateur, aucune notification) ; export puis import.
- [ ] CA5 — Accessibilité minimale : libellé de l'icône natation, cibles ≥ 48 dp, contrastes AA.
- [ ] CA6 — **Recette PO** sur les CA1 à CA19 du 084, ainsi que CA21 et CA22 (ajouts PO 08/12) ; CA13 retiré (décision PO 08/12, Q7) (notée dans la fiche 084) ; rappel au porteur de la relecture par un diététicien du sport avant publication (CA20), en particulier la table de sudation, le plafond de 400 mL/h et les seuils « eau chaude ».
- [ ] CA7 — `docs/architecture.md` § 1 (ligne « Sports »), § 4 et § 5.1 (`mainSport` : natation) à jour, ligne d'historique ; `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` vert ; CI verte ; installation sur le S25.

## Fichiers concernés
`app/.../ui/SportUi.kt`, `res/drawable/ic_sport_swimming.xml` (nom indicatif), `feature/onboarding/`, `feature/profile/ProfileFormFields.kt`, `feature/history/HistoryScreens.kt`, `feature/home/`, formulaire de séance ; tests.

## Hors périmètre
Triathlon (085).

## Notes reportées par la revue + QA du 084-e (08/12/2026)
- **`SessionFormLayout.sportChoices`** (ajoute le sport de la saisie s'il n'est pas offert) : à supprimer avec `SportUi.offered` (CA2), le choix du sport lisant alors tous les sports.
- **Tuiles de sport** : au 084-e, la tuile « Natation » passe sur une 2e rangée pleine largeur ; la maquette 084-a § 1 demande 4 tuiles connectées sur une rangée (« Course à pied » sur 2 lignes), 2 rangées de 2 à 200 %. À vérifier par capture.
- **Icône** : `ic_sport_other` provisoire sur la tuile ; icône originale (CA1). Marques « bassin » / « bouée » des options Piscine / Eau libre non dessinées au 084-e (maquette § 1) ; coche dans le curseur des interrupteurs non reprise (même interrupteur que les Réglages).

## Notes reportées par la revue + QA du 084-f (09/12/2026)
- **Icône** : le bloc « Rien à prendre » du résultat (084-f) porte l'icône du sport, encore `ic_sport_other` (ressemble à un haltère) : l'icône originale (CA1) doit y apparaître aussi ; à vérifier sur les captures `084-f-*`.
- **[BUG-205](BUG-205-natation-hypotheses-du-detail-sans-prise-inexactes.md)** : « Hypothèses retenues » d'une séance sans prise (« la cible est une estimation… », « perte d'eau tolérée ») — à corriger avant ce ticket.
- **Récupération en double** : dans le résultat de la natation, la récupération CAL-3 est dans la liste « Après » (« Dans les 15 min — 24 à 30 g de glucides », puis « Ton repas habituel ») et reste en tête du détail (« Après l'effort … puis un vrai repas »). Pas faux, mais deux formulations du même conseil (« repas habituel » / « vrai repas ») : à trancher avec le PO et le designer (garder, ou retirer le bloc du détail quand le résultat montre la liste « Après »).
- **En-tête** : la maquette § 2 écrit « Natation · Piscine · durée · intensité » ; l'écran montre « Piscine · 1 h 00 » sans l'intensité (comme les autres sports). Écart mineur, à confirmer par le designer.
- **Aide « intestin entraîné » du profil** (`profile_trained_gut_help`, `res/values/strings_trained_gut.xml`) : elle ne parle que du vélo avec capteur de puissance, alors que « intestin entraîné » relève aussi le plafond de la natation en eau libre (90 g/h au-delà de 2 h 30, transmis par `SessionForm` depuis le 084-f). À mettre à jour avant que la natation soit visible ; proposition du PO (relecture du 084-f, Q1) : « … À vélo avec capteur de puissance, ta cible peut alors monter jusqu'à %2$s g/h à partir de %3$s h %4$s, au lieu de %1$s g/h ; en natation en eau libre, jusqu'à 90 g/h au-delà de 2 h 30. » (valeurs de la natation passées en arguments, lues dans les règles du sport).

## Notes reportées par la revue + QA du 084-g (09/12/2026)
À régler avant de rendre la natation visible (tous latents tant qu'elle est masquée) :
- ~~**[BUG-206](BUG-206-carte-accompagnateur-total-different-de-la-somme-des-lignes.md)**~~ : corrigé dans le 084-g (corrections après revue du 09/12) : lignes à une décimale si besoin, total = somme des lignes affichées.
- ~~**[BUG-207](BUG-207-natation-frise-arret-passe-dessine-saute.md)**~~ : corrigé dans le 084-g (perle `PASSED` grise pleine, description « N arrêts, prochain à HH:MM », pas de « prochaine » sur « Maintenant »).
- ~~**[BUG-208](BUG-208-historique-natation-statuts-de-controle.md)**~~ : corrigé dans le 084-g (pas de `markMissed` sans rappel, natation passée « Terminée », arrêts sans statut, conseils « Après » dans la fiche).
- **« Voir les conseils »** (accueil d'une séance sans prise) rouvre le résultat **recalculé avec le profil actuel** (`Routes.EditSession(showResult = true)`) : si le profil a changé depuis l'enregistrement, les conseils peuvent différer de ceux de la séance enregistrée, et « Enregistrer » mettrait la séance à jour. Acceptable aujourd'hui (même comportement que « Modifier »), à revoir avec le PO : lecture seule des conseils enregistrés, ou avertissement.
- **Écran « Plan de la séance »** (écran 1 de la maquette 084-a § 5) : approché par l'écran Horaires (aide, intervalle, « Carte accompagnateur » + « Démarrer ») ; la liste « heure, temps de nage, contenu, apports » et la ligne « Conseils avant et après » de la maquette manquent. À faire valider par le designer / porteur avant le 084-j (accepté tel quel ou nouvel écran).
- **Heures des conseils de l'accueil** (`HomeAdviceModel`, « 2 à 3 h avant » → 3 h / 2 h, « au moins 2 h » → 2 h) : constantes d'affichage alignées sur les chaînes du résultat ; un champ du moteur (fenêtre de chaque `BeforeAdvice`, comme `CarbSnackAdvice.withinMinutesBefore`) serait plus sûr — question à l'architecte, non bloquante.
- **Demande d'autorisation des notifications** non demandée pour un sport sans rappel : relue dans le code (`rememberStartSession(remindersDuringEffort)`, horaires et mode « prête ») mais sans test automatique ; à vérifier sur le S25 avec la natation visible.

## Suivis de la relecture PO des textes du 084-g (09/12/2026, `docs/revues/2026-12-09-084g-textes-po.md`)
À traiter avant de rendre la natation visible :
- **Prise hors de la fenêtre des arrêts** (Q2 du PO) : non fait dans le 084-g (pas peu coûteux : règle du moteur `IntakeScheduler` — `INTAKE_IN_NO_CARB_WINDOW` sur **toute** prise quand `windowsApplyToAllIntakes` est vrai —, puis variantes de texte choisies d'après les paramètres du sport dans `EngineTexts` et `ScheduleMapping.inNoCarbWindow`, qui ne connaissent aujourd'hui que le code d'avertissement). Vélo, course, trail inchangés. Textes exacts du PO :
  - ligne de l'échéancier (variante de `schedule_intake_no_carb_window`) : « Prise hors de la fenêtre des arrêts (avant %1$s min ou dans les %2$s dernières minutes) : modification manuelle. »
  - avertissement (variante de `engine_warning_intake_in_no_carb_window`) : « Une prise tombe avant %1$s min de nage ou dans les %2$s dernières minutes : ces arrêts ne sont pas prévus en natation. »
- **Grosse prise d'un coup** (Q3 du PO) : avertissement quand une prise dépasse 60 g de glucides ou 300 mL [P] (intestin entraîné à 90 g/h avec un intervalle de 35 à 45 min ⇒ 90 g d'un coup). Texte du PO : « Grosse prise d'un coup (%1$s g de glucides) : raccourcis l'intervalle pour la répartir sur plus d'arrêts. » Seuils à porter par le moteur (paramètres), pas par l'écran.
- **Première prise à 70 ou 80 min** (intervalles 35 et 40, hors « entre 45 et 60 min » du CA9 du 084) : sans danger d'après le PO, à présenter au porteur (garder, ou pas du compteur limité à 20, 25, 30, 45).
- **Champ du moteur pour les heures des conseils de l'accueil** : voir la note ci-dessus (`HomeAdviceModel`) ; le PO appuie un début / fin du moment en minutes avant le départ, arbitrage de l'architecte. Sans heure de départ connue, l'accueil reprend les moments relatifs du résultat (à vérifier par la QA).
- **Écran « Plan de la séance »** : à valider par le designer puis le porteur (voir la note ci-dessus).
- **Relecture par un diététicien (CA20 du 084)** : ajouter à la liste le seuil « 60 g ou 300 mL par prise » et les bornes de l'intervalle 20–45 min [P].

### Note du chef de projet (09/12/2026, capture 084-g-historique-natation-terminee)
- Fiche de l'historique d'une natation : la ligne d'une prise coupe « 125 mL » entre le nombre et l'unité (« 125 / mL ») et reprend le nom du catalogue « Bidon 500 mL boisson … », alors que les textes de la natation évitent « bidon ». À reprendre (libellé propre à l'arrêt : « 125 mL de boisson + 1 gel », sans coupure nombre/unité).

## Notes reportées par la revue + QA du 084-i (09/12/2026)
- **`MethodScreen(showSwimming = Sport.SWIMMING.ui.offered)`** (page « Comment c'est calculé ») : nouveau lecteur de `SportUi.offered`, à supprimer avec lui (CA2) ; la section « Natation » et ses sources (`method_swimming_sources`) sont alors toujours affichées. Adapter `MethodSwimmingTest` (« the swimming section stays hidden while swimming is not offered (D6) » devient « la section est toujours là ») et `MethodSwimmingCaptureTest` (paramètre `showSwimming = true` à retirer).
- **Bloc de statut de la section « Natation »** (`method_swimming_status`) : il cite toujours « le plafond d'eau » et « la collation avant », même si ces règles devenaient absentes des paramètres (`maxWaterMlPerHour` ou `beforeCarbSnack` à `null`). Sans effet avec les règles v8 ; à revoir si une version du moteur retire l'une d'elles.
- **Sections communes de la page « Comment c'est calculé »** (relecture PO du 084-i, `docs/revues/2026-12-09-084i-textes-po.md`, question 5), à faire quand la natation devient visible : ajouter « À terre, » en tête de `method_hydration_sweat` et de `method_schedule_drinks` ; terminer `method_perceived_examples` par « Le plafond est de %4$s g/h (la natation a le sien : voir la section « Natation »). ». `method_hydration_water`, `method_hydration_sodium`, `method_proposal_caps` et `method_recovery_text` restent justes (rien à changer).
