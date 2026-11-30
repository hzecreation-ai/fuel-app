# Ticket 037 — Séance en cours : carte de la prise notifiée et compte à rebours négatif

- **Statut** : terminé — fusionné dans develop (PR #27, 30/11/2026)
- **Taille** : S
- **Dépendances** : 015 (écran Séance en cours)
- **Réf.** : docs/design/015-seance-en-cours.md, docs/design/principes.md (règles pour l'effort)

## Besoin (porteur)
Sur l'écran « Séance en cours », la carte du haut montre la prochaine prise (« Prochaine prise dans … »). Dès qu'une prise est notifiée, **la carte doit changer d'état** et le rester tant que l'athlète n'a pas appuyé sur « Pris » ou « Sauté ».

Dans cet état, au lieu d'afficher « MAINTENANT » (`live_now`), la carte affiche un **compte à rebours négatif**, c'est-à-dire le temps écoulé depuis la notification : « −0:45 », « −2:10 »…

## Critères d'acceptation
- [x] CA1 : quand une prise passe à l'état notifié (`FIRED`), la carte bascule dans un état « prise à prendre » visuellement distinct de l'attente : par exemple fond ou bordure ambre « ravito » (principes.md), titre « À prendre » et icône du produit. Elle montre le produit et la quantité, avec les boutons Pris et Sauté mis en avant.
- [x] CA2 : le chiffre géant affiche le temps écoulé depuis l'heure prévue de la prise, en négatif (« −m:ss », puis « −h:mm:ss » au-delà d'une heure), mis à jour chaque seconde. Les pauses sont décomptées : l'écart est figé pendant une pause.
- [x] CA3 : la carte revient à « Prochaine prise dans … » dès que la prise est marquée Pris ou Sauté, depuis l'écran ou depuis la notification (montre comprise). Avec « Annuler » (5 s), elle revient à l'état « à prendre ».
- [x] CA4 : si plusieurs prises sont en attente (aucune réponse donnée), la carte montre la plus ancienne et indique « +N en attente ». Les prises passées `MISSED` (règle des 5 min, 15 min en mode dégradé) ne restent pas en attente.
- [x] CA5 : lisible en moins de 2 s, sur fond noir. La couleur n'est jamais le seul signal : le texte « À prendre » et le signe « − » sont toujours présents.
- [x] CA6 : tests (bascule des états, compte négatif, pause, annuler, plusieurs prises en attente) ; captures `docs/captures/037-*.png`.

## Question pour le PO
Faut-il, au-delà d'un certain retard (par exemple 15 min), proposer « Sauté » par défaut ou un message « ne pas rattraper » ? Ce serait cohérent avec la règle des prises manquées du 015.

> Question laissée ouverte : rien n'est implémenté à ce sujet (décision du porteur : l'appli prescrit, ne contrôle pas ; la carte invite à répondre, sans jugement).

