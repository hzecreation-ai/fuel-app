# Ticket 085-g — Triathlon : regroupement des séances Intervals.icu

- **Statut** : Plus tard (décision du porteur du 07/12/2026 : livraison d'abord sans Intervals.icu)
- **Taille** : M
- **Dépendances** : 085-d (085-e souhaitable)
- **Parent** : 085 (ADR 014 § 6), ADR 004 et 008
- **Vérification du 09/12/2026** : forum officiel Intervals.icu, « Triathlon/duathlon race type » : toujours aucun type multisport (réponse du développeur du 09/02/2024, rien depuis) ; à revérifier au démarrage.

## Objectif
Créer un triathlon à partir de séances planifiées Intervals.icu du même jour, par regroupement manuel.

## Critères d'acceptation
- [ ] Avant de commencer : revérifier dans la doc et le forum officiels d'Intervals.icu s'il existe désormais un type d'événement multisport ; mettre à jour l'ADR 014 si oui.
- [ ] Action « Créer un triathlon » dans la liste des séances planifiées, limitée aux événements d'un même jour.
- [ ] Sélection d'une natation (`Swim`/`OpenWaterSwim`, types déjà reconnus par `IntervalsSportTypes` depuis le 084-h), d'un vélo (`Ride`) et d'une course (`Run`) ; ordre imposé natation, vélo, course (contrôlé avec l'heure de début) ; transitions à saisir.
- [ ] Aucun assemblage automatique.
- [ ] Rien de propre au triathlon dans `:network`.
