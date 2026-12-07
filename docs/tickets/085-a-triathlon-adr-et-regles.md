# Ticket 085-a — Triathlon : ADR 012 validée et règles reportées dans les besoins

- **Statut** : À faire
- **Taille** : S
- **Dépendances** : 084 (règles de la natation)
- **Parent** : 085

## Objectif
Faire valider par le porteur l'ADR 012 (`docs/decisions/012-seance-multisport-a-segments.md`) et reporter les règles nutritionnelles du triathlon (apport du PO, ticket 085) dans `docs/besoins.md`.

## Critères d'acceptation
- [ ] ADR 012 au statut « acceptée », avec date et validation du porteur.
- [ ] `docs/besoins.md` contient les règles : 0 prise en natation, report au début du vélo borné par les plafonds, premières prises 10–15 min après T1, pas de rattrapage en course, plafonds par segment et sur le total, T1 sans prise, T2 facultative, format court (< 2 h 30) à 30–60 g/h, plafond d'eau par segment.
- [ ] Valeurs de `EngineParameters.multisport` fixées par le PO (délai après T1, seuil du format court, durées par défaut de T1 et T2).
- [ ] `docs/architecture.md` mis à jour (modèle de données, moteur, format d'export).