## Réalisation (développeur, 30/11/2026)
- **Modèle** (`feature/live/LiveSessionModel.kt`) : `IntakeCardState` (`UPCOMING`, `DUE`, `SUSPENDED`, `NONE`) et `LiveSessionUi.cardState(nowMs)` ; `DUE` dès que la prise courante est `FIRED` (ou son heure atteinte), y compris en pause. `LiveSessionModel.overdueMs` (temps de séance écoulé depuis l'heure prévue, figé en pause) et `formatOverdue` (« −m:ss », « −h:mm:ss », signe U+2212, secondes entières).
- **Écran** (`LiveSessionScreen.kt`) : la carte « À prendre » garde le fond ambre « ravito » et ajoute une **bordure claire de 4 dp**, le titre « À prendre », le compte négatif en 64 sp, l'icône du produit, le libellé et les apports ; pastille « +N en attente » quand d'autres prises notifiées attendent (la carte montre la plus ancienne). En pause, la carte reste « À prendre » avec l'écart figé et la mention « Rappels suspendus ». Pris / Sauté passent de 76 à 88 dp et « Sauté » prend un contour blanc dans cet état.
- La ligne « N prise(s) sans réponse » sous la carte est remplacée par la pastille « +N en attente » ; chaînes `live_now` et `live_unanswered` supprimées, `live_to_take` et `live_waiting` ajoutées.
- CA3 sans code dédié : la carte suit les statuts lus dans Room ; Pris/Sauté depuis l'écran, la notification ou la montre écrivent tous le statut via `LiveSessionController`, « Annuler » rétablit `FIRED`.
- CA4 : les prises `MISSED` (seules les `PENDING` le deviennent, règle des 5/15 min du contrôleur) ne sont ni affichées ni comptées.

## Tests
- `LiveSessionModelTest` : format négatif (0, 45 s, 2:10, 59:59, > 1 h, valeur négative), écart depuis l'heure prévue, figé en pause puis repris, bascule des états (FIRED → DUE, TAKEN/SKIPPED → UPCOMING, annuler → DUE, pause), plusieurs prises en attente avec `MISSED` exclue.
- `LiveSessionScreenTest` : carte « À prendre » (étiquette, −13:40, +1 en attente, icône, Pris ≥ 88 dp), carte en attente sans « À prendre », pause avec écart figé.
- `LiveSessionViewModelTest` (Room en mémoire, règle BUG-036) : Pris → carte en attente, Annuler → « À prendre », Sauté → carte en attente.
- `LiveDueCardCaptureTest` : `docs/captures/037-attente.png`, `037-a-prendre.png` (−2:10), `037-en-attente.png` (−40:35, +2 en attente), avec `FUEL_CAPTURES_DIR`.
- `spotlessCheck lint test assembleDebug` verts.

## Comment tester
1. Démarrer une séance avec un intervalle court (ou utiliser une séance en cours) et attendre le rappel d'une prise.
2. À la notification, l'écran Séance en cours montre « À prendre », la bordure claire et un compte « −0:01 », « −0:02 »… qui avance chaque seconde.
3. Pause : le compte se fige ; Reprendre : il repart de la même valeur.
4. Appuyer sur Pris (ou Sauté, ou l'action de la notification / de la montre) : retour à « Prochaine prise dans … ». « Annuler » dans les 5 s : retour à « À prendre ».
5. Laisser deux rappels sans réponse : la carte montre la plus ancienne et « +1 en attente ».

## Revue et QA (30/11/2026)

Une seule passe revue de code + QA (décision du porteur), sur `feature/037-carte-a-prendre` (4771062). Détail des cas : `docs/tests.md`, section 22.

**Verdict : favorable, aucun bug bloquant ni majeur.** Aucune fiche BUG ouverte.

### Revue de code
- `cardState` et `overdueMs` sont justes. L'écart est calculé en temps de séance : `elapsedMs` se fige en pause, et `pausedTotalMs` décale l'heure prévue après la reprise. Il est borné à 0 (jamais « −− »), y compris quand l'horloge murale est antérieure au départ. `DUE` couvre aussi une prise `PENDING` dont l'heure est passée sans notification (alarme en retard). Elle passera `MISSED` à l'arrivée de l'alarme au-delà de 5 min (15 min en mode dégradé) : règle du contrôleur, inchangée.
- Plusieurs prises en attente : `ReminderPlan.current` prend la plus ancienne `FIRED`. Pris sur celle-ci fait apparaître la suivante (toujours « À prendre »). « Annuler » rétablit l'ordre.
- Tick à la seconde : aucun nouveau minuteur, la route recompose déjà l'écran chaque seconde pour le chrono. Le coût ajouté est négligeable : `current` trie la liste des prises (une vingtaine d'éléments) 3 fois par seconde.
- Lisibilité : titre 22 sp, compte 64 sp à chiffres tabulaires, signe U+2212, pastille « +N en attente » au même contraste que la carte. « −1:05:00 » tient sur une ligne à 360 dp, même avec la police à 130 %. Pris et Sauté font 88 dp.
- Aucune mention d'IA dans le code, les chaînes ou les messages de commit.

### Remarques (non bloquantes)
1. **En pause, la carte affiche « À prendre » mais Pris et Sauté restent désactivés** (`LiveSessionScreen.kt`, `DecisionButtons` : `enabled = current != null && !paused`, comportement du 015 conservé). Pourtant, l'action « Pris » de la notification fonctionne en pause, car `LiveSessionController.decide` ne vérifie pas le statut. Cas réel : l'athlète s'arrête au café et mange son gel pendant la pause. Le PO ou le porteur doit trancher. Le comportement actuel est fixé par un test (`LiveDueCardScreenTest`).
2. **Les deux états de la carte se ressemblent au premier coup d'œil** : même fond ambre, même mise en page. Seuls la bordure claire de 4 dp, le titre et le signe « − » les distinguent (voir `037-attente.png` et `037-a-prendre.png`). C'est conforme au CA1 (« par exemple … bordure »), mais un fond inversé ou une icône d'alerte se verrait mieux en plein effort. Avis du designer ou du porteur bienvenu.
3. Le tableau des états du design 015 indique « Pause → carte prise : Rappels suspendus ». C'est désormais faux quand une prise attend une réponse : la carte affiche « À prendre » avec la mention « Rappels suspendus ». La maquette est à mettre à jour.
4. Lisibilité du code : `NextIntakeCard` reçoit `ui`, `current` et `state`, qui font doublon. Les branches `UPCOMING` et `DUE` testent `current != null`, déjà garanti par `cardState`. Dans `LiveSessionModelTest`, spotless a coupé `pausedAt = if (sessionStatus == SessionStatus.PAUSED)` sur plusieurs lignes, ce qui se lit mal. Cosmétique.

### QA — critères d'acceptation
| CA | Résultat | Preuve |
|---|---|---|
| CA1 | passe | `LiveSessionScreenTest` (étiquette, titre, icône, Pris ≥ 88 dp), capture `037-a-prendre.png` |
| CA2 | passe | `LiveSessionModelTest` (format, figé en pause, reprise, > 1 h), `LiveDueCardScreenTest` (−1:05:00 sur une ligne à 360 dp) |
| CA3 | passe à l'écran ; notification et montre non vérifiées sur appareil | `LiveSessionViewModelTest` (Room : Pris, Annuler, Sauté) ; la notification et la montre écrivent le même statut via `LiveSessionController` |
| CA4 | passe | `LiveSessionModelTest` (plus ancienne, `MISSED` exclue, Pris sur la plus ancienne ⇒ la suivante), `LiveDueCardScreenTest` (transition à l'écran, 12 prises en attente) |
| CA5 | passe | « À prendre » et « − » toujours présents (tests), captures sur fond noir |
| CA6 | passe | tests listés ; captures `docs/captures/037-*.png` générées hors dépôt (`captures/` est ignoré par git) |

Tests ajoutés par la QA :
- 5 cas dans `LiveSessionModelTest` : prise notifiée juste avant une pause, prise échue non notifiée, deux prises en attente puis Pris, Sauté et Annuler, retard > 1 h, horloge antérieure au départ ;
- `LiveDueCardScreenTest` : 4 cas sur un écran de 360 dp.

`./gradlew spotlessCheck lint test assembleDebug` : vert avant et après les ajouts.

Non vérifié : essai sur appareil (S25) et sur la montre, rendu en plein soleil.
