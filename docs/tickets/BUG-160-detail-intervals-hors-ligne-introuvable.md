# BUG-160 — Détail Intervals.icu hors ligne : « Séance introuvable… déplacée ou supprimée » au lieu de « hors ligne »

- **Statut** : à trier — trouvé à la revue + QA du 082 (02/12/2026)
- **Gravité** : mineure (message trompeur, aucune donnée perdue)
- **Lié à** : 082 (CA8, question ouverte 3), 022 (bandeau hors ligne, « Réessayer »)

## Constat
`IntervalsDetailViewModel` : si l'événement n'est pas en mémoire, il charge le mois de la séance ; quand ce chargement **échoue** (hors ligne, service indisponible, délai dépassé), `MonthSnapshot` porte `error` mais `workouts == null` et `loading == false`. L'état devient alors `IntervalsDetailUi(item = null, loading = false)`, affiché « Séance introuvable. Elle a peut-être été déplacée ou supprimée dans Intervals.icu. » L'erreur du mois n'est pas lue ; aucun « Réessayer ». En plus, le mois raté reste marqué « demandé » 15 min (`monthAttempts`) : rouvrir le détail ne relance rien tant que l'accueil n'a pas été actualisé.

## Étapes
1. Une séance de l'appli enregistrée depuis Intervals.icu, d'un mois que l'appli n'a pas encore chargé dans la session (ex. séance du mois prochain, ou appli relancée et accueil resté sur la Liste).
2. Mode avion.
3. « ⋮ » → « Voir la séance Intervals.icu ».

## Attendu
Le message du 022 hors ligne (« Pas de connexion… ») ou du service, avec « Réessayer » (chargement forcé du mois) ; « introuvable » seulement quand le mois a bien été reçu sans cet événement.

## Obtenu
« Séance introuvable. Elle a peut-être été déplacée ou supprimée dans Intervals.icu. »

## Piste
Exposer `months[mois].error` dans `IntervalsDetailUi` (ex. `error: UpcomingError?`), afficher `UpcomingErrorBanner`/message et un bouton qui appelle `loadMonth(mois, force = true)`. Test JVM : `MockIntervals` avec `UnknownHostException`, détail ouvert avec une date ⇒ erreur hors ligne, pas « introuvable ».
