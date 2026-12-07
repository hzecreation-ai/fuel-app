# Ticket 085-g — Triathlon : regroupement des séances Intervals.icu

- **Statut** : Plus tard (décision du porteur du 07/12/2026 : livraison d'abord sans Intervals.icu)
- **Taille** : M
- **Dépendances** : 085-d
- **Parent** : 085 (ADR 012), ADR 004 et 008

## Objectif
Créer un triathlon à partir de séances planifiées Intervals.icu du même jour, par regroupement manuel.

## Critères d'acceptation
- [ ] Avant de commencer : revérifier dans la doc et le forum officiels d'Intervals.icu s'il existe désormais un type d'événement multisport ; mettre à jour l'ADR 012 si oui.
- [ ] Action « Créer un triathlon » dans la liste des séances planifiées, limitée aux événements d'un même jour.
- [ ] Sélection d'une natation (`Swim`/`OpenWaterSwim`), d'un vélo (`Ride`) et d'une course (`Run`) ; ordre déduit de l'heure de début ; transitions à saisir.
- [ ] Aucun assemblage automatique.
- [ ] Rien de propre au triathlon dans `:network`.
