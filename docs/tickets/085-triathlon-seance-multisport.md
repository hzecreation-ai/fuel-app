# Ticket 085 — Triathlon : séance à plusieurs sports (segments) — étude architecte

- **Statut** : à faire plus tard — décision du porteur nécessaire
- **Taille** : L (plus d'une semaine)
- **Dépendances** : 083 (catalogue des sports), 084 (règles de la natation)

## Contexte
Source : revue de conception du tech lead, `docs/revues/2026-12-02-revue-conception.md`, §1 et recommandation 2.
Une séance porte aujourd'hui un seul sport, une seule durée et une seule intensité (`SessionEntity`, `SessionRequest`). Un triathlon demande de découper la séance.

## À instruire (architecte, ADR)
- Modèle à segments : table `session_segment` et migration Room.
- Calcul par segment puis cumul ; échéancier tenant compte des transitions et de la natation.
- Formulaire multi-segments ; séances multi-sports d'Intervals.icu ; nouvelle version du format d'export (017).

## Critères d'acceptation (à préciser)
- [ ] ADR rédigée et validée par le porteur avant tout code.
- [ ] Découpage en tickets.
