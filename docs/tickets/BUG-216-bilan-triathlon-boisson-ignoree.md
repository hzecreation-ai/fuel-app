# BUG-216 — Bilan d'un triathlon terminé : les boissons du vélo et de la course sont ignorées

- **Statut** : En revue (corrigé le 11/12/2026 sur la branche `feature/085-e-triathlon-seance-en-cours` ; trouvé à l'essai sur le S25)
- **Gravité** : majeure (bilan faux sur tout triathlon avec boisson : prévu, réalisé, « à la soif », g/h)
- **Ticket lié** : 085-e (séance en cours à segments), 085-f (historique), 028 (piste « boire en continu »), 071 (réalisé sur prévu)

## Constat
Triathlon M, ravito composé : vélo = boisson isotonique 750 mL (30 g / 500 mL) + pastilles de sel ; course = boisson 250 mL + pastilles de sel. Séance démarrée, « Je pars à vélo », « Je pars courir », arrêt après 3 min. Écran de fin et fiche de l'historique :
- « Glucides : 0 g réalisés sur 0 g prévus, Non prévu » ;
- « Eau : 0 mL réalisés, Bu à la soif, sans plan » ;
- « Sodium : 0 mg réalisés sur 800 mg prévus » (les 4 pastilles seules) ;
- « Prises marquées « Pris » : 0 sur 4 » ; « Glucides réalisés : 0 g/h (besoin calculé 25 g/h) » ;
- en bas : « La boisson n'est pas confirmée : elle est estimée au rythme prévu. »

## Attendu
Les boissons des segments comptent dans le prévu (glucides, eau, sodium) et dans le réalisé estimé « au rythme prévu », comme la boisson d'une séance simple.

## Cause
La fiche (et l'écran de fin, la liste de l'historique) est calculée par `recordOf(details, profile)` (`HistoryViewModels.kt`) avec la piste « boire en continu » de `LiveReminders.hydrationOf`. Depuis le 085-e, `hydrationOf` rend `null` pour un triathlon (garde voulue : une piste par segment, jamais celle du sport de la séance), mais le bilan n'avait pas d'autre source : les boissons d'un triathlon, qui ne sont pas des prises de l'échéancier, n'étaient comptées nulle part. Seules les prises unitaires (pastilles) restaient, d'où 0 g prévu, l'eau « à la soif » et 800 mg de sodium.

Référence (séance simple avec boisson, inchangée) : prévu = prises + boisson de la piste ; réalisé = prises « Pris » + boisson × (durée réelle / durée prévue, bornée à 1), libellée « estimée ».

## Correction
- `LiveReminders.triathlonHydrationOf(details, segments, profile)` (nouveau, extrait de `buildTriathlon`) : piste de chaque segment sportif avec rappels pendant l'effort qui boit en continu (vélo, course) — boissons emportées sur ce segment, durée et rythme du segment, réglages rendus par le moteur pour ce segment. **Source unique** des rappels (`buildTriathlon` l'appelle, comportement inchangé) et du bilan.
- `HistoryModel.triathlonRecordOf(details, hydrationByLeg)` (nouveau) : même calcul que la séance simple (cœur commun `recordOf` privé), avec la boisson de chaque segment dans le prévu, et dans le réalisé estimée au rythme prévu **du segment** sur le temps réellement passé dedans (axe `SegmentTimeline` de la séance en cours : appuis, passages automatiques, pauses), borné à sa durée prévue. Piste non prévue ignorée, comme en séance simple. Segment introuvable sur l'axe : part de la séance entière.
- `recordOf(details, profile)` : un triathlon passe par `triathlonRecordOf` ; une séance simple, natation seule comprise, par `HistoryModel.recordOf` comme avant (calcul inchangé, factorisé).
- `SessionDetails` (`:data`) : relation `segments` ajoutée (`@Relation` sur `session_segment`, défaut vide). **Hors du périmètre strict, signalé** : aucun changement de schéma ni de migration ; les requêtes `SessionDetails` lisent aussi les segments (et les flux Room se relancent quand un segment change). Nécessaire pour que la liste, la fiche et l'écran de fin aient les débuts de segment sans requête par séance.

### Cohérence avec D3 (« 0 sur 4 »)
Le compte reste « prises marquées « Pris » sur toutes les prises du plan » : une prise du vélo retirée par « Je pars courir » reste « prévue » (D3), reste dans le prévu (le plan entier, comme une séance simple arrêtée plus tôt, qui garde tout son prévu et affiche « plus courte que prévu ») et dans le « sur N ». Cohérent avec D3 ; testé. Rien tranché de neuf.

