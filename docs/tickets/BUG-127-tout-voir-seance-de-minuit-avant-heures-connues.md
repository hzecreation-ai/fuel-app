# BUG-127 — « Tout voir » et « Choisir une séance Intervals.icu » : une séance sans heure (minuit pile) passe avant les séances à heure connue du même jour, à l'inverse de l'accueil

- **Statut** : corrigé (« Tout voir » au 064, liste de Nouvelle séance au 076) — vérifié en revue + QA du 076 (02/12/2026)
- **Gravité** : mineure (ordre incohérent entre deux écrans ; aucune information fausse, aucun calcul touché)
- **Trouvé** : revue + QA du 064 (02/12/2026), PR #91, `96e3b28`
- **Lié à** : BUG-115 (décision du PO E1/E2.2), 064, 026, 036

## Constat
Depuis le 064, une séance Intervals.icu posée à `00:00` pile (ou sans heure, `startTimeDefaulted`) est une séance à **heure inconnue** : l'heure n'est plus affichée sur les lignes de l'accueil, de « Tout voir » et de la liste « Choisir une séance Intervals.icu » de Nouvelle séance (`IntervalsRow` partagée, `UpcomingDays`).
- Sur l'accueil (`HomeWeekModel.ORDER`), le même jour, les heures connues passent **avant** l'heure inconnue (comme le bloc héros, E2.2).
- Dans « Tout voir » et la liste de Nouvelle séance (`UpcomingDays`, « dans l'ordre reçu »), l'ordre reste celui d'Intervals.icu : la séance de minuit est **en tête** du jour, avant la séance de 09:00, alors qu'elle ne montre plus d'heure. Une séance « sans heure » (09:00 par défaut) se glisse de même entre les séances de 08:00 et de 10:00 sans rien afficher.

Accessoire (même cause) : la description lue de la ligne (`spokenWorkout`) dit toujours « 0 h 00 » pour la séance de minuit, alors que la ligne n'affiche pas d'heure (la séance sans heure dit « 9 h 00 (heure par défaut) », ce qui reste juste pour la liste de Nouvelle séance, BUG-033 R3).

## Étapes
1. Intervals.icu connecté ; dimanche : « Rando de minuit » à `T00:00:00`, « Trail des crêtes » à 09:00.
2. Accueil : la ligne du trail (09:00) est au-dessus de « Rando de minuit » (sans heure).
3. « Tout voir » (et Nouvelle séance › Choisir une séance Intervals.icu) : « Rando de minuit » (sans heure) est au-dessus du trail de 09:00.

## Attendu
Même ordre partout : le même jour, heures connues d'abord (par heure), puis heures inconnues. Description lue sans « 0 h 00 » pour une heure inconnue (dire le jour seul, ou « heure par défaut » si on la garde).

## Obtenu
Capture QA : `064-qa-see_all-200.png` (dimanche 6 : « Rando de minuit » avant « Trail des crêtes · 09:00 »). L'accueil est dans le bon ordre (`HomeWeekQaTest`, test « BUG-115 a session at midnight comes after… »).

## Piste
Trier les séances de chaque jour dans `UpcomingDays` avec la même clé que `HomeWeekModel` (heure connue d'abord, `HomeHeadlineModel.timeUnknown`) ; dans `spokenWorkout`, ne pas lire l'heure si `timeUnknown` et pas `startTimeDefaulted`. À faire au 064 si le développeur repasse, sinon au 076 (liste de Nouvelle séance).

## Correction partielle (développeur, ticket 064, 02/12/2026)
- **« Tout voir »** : corrigé. `UpcomingDays(knownTimeFirst = true)` range chaque jour avec `UpcomingOrder.KNOWN_TIME_FIRST` (même règle que `HomeWeekModel`) ; `spokenWorkout` ne lit plus « 0 h 00 » pour une séance à minuit pile (le jour seul). Test : `HomeIntervalsLogoTest` (« See all … »).
- **« Choisir une séance Intervals.icu »** (Nouvelle séance, `IntervalsSection.kt`) : la lecture sans « 0 h 00 » s'applique déjà (fonction partagée) ; l'**ordre** reste celui reçu : **à faire au 076** (passer `knownTimeFirst = true` à `UpcomingDays`).

## Correction (développeur, ticket 076, 02/12/2026)
- **« Choisir une séance Intervals.icu »** (Nouvelle séance) : `IntervalsListContent` passe `knownTimeFirst = true` à `UpcomingDays` ; même ordre que l'accueil et « Tout voir ». Test : `IntervalsSectionJTest` (« BUG-127 the list puts a midnight session after known times… »). Capture : `docs/captures/076-liste-clair.png` (« Rando de minuit » après « VO2 » de 07:00).
