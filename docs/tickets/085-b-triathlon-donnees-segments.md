# Ticket 085-b — Triathlon : données des segments et migration Room 9 → 10

- **Statut** : À faire
- **Taille** : M
- **Dépendances** : 085-a
- **Parent** : 085 (ADR 014 § 1)

## Objectif
Ajouter la table `session_segment`, la colonne `session.format` et les colonnes `segmentPosition` de `session_item` et `scheduled_intake`, avec migration Room 9 → 10, DAO et dépôt.

## Critères d'acceptation
- [ ] Table `session_segment` conforme à l'ADR 014 § 1 : clé étrangère `ON DELETE CASCADE` indexée, `position` unique par séance, `kind` stocké par nom, `sport` nul en transition, durée, distance, dénivelé, intensité (mêmes conventions que `session`), `startedAt` ; **aucune colonne d'eau** (natation en eau libre imposée, sans température ni combinaison : décision du porteur du 09/12/2026, ADR 014 § 3).
- [ ] Colonne `session.format` `NOT NULL DEFAULT 'SINGLE'` ; colonnes facultatives `session_item.segmentPosition` et `scheduled_intake.segmentPosition`.
- [ ] `FuelDatabase` version 10, `AutoMigration(from = 9, to = 10)`, schéma `10.json` exporté ; test de migration sur `9.json` : séances, produits emportés et prises relus à l'identique, en `SINGLE`, sans segment ni `segmentPosition`.
- [ ] DAO et dépôt : enregistrer une séance multisport et ses segments dans une même transaction ; relire les segments dans l'ordre de `position` ; suppression de la séance = suppression des segments (testé).
- [ ] Une séance simple enregistrée après migration n'a aucune ligne de segment.
- [ ] Aucun changement visible pour l'utilisateur.
