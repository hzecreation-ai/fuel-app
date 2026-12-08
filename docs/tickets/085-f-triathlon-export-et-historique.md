# Ticket 085-f — Triathlon : export format 3 et historique

- **Statut** : À faire
- **Taille** : S
- **Dépendances** : 085-b
- **Parent** : 085 (ADR 014), 017 (export)

## Objectif
Sauvegarder et restaurer les séances multisport ; les reconnaître dans l'historique.

## Critères d'acceptation
- [ ] `BACKUP_FORMAT_VERSION` 2 → 3 ; chaque séance exportée porte `format` et `segments` (liste vide pour une séance simple).
- [ ] Import v1 et v2 : `upgradeToCurrentFormat` donne `format = SINGLE`, `segments = []` (tests sur fichiers de référence).
- [ ] Aller-retour export/import v3 d'une séance multisport : segments, ordre et `inputsJson` identiques.
- [ ] Une version antérieure refuse proprement un fichier v3 (comportement actuel conservé).
- [ ] Historique : une séance multisport est signalée comme triathlon avec sa durée totale.
