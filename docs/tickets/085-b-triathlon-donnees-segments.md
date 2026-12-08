# Ticket 085-b — Triathlon : données des segments et migration Room

- **Statut** : À faire
- **Taille** : M
- **Dépendances** : 085-a
- **Parent** : 085 (ADR 014)

## Objectif
Ajouter la table `session_segment` et la colonne `session.format`, avec migration Room, DAO et dépôt.

## Critères d'acceptation
- [ ] Table `session_segment` conforme à l'ADR 014 (clé étrangère `ON DELETE CASCADE` indexée, `position`, `kind` stocké par nom, `sport` nul en transition, durée, distance, dénivelé, intensité, `startedAt`).
- [ ] Colonne `session.format` `NOT NULL DEFAULT 'SINGLE'`.
- [ ] Migration `N → N+1` sans recopie ; test de migration sur le schéma exporté : les séances existantes sont relues à l'identique, en `SINGLE`, sans segment.
- [ ] DAO et dépôt : enregistrer une séance multisport et ses segments dans une même transaction ; relire les segments dans l'ordre de `position` ; suppression de la séance = suppression des segments (testé).
- [ ] Une séance simple enregistrée après migration n'a aucune ligne de segment.
- [ ] Aucun changement visible pour l'utilisateur.
