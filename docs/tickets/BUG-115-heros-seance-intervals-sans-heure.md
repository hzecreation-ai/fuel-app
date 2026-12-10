# BUG-115 — Bloc héros : une séance Intervals.icu sans heure affiche un compte à rebours et un retard calculés sur 09:00, puis disparaît à 10:00

- **Statut** : en revue (corrigé au ticket 064, 02/12/2026)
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

## Décision du PO (02/12/2026)
Décision déléguée par le porteur. Elle complète les décisions D1 à D3 du 063 (qui restent valables pour les séances à heure connue). Tout reste calculé dans `HomeHeadlineModel` (pur, horloge et fuseau injectés) ; ni le mapper ni le formulaire ne changent.

**Pourquoi** : un sportif qui pose une séance « sur la journée » la fait quand il peut (midi, soir). Lui inventer un horaire, un compte à rebours, un retard puis la faire disparaître à 10:00 donne une information fausse et lui fait croire qu'il n'a rien à préparer, alors qu'il doit justement anticiper son ravito.

**E1 — Ce qu'est une « heure inconnue » au bloc héros** (séances Intervals.icu non enregistrées seulement) :
- `workout.startTimeDefaulted == true` (date seule, départ par défaut 09:00 du mapper, BUG-033) ;
- **ou** départ local exactement `00:00` (heure et minute nulles). Choix du projet [INCERTAIN] : dans Intervals.icu, une séance posée sur le calendrier sans heure précise arrive souvent à minuit ; une vraie séance qui part à 00:00 est rare (certaines épreuves de nuit). Le coût d'une erreur est faible dans ce sens (la vraie séance de minuit reste au héros toute la journée, sans heure) et fort dans l'autre (« Rien de prévu. » toute la journée). La décision du porteur du 30/11 (minuit = vraie heure **dans le mapper et le formulaire** : préremplissage 00:00) est inchangée ; seul l'accueil interprète minuit comme « heure inconnue ». Le porteur peut revenir sur ce point.
- Une séance de l'appli a toujours une heure connue (heure saisie ou confirmée dans le formulaire, qui signale déjà le départ par défaut, BUG-033) : non concernée, même à 00:00.

**E2 — Règle pour une séance à heure inconnue**
1. **Fin prévue = fin du jour calendaire** de la séance (début du jour suivant dans le fuseau de l'horloge, correct au changement d'heure), quelle que soit sa durée. Elle reste candidate toute la journée ; le lendemain elle n'est plus candidate (règle D2 « jour passé » inchangée).
2. **Ordre entre candidates** : on compare d'abord le **jour calendaire** ; le même jour, une séance à heure connue passe **avant** une séance à heure inconnue (elle est datée, donc plus urgente) ; ensuite les règles D1.4 inchangées. Quand la séance à heure connue est finie (fin prévue passée), la séance à heure inconnue du même jour prend le héros.
3. **Titre** : celui de D3 « Heure inconnue », inchangé : « Aujourd'hui, » / « Demain, » / « Samedi, » / « Lundi 15 déc., » puis le verbe du sport et la durée (« tu cours 1 h 30. »). Jamais d'heure, ni 09:00 ni 00:00.
4. **Sous-titre du bloc** (à la place du compte à rebours ou du retard) : le jour seulement, en minuscule, jamais d'heures ni de minutes : « aujourd'hui », « demain », puis « dans 3 jours » (pluriel existant `home_hero_in_days`). Exemple : « Course à pied · aujourd'hui · Intervals.icu ». Jamais « Prévue il y a… » ni « C'est l'heure ».
5. **« Et 1 autre séance … »** : une séance à heure inconnue compte comme les autres (même jour calendaire, fin prévue pas passée).
6. Actions du bloc inchangées (séance Intervals.icu non enregistrée : ouverture de la vignette, calcul direct, 022).

**Limite connue (hors périmètre)** : si le sportif enregistre la séance dans l'appli en gardant 09:00, elle devient une séance de l'appli à 09:00 (heure considérée comme confirmée). Pas de changement du modèle de données pour ce bug.