## Points pour le PO (à trancher, non tranchés)
1. **Prises retirées par « Je pars courir » dans le prévu** : elles comptent dans le prévu et dans « 0 sur N » (comme le plan), alors qu'elles n'ont jamais été prescrites pendant la séance. Alternative : les sortir du prévu et du compte (bilan « sur le plan réellement suivi »). Le choix actuel suit la séance simple.
2. **Boisson estimée sans appui** : un athlète qui n'appuie jamais a un axe décalé par la marge de la natation (+ 50 %) ; la boisson estimée de la course peut alors être inférieure à la boisson prévue même s'il a fini à l'heure prévue. Même axe que les rappels (085-e) ; à relire si l'on préfère, sans appui, l'axe prévu.

## Tests
`app/src/test/kotlin/app/fuel/reminders/TriathlonRecordDrinkTest.kt` (Robolectric, Room en mémoire, vrai contrôleur) :
- « S25 case » (reproduit le constat) : appuis à 1 et 2 min, arrêt à 3 min ⇒ prévu = boissons + 4 pastilles, eau et sodium plus « à la soif », boisson estimée = 1/75 du vélo + 1/52 de la course, glucides « de moins » (plus « Non prévu »), g/h > 0, « 0 sur 4 ». **Rouge avant** (dispatch d'origine remis à titre d'essai : 3 tests triathlon en échec), vert après.
- Triathlon fait comme prévu : toute la boisson estimée ; glucides et eau « Comme prévu » ; pastilles marquées « Pris » depuis la fiche ⇒ « Ravito pris comme prévu ».
- D3 : « Je pars courir » 30 min après le vélo, arrêt 10 min plus tard ⇒ statuts « Non confirmé », « prévue » (retirée), « Non confirmé », « Non confirmé » ; « 0 sur 4 » ; prévu = plan entier ; eau estimée = 30/75 du vélo + 10/52 de la course.
- Non-régression séance simple (vélo avec boisson, arrêtée à mi-parcours) : fiche identique à `HistoryModel.recordOf(details, hydrationOf(…))`, boisson estimée à 50 %.
- Non-régression natation seule : pas de piste, rien d'estimé, prévu seul.
- Existants inchangés et verts (`HistoryModelTest`, `SwimmingRecordTest`, `TriathlonRemindersTest`, `TriathlonLiveControllerTest`…).
- Suite complète JDK 21 verte : app 2 799 (201 ignorés), data 247 (1 ignoré), engine 744, network 153, 0 échec ; `spotlessCheck`, `:app:lintDebug`, `:engine:check`, `assembleDebug`, `assembleRelease` + `checkReleaseApiKeyEntryAbsent` (`INTERVALS_CLIENT_ID=fake-xxx`) verts.

## Comment tester
- `./gradlew :app:testDebugUnitTest --tests '*TriathlonRecordDrinkTest' --tests '*HistoryModelTest' --tests '*SwimmingRecordTest' --tests '*TriathlonRemindersTest' --tests '*TriathlonLiveControllerTest'`
- Sur le S25 : refaire le constat (triathlon M, boisson + pastilles au vélo et en course, « Je pars à vélo », « Je pars courir », arrêt après 3 min) : glucides « x g réalisés sur 60 g prévus » (60 g pour 1 L de boisson à 30 g / 500 mL), eau « sur 1 000 mL prévus » (plus « Bu à la soif »), sodium = pastilles + sel de la boisson, g/h non nul ; même bilan dans la fiche de l'historique et sur la ligne de la liste (mini-jauge des glucides). Puis une séance simple de vélo avec boisson et une natation seule : bilans inchangés.

## Fichiers modifiés
- `data/src/main/kotlin/app/fuel/data/db/entity/SessionDetails.kt` (relation `segments`)
- `app/src/main/kotlin/app/fuel/reminders/LiveReminders.kt` (`triathlonHydrationOf`, `buildTriathlon` l'utilise)
- `app/src/main/kotlin/app/fuel/feature/history/HistoryModel.kt` (`triathlonRecordOf`, cœur commun)
- `app/src/main/kotlin/app/fuel/feature/history/HistoryViewModels.kt` (`recordOf` selon le format)
- Tests : `app/src/test/kotlin/app/fuel/reminders/TriathlonRecordDrinkTest.kt` (nouveau)
