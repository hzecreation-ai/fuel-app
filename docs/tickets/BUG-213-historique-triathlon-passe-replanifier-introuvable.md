# BUG-213 — Historique : un triathlon passé non démarré propose « Replanifier », qui répond « Cette séance n'existe plus. »

- **Statut** : corrigé (10/12/2026, développeur, branche du 085-d1) — en revue
- **Gravité** : mineure — **latente** (aucun triathlon en production avant le 085-d4). À corriger **avant le 085-d4**.
- **Lié à** : 085-d1 (`SessionReplanner` refuse un triathlon par `ReplanResult.NotFound`), 085-e (un triathlon ne peut pas démarrer), BUG-208 (même cas pour la natation)

## Constat
Un triathlon ne peut pas démarrer avant le 085-e (`SessionCapabilities.canStart` faux). Une fois sa date passée, il reste `PLANNED`. Dans l'historique :
- `HistoryModel.kindOf` le classe `NOT_STARTED` parce que `session.sport` (= vélo) a des rappels pendant l'effort (`remindersDuringEffort`) ; la fiche affiche « Pas démarrée » avec « Enregistrer comme faite » et **« Replanifier »** ;
- « Replanifier » appelle `SessionReplanner`, que le 085-d1 fait répondre `NotFound` pour un triathlon (refus voulu, architecte § 7) → `ReplanFailure.NOT_FOUND` → « Cette séance n'existe plus. », bouton désactivé.

L'action proposée échoue toujours, avec un message faux (la séance existe).

## Étapes
1. Enregistrer un triathlon (par les tests) prévu hier.
2. Historique › ouvrir la fiche du triathlon › « Replanifier » › choisir un départ à venir › valider.

## Attendu
Pas de « Replanifier » pour un triathlon tant que la replanification ne sait pas le traiter (ou une replanification qui garde ses segments) ; jamais « Cette séance n'existe plus. » pour une séance présente. À trancher avec le PO : un triathlon passé jamais démarré est-il « Pas démarré » (comme un vélo) ou « Terminé » (comme la natation, BUG-208) tant que le 085-e n'existe pas.

## Obtenu
« Replanifier » proposé ; la validation affiche « Cette séance n'existe plus. ».

## Piste
Lire un prédicat de `SessionCapabilities` (par ex. `canReplan = readsAsSingle`) dans `NotStartedBlock` ; `tracksIntakes` / `kindOf` à revoir pour `MULTISPORT` (ils lisent `session.sport`). Test JVM sur `HistoryModel` avec une séance `MULTISPORT` passée.

## Correction (développeur, 10/12/2026)
- `SessionCapabilities.canReplan(session)` (= `readsAsSingle`) : la fiche d'un triathlon « Pas démarrée » ne propose plus « Replanifier », seulement « Enregistrer comme faite » (pleine largeur, ≥ 48 dp). Le message faux « Cette séance n'existe plus. » ne peut plus apparaître.
- Classement inchangé : un triathlon passé non démarré reste « Pas démarré » (comme un vélo : il aura des rappels au 085-e). **Point laissé au PO** (« Pas démarré » ou « Terminé » comme la natation, BUG-208) ; une replanification qui garde les segments relève d'un ticket ultérieur.
- Tests : `ReplanScreenTest` (« BUG-213 a not started triathlon offers record as done only »), `MultisportElsewhereTest` (`canReplan` faux).
