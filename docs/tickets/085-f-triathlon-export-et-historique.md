# Ticket 085-f — Triathlon : export et historique

- **Statut** : À faire
- **Taille** : S
- **Dépendances** : 085-b
- **Parent** : 085 (ADR 014 § 5), 017 (export)

## Objectif
Sauvegarder et restaurer les séances multisport ; les reconnaître dans l'historique.

## Critères d'acceptation
- [ ] `BACKUP_FORMAT_VERSION` reste 2 (décision du porteur du 09/12/2026, remplace le format 3 du 07/12) ; `schemaVersion` 10. Ajouts facultatifs : `format` et `segments` de la séance, `segmentPosition` des produits emportés et des prises ; jamais écrits pour une séance simple (`EncodeDefault.NEVER`, comme les champs de natation du 084-d) : l'export d'une séance simple est identique à celui du schéma 9.
- [ ] Import d'un fichier sans ces champs (formats 1 et 2, schémas ≤ 9) : `format = SINGLE`, aucun segment (tests sur fichiers de référence).
- [ ] Aller-retour export / import d'une séance multisport : segments, ordre, `startedAt`, `segmentPosition` et `inputsJson` identiques.
- [ ] Un fichier de schéma 10 est refusé proprement par une appli de schéma 9 (comportement actuel) : testé par `decode(texte, supportedSchemaVersion = 9)` → `FUTURE_VERSION`.
- [ ] Historique : une séance multisport est signalée comme triathlon avec sa durée totale.
