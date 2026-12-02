# BUG-115 — Bloc héros : une séance Intervals.icu sans heure affiche un compte à rebours et un retard calculés sur 09:00, puis disparaît à 10:00

- **Statut** : à trancher (PO), puis à faire
- **Gravité** : mineure (information fausse affichée, la séance reste dans « Séances à venir » ; aucun calcul ni besoin faussé)
- **Trouvé** : revue + QA du 063 (02/12/2026), PR #82, `9808d54`
- **Lié à** : 063 (D1.3, D2, D3 « Heure inconnue »), BUG-033 (départ par défaut 09:00 d'un événement sans heure), 022, 064

## Constat
Une séance Intervals.icu **sans heure** (date seule, `startTimeDefaulted = true`) reçoit du mapper un départ par défaut à **09:00** (BUG-033). `HomeHeadlineModel` traite cette heure inventée comme une vraie heure :
- le titre est juste (« Aujourd'hui, tu cours 1 h 30. », l'heure est bien masquée, D3) ;
- mais le sous-titre du bloc héros affiche un **compte à rebours vers 09:00** (« Course à pied · dans 2 h · Intervals.icu » à 07:00) puis un **retard** (« Prévue il y a 30 min » à 09:30), alors que le sportif n'a donné aucune heure ;
- et la séance **quitte le héros** à 09:00 + durée (ou 10:00 si la durée est inconnue, D1.3) : à 10:30, le titre dit « Rien de prévu. » alors que la séance du jour, qu'il fera peut-être le soir, est encore affichée dans les vignettes dessous.

Les décisions du PO (D1.3, D2) parlent de la durée inconnue, pas de l'heure inconnue.

## Étapes
1. Intervals.icu connecté ; une séance planifiée aujourd'hui **sans heure**, 1 h 30, non enregistrée dans l'appli ; aucune autre séance.
2. Ouvrir l'accueil à 07:00, puis à 09:30, puis à 10:30.

## Attendu (proposition, à trancher par le PO)
- Pas de compte à rebours ni de « Prévue il y a… » pour une heure inconnue : sous-titre « Course à pied · aujourd'hui » / « demain » / « dans 3 jours » (en jours seulement).
- La séance sans heure reste candidate **toute la journée** (fin prévue = fin du jour calendaire), comme une séance « du jour ».

## Obtenu
- 07:00 : « dans 2 h » ; 09:30 : « Prévue il y a 30 min » ; 10:30 : « Rien de prévu. ».
- Vérifié par un test JVM jetable sur `HomeHeadlineModel.state` (`timing` = `Countdown(120, 0)` à 07:00, `Late(30)` à 09:30, `Headline.Empty` à 10:30).

## Remarque pour le PO
Le mapper garde aussi `T00:00:00` comme vraie heure (décision du porteur du 30/11). Une séance Intervals.icu planifiée « à minuit » (fréquent quand on pose une séance sur le calendrier sans heure précise) sort donc du héros dès 00:00 + durée : le jour même, l'accueil dit « Rien de prévu. ». À confirmer que c'est voulu.

## Pistes
`HomeHeadlineModel.intervalsCandidate` : si `startTimeDefaulted`, `endMs` = début du jour suivant et `timing` en jours seulement (`HeroTiming.Countdown` avec `minutes` ignoré, ou un état `HeroTiming.Day`) ; test JVM des trois heures ci-dessus.