## Critères d'acceptation
Tests JVM de `HomeHeadlineModel.state` (horloge et fuseau `Europe/Paris` injectés), séance Intervals.icu non enregistrée, course à pied, 1 h 30, sauf mention contraire.
- [ ] CA1 : séance du jour sans heure (`startTimeDefaulted`) ; à 07:00, 09:30, 10:30 et 23:59 : au héros, titre « Aujourd'hui, » + « tu cours 1 h 30. » (heure nulle), sous-titre « aujourd'hui » (aucun compte à rebours ni retard). Le lendemain à 00:01 : plus au héros (« Rien de prévu. » si aucune autre candidate).
- [ ] CA2 : même séance posée à `T00:00:00` (`startTimeDefaulted = false`) : même résultat que CA1 aux mêmes heures, plus 01:45 (ne sort pas du héros à 00:00 + durée).
- [ ] CA3 : séance sans heure demain, maintenant 20:00 : titre « Demain, », sous-titre « demain » (pas « dans 13 h ») ; dans 3 jours : sous-titre « dans 3 jours ».
- [ ] CA4 : le même jour, séance de l'appli à 18:00 (1 h) et séance Intervals.icu sans heure : à 10:00, le héros est la séance de 18:00 avec « Et 1 autre séance aujourd'hui » ; à 19:01, le héros est la séance sans heure, sans ligne « Et … ».
- [ ] CA5 : la même chose avec une séance Intervals.icu à heure connue 18:00 à la place de la séance de l'appli (heure connue avant heure inconnue, quelle que soit la source).
- [ ] CA6 : séance sans heure aujourd'hui et séance à heure connue demain 08:00 : à 22:00, le héros reste la séance du jour (le jour calendaire passe d'abord).
- [ ] CA7 : non-régression : séance Intervals.icu à heure connue (08:30, 00:30, 00:01) et séance de l'appli à 00:00 gardent compte à rebours, « Prévue il y a … » et sortie à fin prévue (tests R3 du 063 inchangés et verts).
- [ ] CA8 : durée inconnue et heure inconnue ensemble : titre « Aujourd'hui, » + « tu cours. », sous-titre « aujourd'hui », au héros jusqu'à minuit (la règle des 60 min de D1.3 ne s'applique pas).
- [ ] CA9 : un test Compose du bloc vérifie le sous-titre « aujourd'hui » / « demain » (nouveaux textes dans `strings_home_j.xml`, tutoiement sans objet).

## Pistes
`HomeHeadlineModel.intervalsCandidate` : si `startTimeDefaulted`, `endMs` = début du jour suivant et `timing` en jours seulement (`HeroTiming.Countdown` avec `minutes` ignoré, ou un état `HeroTiming.Day`) ; test JVM des trois heures ci-dessus.

## Correction (développeur, ticket 064, 02/12/2026)
- `HomeHeadlineModel.timeUnknown(workout)` : heure inconnue = `startTimeDefaulted` **ou** départ local à 00:00 pile (E1) ; séances Intervals.icu seulement (une séance de l'appli garde son heure, même à 00:00).
- Heure inconnue : fin prévue = début du jour suivant dans le fuseau de l'horloge (E2.1) ; nouveau `HeroTiming.Day(days)` à la place du compte à rebours ou du retard (E2.4) ; ordre des candidates : jour calendaire, puis heure connue avant heure inconnue, puis D1.4 (E2.2). Titre inchangé (heure nulle). « Et 1 autre séance … » compte les séances à heure inconnue comme les autres (E2.5).
- `HeroBlock` : sous-titre « Course à pied · aujourd'hui · Intervals.icu », « demain », « dans 3 jours » (`home_hero_day_today`, `home_hero_day_tomorrow` dans `strings_home_j.xml`, pluriel `home_hero_in_days` existant).
- Liste de l'accueil et « Tout voir » (064) : la même séance s'affiche sans heure.
- Tests : `HomeHeadlineUnknownTimeTest` (CA1 à CA8, plus la nuit du changement d'heure d'octobre), `HomeWeekListTest` (CA9) ; tests R3 du 063 inchangés et verts (CA7).
