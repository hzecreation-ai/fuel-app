# BUG-033 — Météo : revoir la récupération et tenir compte de l'heure de départ (et de la durée)

- **Statut** : en revue (30/11/2026, retours de revue + QA corrigés : BUG-044 à BUG-047, R1, R2, R3, R6) — signalé par le porteur en test sur S25 (29/11/2026) ; décisions du porteur du 30/11 appliquées (fenêtre validée, minuit gardé, départ décalé ⇒ nouvelle prévision)
- **Gravité** : majeure (les besoins en eau/sodium dépendent de la météo)
- **Lié à** : 011 (Open-Meteo), 018/022 (séances Intervals : `start_date_local`), 025 (pré-calcul), 023 (modification du départ)

## Constat
Le porteur demande de revoir la récupération de la météo et de prendre en compte l'heure de départ de l'activité.

## À vérifier / corriger
- [x] CA1 : la prévision utilisée correspond **au jour et à l'heure de départ de la séance** dans tous les parcours : saisie manuelle (jour + heure), séance Intervals.icu (date/heure planifiée de l'événement, fuseau local), pré-calcul de l'accueil (025), modification d'une séance (023) — et jamais à « maintenant ». Si l'événement Intervals n'a pas d'heure (journée entière), utiliser une heure par défaut documentée (ex. 09:00) et l'afficher.
- [x] CA2 (validé par le porteur le 30/11) : tenir compte de la **durée** : température et humidité **sur toute la fenêtre départ → fin** (ex. moyenne et maximum horaires), et non une seule heure ; les besoins utilisent une valeur représentative (proposition : moyenne pondérée, avertissement chaleur sur le maximum) — à faire valider par le PO/porteur.
- [x] CA3 : l'écran affiche clairement « Météo prévue de 10:00 à 12:30 : 18–24 °C, 60 % » et la source (auto/manuel) ; changer le départ ou la durée relance la récupération (BUG-019 conservé).
- [x] CA4 : départ au-delà de l'horizon (16 jours) ou passé : messages existants (BUG-022) ; pas de requête inutile.
- [x] Tests : fuseau, heure Intervals, journée entière, fenêtre multi-heures, changement de départ/durée.

## Correction (développeur, 30/11/2026)

