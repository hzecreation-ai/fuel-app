# BUG-154 — Séance Intervals.icu sans heure enregistrée dans l'appli : départ affiché « 00:00 » (ou 09:00)

- **Statut** : corrigé (02/12/2026, avec le 075 : date seule uniquement, décision du porteur)
- **Gravité** : mineure pour l'affichage, mais l'heure inventée fausse la météo prévue et les horaires des prises (voir « Pourquoi »)
- **Trouvé** : porteur sur le S25 (capture, 02/12/2026), analyse au BUG-137
- **Lié à** : BUG-115 (règle E1, « Limite connue »), BUG-033 (départ par défaut 09:00), BUG-137, 075, 076, 023, décision du porteur du 30/11 (minuit)

## Constat
Une séance Intervals.icu posée sans heure (date seule, ou `T00:00:00`) puis **enregistrée** dans l'appli s'affiche « 00:00 » sur l'accueil et « Départ prévu à 00:00 » sur l'écran des horaires (09:00 si l'événement est à date seule). Le formulaire pré-remplit l'heure (09:00 avec l'aide « heure par défaut », ou 00:00 sans aucune aide) ; `SessionEntity` ne garde que `plannedStartAt` : après l'enregistrement, rien ne distingue une heure choisie d'une heure inventée.

## Décision du PO (02/12/2026, déléguée par le porteur)
**On demande l'heure au moment d'enregistrer ; pas d'« heure inconnue » pour une séance de l'appli. Pas de migration Room.** Options 1, 2 et 3 du BUG-137 écartées.

**Pourquoi** :
- Une séance de l'appli sert à **prescrire** : horaires d'horloge des prises, rappels, repas d'avant-séance, et **fenêtre de la météo prévue** (température, humidité ⇒ besoins en eau et en sodium). Une heure inventée donne une prévision fausse : 00:00 ou 09:00 au lieu d'un départ à 18:00 en été sous-estime la chaleur, donc l'eau et le sodium (risque R5), ou programme des rappels en pleine nuit.
- Afficher une séance de l'appli « sans heure » (option 1) obligerait à gérer partout des horaires relatifs seulement, des rappels désactivés et une météo sans fenêtre, pour un cas que le sportif règle en une saisie. Le coût (donnée, migration, règle E1, accueil, horaires, rappels) n'est pas justifié.
- Le sportif qui ne connaît pas encore son heure en met une approximative : la modifier ensuite ne casse rien (023 : horaires gardés si seul le départ change).
- Pour consulter une séance Intervals.icu sans heure **sans l'enregistrer**, l'accueil et le calcul direct (022) suivent déjà BUG-115 : inchangés.

**Règle** (formulaire de nouvelle séance pré-rempli depuis Intervals.icu) :
1. Heure inconnue = `startTimeDefaulted` **ou** départ local exactement 00:00 (même définition que BUG-115 E1).
2. Dans ce cas le champ heure est **vide** (ni 09:00, ni 00:00), avec l'aide sous le champ : « Heure non précisée dans Intervals.icu : indique ton heure de départ. » Le jour reste pré-rempli.
3. Tant que le champ est vide, « Calculer » montre l'erreur « obligatoire » existante sur le champ heure (`FieldIssue.REQUIRED`, contour + icône + phrase, 075 CA3) ; la météo prévue n'est cherchée qu'une fois l'heure saisie (comportement existant).
4. Le sportif peut taper 00:00 (vraie séance de minuit, rare) : c'est alors une heure choisie, enregistrée et affichée normalement.
5. Hors du formulaire, rien ne change : le mapper garde 09:00 / 00:00 sur `PlannedWorkout` ; une séance de l'appli a toujours une heure (BUG-115 E1 confirmée).

**Écart avec la décision du porteur du 30/11** (minuit = vraie heure dans le formulaire, pré-remplissage 00:00) : le formulaire traite désormais 00:00 venu d'Intervals.icu comme une heure à confirmer (champ vide). Choix du projet [INCERTAIN], à confirmer par le porteur ; s'il garde minuit comme vraie heure, seul le point 1 change (`startTimeDefaulted` seul).

**Séances déjà enregistrées à 00:00 ou 09:00** : non corrigées (pas de reprise de données) ; le sportif les corrige par « Modifier la séance ».

## Critères d'acceptation
- [ ] CA1 (JVM, `SessionForm`) : pré-remplissage d'un événement à date seule (`startTimeDefaulted = true`) ⇒ `startTimeText` vide, aide « heure non précisée » active, jour et autres champs pré-remplis comme avant.
- [ ] CA2 (JVM) : pré-remplissage d'un événement à `T00:00:00` ⇒ même résultat que CA1.
- [ ] CA3 (JVM) : événement à 00:30 ou 08:15 ⇒ heure pré-remplie telle quelle, aucune aide (non-régression).
- [ ] CA4 (JVM) : CA1 puis « Calculer » sans heure ⇒ erreur `REQUIRED` sur `START_TIME`, aucune séance enregistrée.
- [ ] CA5 (JVM) : CA1 puis saisie « 00:00 » ⇒ formulaire valide, aide masquée ; la séance enregistrée a `plannedStartAt` à 00:00 du jour prévu.
- [ ] CA6 (JVM) : CA1 puis saisie « 18:00 » ⇒ la fenêtre de météo prévue (`departureKey` / `weatherWindowKey`) porte sur 18:00.
- [ ] CA7 (Compose) : formulaire pré-rempli sans heure ⇒ champ heure vide et texte d'aide visible ; à 200 % sur 360 dp, l'aide n'est pas rognée.
- [ ] CA8 : non-régression : tests BUG-033 (aide « heure par défaut ») adaptés au nouveau texte ; tests BUG-115 (`HomeHeadlineUnknownTimeTest`) et 023 (modification du départ) inchangés et verts.
- [ ] CA9 (S25) : enregistrer une séance Intervals.icu posée sans heure ⇒ l'heure est demandée ; après saisie de 17:30, l'accueil et l'écran des horaires affichent 17:30, jamais 00:00 ni 09:00.

## Où le faire
- **Dans le ticket 075** (nouvelle séance, à faire) : il possède `NewSessionScreens.kt` ; la logique est dans `SessionForm.kt` (pré-remplissage, l. 380-385 ; `defaultedStartTimeText` / `startTimeDefaulted` à remplacer par un indicateur « heure à saisir ») et un texte dans `strings_session.xml` (`session_start_time_defaulted` remplacé). Si 075 est déjà en cours ou mergé, ticket à part juste après, sans conflit avec 076 (`IntervalsPick.kt` transmet déjà `startTimeDefaulted`, inchangé).
- **Pas de migration Room**, pas de changement de `SessionEntity` : rien à faire pour l'architecte.
- Taille : S.

## Décision du porteur (02/12/2026)
Minuit : **garder 00:00** comme vraie heure (décision du 30/11 maintenue). Seule une séance Intervals.icu **avec une date seule** (`startTimeDefaulted`) laisse le champ heure vide à l'enregistrement. Une séance posée à 00:00 est pré-remplie à 00:00. Les critères sur minuit sont donc retirés de ce ticket ; sur l'accueil, la règle de BUG-115 (00:00 = heure inconnue pour une séance NON enregistrée) reste inchangée.

## Correction (développeur, 02/12/2026, avec le 075)
Selon la décision du porteur : seule une séance Intervals.icu à **date seule** (`startTimeDefaulted`) laisse l'heure vide ; 00:00 reste une vraie heure.
- `SessionForm.prefilled` : date seule ⇒ `startTimeText` vide, `defaultedStartTimeText` vide (l'aide reste tant que le champ est vide). Nouveau paramètre `askUnknownTime` (vrai par défaut) ; le pré-calcul de l'accueil (`SessionPrecalculator`, consultation sans enregistrement, BUG-115) passe `false` et garde 09:00 — une ligne hors du périmètre du 075, signalée.
- Texte `session_start_time_defaulted` : « Heure non précisée dans Intervals.icu : indique ton heure de départ. »
- « Calculer » sans heure : erreur « Champ obligatoire. » sur le champ heure (règle existante) ; la météo n'est cherchée qu'une fois l'heure saisie (« Indique d'abord une heure de départ valide. »).
- Tests : `SessionFormUnknownTimeTest` (CA1, CA3 avec 00:00 / 00:30 / 08:15, CA4, CA5, CA6), `SessionFormJScreenTest` (CA7 à 200 %, CA4 sur l'écran) ; adaptés (CA8) : `WeatherWindowFetchTest` (date seule : formulaire vide, pré-calcul à 09:00), `IntervalsPickQaTest` (tuile « par défaut » gardée, formulaire à heure vide). Tests BUG-115 et 023 inchangés et verts.
- Limite : une séance à date seule ouverte depuis l'accueil **avec** un pré-calcul s'affiche sur le résultat (022) calculé à 09:00 ; l'« Enregistrer » du résultat garde alors 09:00 (« Modifier les paramètres » montre l'aide). Sans pré-calcul, le formulaire s'ouvre et demande l'heure. Reste : CA9 (S25).
