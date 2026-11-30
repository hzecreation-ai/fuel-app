# Ticket 037 — Séance en cours : carte de la prise notifiée et compte à rebours négatif

- **Statut** : en revue — demande du porteur (30/11/2026)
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
