# BUG-219 — Triathlon en cours : « Pris » / « Sauté » affichés pendant la natation et les transitions

- **Statut** : En revue (corrigé le 11/12/2026 sur la branche `fix/217-220-triathlon-petits-defauts`)
- **Gravité** : mineure (boutons sans objet, risque d'appui involontaire)
- **Ticket lié** : 085-e (séance en cours d'un triathlon)

## Constat (essai sur le S25, develop 74d553a)
Triathlon démarré, en nageant : grande carte ambre « Prochaine prise dans 1:11:18 · Pastille de sel » et gros boutons « Pris » / « Sauté », alors que rien n'est à prendre avant le vélo.

## Cause
`ActiveContent` (`LiveSessionScreen.kt`) affichait toujours `NextIntakeCard` et `DecisionButtons`, quel que soit le segment en cours ; seul le bloc segment disait « Rien à prendre pendant la natation. ».

## Correction
- `LiveSessionUi.quietSegment(nowMs)` : vrai pour un triathlon démarré dont le segment en cours n'a pas de rappel (`LiveSegment.remindersDuringEffort` faux : natation, T1, T2) **et** dont la carte n'est pas « À prendre ». Toujours faux pour une séance simple, une natation seule (écran sans rappel, inchangé) et le mode « prête ».
- Dans ces segments : ni « Pris » ni « Sauté » ; la carte ambre est remplacée par une ligne sobre, sur le modèle de « Puis T1 dans … » du bloc segment : « Prochaine prise dans 1:11:18 · Pastille de sel » (`live_tri_next_intake`, texte secondaire, chiffres tabulaires). Cartes « Plus de prise prévue » et « Rappels suspendus » (pause) inchangées.
- Choix assumé : une prise **due** (rappel du vélo parti sans réponse au passage en T2) garde sa carte « À prendre » et ses boutons, pour pouvoir y répondre ; à confirmer par le PO.
- Le bouton « Je pars à vélo » / « Je pars courir » (≥ 48 dp, libellé = texte) est inchangé.

## Tests
- `TriathlonLiveScreenTest` « BUG-219 - swim… » : à 10 min de natation, ni « ✓ Pris » ni « Sauté », pas de carte ambre, ligne « Prochaine prise dans <compte à rebours> · Gel » ; bouton du sport suivant ≥ 48 dp.
- « BUG-219 - T1 after an overlong swim… » : en T1 (natation passée à sa limite), aucun bouton.
- « BUG-219 - T2 with the bike intake answered… » : en T2, aucun bouton, la ligne annonce la prise de la course.
- « BUG-219 - bike… » : sur le vélo, carte et boutons présents (non-régression) ; prise du vélo due en T2 ⇒ pas de mode sobre.
- « BUG-219 - single session and ready triathlon are never quiet ».
- Non-régression : tests existants de la séance en cours (`LiveSessionScreenTest`, `LiveDueCardScreenTest`, `LiveReadyScreenTest`, `SilentLiveContent…`).

## Comment tester
- `./gradlew :app:testDebugUnitTest --tests '*TriathlonLiveScreenTest'`
- Sur le S25 : triathlon M démarré ; en natation, plus de « Pris » / « Sauté », une ligne « Prochaine prise dans … · … » sous le bloc segment ; après « Je pars à vélo », carte ambre et boutons comme avant ; en T2 (vélo dépassé de 50 % sans appui), de nouveau la ligne sobre. Séance vélo simple et natation seule inchangées.

## Fichiers modifiés
- `app/src/main/kotlin/app/fuel/feature/live/LiveSessionModel.kt`, `LiveSessionScreen.kt`
- `app/src/main/res/values/strings_live_triathlon.xml`
- Tests : `app/src/test/kotlin/app/fuel/feature/live/TriathlonLiveScreenTest.kt`

## Revue + QA (11/12/2026)
**Verdict : vert pour l'écran ; deux défauts voisins ouverts (BUG-221, BUG-222), hors de cette correction.**
- Revue : `quietSegment` est faux pour une séance simple (`timeline` nulle), une natation seule (pas de chronologie : écran `silent` inchangé) et le mode « prête ». En natation, T1 et T2 : ni « Pris » ni « Sauté ». La ligne « Prochaine prise dans … · … » n'apparaît que pour une carte « à venir » ; en pause, la carte « Rappels suspendus » reste, sans boutons ; « Plus de prise prévue » reste aussi. Une prise due (`FIRED` ou heure atteinte) garde sa carte et ses boutons. Natation dépassée : les prises du vélo suivent le départ projeté du vélo, donc aucune n'est due pendant la natation (sondage à 40, 45, 47, 50 et 53 min avec une prise à vélo + 5 min : jamais due avant le vélo). Les seuls éléments actionnables restants (« Je pars à vélo » / « Je pars courir », Pause, Terminer) sont inchangés, ≥ 48 dp et libellés. La ligne sobre est un texte simple, pas une cible tactile.
- Recette PO (`docs/revues/2026-12-11-bug217-219-po.md` § 2), point de vigilance : la prise du vélo due en T2 n'est, après « Je pars courir », ni déplacée ni fusionnée avec la première prise de la course (test ajouté `TriathlonLiveScreenTest` « QA BUG-219 - bike intake still due after Je pars courir - neither moved nor merged into the run », OK). **Mais elle reste la carte « À prendre » pendant toute la course et masque la prise de la course** ⇒ **BUG-221** (mineure, comportement antérieur, du 085-e).
- **BUG-222** (mineure) : la notification de séance en cours garde les actions « Pris » / « Sauté » en natation et en transition (sondage : `[Pris, Sauté, Pause]` à 12 min de natation).
