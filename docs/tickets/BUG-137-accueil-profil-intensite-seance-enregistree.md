# BUG-137 — Accueil : pas de profil d'intensité sur une séance enregistrée venue d'Intervals.icu

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue — signalé par le porteur sur le S25 (02/12/2026)
- **Gravité** : mineure
- **Lié à** : 064 (lignes « Cette semaine »), 026 (profil d'intensité)

## Constat
Dans « Cette semaine », une séance **enregistrée dans l'appli** et venue d'Intervals.icu (ex. « Endurance + Strides 55min », pastille « À composer ») n'affiche pas son profil d'intensité, alors que « Tout voir » l'affiche et que les séances Intervals.icu non enregistrées l'ont.

## Attendu
- Toute ligne de séance (appli ou Intervals.icu) qui a des étapes d'intensité affiche son profil, comme au 026, dans « Cette semaine » et « Tout voir ».
- Une séance sans étapes n'affiche rien.

## Critères d'acceptation
- [ ] CA1 : séance de l'appli importée d'Intervals.icu avec étapes ⇒ profil visible sur sa ligne.
- [ ] CA2 : séance sans étapes ⇒ aucun profil.
- [ ] CA3 : police 200 % sur 360 dp : rien de rogné.

## Même capture : départ « 00:00 »
Une séance Intervals.icu posée sans heure puis **enregistrée** dans l'appli s'affiche « 00:00 » (ou 09:00 par défaut). La règle BUG-115 (heure inconnue) ne couvre que les séances non enregistrées. À vérifier : si l'enregistrement garde l'information « heure inconnue » (`startTimeDefaulted` ou équivalent), l'afficher sans heure ; sinon, le noter pour le PO (limite connue de BUG-115).

## Réalisation (développeur, 02/12/2026)

**Cause** : la ligne d'une séance de l'appli (`AppRow`) ne dessinait jamais de profil ; seule la ligne Intervals.icu (`IntervalsRow`, aussi utilisée par « Tout voir ») le faisait. Une fois la séance enregistrée, sa ligne Intervals.icu est masquée (pas de doublon, 064) et le profil disparaissait avec elle.

**Correction** (affichage seulement, aucune donnée ni ViewModel modifiés) :
- `UpcomingTiles.kt` : `stepsBySavedSession(items)` (pure) associe l'id de chaque séance enregistrée aux étapes de son événement Intervals.icu, lues dans la liste des séances à venir déjà chargée (aucune requête de plus) ; `AppRow` reçoit ces étapes (`segments`) et dessine le même `WorkoutChart` que le 026, sous la pastille. Sans étapes : rien.
- `UpcomingSection.kt` : `HomeWeekSection` calcule la correspondance (`remember(ui.items)`) et la passe à chaque ligne de l'appli.
- Le profil est aussi lu (« profil zone 2, jusqu'à zone 5 ») avec la ligne, comme au 026.

**Limite** : le profil vient de la liste Intervals.icu ; hors ligne sans liste reçue (ou si l'événement a été supprimé d'Intervals.icu), la ligne de la séance enregistrée n'a pas de profil. Le bloc héros (séance de l'appli) n'affiche toujours pas de profil : hors périmètre du constat, à demander si voulu.

### Départ « 00:00 » / « 09:00 » d'une séance enregistrée sans heure : non corrigé, décision PO demandée
Vérification : **l'enregistrement perd l'information « heure inconnue »**.
- Le mapper (`PlannedWorkoutMapper`) pose 09:00 sur un événement à date seule (`startTimeDefaulted = true`) ; un événement à `T00:00:00` garde 00:00 (décision du porteur du 30/11).
- Le formulaire reçoit `startTimeDefaulted` (aide « heure par défaut ») mais `SessionEntity` n'a qu'un `plannedStartAt` (epoch ms) : rien ne dit ensuite que 09:00 ou 00:00 n'a pas été choisi. `HomeHeadlineModel.timeUnknown` ne s'applique qu'aux `PlannedWorkout` ; la règle E1 dit « une séance de l'appli a toujours une heure connue », et `WeekRow.App.time` n'est pas nullable.
- Conformément à la consigne, **le modèle de données n'a pas été modifié**.

Options pour le PO / l'architecte :
1. **Donnée (propre)** : colonne `startTimeUnknown` (booléen) dans `SessionEntity` + migration Room, renseignée à l'enregistrement si l'heure pré-remplie par défaut n'a pas été changée, effacée si l'utilisateur modifie l'heure ; puis `WeekRow.App.time` nullable, bloc héros et lignes sans heure (règle BUG-115). Touche `data`, le formulaire, `HomeWeekModel`, `HomeHeadlineModel` et la règle E1.
2. **Déduction à l'affichage (sans donnée)** : si l'événement lié (même `savedSessionId`) est présent dans la liste, a une heure inconnue et la même date-heure que la séance, ne pas afficher l'heure. Fragile : ne marche pas hors ligne sans liste, ne distingue pas un 09:00 choisi exprès, et le tri et le bloc héros resteraient sur l'heure enregistrée (incohérence entre héros et lignes).
3. **Garder tel quel** (limite connue de BUG-115) : l'heure affichée est celle enregistrée, modifiable par « Modifier la séance ».

Recommandation du développeur : option 1 si le PO veut corriger, sinon option 3.

### Comment tester
- `./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.home.HomeWeekRowsFixTest"` : correspondance pure (étapes ou rien), CA1 (une seule ligne, profil affiché), CA2 (événement sans étapes et séance manuelle : aucun profil), CA3 (police 200 %, 360 dp : profil affiché, large).
- Captures : `FUEL_CAPTURES_DIR=<chemin absolu>` puis `HomeWeekRowsFixCaptureTest` → `docs/captures/BUG-137-139-{avant,apres}-{clair,sombre,200}.png`.
- Sur téléphone : enregistrer une séance Intervals.icu à étapes sans composer le ravito ; « Cette semaine » montre « À composer » et le profil sous la pastille.

Libellés renommés : aucun. Tests retirés : aucun.

## Revue + QA (02/12/2026)

Verdict : **validé** (PR #97, tête `67284c9`). Détail : `docs/tests.md` §67.
- CA1, CA2, CA3 : OK (tests du développeur + `HomeWeekRowsFixQaTest`, captures relues).
- Cas limites : événement supprimé d'Intervals.icu, hors ligne sans liste, sans clé ⇒ ligne sans profil ; hors ligne avec liste ⇒ profil gardé ; deux séances liées au même événement ⇒ seule la plus récente a le profil (limite acceptée, cas rare) ; aucune requête réseau de plus.
- Code : affichage seulement, aucun ViewModel, modèle ni donnée touché, jetons du thème, aucun test retiré.
- Analyse « 00:00 » : juste. Précision pour le PO : le cas « 00:00 » du porteur est un événement à minuit pile (`startTimeDefaulted` faux) ; l'option 1 doit s'appuyer sur `HomeHeadlineModel.timeUnknown` (date seule ou minuit) et pas seulement sur `startTimeDefaulted`, sinon elle ne corrige que le cas 09:00.
- Aucun bug ouvert. Reste à voir sur le S25 : profil sous « À composer » d'une vraie séance enregistrée.