### CA1 — jour et heure de départ, dans tous les parcours
- Saisie manuelle, Intervals.icu (liste du 018 et ouverture directe du 022), pré-calcul de l'accueil (025) et modification (023) passent tous par `SessionForm.startAtMillis` (jour + heure saisis, fuseau de l'appareil) : jamais « maintenant ».
- Intervals.icu : `start_date_local` est une heure **locale** ; elle est convertie dans le fuseau de l'appareil (test : 07:00 à New York ⇒ 12:00 UTC).
- **Événement sans heure** (date seule `2026-11-27` ; une heure à minuit `T00:00:00` reste 00:00, décision du porteur du 30/11) : départ à **09:00** heure locale (`PlannedWorkoutMapper.DEFAULT_START_TIME`), drapeau `PlannedWorkout.startTimeDefaulted`. Sous le champ Heure : « Heure non précisée dans Intervals.icu : départ à 09:00 par défaut, modifiable. » (disparaît dès que l'heure est changée). Auparavant, la date seule n'était pas lue du tout (départ inconnu).

### CA2 — fenêtre départ → fin (**validé par le porteur le 30/11/2026** : moyenne pondérée pour les besoins, maximum pour l'alerte chaleur)
- Requête Open-Meteo jusqu'à l'heure de fin (`forecast_hours` couvre la fin), une seule requête.
- Chaque valeur horaire vaut pour l'heure centrée sur son créneau (t − 30 min ; t + 30 min) ; son **poids** = durée de cette heure comprise dans la séance. Ex. 10:00 → 12:30 : 10 h pèse 30 min, 11 h et 12 h 60 min chacune.
- **Besoins** : température et humidité = **moyennes pondérées** (champs du formulaire, modifiables).
- **Avertissement chaleur** : évalué aussi sur **l'heure la plus chaude** de la fenêtre (température et humidité de ce créneau), mêmes seuils qu'avant (≥ 30 °C, ou ≥ 27 °C et ≥ 70 %). La sudation n'est pas calculée sur le maximum. Nouveaux champs facultatifs `HydrationInput.peakTemperatureCelsius / peakRelativeHumidityPercent` (moteur) et `SessionRequest.peak…` (gardés dans l'entrée moteur enregistrée, donc relus en modification) ; ignorés dès que la météo est saisie à la main ou périmée.
- Créneaux manquants ou `null` (fin d'horizon) : ignorés si au moins la moitié de la fenêtre reste couverte, sinon « Pas de prévision disponible » (une moyenne sur une petite partie de la séance serait trompeuse).
- Sans durée (trail estimé sur la distance) : heure de départ seule, comme avant.

### CA3 — affichage et relance
- Sous les champs : « Météo prévue de 10:00 à 12:30 : 18–24 °C, 58 %. Moyennes utilisées pour le calcul, modifiables. » + attribution Open-Meteo. Météo saisie : « Météo saisie à la main. » Capture : `docs/captures/BUG-033-meteo-fenetre.png` (dossier ignoré par git, régénérable : `FUEL_CAPTURES_DIR=… gradlew :app:testDebugUnitTest --tests "*WeatherWindowCaptureTest"`).
- La prévision est liée au départ **et à la durée** (`SessionForm.weatherWindowKey`). Les changer : passage immédiat en `MANUAL` avec « Départ modifié… » (BUG-019 conservé), puis **nouvelle récupération automatique** après 1,5 s sans saisie, si la position est déjà autorisée (aucune boîte de dialogue) ; sinon le message reste. Revenir à la fenêtre d'origine annule la relance. Une seule requête pour une heure tapée chiffre par chiffre.

### CA4
Inchangé : horizon jugé sur le **départ** avant toute position ni requête (messages BUG-022) ; testé avec la nouvelle API.

### Fichiers
- `network/.../weather/WeatherProvider.kt` : `WeatherForecast` (min, pic, humidité au pic ; valeurs par défaut compatibles), `forecastFor(lat, lon, départ, durée)` (par défaut : `forecastAt`).
- `network/.../weather/OpenMeteoClient.kt` : `forecastFor`, `forecast_hours` jusqu'à la fin.
- `network/.../weather/WeatherWindow.kt` (nouveau) : calcul pondéré, pur.
- `network/.../intervals/PlannedWorkoutMapper.kt` : date seule ⇒ 09:00 (minuit gardé), `startTimeDefaulted`.
- `engine/.../hydration/HydrationInput.kt`, `HydrationCalculator.kt` : pic pour l'avertissement chaleur.
- `app/.../session/SessionCalculator.kt` (`SessionRequest.peak…`), `SessionForm.kt` (`ForecastWindow`, `withForecast`, `endAtMillis`, `weatherWindowKey`, `defaultedStartTimeText`, `summary`), `IntervalsPick.kt`, `SessionEditing.kt`, `SessionPrecalculator.kt`, `NewSessionViewModel.kt` (fenêtre, relance), `NewSessionScreens.kt`, `WeatherSection.kt`, `res/values/strings_session.xml`.
- Tests : `network/.../weather/WeatherWindowTest.kt` (6), `network/.../intervals/StartTimeDefaultTest.kt` (3), `engine/.../HydrationCalculatorTest.kt` (+1), `app/.../session/WeatherWindowFetchTest.kt` (8 : fenêtre, moyenne/pic, changement de durée, de départ, sans permission, fuseau, journée entière, pré-calcul), `app/.../session/WeatherWindowCaptureTest.kt` (capture).
- Hors périmètre strict, signalé : `network/.../intervals/IntervalsClientQaTest.kt` (QA) attendait un départ `null` pour une date seule ; assertion mise à jour (09:00, signalé).

### Comment tester
- `gradlew spotlessCheck lint test assembleDebug` (vert).
- Sur appareil : Nouvelle séance, 10:00, 2 h 30, « Récupérer la météo » ⇒ « Météo prévue de 10:00 à 12:30 : … ». Changer la durée en 4 h ⇒ « Départ modifié… » puis, 1,5 s après, « … de 10:00 à 14:00 ». Séance Intervals.icu sans heure ⇒ 09:00 et le message sous l'heure.

## Revue et QA (30/11/2026, une seule passe, sur 1129217)

**Verdict : changements demandés.** Suite `spotlessCheck lint test assembleDebug` verte avant et après les ajouts QA (1 144 tests, dont 5 nouveaux `@Ignore` liés aux bugs ci-dessous). Détail des cas : `docs/tests.md` §23.

### Critères d'acceptation
| CA | Verdict | Détail |
|---|---|---|
| CA1 | OK | Saisie, Intervals (fuseau local, `00:30` gardé, minuit / date seule ⇒ 09:00 + message), pré-calcul, modification : jamais « maintenant ». Voir R3, R4. |
| CA2 | OK techniquement, **choix à valider PO / porteur** | Poids, bornes, demi-heures, minuit, changement d'heure, seuil 50 % vérifiés. |
| CA3 | Partiel | Affichage et relance conformes dans le cas nominal. Défauts : BUG-045 (pas de relance si la fenêtre change pendant la 1re récupération ; relances à chaque saisie hors ligne), BUG-046 (relance appliquée après « Calculer »), R1, R2. |
| CA4 | OK, un cas limite | Horizon jugé sur le départ, aucune requête au-delà / passé. BUG-047 : départ dans les dernières heures de l'horizon, fin au-delà ⇒ requête inutile. |
| Tests | OK | Complétés par la QA (minuit, changement d'heure, 15 j 23 h, durée modifiée pendant une requête, Intervals 00:30). |

### Bugs ouverts
- **BUG-044** (moyenne) — séance enregistrée : décaler seulement le départ sans nouvelle prévision donne `TARGETS` (pic retiré de l'entrée moteur, `SessionForm.kt:283-284` vs `SessionEditing.kt:36`) ⇒ confirmation d'effacement des horaires ; régression 023 CA3.
- **BUG-045** (mineure) — relance automatique : à chaque saisie tant que la prévision reste périmée (hors ligne), et absente si la fenêtre change pendant la 1re récupération (`NewSessionViewModel.kt:676-687`).
- **BUG-046** (moyenne) — relance appliquée au formulaire après « Calculer » : résultat 21,2 °C, formulaire 26 °C `AUTO`, séance enregistrée `AUTO` avec des valeurs d'une autre fenêtre (`NewSessionViewModel.kt:676-687`, `:710`).
- **BUG-047** (mineure) — fin hors horizon : requête dont l'échec est connu d'avance (`OpenMeteoClient.kt:70-73`).

### Remarques (sans fiche, à arbitrer)
- **R1** — Modification (023) : `forecastWindow` n'est ni enregistré ni reconstruit (`SessionEditing.kt:97`) ⇒ le texte affiché redevient « Prévision pour l'heure de départ, modifiable. » (`strings_session.xml:103`), faux depuis BUG-033.
- **R2** — Durée seule changée : message « Départ modifié : … » (`strings_session.xml:122`) ; proposer « Départ ou durée modifiés ».
- **R3** — Les vignettes de l'accueil (`UpcomingTiles.kt:190`) et la liste Intervals (`IntervalsSection.kt:169`) affichent 09:00 pour une séance sans heure, sans dire que c'est un défaut.
- **R4** (levée le 30/11 : minuit gardé, voir « Décisions du porteur ») — « Minuit = sans heure » : une vraie séance à 00:00 passe à 09:00 (message affiché, modifiable) : risque faible, documenté. Effet de bord : une séance sans heure du jour, consultée après 10:00, a un départ « passé » ⇒ pas de météo au pré-calcul de l'accueil (message BUG-022). À trancher par le PO.
- **R5** — Humidité inconnue à l'heure la plus chaude : l'avertissement prend l'humidité moyenne (`HydrationCalculator.kt:457`) ; acceptable.
- **R6** — `ENGINE_VERSION` inchangé alors que la règle d'avertissement chaleur s'étend au pic : sans effet sur les entrées existantes (pic `null`), à noter pour la traçabilité.

### Points vérifiés sans défaut
Rétrocompatibilité des entrées enregistrées et format d'export 017 inchangé ; relance sans boîte de dialogue de permission, position approximative seulement ; anti-rebond 1,5 s (une requête pour une heure tapée chiffre par chiffre) ; BUG-019, BUG-020 et BUG-022 conservés (tests existants verts) ; aucune mention d'IA dans le code, les messages de commit ni la fiche.

### Non vérifié
Aucun essai sur appareil (S25).

## Correction des retours de revue et QA (développeur, 30/11/2026)
- **BUG-044** : *remplacé par la décision du porteur, voir plus bas.*
- **BUG-045** : une seule relance automatique par fenêtre tentée (`lastFetchWindowKey`). Relance aussi quand la fenêtre change pendant la 1re récupération. Jamais par-dessus une météo saisie à la main.
- **BUG-046** : un calcul réussi annule la relance en attente. Pas de relance hors du formulaire ; une réponse arrivée sur le résultat est ignorée. « Modifier les paramètres » relance si besoin.
- **BUG-047** : `WeatherProvider.coverage(départ, durée)`. Une séance couverte à moins de 50 % par l'horizon donne le message d'horizon, sans position ni requête (formulaire, pré-calcul, client).
- **R1** : en modification, la fenêtre est reconstruite (départ et fin enregistrés, moyenne et humidité) : « Météo prévue de 10:00 à 12:30 : 24,5 °C, 60 %. » L'écart horaire n'étant pas enregistré, la moyenne est affichée. Texte de repli « Prévision pour la séance, modifiable. »
- **R2** : « Durée modifiée : récupérez à nouveau la météo, ou vérifiez les valeurs. » quand seule la durée change (sous les champs et quand une réponse est ignorée).
- **R3** : liste Intervals « jeu. 27 nov. · 09:00 (heure par défaut) » et description vocale des vignettes « … 9 h 00 (heure par défaut). » (les vignettes n'affichent pas l'heure à l'écran).
- **R6** : `ENGINE_VERSION` passe à 4 (convention ADR 006 : changement de règle du moteur, ici l'avertissement chaleur sur le pic ; sans pic, résultat identique à la v3).
- R4, R5 : inchangés, comme demandé.
- Tests QA réactivés (5). Deux tests QA ont été adaptés au comportement corrigé : `departure in 15 days 23 h with the end beyond the horizon` (6 h ⇒ `TOO_FAR`, plafond 384 vérifié avec 1 h) et `duration changed during the very first request` (réponse ignorée vérifiée avant la relance, puis prévision 4 h appliquée). Ajout : `SessionEditingTest` (+2). `docs/tests.md` : section renumérotée §23 (la §22 est prise par le 037 sur une autre branche).

## Décisions du porteur appliquées (30/11/2026)
1. **Départ seul décalé** : la météo est relancée (prévision du nouveau créneau), puis le calcul est refait. « Calculer » récupère d'abord la prévision si la fenêtre a changé. Le pic n'est plus gardé avec une prévision périmée (`peak…` seulement en source `AUTO`). Pour une séance enregistrée, des valeurs identiques donnent `START_ONLY` et des valeurs changées donnent `TARGETS`, avec la proposition de réinitialiser les horaires (comportement 023, accepté). Détail dans BUG-044.
2. **Fenêtre** validée : moyenne horaire pondérée pour les besoins, maximum (heure la plus chaude) pour l'alerte chaleur.
3. **Minuit** : un événement Intervals.icu à `T00:00:00` garde 00:00. Seule une date sans heure passe à 09:00 par défaut, avec le message. R4 est donc levée, son effet de bord compris : une séance « sans heure » de minuit n'est plus déplacée à 09:00. Tests : `StartTimeDefaultTest`, `StartTimeDefaultQaTest` (cas « minuit = journée entière » remplacé).
4. `docs/tests.md` : section renumérotée §24 après fusion de `develop` (§22 = 037, §23 = 038).
